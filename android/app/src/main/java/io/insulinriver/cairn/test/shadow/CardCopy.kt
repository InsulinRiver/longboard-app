package io.insulinriver.cairn.test.shadow

import org.json.JSONObject
import java.time.Duration
import java.time.Instant

/** How far back an undismissed receipt stays on Today. Why keeps the full history. */
val TODAY_WINDOW: Duration = Duration.ofHours(48)

/**
 * Title the user sees on Today and Meal. Never the raw rule id.
 * INFORM rows get a real sentence even when no question was stored.
 */
fun cardTitle(row: DecisionRow): String {
    if (isStaleAsk(row.question)) return rebuiltAsk(row)
    if (isCountQuestion(row.question)) {
        val place = merchantFromDetail(row)
        return if (place != null) "$place receipt" else "Receipt"
    }
    if (row.question.isNotBlank()) return row.question
    val merchant = merchantFromDetail(row)
    return when (row.rule) {
        "inform_with_unknown" -> {
            val counted = row.sources.isNotBlank()
            when {
                counted && merchant != null -> "$merchant order. Longboard counted what it could and named what it could not."
                counted -> "Longboard counted what it could and named what it could not."
                merchant != null -> "Longboard could not count the items on this $merchant receipt."
                else -> "Longboard could not count the items on this receipt."
            }
        }
        "all_official" -> if (merchant != null) "$merchant order. Longboard counted what it could and named what it could not." else "Longboard counted what it could and named what it could not."
        "under_skip_floor" -> "This order was under the amount Longboard asks about."
        else -> if (merchant != null) "Longboard found a $merchant receipt." else "Longboard found a receipt."
    }
}

/** Short status line. After Yes, this is the carb result instead of "Needs a decision". */
fun cardSubtitle(row: DecisionRow): String {
    yesResult(row)?.let { return it }
    return when (row.shownAs.uppercase()) {
        "ASK" -> "Needs a decision"
        "INFORM" -> "For your information"
        "SKIP" -> "No question needed"
        else -> "Needs a decision"
    }
}

/** Text the meal screen shows after Yes. The live tap message covers the moment before the row is saved. */
fun mealScreenResult(row: DecisionRow, liveMessage: String? = null): String? =
    yesResult(row) ?: liveMessage?.takeIf { it.isNotBlank() }

fun yesResult(row: DecisionRow): String? = try {
    JSONObject(row.detail).optString(YES_RESULT, "").takeIf { it.isNotBlank() }
} catch (_: Exception) {
    null
}

fun detailWithYesResult(detail: String, text: String): String = try {
    val obj = if (detail.isBlank()) JSONObject() else JSONObject(detail)
    obj.put(YES_RESULT, text)
    obj.toString()
} catch (_: Exception) {
    detail
}

/** Sentence stored on the card after Yes. A complete official total keeps its gram count. */
fun yesDisplay(tap: TapOutcome): String? = when {
    tap.reason == "count_yourself" && tap.text.isNotBlank() -> tap.text
    tap.allowed && tap.grams != null -> "${tap.grams} g. ${tap.text}"
    else -> null
}

fun rowAfterYes(row: DecisionRow, tap: TapOutcome): DecisionRow {
    val text = yesDisplay(tap) ?: return row
    return row.copy(
        answer = row.answer ?: "yes",
        grams = if (tap.allOfficial) tap.grams else row.grams,
        sources = tap.source ?: row.sources,
        handoff = if (tap.allowed) "allowed" else "refused:${tap.reason}",
        detail = detailWithYesResult(row.detail, text),
    )
}

private const val YES_RESULT = "yesResult"

fun visibleOnToday(row: DecisionRow, now: Instant, window: Duration = TODAY_WINDOW): Boolean {
    if (!row.dismissedAt.isNullOrBlank()) return false
    val at = try {
        Instant.parse(row.recordedAt)
    } catch (_: Exception) {
        return true
    }
    return !at.isBefore(now.minus(window))
}

fun isCountQuestion(question: String): Boolean =
    question.contains("How many were yours") || question.contains("How many of the")

fun isStaleAsk(question: String): Boolean =
    question.contains("Was all of this yours?") || question.contains("all of this")

/** Old saved asks are drawn again from the stored receipt, or shown as unreadable. */
fun rebuiltAsk(row: DecisionRow): String {
    val receipt = try {
        io.insulinriver.cairn.test.store.ShadowBook.receiptOf(row)
    } catch (_: Exception) {
        null
    } ?: return UNREADABLE
    val order = try {
        parse(receipt)
    } catch (_: Exception) {
        null
    } ?: return UNREADABLE
    if (order.items.isEmpty()) return UNREADABLE
    return questionBlock(order, "email")
}

fun shownReason(row: DecisionRow): String =
    if (isStaleAsk(row.question) || row.reason.contains("could not finish the decision")) cardTitle(row) else row.reason

fun orderClock(row: DecisionRow): String? {
    val detail = try {
        JSONObject(row.detail)
    } catch (_: Exception) {
        return labeledLocalTime(row.recordedAt)
    }
    val body = detail.optString("body", "")
    val from = detail.optString("from", "")
    val dateUtc = detail.optString("dateUtc", "")
    if (body.isNotBlank() && dateUtc.isNotBlank()) {
        val order = try {
            parse(Receipt(row.messageId, from, dateUtc, body))
        } catch (_: Exception) {
            null
        }
        if (order != null) return labeledLocalTime(order.localTime)
    }
    if (dateUtc.isNotBlank()) return labeledLocalTime(dateUtc)
    return labeledLocalTime(row.recordedAt)
}

fun merchantFromDetail(row: DecisionRow): String? = try {
    val from = JSONObject(row.detail).optString("from", "")
    senderDisplay(from).takeIf { it.isNotBlank() && '@' !in it }
} catch (_: Exception) {
    null
}
