package io.insulinriver.cairn.test.shadow

import io.insulinriver.cairn.test.gmail.htmlToText
import io.insulinriver.cairn.test.gmail.pickReceiptLogo
import io.insulinriver.cairn.test.gmail.LogoCandidate

/**
 * Synthetic EXAMPLE mobile-order mail. Not a live inbox.
 * From, date, and the TEST label are part of the fixture.
 */
object TestEmail {
    const val LABEL = "TEST"
    const val FROM = "Example Order <orders@mcdonalds.example>"
    const val DATE_UTC = "2099-04-01T19:00:00Z"
    const val ASSET = "testmail/mcdonalds-mobile-order-test.redacted.html"
    const val MESSAGE_ID = "test-email"

    fun receipt(html: String): Receipt = Receipt(MESSAGE_ID, FROM, DATE_UTC, htmlToText(html))

    fun run(
        html: String,
        nutrition: Map<String, OfficialFood>,
        itemMap: Map<Pair<String, String>, ItemMapRow>,
        modMap: Map<Pair<String, String>, ModifierMapRow>,
        lookup: OfficialLookup? = null,
    ): TestEmailResult {
        val logo = pickReceiptLogo(FROM, html)
        val assessed = assess(receipt(html), nutrition, itemMap, modMap, lookup)
        return TestEmailResult(LABEL, logo, assessed)
    }
}

data class TestEmailResult(
    val label: String,
    val logo: LogoCandidate?,
    val assessed: Assessed,
)

fun testEmailRow(result: TestEmailResult): DecisionRow {
    val assessed = result.assessed
    return DecisionRow(
        id = TestEmail.MESSAGE_ID,
        recordedAt = TestEmail.DATE_UTC,
        messageId = TestEmail.MESSAGE_ID,
        outcome = assessed.outcome,
        shownAs = assessed.shownAs,
        rule = assessed.rule,
        reason = assessed.reason,
        question = assessed.question.orEmpty(),
        answer = null,
        grams = null,
        sources = "",
        handoff = "open",
        detail = """{"from":"${TestEmail.FROM}","dateUtc":"${TestEmail.DATE_UTC}","body":"TEST","proposedAt":1,"usual":""}""",
    )
}
