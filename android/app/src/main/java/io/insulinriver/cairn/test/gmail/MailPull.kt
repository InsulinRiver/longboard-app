package io.insulinriver.cairn.test.gmail

import io.insulinriver.cairn.test.net.GetResult
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.shadow.senderDisplay
import io.insulinriver.cairn.test.shadow.shouldCreateCard
import java.time.Instant

data class PullSkip(val from: String, val cause: String)

data class PullReport(
    val added: List<DecisionRow>,
    val skipped: List<PullSkip>,
    val alreadySeen: Int,
    val listed: Int,
    val expired: Boolean = false,
    val failed: Boolean = false,
    val note: String = "",
    val failureCode: String = "",
    val http: Int = 0,
    val problem: String = "",
    val exceptionClass: String = "",
    val remoteStatus: String = "",
    val remoteReason: String = "",
    val nonFoodSkipped: Int = 0,
    val remoteLegacyReason: String = "",
    val projectNumber: String = "",
    /** HTTP status of the first message GET that was not 200. 0 when every GET succeeded. */
    val messageHttp: Int = 0,
)

data class MailCheckWords(val sentence: String, val code: String)

fun describeMailFailure(report: PullReport): MailCheckWords {
    classify403(
        http = report.http,
        status = report.remoteStatus.ifBlank { null },
        reason = report.remoteReason.ifBlank { null },
        legacy = report.remoteLegacyReason.ifBlank { null },
    )?.let { return sentence403(it) }
    val remote = report.remoteStatus.takeIf { it.matches(Regex("[A-Z0-9_]{1,40}")) }
    return when {
        report.problem == "refused" -> MailCheckWords(
            "Longboard stopped the mail request on this phone before it was sent.",
            "mail-refused",
        )
        report.problem == "unreachable" -> MailCheckWords(
            "Longboard couldn't reach Gmail.",
            "mail-unreachable",
        )
        report.problem == "too-large" -> MailCheckWords(
            "The mail list was too big to read.",
            "mail-too-large",
        )
        report.http == 400 || remote == "INVALID_ARGUMENT" -> MailCheckWords(
            "Gmail rejected the search.",
            "mail-400",
        )
        report.http == 404 -> MailCheckWords(
            "Gmail could not find that request.",
            "mail-404",
        )
        else -> MailCheckWords(
            "Longboard couldn't finish reading Gmail.",
            "mail-http-${report.http}",
        )
    }
}

fun PullReport.withListResult(result: GetResult): PullReport {
    val next = copy(
        http = result.code,
        problem = result.problem.orEmpty(),
        exceptionClass = result.exceptionClass.orEmpty(),
        remoteStatus = result.remoteStatus.orEmpty(),
        remoteReason = result.remoteReason.orEmpty(),
        remoteLegacyReason = result.remoteLegacyReason.orEmpty(),
        projectNumber = result.projectNumber.orEmpty(),
    )
    if (!next.failed && !next.expired) return next
    if (next.expired) return next.copy(failureCode = "mail-401", http = if (next.http == 0) 401 else next.http)
    val words = describeMailFailure(next)
    return next.copy(note = words.sentence, failureCode = words.code)
}

/** Applies a failed list page onto a report, including when earlier pages already added rows. */
fun finishListedPull(report: PullReport, listFailed: Boolean, listResult: GetResult?): PullReport {
    if (listFailed) {
        return report.copy(failed = true).withListResult(listResult ?: GetResult(0, "", "unreachable"))
    }
    if (report.expired) {
        return report.copy(
            http = if (report.http == 0) 401 else report.http,
            failureCode = report.failureCode.ifBlank { "mail-401" },
        )
    }
    return report.copy(http = if (report.http == 0) 200 else report.http)
}

fun pullNote(report: PullReport): String {
    if (report.expired) return RECONNECT_MESSAGE
    if (report.failed) return describeMailFailure(report).sentence
    val added = report.added.size
    val addedText = when (added) {
        0 -> null
        1 -> "Read 1 new receipt."
        else -> "Read $added new receipts."
    }
    val skipText = skipSentence(report.skipped)
    val quiet = if (added == 0 && report.skipped.isEmpty() && report.nonFoodSkipped > 0) {
        checkedNoFood(report.nonFoodSkipped)
    } else {
        null
    }
    return when {
        addedText != null && skipText != null -> "$addedText $skipText"
        addedText != null -> addedText
        skipText != null -> skipText
        quiet != null -> quiet
        else -> "No new receipt."
    }
}

/** Non-food and already-seen mail are not in [skipped]. Only a real read failure uses this sentence. */
fun skipSentence(skipped: List<PullSkip>): String? {
    if (skipped.isEmpty()) return null
    if (skipped.size == 1) {
        val label = emailKind(skipped[0].from)
        return "Found 1 $label but couldn't read it."
    }
    return readFailureSentence(skipCounts(skipped))
}

fun checkedNoFood(count: Int): String {
    val noun = if (count == 1) "email" else "emails"
    return "Checked $count $noun, no food receipts."
}

fun skipCounts(skipped: List<PullSkip>): Map<String, Int> {
    val counts = READ_SKIP_CAUSES.associateWith { 0 }.toMutableMap()
    for (skip in skipped) {
        val key = if (skip.cause in counts) skip.cause else "error"
        counts[key] = counts.getValue(key) + 1
    }
    return counts
}

fun readFailureSentence(counts: Map<String, Int>): String {
    val total = READ_SKIP_CAUSES.sumOf { counts[it] ?: 0 }
    val top = READ_SKIP_CAUSES.maxOf { counts[it] ?: 0 }
    val main = READ_SKIP_CAUSES.first { (counts[it] ?: 0) == top }
    val why = when (main) {
        "get_failed" -> "Gmail wouldn't return them"
        "unreadable" -> "their contents were unreadable"
        "no_body" -> "they had no message text"
        "no_date" -> "they had no date"
        "not_saved" -> "they couldn't be saved"
        "too_large" -> "they were too big to read"
        else -> "reading them failed on this phone"
    }
    return "Found $total emails but $why."
}

private val READ_SKIP_CAUSES = listOf(
    "get_failed",
    "unreadable",
    "no_body",
    "no_date",
    "not_saved",
    "too_large",
    "error",
)

fun isReplaceableMailBanner(text: String): Boolean =
    text.startsWith("Found ") ||
        text.startsWith("Checked ") ||
        text.startsWith("Read ") ||
        text.startsWith("No new receipt") ||
        text.startsWith("Mail checked ") ||
        text.contains("couldn't read")

fun emailKind(from: String): String {
    val name = senderDisplay(from)
    return if (name.isNotBlank() && '@' !in name) "$name email" else "email"
}

/**
 * Walks a listed page of Gmail messages and turns new food mail into decision rows.
 * A missing body or a failed GET is recorded as a skip, not swallowed as "No new receipt."
 * A known food sender is ingested even when the receipt cannot be read.
 * An unknown sender is ingested only when the reader recognizes a food order.
 * Other mail is counted as non-food. It is not saved, not skipped as unreadable, and not announced.
 */
fun processListedMessages(
    refs: List<GmailMessageRef>,
    alreadySeen: (String) -> Boolean,
    load: (String) -> GetResult,
    now: Instant,
    ingest: (Receipt) -> DecisionRow?,
    loadAttachment: ((String, String) -> GetResult)? = null,
): PullReport {
    var seen = 0
    var nonFoodSkipped = 0
    var messageHttp = 0
    val added = mutableListOf<DecisionRow>()
    val skipped = mutableListOf<PullSkip>()
    for (ref in refs) {
        try {
            if (alreadySeen(ref.id)) {
                seen += 1
                continue
            }
            val got = load(ref.id)
            if (got.code == 401) {
                val partial = PullReport(
                    added,
                    skipped,
                    seen,
                    refs.size,
                    expired = true,
                    http = 401,
                    failureCode = "mail-401",
                    nonFoodSkipped = nonFoodSkipped,
                    messageHttp = 401,
                )
                return partial.copy(note = pullNote(partial))
            }
            val kind = classify403(got.code, got.remoteStatus, got.remoteReason, got.remoteLegacyReason)
            if (kind == Gmail403Kind.RATE_LIMIT || kind == Gmail403Kind.DAILY_LIMIT || kind == Gmail403Kind.API_DISABLED || kind == Gmail403Kind.ACCOUNT_POLICY || kind == Gmail403Kind.SCOPE) {
                val partial = PullReport(
                    added,
                    skipped,
                    seen,
                    refs.size,
                    failed = true,
                    nonFoodSkipped = nonFoodSkipped,
                    messageHttp = got.code,
                ).withListResult(got)
                return partial.copy(note = pullNote(partial))
            }
            if (got.code != 200 || got.problem != null) {
                if (messageHttp == 0) messageHttp = got.code
                val cause = if (got.problem == "too-large") "too_large" else "get_failed"
                skipped += PullSkip("", cause)
                continue
            }
            var msg = parseMessage(got.body)
            if (msg == null) {
                skipped += PullSkip("", "unreadable")
                continue
            }
            if (msg.body.isBlank() && !msg.textAttachmentId.isNullOrBlank() && loadAttachment != null) {
                msg = fillTextAttachment(msg, loadAttachment) ?: msg
            }
            if (msg.body.isBlank()) {
                skipped += PullSkip(msg.from, "no_body")
                continue
            }
            val whenUtc = msg.dateUtc
            if (whenUtc.isNullOrBlank()) {
                skipped += PullSkip(msg.from, "no_date")
                continue
            }
            val receipt = Receipt(msg.id, msg.from, whenUtc, msg.body, msg.html)
            if (!shouldCreateCard(receipt)) {
                nonFoodSkipped += 1
                continue
            }
            val row = ingest(receipt)
            if (row == null) skipped += PullSkip(msg.from, "not_saved")
            else added += row
        } catch (_: Exception) {
            skipped += PullSkip("", "error")
        }
    }
    val report = PullReport(added, skipped, seen, refs.size, nonFoodSkipped = nonFoodSkipped, messageHttp = messageHttp)
    return report.copy(note = pullNote(report))
}

private fun fillTextAttachment(msg: GmailMessage, loadAttachment: (String, String) -> GetResult): GmailMessage? {
    val id = msg.textAttachmentId ?: return null
    val got = loadAttachment(msg.id, id)
    if (got.code != 200 || got.problem != null) return null
    val bytes = decodeAttachmentData(got.body) ?: return null
    if (bytes.isEmpty() || bytes.size > 1_000_000) return null
    val raw = String(bytes, Charsets.UTF_8)
    val text = if (msg.textAttachmentHtml) htmlToText(raw) else raw
    if (text.isBlank()) return null
    return msg.copy(body = text, html = if (msg.textAttachmentHtml) raw else msg.html)
}
