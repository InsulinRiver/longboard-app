package io.insulinriver.cairn.test.gmail

import io.insulinriver.cairn.test.net.GetResult
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI

/**
 * Reads one Gmail message list or one message.
 * The method is GET. The access token stays in the Authorization header.
 */
/** Tests return an attachment body without opening a socket. Production leaves this null. */
internal var gmailGetForTest: ((String, String) -> GetResult)? = null

class GmailGetTransport {
    fun get(url: String, accessToken: String): GetResult {
        if (!isGmailReadUrl(url)) return GetResult(0, "", "refused")
        if (accessToken.isBlank()) return GetResult(0, "", "refused")
        gmailGetForTest?.let { return it(url, accessToken) }
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return GetResult(0, "", "refused")
        }
        val conn = (uri.toURL().openConnection() as? HttpURLConnection) ?: return GetResult(0, "", "refused")
        return try {
            conn.requestMethod = "GET"
            conn.instanceFollowRedirects = false
            conn.doOutput = false
            conn.useCaches = false
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("Authorization", "Bearer $accessToken")
            conn.setRequestProperty("User-Agent", "Cairn/0.4")
            val code = conn.responseCode
            if (code !in 200..299) {
                val info = errorInfoOrEmpty {
                    conn.errorStream?.let { stream -> readAtMost(stream, ERROR_BYTES) }
                }
                return GetResult(
                    code,
                    "",
                    remoteStatus = info.status,
                    remoteReason = info.reason,
                    remoteLegacyReason = info.legacyReason,
                    projectNumber = info.projectNumber,
                )
            }
            val body = conn.inputStream.use { readCapped(it, MAX_BYTES) } ?: return GetResult(0, "", "too-large")
            GetResult(code, body)
        } catch (error: Exception) {
            GetResult(0, "", "unreachable", exceptionClass = error.javaClass.simpleName.ifBlank { "Exception" })
        } finally {
            conn.disconnect()
        }
    }

    private companion object {
        const val MAX_BYTES = 2_000_000
        const val ERROR_BYTES = 4_000
    }
}

/** First [max] characters. A longer error body is parsed from this prefix, not dropped. */
internal fun readAtMost(stream: InputStream, max: Int): String {
    val buf = ByteArrayOutputStream()
    val tmp = ByteArray(8192)
    var total = 0
    while (total < max) {
        val n = stream.read(tmp, 0, minOf(tmp.size, max - total))
        if (n < 0) break
        if (n == 0) continue
        buf.write(tmp, 0, n)
        total += n
    }
    return buf.toString(Charsets.UTF_8)
}

/** A throw while reading the error body still leaves the HTTP status to be classified. */
internal fun errorInfoOrEmpty(read: () -> String?): GmailErrorInfo = try {
    read()?.let { gmailErrorInfo(it) } ?: GmailErrorInfo(null, null, null)
} catch (_: Exception) {
    GmailErrorInfo(null, null, null)
}

private fun readCapped(stream: InputStream, max: Int): String? {
    val buf = ByteArrayOutputStream()
    val tmp = ByteArray(8192)
    var total = 0
    while (true) {
        val n = stream.read(tmp)
        if (n < 0) break
        total += n
        if (total > max) return null
        buf.write(tmp, 0, n)
    }
    return buf.toString(Charsets.UTF_8)
}

data class GmailErrorInfo(
    val status: String?,
    val reason: String?,
    val legacyReason: String? = null,
    val projectNumber: String? = null,
)

private val ERROR_ENUM = Regex("[A-Z0-9_]{1,64}")
private val LEGACY_REASON = Regex("[A-Za-z0-9_]{1,64}")

/** Status, details reason, and legacy errors[].reason only. Error message text is dropped so mail contents cannot leak. */
fun gmailErrorInfo(json: String): GmailErrorInfo {
    if (json.isBlank()) return GmailErrorInfo(null, null, null)
    return try {
        val error = JSONObject(json).optJSONObject("error") ?: return GmailErrorInfo(null, null, null)
        val status = error.optString("status", "").takeIf { it.matches(ERROR_ENUM) }
        val details = error.optJSONArray("details")
        var reason: String? = null
        var projectNumber: String? = null
        if (details != null) {
            for (i in 0 until details.length()) {
                val item = details.optJSONObject(i) ?: continue
                if (reason == null) {
                    val candidate = item.optString("reason", "")
                    if (candidate.matches(ERROR_ENUM)) reason = candidate
                }
                if (projectNumber == null) {
                    val consumer = item.optJSONObject("metadata")?.optString("consumer", "").orEmpty()
                    projectNumber = Regex("""(\d{3,})""").find(consumer)?.groupValues?.get(1)
                }
            }
        }
        val errors = error.optJSONArray("errors")
        var legacyReason: String? = null
        if (errors != null) {
            for (i in 0 until errors.length()) {
                val candidate = errors.optJSONObject(i)?.optString("reason", "").orEmpty()
                if (candidate.matches(LEGACY_REASON)) {
                    legacyReason = candidate
                    break
                }
            }
        }
        GmailErrorInfo(status, reason, legacyReason, projectNumber)
    } catch (_: Exception) {
        GmailErrorInfo(null, null, null)
    }
}

fun gmailErrorStatus(json: String): String? = gmailErrorInfo(json).status
