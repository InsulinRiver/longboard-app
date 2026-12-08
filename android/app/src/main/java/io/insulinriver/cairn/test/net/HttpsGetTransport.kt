package io.insulinriver.cairn.test.net

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI

/**
 * Opens one HTTPS connection and reads the reply.
 * The request method is GET. Redirects are not followed.
 * A readable access token goes in the api-secret header after the shape check.
 */
class HttpsGetTransport : NightscoutTransport {
    override fun get(url: String, token: String): GetResult {
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return refused()
        }
        if (uri.scheme != "https") return refused()
        if (url.contains("token=")) return refused()
        val path = uri.path
        if (!isAllowedNightscoutPath(path)) return refused()
        val conn = (uri.toURL().openConnection() as? HttpURLConnection) ?: return refused()
        return try {
            conn.requestMethod = "GET"
            conn.instanceFollowRedirects = false
            conn.doOutput = false
            conn.useCaches = false
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            if (nightscoutAuthHeader(token) == null) return refused()
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("api-secret", token)
            conn.setRequestProperty("User-Agent", "Cairn/0.4")
            val code = conn.responseCode
            if (code !in 200..299) return GetResult(code, "")
            val body = conn.inputStream.use { readCapped(it) } ?: return GetResult(0, "", "too-large")
            GetResult(code, body)
        } catch (error: Exception) {
            val timeout = error is java.net.SocketTimeoutException
            GetResult(0, "", if (timeout) "timeout" else "unreachable", exceptionClass = error.javaClass.simpleName)
        } finally {
            conn.disconnect()
        }
    }

    private fun refused() = GetResult(0, "", "refused")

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
