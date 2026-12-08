package io.insulinriver.cairn.test.mail

import android.content.Context
import io.insulinriver.cairn.test.gmail.MailLogStore
import io.insulinriver.cairn.test.gmail.PullReport
import io.insulinriver.cairn.test.gmail.classify403
import io.insulinriver.cairn.test.gmail.mailLogLine
import io.insulinriver.cairn.test.gmail.pullNote
import io.insulinriver.cairn.test.gmail.skipCounts
import java.io.File
import java.time.Instant

fun mailLog(context: Context): MailLogStore =
    MailLogStore(File(context.applicationContext.filesDir, "cairn/mail-log.txt"))

/** Skip another API_DISABLED line when the log already ends with one, so the 40-line log is not flooded. */
fun shouldAppendApiDisabled(existing: String, kind: io.insulinriver.cairn.test.gmail.Gmail403Kind?): Boolean {
    if (kind != io.insulinriver.cairn.test.gmail.Gmail403Kind.API_DISABLED) return true
    val last = existing.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() } ?: return true
    return !last.contains("kind=API_DISABLED")
}

fun recordPull(context: Context, auth: String, report: PullReport) {
    val code = when {
        report.failureCode.isNotBlank() -> report.failureCode
        report.expired -> "mail-401"
        report.http == 200 && !report.failed -> "ok"
        else -> "mail-unknown"
    }
    val kind = classify403(
        http = report.http,
        status = report.remoteStatus.ifBlank { null },
        reason = report.remoteReason.ifBlank { null },
        legacy = report.remoteLegacyReason.ifBlank { null },
    )
    val log = mailLog(context)
    if (!shouldAppendApiDisabled(log.read(), kind)) return
    log.append(
        mailLogLine(
            at = Instant.now().toString(),
            auth = auth,
            http = report.http,
            problem = report.problem,
            exceptionClass = report.exceptionClass,
            remoteStatus = report.remoteStatus,
            remoteReason = report.remoteReason,
            code = code,
            remoteLegacyReason = report.remoteLegacyReason.ifBlank { null },
            kind = kind,
            projectNumber = report.projectNumber.ifBlank { null },
        ),
    )
    if (report.nonFoodSkipped > 0) {
        val n = report.nonFoodSkipped
        val noun = if (n == 1) "email" else "emails"
        mailLog(context).append("skipped $n non-food $noun")
    }
    val counts = skipCounts(report.skipped)
    if (counts.values.any { it > 0 } || report.messageHttp != 0) {
        val reads = buildString {
            append("reads")
            for ((key, value) in counts) append(" $key=$value")
            append(" message_http=${report.messageHttp}")
        }
        mailLog(context).append(reads)
    }
    val sentence = report.note.ifBlank { pullNote(report) }
    if (sentence.isNotBlank() && sentence != "No new receipt." && '@' !in sentence && !sentence.contains("ya29", ignoreCase = true)) {
        mailLog(context).append("banner $sentence")
    }
}

fun recordAuth(context: Context, auth: String, code: String) {
    mailLog(context).append(
        mailLogLine(
            at = Instant.now().toString(),
            auth = auth,
            http = null,
            problem = null,
            exceptionClass = null,
            remoteStatus = null,
            remoteReason = null,
            code = code,
        ),
    )
}
