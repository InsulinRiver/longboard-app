package io.insulinriver.cairn.test.glasses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class GlassesTimeAxisTest {
    private val end = 10_000_000_000L
    private val start = end - 3L * 3_600_000L

    @Test fun ageZeroSitsOnNowAndHourLabelsSitOnTheirHours() {
        val nowX = CardPainter.timeAxisX(start, end, end)
        val startX = CardPainter.timeAxisX(start, end, start)
        assertEquals(512, nowX - startX)
        assertEquals(nowX, CardPainter.hourLabelX(start, end, 0))
        assertEquals(CardPainter.timeAxisX(start, end, end - 3_600_000L), CardPainter.hourLabelX(start, end, 1))
        assertEquals(CardPainter.timeAxisX(start, end, end - 2 * 3_600_000L), CardPainter.hourLabelX(start, end, 2))
        assertEquals(CardPainter.timeAxisX(start, end, start), CardPainter.hourLabelX(start, end, 3))
    }

    @Test fun twoMinuteSampleIsWithinOnePixelOfItsExpectedX() {
        val nowX = CardPainter.timeAxisX(start, end, end)
        val startX = CardPainter.timeAxisX(start, end, start)
        val expected = nowX - (nowX - startX) * (2.0 * 60_000.0) / (3.0 * 3_600_000.0)
        val actual = CardPainter.timeAxisX(start, end, end - 2 * 60_000L).toDouble()
        assertTrue("actual $actual expected $expected", abs(actual - expected) <= 1.0)
    }
}
