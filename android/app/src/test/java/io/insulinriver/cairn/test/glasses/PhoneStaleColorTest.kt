package io.insulinriver.cairn.test.glasses

import io.insulinriver.cairn.test.model.Trend
import io.insulinriver.cairn.test.model.parseBodies
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.ui.STALE_DEEMPHASIZE_MIN
import io.insulinriver.cairn.test.ui.glucoseAgeMinutes
import io.insulinriver.cairn.test.ui.glucoseNumberDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class PhoneStaleColorTest {
    private val zone = ZoneId.of("UTC")
    private val now = Instant.parse("2026-11-24T18:00:00Z")

    @Test fun staleInBandReadingIsNeverTieDyedOrGreen() {
        val fresh = reading(now.minusSeconds(14 * 60 + 59))
        assertFalse(fresh.glucose.stale)
        assertTrue((glucoseAgeMinutes(fresh.glucose.caption) ?: 0) < STALE_DEEMPHASIZE_MIN)
        assertEquals(RangeColor.TIE_DYE, glucoseNumberDecision(fresh.glucose.value, false, Trend.Flat))
        val stale = reading(now.minusSeconds(15 * 60))
        assertTrue(stale.glucose.stale)
        val minutes = glucoseAgeMinutes(stale.glucose.caption)
        assertTrue(minutes != null && minutes >= STALE_DEEMPHASIZE_MIN)
        assertNull(if (stale.glucose.stale) null else glucoseNumberDecision(stale.glucose.value, false, Trend.Flat))
    }

    private fun reading(at: Instant) = present(
        parseBodies(
            """{"settings":{"units":"mg/dl"}}""",
            """[{"type":"sgv","sgv":100,"date":${at.toEpochMilli()},"direction":"Flat"}]""",
            "[]",
            "[]",
        ),
        now,
        false,
        null,
        zone,
    )
}
