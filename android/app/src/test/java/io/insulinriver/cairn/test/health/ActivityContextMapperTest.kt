package io.insulinriver.cairn.test.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ActivityContextMapperTest {
    private val now = java.time.Instant.parse("2026-11-24T18:00:00Z").toEpochMilli()

    @Test fun populatedReadUsesPlainWords() {
        val view = map(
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
        )
        assertEquals("Activity context (read-only)", title(view))
        val rows = rows(view)
        assertTrue(rows.contains("Walk, 35 min, started 5:25 PM"))
        assertTrue(rows.contains("Sleep, 7 hr 10 min"))
        assertTrue(rows.contains("Steps today, 8420"))
        assertTrue(rows.contains("Active calories today, 210"))
        assertTrue(rows.contains("Last heart rate, 72 bpm"))
        assertEquals("Health Connect: available, read 24h ok", debug(view))
        assertFalse(joined(view).contains("bolus", ignoreCase = true))
        assertFalse(joined(view).contains("dose", ignoreCase = true))
        assertFalse(joined(view).contains("carb", ignoreCase = true))
        assertFalse(rows.any { it.contains("route", ignoreCase = true) || it.contains("stage", ignoreCase = true) })
    }

    @Test fun fallbacksStayPlain() {
        assertEquals("Health Connect: not available", debug(map("not_available", emptyArray(), null, null, null, null, null, null, null, null)))
        assertEquals("Health Connect: needs install or update", debug(map("needs_update", emptyArray(), null, null, null, null, null, null, null, null)))
        val off = map("access_off", emptyArray(), null, null, null, null, null, null, null, null)
        assertEquals("Health Connect: access off", debug(off))
        assertTrue(requestAgain(off))
        assertEquals("Health Connect: read failed", debug(map("read_failed", emptyArray(), null, null, null, null, null, null, null, null)))
        val empty = map("available", arrayOf("exercise", "sleep", "steps", "calories", "heart_rate"), null, null, null, null, null, null, null, null)
        assertEquals("Health Connect: available, empty 24h", debug(empty))
        assertTrue(rows(empty).contains("No activity in the last 24 hours."))
    }

    @Test fun oldSleepAndDeniedTypesAreNotInvented() {
        val view = map(
            "available",
            arrayOf("exercise"),
            null,
            java.time.Instant.parse("2026-11-24T17:00:00Z").toEpochMilli(),
            java.time.Instant.parse("2026-11-24T17:20:00Z").toEpochMilli(),
            java.time.Instant.parse("2026-11-22T22:00:00Z").toEpochMilli(),
            java.time.Instant.parse("2026-11-23T05:00:00Z").toEpochMilli(),
            100L,
            50.0,
            60,
        )
        val rows = rows(view)
        assertTrue(rows.contains("Exercise, 20 min, started 5:00 PM"))
        assertFalse(rows.any { it.startsWith("Sleep") })
        assertFalse(rows.any { it.startsWith("Steps today") })
        assertFalse(rows.any { it.startsWith("Active calories") })
        assertFalse(rows.any { it.startsWith("Last heart rate") })
        assertTrue(rows.contains("Steps access is off."))
        assertEquals("Health Connect: available, read 24h ok", debug(view))
    }

    private fun map(
        availability: String,
        granted: Array<String>,
        exerciseType: String?,
        exerciseStart: Long?,
        exerciseEnd: Long?,
        sleepStart: Long?,
        sleepEnd: Long?,
        steps: Long?,
        calories: Double?,
        heartRate: Int?,
    ): Any {
        val cls = runCatching { Class.forName("io.insulinriver.cairn.test.health.ActivityContextKt") }.getOrNull()
        val method = cls?.methods?.firstOrNull { it.name == "mapActivity" }
        if (method == null) fail("mapActivity is missing")
        return method!!.invoke(
            null,
            availability,
            granted,
            exerciseType,
            exerciseStart,
            exerciseEnd,
            sleepStart,
            sleepEnd,
            steps,
            calories,
            heartRate,
            now,
            "UTC",
        )
    }

    private fun title(view: Any) = view.javaClass.getMethod("getTitle").invoke(view) as String
    private fun rows(view: Any) = view.javaClass.getMethod("getRows").invoke(view) as List<String>
    private fun debug(view: Any) = view.javaClass.getMethod("getDebug").invoke(view) as String
    private fun requestAgain(view: Any) = view.javaClass.getMethod("getRequestAgain").invoke(view) as Boolean
    private fun joined(view: Any) = (listOf(title(view), debug(view)) + rows(view)).joinToString(" ")
}
