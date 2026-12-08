package io.insulinriver.cairn.test.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class HealthConnectPartialReadTest {
    private val now = java.time.Instant.parse("2026-11-24T18:00:00Z").toEpochMilli()

    @Test fun oneFailedReadLeavesTheOthers() {
        val view = apply(
            mapActivity(
                "available",
                arrayOf("exercise", "sleep", "steps", "calories", "heart_rate"),
                "Walk",
                java.time.Instant.parse("2026-11-24T17:25:00Z").toEpochMilli(),
                now,
                java.time.Instant.parse("2026-11-23T23:00:00Z").toEpochMilli(),
                java.time.Instant.parse("2026-11-24T06:10:00Z").toEpochMilli(),
                8420L,
                210.0,
                72,
                now,
                "UTC",
            ),
            arrayOf("steps"),
            "SecurityException",
        )
        val rows = view.rows
        assertTrue(rows.contains("Walk, 35 min, started 5:25 PM"))
        assertTrue(rows.contains("Sleep, 7 hr 10 min"))
        assertTrue(rows.contains("Active calories today, 210"))
        assertTrue(rows.contains("Last heart rate, 72 bpm"))
        assertFalse(rows.any { it.startsWith("Steps today") })
        assertTrue(rows.contains("Steps couldn't be read."))
        assertEquals("Health Connect: partial read, steps failed (SecurityException)", view.debug)
        assertFalse(view.debug.any { it.isDigit() })
        val joined = (rows + view.debug).joinToString(" ")
        assertFalse(joined.contains("bolus", ignoreCase = true))
        assertFalse(joined.contains("dose", ignoreCase = true))
        assertFalse(joined.contains("carb", ignoreCase = true))
    }

    @Test fun everyFailedReadKeepsTheFailedLineAndTheClassName() {
        val view = apply(
            mapActivity(
                "available",
                arrayOf("exercise", "sleep", "steps", "calories", "heart_rate"),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                now,
                "UTC",
            ),
            arrayOf("exercise", "sleep", "steps", "calories", "heart_rate"),
            "SecurityException",
        )
        assertEquals("Health Connect: read failed (SecurityException)", view.debug)
        assertFalse(view.debug.any { it.isDigit() })
    }

    private fun apply(view: ActivityContext, failed: Array<String>, failureClass: String): ActivityContext {
        val method = ActivityContext::class.java.methods.firstOrNull { it.name == "applyReadFailures" }
            ?: Class.forName("io.insulinriver.cairn.test.health.ActivityContextKt").methods.firstOrNull { it.name == "applyReadFailures" }
        if (method == null) fail("applyReadFailures is missing")
        return method!!.invoke(null, view, failed, failureClass) as ActivityContext
    }
}
