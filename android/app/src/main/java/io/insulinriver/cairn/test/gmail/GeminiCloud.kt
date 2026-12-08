package io.insulinriver.cairn.test.gmail

import io.insulinriver.cairn.test.shadow.CloudUnconfiguredBackend
import io.insulinriver.cairn.test.shadow.LlmReceipt
import io.insulinriver.cairn.test.shadow.ReceiptLlmBackend
import io.insulinriver.cairn.test.shadow.emptyReceipt
import io.insulinriver.cairn.test.shadow.parseModelJson
import io.insulinriver.cairn.test.shadow.receiptPrompt
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

const val GEMINI_GENERATE_URL =
    "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"

/** The key travels in a header. It is not placed in the URL or the JSON body. */
fun geminiRequestBody(prompt: String): String {
    val part = JSONObject().put("text", prompt)
    val parts = JSONArray().put(part)
    val content = JSONObject().put("parts", parts)
    return JSONObject().put("contents", JSONArray().put(content)).toString()
}

fun geminiHeaders(apiKey: String): Map<String, String> = mapOf(
    "x-goog-api-key" to apiKey,
    "Content-Type" to "application/json",
)

class GeminiCloudBackend(
    private val apiKey: () -> String?,
    private val transport: (String, Map<String, String>, String) -> String? = ::geminiHttps,
) : ReceiptLlmBackend {
    override fun parse(rawText: String): LlmReceipt {
        val key = apiKey()?.trim().orEmpty()
        if (key.isEmpty()) return CloudUnconfiguredBackend.parse(rawText)
        val body = geminiRequestBody(receiptPrompt(io.insulinriver.cairn.test.read.redactForCloud(rawText)))
        val response = try {
            transport(GEMINI_GENERATE_URL, geminiHeaders(key), body)
        } catch (_: Exception) {
            null
        } ?: return emptyReceipt("cloud")
        val text = geminiResponseText(response) ?: return emptyReceipt("cloud")
        val parsed = parseModelJson(text) ?: return emptyReceipt("cloud")
        return parsed.copy(path = "cloud", overallConfidence = parsed.overallConfidence.coerceAtLeast(0.0))
    }
}

fun geminiResponseText(json: String): String? = try {
    val root = JSONObject(json)
    val parts = root.optJSONArray("candidates")
        ?.optJSONObject(0)
        ?.optJSONObject("content")
        ?.optJSONArray("parts")
    parts?.optJSONObject(0)?.optString("text", "")?.takeIf { it.isNotBlank() }
} catch (_: Exception) {
    null
}

private fun geminiHttps(url: String, headers: Map<String, String>, body: String): String? {
    val conn = (URI(url).toURL().openConnection() as? HttpURLConnection) ?: return null
    return try {
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.connectTimeout = 20_000
        conn.readTimeout = 20_000
        headers.forEach { (name, value) -> conn.setRequestProperty(name, value) }
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        stream?.bufferedReader()?.use { it.readText() }
    } finally {
        conn.disconnect()
    }
}
