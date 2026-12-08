package io.insulinriver.cairn.test.ui.r26

import io.insulinriver.cairn.test.shadow.DecisionRow

/** EXAMPLE rows only. No mail, Nightscout, or Health Connect. */

internal const val UNREADABLE_REASON =
    "The receipt had nothing Longboard could show, so it does not ask a yes or no."

internal const val ASK_REASON =
    "The order had more than one of the same main item, so Longboard asks how many were the user's instead of guessing."

internal const val SHOWED_TOTAL_REASON =
    "Longboard shows a total only when every item is answered and has an official number."

internal const val OTHER_QUIET_REASON =
    "Longboard counted nothing it could not back with an official number, so it shows no total and names what it could not count."

internal fun exampleDetail(from: String, dateUtc: String): String =
    """{"from":"$from","dateUtc":"$dateUtc","body":"EXAMPLE","proposedAt":1}"""

internal fun unreadableRow(id: String, from: String, dateUtc: String): DecisionRow = DecisionRow(
    id = id,
    recordedAt = dateUtc,
    messageId = id,
    outcome = "ERROR",
    shownAs = "INFORM",
    rule = "error_fixed_ask",
    reason = UNREADABLE_REASON,
    question = "",
    answer = null,
    grams = null,
    sources = "",
    handoff = "inform",
    detail = exampleDetail(from, dateUtc),
)

internal fun askRow(
    id: String = "example-ask",
    from: String = "Example Bakery",
    dateUtc: String = "2026-11-27T15:00:00Z",
    answer: String? = null,
): DecisionRow = DecisionRow(
    id = id,
    recordedAt = dateUtc,
    messageId = id,
    outcome = "ASK",
    shownAs = "ASK",
    rule = "multiple_of_one_main",
    reason = ASK_REASON,
    question = "How many of the Example Sandwich were yours?",
    answer = answer,
    grams = null,
    sources = "",
    handoff = if (answer.isNullOrBlank()) "open" else "inform",
    detail = exampleDetail(from, dateUtc),
)

internal fun showedTotalRow(): DecisionRow = DecisionRow(
    id = "example-total",
    recordedAt = "2026-11-27T12:00:00Z",
    messageId = "example-total",
    outcome = "INFORM",
    shownAs = "INFORM",
    rule = "all_official",
    reason = SHOWED_TOTAL_REASON,
    question = "",
    answer = null,
    grams = 12,
    sources = "EXAMPLE",
    handoff = "inform",
    detail = exampleDetail("Example Counter", "2026-11-27T12:00:00Z"),
)

internal fun otherQuietRow(): DecisionRow = DecisionRow(
    id = "example-other",
    recordedAt = "2026-11-27T13:00:00Z",
    messageId = "example-other",
    outcome = "INFORM",
    shownAs = "INFORM",
    rule = "inform_with_unknown",
    reason = OTHER_QUIET_REASON,
    question = "",
    answer = null,
    grams = null,
    sources = "",
    handoff = "inform",
    detail = exampleDetail("Example Noodle", "2026-11-27T13:00:00Z"),
)

/** Newest first. The three unreadable rows are not adjacent: an ASK sits between them. */
internal fun stackedWhyRows(): List<DecisionRow> = listOf(
    unreadableRow("u1", "Example Cafe", "2026-11-27T18:00:00Z"),
    askRow(),
    unreadableRow("u2", "Example Diner", "2026-11-27T17:00:00Z"),
    otherQuietRow(),
    unreadableRow("u3", "Example Grill", "2026-11-27T16:00:00Z"),
    showedTotalRow(),
)
