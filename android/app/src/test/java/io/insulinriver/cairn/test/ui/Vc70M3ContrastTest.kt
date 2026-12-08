package io.insulinriver.cairn.test.ui

import io.insulinriver.cairn.test.model.formatDelta
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import io.insulinriver.cairn.test.ui.theme.m3ScreenPairs
import io.insulinriver.cairn.test.ui.theme.sectionHeaderColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Vc70M3ContrastTest {
    @Test fun everyMaterialScreenMeetsAaInLightAndDark() {
        for (pair in m3ScreenPairs()) {
            val ratio = contrastRatio(pair.text, pair.background)
            assertTrue("${pair.name} is ${"%.2f".format(ratio)}:1", ratio >= 4.5)
        }
        assertEquals(LongboardColors.NightIndigo, sectionHeaderColor(false))
        assertEquals(LongboardColors.PaleSky, sectionHeaderColor(true))
    }

    @Test fun mgdlDeltaIsAWholeNumber() {
        assertEquals("+39", formatDelta(38.9, wholeNumbers = true))
        assertEquals("−2", formatDelta(-2.2, wholeNumbers = true))
        assertEquals("+0.4", formatDelta(0.36, wholeNumbers = false))
    }
}
