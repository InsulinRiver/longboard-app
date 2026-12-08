package io.insulinriver.cairn.test.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.mail.mailLog
import io.insulinriver.cairn.test.ui.theme.boardAccent
import io.insulinriver.cairn.test.ui.theme.boardInk
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun copyPlainText(context: Context, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("mail log", text))
}

/**
 * One plain sentence from the last diagnostic mail-log line.
 * A later count line, which does not start with a time, is left in the log and is not the status.
 * The clock is [now]. Addresses, tokens, and raw codes are not copied into the sentence.
 */
fun mailStatusLine(stored: String, zone: ZoneId, now: Instant, locale: Locale = Locale.US): String {
    val lines = stored.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    if (lines.isEmpty()) return "No mail checks yet."
    var instant: Instant? = null
    var line = ""
    for (candidate in lines) {
        val parsed = try {
            Instant.parse(candidate.substringBefore(' '))
        } catch (_: Exception) {
            null
        }
        if (parsed != null) {
            instant = parsed
            line = candidate
        }
    }
    val whenAt = instant ?: return "Mail status unknown"
    val whenText = formatMailWhen(whenAt, zone, now, locale)
    val code = mailField(line, "code")
    val http = mailField(line, "http")
    val banner = bannerAfter(lines, line)
    if (banner != null && (code == "ok" || code == null || http == "200" || code.startsWith("mail-"))) {
        if (code == "ok" && http == "200") return banner
        if (code != null && code != "ok" && banner.isNotBlank()) return banner
    }
    return when (code) {
        "ok" -> if (http == "200") "Mail checked $whenText \u00B7 all good" else "Couldn't finish reading Gmail at $whenText"
        "mail-unreachable" -> "Couldn't reach Gmail at $whenText"
        "mail-401", "mail-reconnect", "mail-auth" -> "Gmail needs a new sign-in as of $whenText"
        "mail-scopes-missing", "mail-scope", "mail-403" -> "Gmail wouldn't let Longboard read mail at $whenText"
        "mail-disabled" -> "Gmail is turned off for this project at $whenText"
        "mail-429" -> "Gmail asked Longboard to wait at $whenText"
        "mail-too-large" -> "The mail list was too big to read at $whenText"
        "mail-refused" -> "Longboard stopped the mail request at $whenText"
        else -> "Couldn't finish reading Gmail at $whenText"
    }
}

private fun bannerAfter(lines: List<String>, timedLine: String): String? {
    val start = lines.indexOfLast { it == timedLine }
    if (start < 0) return null
    for (index in start + 1 until lines.size) {
        val row = lines[index]
        if (row.startsWith("banner ")) return row.removePrefix("banner ").trim()
    }
    return null
}

private fun mailField(line: String, key: String): String? =
    Regex("""(?:^|\s)${Regex.escape(key)}=(\S+)""").find(line)?.groupValues?.get(1)

private fun formatMailWhen(instant: Instant, zone: ZoneId, now: Instant, locale: Locale): String {
    val local = instant.atZone(zone)
    val today = now.atZone(zone).toLocalDate()
    val time = DateTimeFormatter.ofPattern("h:mm a", locale).format(local)
        .replace('\u202F', ' ')
        .replace('\u00A0', ' ')
    val date = local.toLocalDate()
    return when {
        date == today -> time
        date == today.minusDays(1) -> "yesterday $time"
        else -> DateTimeFormatter.ofPattern("MMM d", locale).format(local) + ", " + time
    }
}

private fun mailLine(size: androidx.compose.ui.unit.TextUnit) = TextStyle(
    fontFamily = CairnSans,
    fontWeight = FontWeight.SemiBold,
    fontSize = size,
    lineHeight = (size.value * 1.15f).sp,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

@Composable
@Suppress("UNUSED_PARAMETER")
fun MailLogBlock(onDark: Boolean) {
    val context = LocalContext.current
    val stored = remember { mailLog(context).read() }
    var copied by remember { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf(false) }
    val ink = boardInk()
    val accent = boardAccent()
    val status = mailStatusLine(stored, ZoneId.systemDefault(), Instant.now())
    Column(Modifier.fillMaxWidth()) {
        Text(
            "Mail log",
            color = accent,
            style = mailLine(16.sp),
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            status,
            color = ink,
            style = mailLine(20.sp),
            modifier = Modifier.fillMaxWidth().testTag("mail-log-status"),
        )
        if (stored.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                if (open) "Hide details" else "Show details",
                color = ink,
                style = mailLine(18.sp),
                textDecoration = TextDecoration.Underline,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { open = !open }
                    .testTag("mail-log-toggle"),
            )
            if (open) {
                Spacer(Modifier.height(4.dp))
                Text(
                    stored,
                    color = ink,
                    fontFamily = CairnSans,
                    fontSize = 14.sp,
                    modifier = Modifier.fillMaxWidth().testTag("mail-log-details"),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    if (copied) "Copied." else "Copy mail log",
                    color = accent,
                    style = mailLine(16.sp),
                    modifier = Modifier
                        .clickable {
                            copyPlainText(context, mailLog(context).read().ifBlank { "No mail checks yet." })
                            copied = true
                        }
                        .testTag("mail-log-copy")
                        .padding(vertical = 6.dp),
                )
            }
        }
    }
}
