package io.insulinriver.cairn.test.ui.r28

import io.insulinriver.cairn.test.shadow.Assessed
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.shadow.MealChoice
import io.insulinriver.cairn.test.shadow.OLD_RECEIPT_REASON
import io.insulinriver.cairn.test.shadow.OLD_RECEIPT_RULE
import io.insulinriver.cairn.test.shadow.isOldEmail
import io.insulinriver.cairn.test.shadow.isQuietOldReceipt
import io.insulinriver.cairn.test.shadow.quietOld
import io.insulinriver.cairn.test.shadow.shownReason
import io.insulinriver.cairn.test.shadow.visibleOnToday
import io.insulinriver.cairn.test.ui.v2ActionTitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/** The 3-hour gate. Clock is an argument; this class never calls Instant.now(). */
class R28OldEmailGateTest {
    private val now: Instant = Instant.parse("2026-11-27T22:00:00Z")

    @Test fun exactlyThreeHoursAndNewerAreFresh() {
        assertFalse(isOldEmail(now.minus(Duration.ofHours(3)).toString(), now))
        assertFalse(isOldEmail(now.minus(Duration.ofHours(3)).plusMillis(1).toString(), now))
        assertFalse(isOldEmail(now.toString(), now))
        assertFalse(isOldEmail(now.plus(Duration.ofHours(1)).toString(), now))
    }

    @Test fun olderThanThreeHoursIsOld() {
        assertTrue(isOldEmail(now.minus(Duration.ofHours(3)).minusMillis(1).toString(), now))
        assertTrue(isOldEmail(now.minus(Duration.ofHours(3)).minusSeconds(1).toString(), now))
        assertTrue(isOldEmail(now.minus(Duration.ofHours(4)).toString(), now))
        assertTrue(isOldEmail(now.minus(Duration.ofDays(21)).toString(), now))
    }

    @Test fun missingOrUnparseableDateFailsClosed() {
        assertTrue(isOldEmail(null, now))
        assertTrue(isOldEmail("", now))
        assertTrue(isOldEmail("not-a-date", now))
        assertTrue(isOldEmail("2026-11-27", now))
    }

    @Test fun quietOldCopiesSkipWithoutInventingGrams() {
        val line = FoodLine("Example Sandwich", 1, "main", null, null, "unknown_not_counted")
        val assessed = Assessed(
            outcome = "ASK",
            shownAs = "ASK",
            rule = "parse_incomplete",
            reason = "EXAMPLE receipt did not add up",
            question = "Was this yours?",
            engine = null,
            order = null,
            lines = listOf(line),
            choices = listOf(MealChoice("yes", "Yes"), MealChoice("no", "No")),
        )
        val quiet = quietOld(assessed)
        assertEquals("SKIP", quiet.outcome)
        assertEquals("SKIP", quiet.shownAs)
        assertEquals(OLD_RECEIPT_RULE, quiet.rule)
        assertEquals("old_receipt", quiet.rule)
        assertEquals(OLD_RECEIPT_REASON, quiet.reason)
        assertEquals("Old receipt, not asked", quiet.reason)
        assertNull(quiet.question)
        assertTrue(quiet.choices.isEmpty())
        assertEquals(line, quiet.lines.single())
        assertNull(quiet.lines.single().carbsG)
        assertNull(quiet.order)
        assertNull(quiet.engine)
    }

    @Test fun quietRuleIsTheOnlyQuietMarker() {
        assertTrue(isQuietOldReceipt(row(rule = "old_receipt")))
        assertFalse(isQuietOldReceipt(row(rule = "parse_incomplete", shownAs = "ASK", dismissedAt = null)))
        assertFalse(isQuietOldReceipt(row(rule = "under_skip_floor")))
    }

    @Test fun quietRowIsHiddenFromTodayAndKeepsTheSkipCopy() {
        val quiet = row(rule = "old_receipt", shownAs = "SKIP", dismissedAt = now.toString(), handoff = "skip")
        assertFalse(visibleOnToday(quiet, now))
        assertEquals("Old receipt, not asked", shownReason(quiet))
        assertEquals("Stayed quiet", v2ActionTitle(quiet))
        val fresh = row(rule = "parse_incomplete", shownAs = "ASK", dismissedAt = null, handoff = "open")
        assertTrue(visibleOnToday(fresh, now))
    }

    private fun row(
        rule: String,
        shownAs: String = "SKIP",
        dismissedAt: String? = now.toString(),
        handoff: String = "skip",
    ): DecisionRow = DecisionRow(
        id = "example-row",
        recordedAt = now.toString(),
        messageId = "example-row",
        outcome = shownAs,
        shownAs = shownAs,
        rule = rule,
        reason = if (rule == "old_receipt") OLD_RECEIPT_REASON else "EXAMPLE reason",
        question = "",
        answer = null,
        grams = null,
        sources = "",
        handoff = handoff,
        detail = "{}",
        dismissedAt = dismissedAt,
    )
}
