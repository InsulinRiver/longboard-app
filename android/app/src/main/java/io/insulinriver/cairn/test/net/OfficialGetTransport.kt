package io.insulinriver.cairn.test.net

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.util.Locale

/** One official page body, or null when the GET is refused, fails, or is not 200. */
fun interface OfficialPageClient {
    fun get(url: String): String?
}

/**
 * GET of one official nutrition page. No mail token is attached.
 * Redirects are not followed, including a same-host redirect.
 * A token query or a host outside the official allowlist is refused before any connection.
 */
class OfficialGetTransport : OfficialPageClient {
    override fun get(url: String): String? {
        if (!officialUrlAllowed(url)) return null
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return null
        }
        val conn = (uri.toURL().openConnection() as? HttpURLConnection) ?: return null
        return try {
            conn.requestMethod = "GET"
            conn.instanceFollowRedirects = false
            conn.doOutput = false
            conn.useCaches = false
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("Accept", "text/html,application/json")
            conn.setRequestProperty("User-Agent", "Longboard/0.7.0")
            val code = conn.responseCode
            if (code !in 200..299) return null
            conn.inputStream.use { readCapped(it) }
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    private fun readCapped(stream: InputStream): String? {
        val buf = ByteArrayOutputStream()
        val tmp = ByteArray(8192)
        var total = 0
        while (true) {
            val n = stream.read(tmp)
            if (n < 0) break
            total += n
            if (total > MAX_BYTES) return null
            buf.write(tmp, 0, n)
        }
        return buf.toString(Charsets.UTF_8)
    }

    private companion object {
        const val MAX_BYTES = 2_000_000
    }
}

/** Https only, no token query, and only a host already used for an official chain page. */
fun officialUrlAllowed(url: String): Boolean {
    if (url.lowercase(Locale.US).contains("token=")) return false
    val uri = try {
        URI(url)
    } catch (_: Exception) {
        return false
    }
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    if (uri.rawUserInfo != null) return false
    val host = uri.host?.lowercase(Locale.US)?.trim('.') ?: return false
    if (host.isBlank()) return false
    if (host == "order" || host.startsWith("order.")) return false
    return OFFICIAL_HOSTS.any { host == it || host.endsWith(".$it") }
}

/**
 * Registrable hosts of the official pages already snapshotted for these chains,
 * plus mcdonalds.com for the US menu and dnaapp API.
 */
private val OFFICIAL_HOSTS = listOf(
    "mcdonalds.com",
    "wendys.com",
    "chick-fil-a.com",
    "starbucks.com",
    "bk.com",
    "rbictg.com",
    "sonicdrivein.com",
    "ctfassets.net",
)
