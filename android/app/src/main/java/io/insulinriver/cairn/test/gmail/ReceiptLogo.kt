package io.insulinriver.cairn.test.gmail

import io.insulinriver.cairn.test.shadow.chainLabel
import io.insulinriver.cairn.test.shadow.senderDisplay
import java.net.URI
import java.text.Normalizer
import java.util.Base64
import java.util.Locale

data class InlineImage(
    val contentId: String,
    val attachmentId: String,
    val mime: String,
)

data class LogoCandidate(
    val src: String,
    val alt: String = "",
    val attachmentId: String? = null,
    val width: Int? = null,
    val lowConfidence: Boolean = false,
)

private val LOGO_DENY = listOf(
    "doubleclick.net",
    "google-analytics.com",
    "googletagmanager.com",
    "facebook.com",
    "facebook.net",
    "list-manage.com",
    "mailchimp.com",
    "adnxs.com",
    "scorecardresearch.com",
)

private val LOGO_CDN = listOf(
    "cloudfront.net",
    "akamaized.net",
    "cloudinary.com",
    "sendgrid.net",
    "sendgrid.com",
    "braze.com",
    "salesforce.com",
    "exacttarget.com",
    "wendys.com",
)

private val SCRIPT_OR_STYLE = Regex("(?is)<(script|style)\\b[^>]*>.*?</\\1>")
private val IMG = Regex("(?is)<img\\b([^>]*)>")
private val CSS_URL = Regex("""(?i)background-image\s*:\s*url\(\s*['"]?(https://[^'")\s]+)""")
private val ATTR = Regex("""(?is)\b(src|alt|title|width|height)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))""")
private val STYLE_PX = { name: String -> Regex("(?i)\\b$name\\s*:\\s*(\\d+)\\s*px") }
private val DATA_IMAGE = Regex("""(?i)^data:image/(png|jpeg|gif|webp);base64,([A-Za-z0-9+/=\s]+)$""")
private val SOCIAL = Regex("""\b(facebook|instagram|twitter|tiktok|youtube|twitch|pinterest|linkedin|snapchat)\b""")
private val SOCIAL_X = Regex("""(?:^|\s)x(?:\s|$)""")
private val PROMO = Regex("""\b(win|sweepstakes|survey)\b|tell us|\$""")
private val STORE_BADGE = listOf("app store", "google play")
private val GENERIC_ALT = setOf("", "image", "img", "photo", "picture", "header", "banner", "hero", "graphic", "icon")

/** Picks at most one safe logo. No clock and no network. */
fun pickReceiptLogo(from: String, html: String?, inlineParts: List<InlineImage> = emptyList()): LogoCandidate? {
    val chain = io.insulinriver.cairn.test.shadow.chainOf(from) ?: return null
    val images = collectImages(html.orEmpty(), inlineParts)
    val gated = images.filter { !hardReject(it) && identity(it, from, chain) }
    if (gated.isNotEmpty()) {
        val winner = choose(gated, from, chain)
        return toCandidate(winner, lowConfidence = false)
    }
    val first = images.filter { it.fromImg }.minByOrNull { it.offset } ?: return null
    if (hardReject(first) || !lastResort(first)) return null
    return toCandidate(first, lowConfidence = true)
}

fun logoHostDenied(host: String): Boolean {
    val normalized = host.lowercase(Locale.US).trim('.')
    return LOGO_DENY.any { suffix -> normalized == suffix || normalized.endsWith(".$suffix") }
}

/** Host and path only. The query is never kept on the debug card. */
fun logoPublicLabel(src: String): String {
    if (src.startsWith("data:", ignoreCase = true)) return src.substringBefore(',').substringBefore(';')
    if (src.startsWith("cid:", ignoreCase = true)) return src.substringBefore('?')
    val uri = try {
        URI(src)
    } catch (_: Exception) {
        return src.substringBefore('?')
    }
    val host = uri.host ?: return src.substringBefore('?')
    return host + (uri.rawPath ?: uri.path ?: "")
}

internal fun decodeDataImage(src: String): ByteArray? {
    val match = DATA_IMAGE.find(src.trim()) ?: return null
    val bytes = try {
        Base64.getMimeDecoder().decode(match.groupValues[2])
    } catch (_: Exception) {
        return null
    }
    if (bytes.isEmpty() || bytes.size > 128 * 1024) return null
    return bytes
}

private data class RawImage(
    val src: String,
    val alt: String,
    val width: Int?,
    val height: Int?,
    val host: String?,
    val attachmentId: String?,
    val offset: Int,
    val fromImg: Boolean,
    val imgIndex: Int,
)

private fun collectImages(html: String, inlineParts: List<InlineImage>): List<RawImage> {
    val stripped = SCRIPT_OR_STYLE.replace(html, " ")
    val byCid = inlineParts.associateBy { cidToken(it.contentId) }
    val images = ArrayList<RawImage>()
    IMG.findAll(stripped).forEachIndexed { index, match ->
        val body = match.groupValues[1]
        val attrs = attributes(body)
        val src = decodeEntities(attrs["src"].orEmpty().trim())
        val alt = listOf(attrs["alt"], attrs["title"]).filter { !it.isNullOrBlank() }.joinToString(" ") { decodeEntities(it.orEmpty()) }
        val width = numberOrNull(attrs["width"]) ?: stylePx(body, "width")
        val height = numberOrNull(attrs["height"]) ?: stylePx(body, "height")
        val scheme = schemeOf(src)
        val host = if (scheme == "https") hostOf(src) else null
        val attachmentId = if (scheme == "cid") byCid[cidToken(src)]?.attachmentId else null
        images += RawImage(src, alt, width, height, host, attachmentId, match.range.first, true, index)
    }
    CSS_URL.findAll(stripped).forEach { match ->
        val src = decodeEntities(match.groupValues[1].trim())
        images += RawImage(src, "header", null, null, hostOf(src), null, match.range.first, false, -1)
    }
    return images
}

private fun attributes(body: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    ATTR.findAll(body).forEach { match ->
        val key = match.groupValues[1].lowercase(Locale.US)
        val value = match.groupValues.drop(2).firstOrNull { it.isNotEmpty() }.orEmpty()
        out.putIfAbsent(key, value)
    }
    return out
}

private fun hardReject(image: RawImage): Boolean {
    if (image.src.isBlank()) return true
    val scheme = schemeOf(image.src)
    if (scheme == "cid") {
        if (image.attachmentId == null) return true
        return promoOrSocial(image)
    }
    if (scheme == "data") {
        if (decodeDataImage(image.src) == null) return true
        if (tiny(image) || iconSized(image) || promoOrSocial(image)) return true
        return false
    }
    if (scheme != "https") return true
    if (!logoUrlAllowed(image.src)) return true
    val path = try {
        URI(image.src).path.orEmpty().lowercase(Locale.US)
    } catch (_: Exception) {
        ""
    }
    if (path.endsWith(".svg")) return true
    if (tiny(image) || iconSized(image) || promoOrSocial(image)) return true
    return false
}

private fun identity(image: RawImage, from: String, chain: String): Boolean {
    if (textIdentity(image, from, chain)) return true
    val host = image.host ?: return false
    if (trackerHostLabel(host) || logoHostDenied(host)) return false
    return hostMatchesSender(host, from) || hostContainsChainKey(host, chain)
}

private fun lastResort(image: RawImage): Boolean {
    if (schemeOf(image.src) != "https") return false
    if (!logoUrlAllowed(image.src)) return false
    val width = image.width ?: return false
    if (width !in 100..700) return false
    return squash(image.alt) in GENERIC_ALT
}

private fun choose(kept: List<RawImage>, from: String, chain: String): RawImage {
    val best = kept.sortedWith(compareByDescending<RawImage> { score(it, from, chain) }.thenBy { it.offset }).first()
    val wide = best.width != null && best.width > 400
    if (!wide) return best
    val compact = kept.filter { image ->
        val width = image.width
        width != null && width in 32..400 && textIdentity(image, from, chain)
    }
    if (compact.isEmpty()) return best
    val labeled = compact.sortedWith(compareByDescending<RawImage> { score(it, from, chain) }.thenBy { it.offset }).first()
    return if (score(best, from, chain) - score(labeled, from, chain) <= 20) labeled else best
}

private fun score(image: RawImage, from: String, chain: String): Int {
    var total = 0
    if (textIdentity(image, from, chain)) total += 60
    val host = image.host
    if (host != null && (hostMatchesSender(host, from) || hostContainsChainKey(host, chain))) total += 40
    if (image.offset < 2000 || (image.fromImg && image.imgIndex < 2)) total += 25
    val width = image.width
    if (width != null && width in 100..700) total += 15
    if (assetPath(image.src)) total += 10
    if (host != null && cdnHost(host)) total += 5
    return total
}

private fun toCandidate(image: RawImage, lowConfidence: Boolean) =
    LogoCandidate(image.src, image.alt, image.attachmentId, image.width, lowConfidence)

private fun textIdentity(image: RawImage, from: String, chain: String): Boolean {
    val texts = listOf(squash(image.alt), squash(fileStem(image.src))).filter { it.isNotBlank() }
    if (texts.isEmpty()) return false
    val keys = ArrayList<String>()
    keys += "logo"
    keys += chainKeys(chain).map { squash(it) }
    chainLabel(chain)?.let { keys += squash(it) }
    val sender = squash(senderDisplay(from))
    if (sender.length >= 3) keys += sender
    return texts.any { text -> keys.any { key -> key.length >= 3 && text.contains(key) } }
}

private fun promoOrSocial(image: RawImage): Boolean {
    val texts = listOf(folded(image.alt), folded(fileStem(image.src)))
    return texts.any { text ->
        text.isNotBlank() && (
            SOCIAL.containsMatchIn(text) || SOCIAL_X.containsMatchIn(text) ||
                PROMO.containsMatchIn(text) || STORE_BADGE.any { badge -> badge in text }
            )
    }
}

private fun tiny(image: RawImage): Boolean =
    (image.width != null && image.width <= 2) || (image.height != null && image.height <= 2)

private fun iconSized(image: RawImage): Boolean {
    val width = image.width ?: return false
    return width < 40 && !saysLogo(image)
}

private fun saysLogo(image: RawImage): Boolean =
    squash(image.alt).contains("logo") || squash(fileStem(image.src)).contains("logo")

private fun assetPath(src: String): Boolean {
    val path = try {
        URI(src).path.orEmpty().lowercase(Locale.US)
    } catch (_: Exception) {
        return false
    }
    return path.contains("/images/") || path.contains("/assets/") || path.contains("image_assets")
}

private fun cdnHost(host: String): Boolean {
    val normalized = host.lowercase(Locale.US).trim('.')
    return LOGO_CDN.any { suffix -> normalized == suffix || normalized.endsWith(".$suffix") }
}

private fun schemeOf(src: String): String? {
    val idx = src.indexOf(':')
    if (idx <= 0) return null
    return src.substring(0, idx).lowercase(Locale.US)
}

private fun hostOf(src: String): String? = try {
    URI(src).host?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }
} catch (_: Exception) {
    null
}

private fun cidToken(value: String): String =
    value.trim().removePrefix("cid:").removePrefix("CID:").trim().trim('<', '>').lowercase(Locale.US)

private fun numberOrNull(raw: String?): Int? {
    if (raw.isNullOrBlank()) return null
    return raw.trim().takeWhile { it.isDigit() }.toIntOrNull()
}

private fun stylePx(tag: String, name: String): Int? =
    STYLE_PX(name).find(tag)?.groupValues?.get(1)?.toIntOrNull()

private fun hostMatchesSender(host: String, from: String): Boolean {
    val registrable = senderRegistrable(from) ?: return false
    val normalized = host.lowercase(Locale.US)
    return normalized == registrable || normalized.endsWith(".$registrable")
}

private fun senderRegistrable(from: String): String? {
    val angle = Regex("<([^>]+)>").find(from)?.groupValues?.get(1)
    val email = (angle ?: from).trim().lowercase(Locale.US)
    val domain = email.substringAfter('@', "")
    if (domain.isBlank() || '.' !in domain) return null
    return registrableDomain(domain)
}

private fun registrableDomain(host: String): String {
    val labels = host.lowercase(Locale.US).trim('.').split('.').filter { it.isNotBlank() }
    if (labels.size <= 2) return labels.joinToString(".")
    return labels.takeLast(2).joinToString(".")
}

private fun hostContainsChainKey(host: String, chain: String): Boolean {
    val squashed = squash(host)
    return chainKeys(chain).any { key ->
        val token = squash(key)
        token.length >= 3 && squashed.contains(token)
    }
}

private fun fileStem(src: String): String {
    if (src.startsWith("data:", ignoreCase = true)) return ""
    val path = if (src.startsWith("cid:", ignoreCase = true)) {
        src.substringAfter(':')
    } else {
        try {
            URI(src).path
        } catch (_: Exception) {
            null
        }
    } ?: return ""
    val base = path.substringAfterLast('/').substringBefore('?')
    val dot = base.lastIndexOf('.')
    return if (dot > 0) base.substring(0, dot) else base
}

private fun chainKeys(chain: String): List<String> = when (chain) {
    "mcdonalds" -> listOf("mcdonalds")
    "wendys" -> listOf("wendys")
    "chick_fil_a" -> listOf("chick-fil-a", "chickfila")
    "burger_king" -> listOf("burgerking", "bk.com")
    "sonic" -> listOf("sonic")
    "starbucks" -> listOf("starbucks")
    "taco_bell" -> listOf("tacobell", "taco-bell")
    else -> emptyList()
}

private fun folded(raw: String): String {
    val normalized = Normalizer.normalize(raw, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
    return normalized.lowercase(Locale.US).replace(Regex("[’‘ʼ`´']"), "")
}

private fun squash(raw: String): String = folded(raw).replace(Regex("[^a-z0-9]"), "")

private fun decodeEntities(value: String): String = value
    .replace("&amp;", "&", ignoreCase = true)
    .replace("&quot;", "\"", ignoreCase = true)
    .replace("&apos;", "'", ignoreCase = true)
    .replace("&#39;", "'")
    .replace("&rsquo;", "'", ignoreCase = true)
    .replace("&lsquo;", "'", ignoreCase = true)
    .replace("&#8217;", "'")
    .replace("&#x2019;", "'", ignoreCase = true)
