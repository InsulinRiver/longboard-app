package io.insulinriver.cairn.test.shadow

import java.time.Duration
import java.time.Instant

/**
 * Port of cairn/gate.py. Pure: the caller passes the clock and the used-tap history.
 * ALLOW means the tap may open the shadow card. This build does not write carbs.
 */
const val MODE_ASK = "ASK"
const val MODE_INFORM = "INFORM"
const val TAP_YES = "explicit_yes"
const val SOURCE_USER = "user_tap"

data class ProposedEntry(
    val entryId: String,
    val carbsG: Int,
    val mealAt: Instant,
    val proposedAt: Instant,
)

data class Tap(
    val tapId: String,
    val entryId: String,
    val carbsG: Int,
    val mealAt: Instant,
    val tappedAt: Instant,
    val kind: String,
    val source: String,
)

data class Verdict(
    val decision: String,
    val reason: String,
    val entryId: String? = null,
    val carbsG: Int? = null,
    val mealAt: Instant? = null,
    val tapId: String? = null,
) {
    val unknown: Boolean get() = reason.startsWith("unknown_")
}

fun questionOpen(proposedAt: Instant, now: Instant): Boolean {
    if (proposedAt.isAfter(now)) return false
    return Duration.between(proposedAt, now).toMillis() < CONFIRM_WINDOW_MS
}

private fun deny(reason: String) = Verdict("DENY", reason)

private fun isId(x: String?): Boolean =
    x != null && x.length in 1..128 && x.trim() == x && x.all { it.code in 32..126 }

private fun isGrams(x: Int?): Boolean = x != null && x in 1..1000

fun decide(
    entry: ProposedEntry?,
    tap: Tap?,
    mode: String?,
    now: Instant?,
    usedTapIds: Set<String>?,
    writtenEntryIds: Set<String>?,
    windowMs: Long = CONFIRM_WINDOW_MS,
): Verdict {
    if (now == null) return deny("unknown_clock")
    if (windowMs <= 0L || windowMs > 60L * 60L * 1000L) return deny("unknown_window")
    if (usedTapIds == null || writtenEntryIds == null) return deny("unknown_history")
    if (entry == null) return deny("unknown_entry")
    if (!isId(entry.entryId)) return deny("unknown_entry_id")
    if (!isGrams(entry.carbsG)) return deny("unknown_entry_carbs")
    if (mode == MODE_INFORM) return deny("inform_never_writes")
    if (mode != MODE_ASK) return deny("unknown_mode")
    if (tap == null) return deny("no_tap")
    if (!isId(tap.tapId) || !isId(tap.entryId)) return deny("unknown_tap_id")
    if (!isGrams(tap.carbsG)) return deny("unknown_tap_carbs")
    if (tap.kind != TAP_YES) return deny("not_explicit_yes")
    if (tap.source != SOURCE_USER) return deny("not_user_tap")
    if (tap.entryId != entry.entryId) return deny("wrong_entry")
    if (tap.carbsG != entry.carbsG) return deny("amount_mismatch")
    if (tap.mealAt != entry.mealAt) return deny("time_mismatch")
    if (entry.proposedAt.isAfter(now)) return deny("proposed_in_future")
    if (tap.tappedAt.isBefore(entry.proposedAt)) return deny("tap_before_question")
    if (tap.tappedAt.isAfter(now)) return deny("tap_in_future")
    if (Duration.between(tap.tappedAt, now).toMillis() >= windowMs) return deny("stale_tap")
    if (Duration.between(entry.proposedAt, now).toMillis() >= windowMs) return deny("stale_tap")
    if (tap.tapId in usedTapIds) return deny("tap_already_used")
    if (entry.entryId in writtenEntryIds) return deny("entry_already_written")
    return Verdict("ALLOW", "ok", entry.entryId, entry.carbsG, entry.mealAt, tap.tapId)
}

fun refusalText(reason: String): String = when (reason) {
    "stale_tap" -> "Expired. Nothing opened."
    "tap_already_used", "entry_already_written" -> "Already confirmed on your phone. Nothing opened."
    "wrong_device" -> "This tap is from another device. Nothing opened."
    "inform_never_writes" -> "This was not a question. Nothing opened."
    else -> "Nothing opened."
}
