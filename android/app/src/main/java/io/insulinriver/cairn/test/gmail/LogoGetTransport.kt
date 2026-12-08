package io.insulinriver.cairn.test.gmail

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder

data class LogoFetch(val bytes: ByteArray?, val problem: String?)

/**
 * Unit tests set this so [LogoGetTransport.get] still runs the allow check
 * and returns bytes without opening a socket. Production leaves it null.
 */
internal var logoBytesForTest: ((String) -> ByteArray?)? = null

internal const val LOGO_CACHE_CAP = 128 * 1024
internal const val LOGO_DOWNLOAD_CAP = 512 * 1024

private val HARMLESS_QUERY = setOf(
    "v", "ver", "version", "w", "h", "width", "height", "fm", "format", "q", "quality",
    "auto", "fit", "crop", "dpr", "lib",
)
private val SENSITIVE_QUERY = setOf("email", "uid", "token", "sig", "id", "rid", "mid", "session", "hash")
private val TRACKER_LABELS = setOf(
    "click", "clicks", "link", "links", "track", "trk", "trace", "open", "pixel", "beacon",
    "ablink", "email", "e", "url",
)

internal sealed class LogoQuery {
    object Refuse : LogoQuery()
    class Direct(val url: String) : LogoQuery()
    class StripFirst(val stripped: String, val original: String) : LogoQuery()
}

/**
 * Reads one https image. The method is GET. No mail token is attached.
 * At most two safe https redirects are followed. A bad address is refused before any connection.
 * The stored bytes are a downscaled re-encode, never the original download.
 */
class LogoGetTransport {
    fun get(url: String): LogoFetch = when (val plan = logoQueryDecision(url)) {
        LogoQuery.Refuse -> LogoFetch(null, "refused")
        is LogoQuery.Direct -> fetch(plan.url, 0)
        is LogoQuery.StripFirst -> {
            val first = fetch(plan.stripped, 0)
            if (first.bytes != null && first.problem == null) {
                first
            } else if (first.problem == "failed" || first.problem == "server" || first.problem == "not-image") {
                fetch(plan.original, 0)
            } else {
                first
            }
        }
    }

    private fun fetch(url: String, hops: Int): LogoFetch {
        if (queryIsSensitive(url) || !logoUrlAllowed(url)) return LogoFetch(null, "refused")
        val stub = logoBytesForTest
        if (stub != null) {
            val bytes = stub(url)
            if (bytes == null || bytes.isEmpty()) return LogoFetch(null, "failed")
            return finishImage(bytes, null, requireHeader = false)
        }
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return LogoFetch(null, "refused")
        }
        val conn = (uri.toURL().openConnection() as? HttpURLConnection) ?: return LogoFetch(null, "refused")
        return try {
            conn.requestMethod = "GET"
            conn.instanceFollowRedirects = false
            conn.doOutput = false
            conn.useCaches = false
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.setRequestProperty("Accept", "image/*")
            conn.setRequestProperty("User-Agent", "Cairn/0.4")
            val code = conn.responseCode
            if (code in 300..399) {
                if (hops >= 2) return LogoFetch(null, "failed")
                val next = nextLogoUrl(url, conn.getHeaderField("Location")) ?: return LogoFetch(null, "refused")
                conn.disconnect()
                return fetch(next, hops + 1)
            }
            if (code in 500..599) return LogoFetch(null, "server")
            if (code !in 200..299) return LogoFetch(null, "failed")
            val bytes = conn.inputStream.use { readCapped(it) } ?: return LogoFetch(null, "too-large")
            finishImage(bytes, conn.contentType, requireHeader = true)
        } catch (_: SocketTimeoutException) {
            LogoFetch(null, "timeout")
        } catch (_: Exception) {
            LogoFetch(null, "unreachable")
        } finally {
            conn.disconnect()
        }
    }

    private fun readCapped(stream: InputStream): ByteArray? {
        val buf = ByteArrayOutputStream()
        val tmp = ByteArray(8192)
        var total = 0
        while (total < LOGO_DOWNLOAD_CAP) {
            val n = stream.read(tmp, 0, minOf(tmp.size, LOGO_DOWNLOAD_CAP - total))
            if (n < 0) break
            if (n == 0) continue
            buf.write(tmp, 0, n)
            total += n
        }
        if (total >= LOGO_DOWNLOAD_CAP) {
            val extra = stream.read()
            if (extra >= 0) return null
        }
        return buf.toByteArray()
    }
}

internal fun logoQueryDecision(url: String): LogoQuery {
    val uri = try {
        URI(url)
    } catch (_: Exception) {
        return LogoQuery.Refuse
    }
    if (!uri.scheme.equals("https", ignoreCase = true)) return LogoQuery.Refuse
    if (queryIsSensitive(url)) return LogoQuery.Refuse
    val raw = uri.rawQuery
    if (raw.isNullOrEmpty()) return if (logoUrlAllowed(url)) LogoQuery.Direct(url) else LogoQuery.Refuse
    val stripped = stripQuery(uri) ?: return LogoQuery.Refuse
    if (!logoUrlAllowed(stripped)) return LogoQuery.Refuse
    if (raw.matches(Regex("\\d+"))) return LogoQuery.StripFirst(stripped, url)
    if (!harmlessQuery(raw) || !logoUrlAllowed(url)) return LogoQuery.Refuse
    return LogoQuery.StripFirst(stripped, url)
}

internal fun queryIsSensitive(url: String): Boolean {
    val raw = try {
        URI(url).rawQuery
    } catch (_: Exception) {
        return true
    }
    if (raw.isNullOrEmpty()) return false
    if (raw.matches(Regex("\\d+"))) return false
    for (part in raw.split('&')) {
        val key = decodeQuery(part.substringBefore('=')).lowercase()
        val value = decodeQuery(part.substringAfter('=', ""))
        if (key in SENSITIVE_QUERY) return true
        if (value.contains('@')) return true
    }
    return false
}

private fun harmlessQuery(raw: String): Boolean {
    for (part in raw.split('&')) {
        if (part.isEmpty()) return false
        val key = decodeQuery(part.substringBefore('=')).lowercase()
        val value = decodeQuery(part.substringAfter('=', ""))
        if (key !in HARMLESS_QUERY) return false
        if (value.contains('@')) return false
    }
    return true
}

private fun decodeQuery(value: String): String = try {
    URLDecoder.decode(value, "UTF-8")
} catch (_: Exception) {
    value
}

private fun stripQuery(uri: URI): String? {
    val scheme = uri.scheme ?: return null
    val host = uri.host ?: return null
    if (uri.rawUserInfo != null) return null
    val port = if (uri.port == -1) "" else ":${uri.port}"
    return "$scheme://$host$port${uri.rawPath ?: ""}"
}

internal fun logoImageKind(bytes: ByteArray): String? {
    if (bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()) {
        return "image/jpeg"
    }
    if (bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
        bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
    ) {
        return "image/png"
    }
    if (bytes.size >= 6 && bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte()) {
        return "image/gif"
    }
    if (bytes.size >= 12 &&
        bytes.copyOfRange(0, 4).decodeToString() == "RIFF" &&
        bytes.copyOfRange(8, 12).decodeToString() == "WEBP"
    ) {
        return "image/webp"
    }
    return null
}

internal fun logoTypeMatches(header: String, kind: String): Boolean {
    val raw = header.lowercase().substringBefore(';').trim()
    val normalized = if (raw == "image/jpg") "image/jpeg" else raw
    return normalized == kind
}

internal fun prepareLogoBytes(bytes: ByteArray): ByteArray? {
    if (bytes.isEmpty() || bytes.size > LOGO_DOWNLOAD_CAP) return null
    if (logoImageKind(bytes) == null) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val width = bounds.outWidth
    val height = bounds.outHeight
    if (width <= 0 || height <= 0) return null
    if (width > 4096 || height > 4096) return null
    if (width.toLong() * height.toLong() > 16_777_216L) return null
    var sample = 1
    while (width / sample > 1200 && sample < 32) sample *= 2
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
    val scaled = if (decoded.width > 1200) {
        val targetH = (decoded.height.toLong() * 1200L / decoded.width.toLong()).toInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(decoded, 1200, targetH, true)
    } else {
        decoded
    }
    return try {
        val alpha = scaled.hasAlpha()
        var quality = 85
        var stored: ByteArray? = null
        while (quality >= 40) {
            val stream = ByteArrayOutputStream()
            val format = if (alpha) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            val q = if (alpha) 100 else quality
            if (!scaled.compress(format, q, stream)) break
            val encoded = stream.toByteArray()
            if (encoded.size <= LOGO_CACHE_CAP) {
                stored = encoded
                break
            }
            if (alpha) break
            quality -= 15
        }
        stored
    } finally {
        if (scaled !== decoded) decoded.recycle()
        scaled.recycle()
    }
}

private fun finishImage(bytes: ByteArray, header: String?, requireHeader: Boolean): LogoFetch {
    if (bytes.size > LOGO_DOWNLOAD_CAP) return LogoFetch(null, "too-large")
    val kind = logoImageKind(bytes) ?: return LogoFetch(null, "not-image")
    if (requireHeader) {
        if (header.isNullOrBlank() || !logoTypeMatches(header, kind)) return LogoFetch(null, "not-image")
    } else if (header != null && !logoTypeMatches(header, kind)) {
        return LogoFetch(null, "not-image")
    }
    val prepared = prepareLogoBytes(bytes) ?: return LogoFetch(null, "not-image")
    if (prepared.size > LOGO_CACHE_CAP) return LogoFetch(null, "too-large")
    return LogoFetch(prepared, null)
}

/** Https only, no token query, no private address, and not a tracker host or beacon. */
fun logoUrlAllowed(url: String): Boolean {
    if (url.contains("token=")) return false
    if (logoBeacon(url)) return false
    val uri = try {
        URI(url)
    } catch (_: Exception) {
        return false
    }
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    if (uri.rawUserInfo != null) return false
    val host = uri.host?.lowercase() ?: return false
    if (host.isBlank() || hostIsBlockedAddress(host) || trackerHostLabel(host)) return false
    val path = uri.path.orEmpty().lowercase()
    if (path.endsWith(".svg")) return false
    return !logoHostDenied(host)
}

internal fun trackerHostLabel(host: String): Boolean {
    val label = host.lowercase().trim('.').substringBefore('.')
    if (label in TRACKER_LABELS) return true
    return Regex("url\\d+").matches(label)
}

/** Next hop after one redirect. Http, private, and beacon targets are refused. */
fun nextLogoUrl(current: String, location: String?): String? {
    val loc = location?.trim().orEmpty()
    if (loc.isEmpty()) return null
    val resolved = if (loc.startsWith("https://")) {
        loc
    } else if ("://" in loc) {
        return null
    } else {
        try {
            URI(current).resolve(loc).toString()
        } catch (_: Exception) {
            return null
        }
    }
    return resolved.takeIf { logoUrlAllowed(it) && !queryIsSensitive(it) }
}

fun hostIsBlockedAddress(host: String): Boolean {
    val name = host.lowercase().trim('.')
    if (name == "localhost" || name == "::1" || name.endsWith(".local")) return true
    val match = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""").matchEntire(name) ?: return false
    val parts = match.groupValues.drop(1).map { it.toIntOrNull() ?: return true }
    if (parts.any { it !in 0..255 }) return true
    val a = parts[0]
    val b = parts[1]
    return a == 0 || a == 10 || a == 127 || (a == 169 && b == 254) || (a == 172 && b in 16..31) || (a == 192 && b == 168)
}

fun logoBeacon(url: String): Boolean {
    val path = try {
        URI(url).path.orEmpty().lowercase()
    } catch (_: Exception) {
        url.lowercase()
    }
    if (path.contains("doubleclick")) return true
    if (path.contains("1x1") || path.contains("spacer") || path.contains("beacon")) return true
    if (path.contains("/track") || path.contains("/open") || path.contains("/pixel") ||
        path.contains("/beacon") || path.contains("/imp") || path.contains("/wf/open") || path.contains("/e/o/")
    ) {
        return true
    }
    if (path.endsWith("/open") || path.contains("/open.") || path.contains("/open?")) return true
    return opaqueTrackerPath(path)
}

private fun opaqueTrackerPath(path: String): Boolean {
    val lower = path.lowercase()
    if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") ||
        lower.endsWith(".gif") || lower.endsWith(".webp")
    ) {
        return false
    }
    return path.split('/').any { segment ->
        segment.length >= 40 && segment.matches(Regex("^[A-Za-z0-9+/=_-]+$"))
    }
}
