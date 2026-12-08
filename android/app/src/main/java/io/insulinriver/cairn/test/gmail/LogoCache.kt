package io.insulinriver.cairn.test.gmail

import android.content.Context
import io.insulinriver.cairn.test.shadow.chainOf
import java.io.File
import java.security.MessageDigest

internal var logoNowMillis: () -> Long = { System.currentTimeMillis() }

/**
 * Small on-device logo cache. Bytes stay in the cache directory.
 * A miss is remembered so the same address is not fetched again in a tight loop.
 */
class LogoCache private constructor(private val roots: List<File>) {
    constructor(dir: File) : this(listOf(File(dir, "receipt-logos")))

    private val primary: File get() = roots.first()

    init {
        migrateRules()
    }

    fun read(messageId: String): ByteArray? {
        val name = fileName(messageId) + ".bin"
        for (root in roots) {
            val file = File(root, name)
            if (file.isFile && file.length() > 0L) return file.readBytes()
        }
        return null
    }

    fun readByChain(chain: String): ByteArray? {
        val key = chainFileKey(chain) ?: return null
        return read(key)
    }

    fun hasMiss(messageId: String, key: String): Boolean {
        val name = slot(messageId, key) + ".miss"
        for (root in roots) {
            val file = File(root, name)
            if (!file.isFile) continue
            val text = try {
                file.readText()
            } catch (_: Exception) {
                ""
            }
            if (text.startsWith("transport:")) {
                val at = text.substringAfter(':').toLongOrNull()
                if (at != null && logoNowMillis() - at >= DAY_MS) {
                    file.delete()
                    continue
                }
            }
            return true
        }
        return false
    }

    fun chainIsLow(chain: String): Boolean {
        val key = chainFileKey(chain) ?: return false
        val name = fileName(key) + ".conf"
        for (root in roots) {
            val file = File(root, name)
            if (file.isFile) return file.readText().trim() == "low"
        }
        return false
    }

    fun remember(messageId: String, key: String, bytes: ByteArray, chain: String? = null, lowConfidence: Boolean = false) {
        if (bytes.isEmpty() || bytes.size > MAX_BYTES) {
            rememberMiss(messageId, key)
            return
        }
        primary.mkdirs()
        val name = slot(messageId, key)
        File(primary, "$name.bin").writeBytes(bytes)
        File(primary, fileName(messageId) + ".bin").writeBytes(bytes)
        chainFileKey(chain)?.let { chainKey ->
            File(primary, fileName(chainKey) + ".bin").writeBytes(bytes)
            File(primary, fileName(chainKey) + ".conf").writeText(if (lowConfidence) "low" else "gated")
        }
        File(primary, "$name.miss").delete()
        note(name)
        trim()
    }

    fun rememberMiss(messageId: String, key: String, kind: String = "durable") {
        primary.mkdirs()
        val name = slot(messageId, key)
        val body = when (kind) {
            "transport" -> "transport:${logoNowMillis()}"
            "backfill" -> "backfill"
            "none" -> "none"
            "refused" -> "refused"
            else -> if (key == BACKFILL_MISS) "backfill" else "durable"
        }
        File(primary, "$name.miss").writeText(body)
        note(name)
        trim()
    }

    private fun migrateRules() {
        primary.mkdirs()
        val marker = File(primary, RULES_FILE)
        val have = if (marker.isFile) marker.readText().trim() else ""
        if (have == RULES_VERSION) return
        for (root in roots) {
            root.listFiles()?.forEach { file ->
                if (file.isFile && file.name.endsWith(".miss")) file.delete()
            }
        }
        marker.writeText(RULES_VERSION)
    }

    private fun fileName(messageId: String): String {
        val safe = messageId.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(128)
        return safe.ifBlank { "unknown" }
    }

    private fun slot(messageId: String, key: String): String = fileName(messageId) + "-" + sha(key).take(16)

    private fun sha(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun note(name: String) {
        val order = File(primary, "order.txt")
        val lines = if (order.isFile) order.readLines().filter { it.isNotBlank() && it != name } else emptyList()
        order.writeText((lines + name).joinToString("\n"))
    }

    private fun trim() {
        val order = File(primary, "order.txt")
        if (!order.isFile) return
        val lines = order.readLines().filter { it.isNotBlank() }
        if (lines.size <= CAP) return
        val drop = lines.size - CAP
        lines.take(drop).forEach { name ->
            File(primary, "$name.bin").delete()
            File(primary, "$name.miss").delete()
        }
        order.writeText(lines.drop(drop).joinToString("\n"))
    }

    companion object {
        private const val CAP = 32
        private const val MAX_BYTES = 128 * 1024
        private const val DAY_MS = 24L * 60L * 60L * 1000L
        private const val RULES_FILE = "rules-version"
        private const val RULES_VERSION = "rules-v2"
        const val BACKFILL_MISS = "backfill"

        /** Durable files first, then any logos left in the old cache directory. */
        fun open(context: Context): LogoCache = LogoCache(
            listOf(
                File(context.filesDir, "receipt-logos"),
                File(context.cacheDir, "receipt-logos"),
            ),
        )

        fun chainFileKey(chain: String?): String? {
            val safe = chain?.trim()?.lowercase(java.util.Locale.US).orEmpty()
            if (safe.isEmpty()) return null
            val cleaned = safe.filter { it.isLetterOrDigit() || it == '_' }
            if (cleaned.isEmpty()) return null
            return "chain-$cleaned"
        }
    }
}

/**
 * Re-reads already-seen receipts that are still on Today and have no logo yet.
 * At most [cap] GETs. A miss is remembered so the next poll skips that id.
 */
fun runLogoBackfill(
    cache: LogoCache,
    ids: List<String>,
    cap: Int = 5,
    load: (String) -> Boolean,
): Int {
    var gets = 0
    for (id in ids) {
        if (id.isBlank()) continue
        if (cache.read(id) != null) continue
        if (cache.hasMiss(id, LogoCache.BACKFILL_MISS)) continue
        if (gets >= cap) break
        gets += 1
        val stored = try {
            load(id)
        } catch (_: Exception) {
            false
        }
        if (!stored) cache.rememberMiss(id, LogoCache.BACKFILL_MISS)
    }
    return gets
}

/** Puts fetched logo bytes in the same cache real mail reads by message id. */
fun cacheLogoBytes(cache: LogoCache, messageId: String, src: String, bytes: ByteArray?) {
    if (src.isBlank() || bytes == null || bytes.isEmpty()) return
    if (cache.read(messageId) != null) return
    cache.remember(messageId, src, bytes)
}

/** Stores one logo for a message that was just read. A failure becomes a miss, not a crash. */
fun rememberReceiptLogo(context: Context, message: GmailMessage, token: String, gmail: GmailGetTransport) {
    val cache = LogoCache.open(context)
    fetchAndCacheLogo(
        cache,
        message.id,
        message.from,
        message.html,
        message.inlineParts,
        cidBytes = { picked -> fetchCid(message.id, picked, token, gmail) },
    )
}

/**
 * Same pick, fetch, re-encode, and cache path the mail pull uses.
 * A chain logo already on disk is copied with no network call.
 * Returns the host and path of the pick, or null when nothing was picked.
 */
fun fetchAndCacheLogo(
    cache: LogoCache,
    messageId: String,
    from: String,
    html: String?,
    inlineParts: List<InlineImage> = emptyList(),
    cidBytes: ((LogoCandidate) -> ByteArray?)? = null,
): String? {
    val picked = pickReceiptLogo(from, html, inlineParts)
    if (picked == null) {
        cache.rememberMiss(messageId, "none", "none")
        return null
    }
    val label = logoPublicLabel(picked.src)
    val chain = chainOf(from)
    val chained = chain?.let { cache.readByChain(it) }
    val chainLow = chain?.let { cache.chainIsLow(it) } == true
    val reuseChain = chained != null && !(chainLow && !picked.lowConfidence)
    if (reuseChain) {
        if (cache.read(messageId) == null) {
            cache.remember(messageId, picked.src, chained!!, chain, lowConfidence = chainLow)
        }
        return label
    }
    if (cache.hasMiss(messageId, picked.src)) return label
    if (picked.src.startsWith("cid:", ignoreCase = true) && cidBytes == null) return label
    val fetched = try {
        loadPickedBytes(picked, cidBytes)
    } catch (_: Exception) {
        LoadedLogo(null, "unreachable")
    }
    val prepared = fetched.bytes
    if (prepared == null || prepared.isEmpty()) {
        val kind = if (fetched.problem in TRANSPORT_PROBLEMS) "transport" else "refused"
        cache.rememberMiss(messageId, picked.src, kind)
    } else {
        cache.remember(messageId, picked.src, prepared, chain, lowConfidence = picked.lowConfidence)
    }
    return label
}

private val TRANSPORT_PROBLEMS = setOf("unreachable", "timeout", "server")

private data class LoadedLogo(val bytes: ByteArray?, val problem: String?)

private fun loadPickedBytes(picked: LogoCandidate, cidBytes: ((LogoCandidate) -> ByteArray?)?): LoadedLogo {
    if (picked.src.startsWith("cid:", ignoreCase = true)) {
        val raw = cidBytes?.invoke(picked)
        val prepared = raw?.let { prepareLogoBytes(it) }
        return LoadedLogo(prepared, if (prepared == null) "refused" else null)
    }
    if (picked.src.startsWith("data:", ignoreCase = true)) {
        val raw = decodeDataImage(picked.src)
        val prepared = raw?.let { prepareLogoBytes(it) }
        return LoadedLogo(prepared, if (prepared == null) "refused" else null)
    }
    val fetched = LogoGetTransport().get(picked.src)
    if (fetched.problem != null || fetched.bytes == null) return LoadedLogo(null, fetched.problem ?: "failed")
    return LoadedLogo(fetched.bytes, null)
}

private fun fetchCid(messageId: String, picked: LogoCandidate, token: String, gmail: GmailGetTransport): ByteArray? {
    val attachmentId = picked.attachmentId ?: return null
    if (token.isBlank()) return null
    val url = attachmentGetUrl(messageId, attachmentId) ?: return null
    val got = gmail.get(url, token)
    if (got.code !in 200..299 || got.problem != null) return null
    return decodeAttachmentData(got.body)
}
