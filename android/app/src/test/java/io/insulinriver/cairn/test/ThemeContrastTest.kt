package io.insulinriver.cairn.test

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import io.insulinriver.cairn.test.model.RangeBand
import io.insulinriver.cairn.test.model.blankPresented
import io.insulinriver.cairn.test.ui.Amber
import io.insulinriver.cairn.test.ui.AapsCard
import io.insulinriver.cairn.test.ui.AapsCardHigh
import io.insulinriver.cairn.test.ui.AapsGreen
import io.insulinriver.cairn.test.ui.AapsHighDot
import io.insulinriver.cairn.test.ui.AapsLow
import io.insulinriver.cairn.test.ui.AapsMute
import io.insulinriver.cairn.test.ui.CalPink
import io.insulinriver.cairn.test.ui.ChartBg
import io.insulinriver.cairn.test.ui.Cream
import io.insulinriver.cairn.test.ui.Cyan
import io.insulinriver.cairn.test.ui.Ink
import io.insulinriver.cairn.test.ui.Navy
import io.insulinriver.cairn.test.ui.Night
import io.insulinriver.cairn.test.ui.Pink
import io.insulinriver.cairn.test.ui.Teal
import io.insulinriver.cairn.test.ui.contrastRatio
import io.insulinriver.cairn.test.ui.glucoseColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Locks 4.5:1 text contrast for the Insulin River Overview palette. */
class ThemeContrastTest {
    @Test fun overviewTextMeetsAaContrast() {
        val surfaces = listOf(Night, Navy, AapsCard, AapsCardHigh, ChartBg)
        for (bg in surfaces) {
            assertMin(Ink, bg, "cream ink")
            assertMin(Cream, bg, "peach")
            assertMin(AapsMute, bg, "muted peach")
            assertMin(AapsGreen, bg, "in-range teal")
            assertMin(AapsHighDot, bg, "high yellow")
            assertMin(AapsLow, bg, "low red")
        }
        assertMin(Night, Amber, "navy on amber button")
        assertMin(Night, Teal, "navy on teal button")
        assertMin(Night, Cyan, "navy on cyan button")
        assertMin(Night, Pink, "navy on pink button")
        assertMin(Night, CalPink, "navy on calibration button")
        assertTrue("high yellow must stay distinct from brand orange", AapsHighDot != Amber)
        assertTrue("low red must stay distinct from brand pink", AapsLow != Pink)
        assertEquals(0xFFFF6B6B.toInt(), AapsLow.toArgb())
        assertEquals(0xFF3EE8C8.toInt(), AapsGreen.toArgb())
        assertEquals(0xFFFFE566.toInt(), AapsHighDot.toArgb())
    }

    @Test fun glucoseRingUsesSafetyColors() {
        val shown = blankPresented(null).let { it.copy(glucose = it.glucose.copy(value = "110", stale = false)) }
        assertEquals(AapsHighDot, glucoseColor(shown.copy(range = RangeBand.High)))
        assertEquals(AapsLow, glucoseColor(shown.copy(range = RangeBand.Low)))
        assertEquals(AapsGreen, glucoseColor(shown.copy(range = RangeBand.InRange)))
    }

    private fun assertMin(fg: Color, bg: Color, label: String) {
        val ratio = contrastRatio(fg, bg)
        assertTrue("$label contrast $ratio is under 4.5:1", ratio >= 4.5)
    }
}
