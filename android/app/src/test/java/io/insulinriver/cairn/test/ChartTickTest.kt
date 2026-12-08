package io.insulinriver.cairn.test

import io.insulinriver.cairn.test.ui.glucoseAxis
import io.insulinriver.cairn.test.watchcore.chartScale
import io.insulinriver.cairn.test.ui.glucoseTickY
import io.insulinriver.cairn.test.ui.glucoseY
import io.insulinriver.cairn.test.ui.showIobChart
import io.insulinriver.cairn.test.model.ChartModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class ChartTickTest {
    @Test fun inRangeAxisKeepsTheBandInside() {
        val (minV, maxV) = glucoseAxis(listOf(90.0, 160.0), mmol = false)
        assertEquals(60.0, minV, 0.01)
        assertEquals(190.0, maxV, 0.01)
        val top = 10f
        val bottom = 200f
        for (tick in listOf(70.0, 180.0)) {
            val drawn = glucoseTickY(tick, minV, maxV, top, bottom)
            assertNotNull(drawn)
            assertEquals(glucoseY(tick, minV, maxV, top, bottom), drawn!!, 0.01f)
            assertTrue(drawn > top && drawn < bottom)
        }
    }

    @Test fun spikeFromFiftyToFourHundredStaysOnTheChart() {
        val (minV, maxV) = glucoseAxis(listOf(50.0, 400.0), mmol = false)
        assertTrue("low clipped: $minV", minV <= 50.0)
        assertTrue("high clipped: $maxV", maxV >= 400.0)
        val top = 10f
        val bottom = 200f
        val low = glucoseY(50.0, minV, maxV, top, bottom)
        val high = glucoseY(400.0, minV, maxV, top, bottom)
        assertTrue(low < bottom && low > top)
        assertTrue(high < bottom && high > top)
        assertTrue(high < low)
        val bandLow = glucoseTickY(70.0, minV, maxV, top, bottom)
        val bandHigh = glucoseTickY(180.0, minV, maxV, top, bottom)
        assertNotNull(bandLow)
        assertNotNull(bandHigh)
    }

    @Test fun sentinelExtremeUsesTheSameAxisAsTheWatch() {
        val high = listOf(100.0, 300.0, 401.0)
        val highPhone = glucoseAxis(high, mmol = false)
        val highWatch = chartScale(high)
        assertEquals(highWatch.yLo, highPhone.first, 0.001)
        assertEquals(highWatch.yHi, highPhone.second, 0.001)
        assertEquals(60.0, highPhone.first, 0.001)
        assertEquals(310.0, highPhone.second, 0.001)
        val y300 = glucoseY(300.0, highPhone.first, highPhone.second, 10f, 200f)
        val yTop = glucoseY(highPhone.second, highPhone.first, highPhone.second, 10f, 200f)
        assertTrue(y300 > 10f && y300 < 200f)
        assertTrue(y300 > yTop)

        val low = listOf(39.0, 45.0, 100.0)
        val lowPhone = glucoseAxis(low, mmol = false)
        val lowWatch = chartScale(low)
        assertEquals(lowWatch.yLo, lowPhone.first, 0.001)
        assertEquals(lowWatch.yHi, lowPhone.second, 0.001)
        val y45 = glucoseY(45.0, lowPhone.first, lowPhone.second, 10f, 200f)
        val y60 = glucoseY(60.0, lowPhone.first, lowPhone.second, 10f, 200f)
        assertTrue(y45 != y60)
        assertTrue(y45 > y60)
    }

    @Test fun iobRowHidesWhenTheSnapshotHasNoHistory() {
        val now = Instant.parse("2026-12-07T18:00:00Z")
        val empty = ChartModel(
            points = emptyList(),
            carbs = emptyList(),
            boluses = emptyList(),
            basals = emptyList(),
            iob = emptyList(),
            activity = emptyList(),
            cob = emptyList(),
            forecast = emptyList(),
            thresholds = null,
            units = "mg/dl",
            windowStart = now.minusSeconds(6 * 3600),
            windowEnd = now,
            forecastEnd = now,
            zone = ZoneId.of("UTC"),
        )
        assertFalse(showIobChart(empty))
        assertTrue(showIobChart(empty.copy(iob = listOf(
            io.insulinriver.cairn.test.model.GlucosePoint(now.minusSeconds(300), 1.0),
            io.insulinriver.cairn.test.model.GlucosePoint(now, 1.2),
        ))))
    }
}
