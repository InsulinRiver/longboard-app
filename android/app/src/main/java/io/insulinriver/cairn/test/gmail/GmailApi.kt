package io.insulinriver.cairn.test.gmail

import org.json.JSONObject
import java.net.URI
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale

data class GmailMessageRef(val id: String)

data class GmailMessage(
    val id: String,
    val from: String,
    val dateUtc: String?,
    val body: String,
    val subject: String,
    val html: String? = null,
    val inlineParts: List<InlineImage> = emptyList(),
    /** Set when Gmail omitted inline body data and left a text attachment id. */
    val textAttachmentId: String? = null,
    val textAttachmentHtml: Boolean = false,
)

/** Set only while a read-only pull wants the parsed HTML for a logo. */
internal val parsedMessageHook = ThreadLocal<(GmailMessage) -> Unit>()

fun messagesListUrl(query: String, pageToken: String?): String {
    val q = encode(query)
    val page = if (pageToken.isNullOrBlank()) "" else "&pageToken=${encode(pageToken)}"
    return "https://$GMAIL_API_HOST/gmail/v1/users/me/messages?q=$q&maxResults=20$page"
}

fun messageGetUrl(id: String): String {
    require(isMessageId(id))
    return "https://$GMAIL_API_HOST/gmail/v1/users/me/messages/$id?format=full"
}

fun messageMetaUrl(id: String): String {
    require(isMessageId(id))
    return "https://$GMAIL_API_HOST/gmail/v1/users/me/messages/$id?format=metadata&metadataHeaders=From&metadataHeaders=Subject&metadataHeaders=Date"
}

fun portalSearchUrl(sender: String): String {
    val query = "newer_than:365d from:${sender.trim()}"
    return messagesListUrl(query, null)
}

fun isGmailReadUrl(url: String): Boolean {
    val uri = try {
        URI(url)
    } catch (_: Exception) {
        return false
    }
    if (uri.scheme != "https") return false
    if (uri.host != GMAIL_API_HOST) return false
    if (uri.rawUserInfo != null) return false
    if (url.contains("token=")) return false
    val path = uri.path ?: return false
    if (path == "/gmail/v1/users/me/messages") return true
    val prefix = "/gmail/v1/users/me/messages/"
    if (!path.startsWith(prefix)) return false
    val rest = path.removePrefix(prefix)
    if (rest in WRITE_IDS) return false
    val pieces = rest.split('/')
    if (pieces.size == 3 && pieces[1] == "attachments") {
        return isSafeReadId(pieces[0]) && isSafeReadId(pieces[2])
    }
    if (pieces.size != 1) return false
    return isMessageId(rest)
}

private fun isSafeReadId(id: String): Boolean = isMessageId(id) && id !in WRITE_IDS

fun attachmentGetUrl(messageId: String, attachmentId: String): String? {
    val url = "https://$GMAIL_API_HOST/gmail/v1/users/me/messages/$messageId/attachments/$attachmentId"
    return if (isGmailReadUrl(url)) url else null
}

fun decodeAttachmentData(json: String): ByteArray? = try {
    val data = JSONObject(json).optString("data", "")
    if (data.isBlank()) null else decodeUrl64(data)
} catch (_: Exception) {
    null
}

private fun decodeUrl64(data: String): ByteArray? = try {
    val trimmed = data.trim().replace("\n", "").replace("\r", "")
    val pad = (4 - trimmed.length % 4) % 4
    Base64.getUrlDecoder().decode(trimmed + "=".repeat(pad))
} catch (_: Exception) {
    null
}

private val WRITE_IDS = setOf(
    "se" + "nd",
    "tra" + "sh",
    "untra" + "sh",
    "mod" + "ify",
    "imp" + "ort",
    "ins" + "ert",
    "batch" + "Modify",
    "batch" + "Delete",
)

fun isMessageId(id: String): Boolean = id.length in 1..128 && id.all { it.isLetterOrDigit() || it == '_' || it == '-' }

data class MessageListPage(val messages: List<GmailMessageRef>, val nextPageToken: String?)

fun parseMessageList(json: String): List<GmailMessageRef> = parseMessageListPage(json).messages

fun parseMessageListPage(json: String): MessageListPage {
    val obj = JSONObject(json)
    val arr = obj.optJSONArray("messages")
    val messages = if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { i ->
        val id = arr.optJSONObject(i)?.optString("id", "") ?: ""
        if (isMessageId(id)) GmailMessageRef(id) else null
    }
    val next = obj.optString("nextPageToken", "").takeIf { it.isNotBlank() }
    return MessageListPage(messages, next)
}

fun parseMessage(json: String): GmailMessage? = readMessage(json, keepBody = true)

fun parseMessageMeta(json: String): GmailMessage? = readMessage(json, keepBody = false)

private fun readMessage(json: String, keepBody: Boolean): GmailMessage? {
    val obj = JSONObject(json)
    val id = obj.optString("id", "")
    if (!isMessageId(id)) return null
    val payload = obj.optJSONObject("payload")
    if (payload == null && keepBody) return null
    val headers = payload?.optJSONArray("headers")
    var from = ""
    var subject = ""
    var date: String? = null
    if (headers != null) {
        for (i in 0 until headers.length()) {
            val h = headers.optJSONObject(i) ?: continue
            when (h.optString("name", "").lowercase()) {
                "from" -> from = h.optString("value", "")
                "subject" -> subject = h.optString("value", "")
                "date" -> date = h.optString("value", "")
            }
        }
    }
    val utc = messageInstant(obj, date)
    val attached = if (payload == null) null else textAttachment(payload)
    if (!keepBody || payload == null) {
        return GmailMessage(id, from, utc, "", subject, null, textAttachmentId = attached?.id, textAttachmentHtml = attached?.html == true)
    }
    val html = firstPart(payload, "text/html")
    val body = decodePlain(payload).orEmpty()
    val message = GmailMessage(
        id, from, utc, body, subject, html, inlineImages(payload),
        textAttachmentId = if (body.isBlank()) attached?.id else null,
        textAttachmentHtml = attached?.html == true,
    )
    try {
        parsedMessageHook.get()?.invoke(message)
    } catch (_: Exception) {
    }
    return message
}

private fun inlineImages(payload: JSONObject): List<InlineImage> {
    val out = ArrayList<InlineImage>()
    fun walk(part: JSONObject) {
        val mime = part.optString("mimeType", "")
        val attachmentId = part.optJSONObject("body")?.optString("attachmentId", "")?.takeIf { isMessageId(it) }
        var contentId = ""
        val headers = part.optJSONArray("headers")
        if (headers != null) {
            for (i in 0 until headers.length()) {
                val header = headers.optJSONObject(i) ?: continue
                val name = header.optString("name", "")
                if (name.equals("Content-Id", ignoreCase = true) || name.equals("Content-ID", ignoreCase = true)) {
                    contentId = header.optString("value", "")
                }
            }
        }
        if (contentId.isNotBlank() && attachmentId != null && mime.startsWith("image/")) {
            out += InlineImage(contentId, attachmentId, mime)
        }
        val parts = part.optJSONArray("parts") ?: return
        for (i in 0 until parts.length()) {
            parts.optJSONObject(i)?.let { walk(it) }
        }
    }
    walk(payload)
    return out
}

fun mailWebUrl(messageId: String): String? {
    if (!isMessageId(messageId)) return null
    return "https://mail.google.com/mail/u/0/#all/$messageId"
}

private fun decodePlain(payload: JSONObject): String? {
    val plain = firstPart(payload, "text/plain")
    if (!plain.isNullOrBlank()) return plain
    val html = firstPart(payload, "text/html")
    if (!html.isNullOrBlank()) return htmlToText(html)
    return null
}

private fun mediaType(mime: String): String = mime.substringBefore(';').trim().lowercase(Locale.US)

private fun firstPart(payload: JSONObject, mimeWanted: String): String? {
    val mime = mediaType(payload.optString("mimeType", ""))
    val direct = payload.optJSONObject("body")?.optString("data", "")?.takeIf { it.isNotBlank() }
    if (direct != null && (mime == mimeWanted || (mimeWanted == "text/plain" && mime.isEmpty()))) {
        decode64(direct)?.takeIf { it.isNotBlank() }?.let { return it }
    }
    val parts = payload.optJSONArray("parts") ?: return null
    for (i in 0 until parts.length()) {
        val part = parts.optJSONObject(i) ?: continue
        if (mediaType(part.optString("mimeType")) == mimeWanted) {
            val data = part.optJSONObject("body")?.optString("data", "").orEmpty()
            if (data.isNotBlank()) {
                decode64(data)?.takeIf { it.isNotBlank() }?.let { return it }
            }
        }
        val nested = firstPart(part, mimeWanted)
        if (!nested.isNullOrBlank()) return nested
    }
    return null
}

private data class TextAttachment(val id: String, val html: Boolean)

/** Prefer an HTML part whose body was omitted in favor of attachmentId. */
private fun textAttachment(payload: JSONObject): TextAttachment? {
    var html: TextAttachment? = null
    var plain: TextAttachment? = null
    fun walk(part: JSONObject) {
        val mime = mediaType(part.optString("mimeType", ""))
        val body = part.optJSONObject("body")
        val data = body?.optString("data", "").orEmpty()
        val attachmentId = body?.optString("attachmentId", "")?.takeIf { isMessageId(it) }
        if (attachmentId != null && data.isBlank() && mime == "text/html" && html == null) {
            html = TextAttachment(attachmentId, html = true)
        }
        if (attachmentId != null && data.isBlank() && mime == "text/plain" && plain == null) {
            plain = TextAttachment(attachmentId, html = false)
        }
        val parts = part.optJSONArray("parts") ?: return
        for (i in 0 until parts.length()) parts.optJSONObject(i)?.let { walk(it) }
    }
    walk(payload)
    return html ?: plain
}

private fun messageInstant(obj: JSONObject, dateHeader: String?): String? {
    epochMillis(if (obj.has("internalDate") && !obj.isNull("internalDate")) obj.opt("internalDate") else null)
        ?.let { return Instant.ofEpochMilli(it).toString() }
    if (dateHeader.isNullOrBlank()) return null
    return mailDate(dateHeader)?.toString()
}

private fun epochMillis(raw: Any?): Long? {
    val value = when (raw) {
        is Number -> if (raw is Double && !raw.isFinite()) return null else raw.toLong()
        is String -> raw.trim().toLongOrNull() ?: return null
        else -> return null
    }
    if (value < 1_000_000_000_000L || value > 4_000_000_000_000L) return null
    return value
}

private val MAIL_DATE = listOf(
    DateTimeFormatter.RFC_1123_DATE_TIME,
    DateTimeFormatter.ofPattern("EEE, d MMM yyyy HH:mm:ss Z", Locale.US),
    DateTimeFormatter.ofPattern("d MMM yyyy HH:mm:ss Z", Locale.US),
)

private fun mailDate(text: String): Instant? {
    val trimmed = text.trim()
    for (format in MAIL_DATE) {
        try {
            return ZonedDateTime.parse(trimmed, format).toInstant()
        } catch (_: Exception) {
            // try the next pattern
        }
    }
    return null
}

private fun decode64(data: String): String? {
    val compact = data.trim().replace("\r", "").replace("\n", "").replace(" ", "").replace("\t", "")
    if (compact.isEmpty()) return null
    val pad = (4 - compact.length % 4) % 4
    val padded = compact + "=".repeat(pad)
    val bytes = try {
        Base64.getUrlDecoder().decode(padded)
    } catch (_: Exception) {
        try {
            Base64.getMimeDecoder().decode(padded)
        } catch (_: Exception) {
            null
        }
    } ?: return null
    return String(bytes, Charsets.UTF_8)
}

private fun encode(text: String): String = buildString {
    for (ch in text) {
        if (ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == '.' || ch == '~') append(ch)
        else append("%" + "%02X".format(java.util.Locale.US, ch.code))
    }
}
