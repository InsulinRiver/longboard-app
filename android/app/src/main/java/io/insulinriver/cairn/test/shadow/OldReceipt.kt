package io.insulinriver.cairn.test.shadow

import java.time.Duration
import java.time.Instant

/** An email older than this, measured from when it was received, is not asked about. */
val OLD_RECEIPT_AFTER: Duration = Duration.ofHours(3)

const val OLD_RECEIPT_RULE = "old_receipt"

const val OLD_RECEIPT_REASON = "Old receipt, not asked"

/**
 * True when the email received time is more than [window] before [now].
 * Exactly [window] is still fresh. A missing or unparseable time is old.
 */
fun isOldEmail(dateUtc: String?, now: Instant, window: Duration = OLD_RECEIPT_AFTER): Boolean {
    if (dateUtc.isNullOrBlank()) return true
    val at = try {
        Instant.parse(dateUtc)
    } catch (_: Exception) {
        return true
    }
    return at.isBefore(now.minus(window))
}

fun isQuietOldReceipt(row: DecisionRow): Boolean = row.rule == OLD_RECEIPT_RULE

/** Record the assessed receipt without asking. Grams stay whatever assess already stored. */
fun quietOld(assessed: Assessed): Assessed = assessed.copy(
    outcome = "SKIP",
    shownAs = "SKIP",
    rule = OLD_RECEIPT_RULE,
    reason = OLD_RECEIPT_REASON,
    question = null,
    choices = emptyList(),
)
