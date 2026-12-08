package io.insulinriver.cairn.test.ui.r29

import io.insulinriver.cairn.test.health.mapActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Active calories are a whole number. A non-finite value is omitted. */
class R29CaloriesRoundTest {
    private val now = java.time.Instant.parse("2026-11-27T22:00:00Z").toEpochMilli()

    @Test fun fractionalCaloriesRoundToAWholeNumber() {
        val rows = calories(565.4642756890423)
        assertTrue(rows.contains("Active calories today, 565"))
    }

    @Test fun wholeCaloriesStayWhole() {
        assertTrue(calories(210.0).contains("Active calories today, 210"))
    }

    @Test fun halfRoundsToTheNextWholeNumber() {
        assertTrue(calories(210.5).contains("Active calories today, 211"))
    }

    @Test fun nonFiniteCaloriesAreOmitted() {
        assertFalse(calories(Double.NaN).any { it.startsWith("Active calories today") })
        assertFalse(calories(Double.POSITIVE_INFINITY).any { it.startsWith("Active calories today") })
    }

    private fun calories(value: Double): List<String> = mapActivity(
        "available",
        arrayOf("calories"),
        null,
        null,
        null,
        null,
        null,
        null,
        value,
        null,
        now,
        "America/Denver",
    ).rows
}
