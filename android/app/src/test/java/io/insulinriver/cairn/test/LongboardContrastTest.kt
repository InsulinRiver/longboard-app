package io.insulinriver.cairn.test

import io.insulinriver.cairn.test.ui.contrastRatio
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import io.insulinriver.cairn.test.ui.theme.chartLinePairs
import io.insulinriver.cairn.test.ui.theme.longboardContrastPairs
import io.insulinriver.cairn.test.ui.theme.paperSafe
import org.junit.Assert.assertTrue
import org.junit.Test

/** WCAG AA for every text/background pair the theme paints, in light and in dark. */
class LongboardContrastTest {
    @Test fun everyThemePairMeetsAa() {
        for (pair in longboardContrastPairs()) {
            val ratio = contrastRatio(pair.text, pair.background)
            assertTrue("${pair.name} contrast $ratio is under 4.5:1", ratio >= 4.5)
        }
    }

    @Test fun chartLinesClearThreeToOne() {
        for (pair in chartLinePairs()) {
            val ratio = contrastRatio(pair.text, pair.background)
            assertTrue("chart line $ratio is under 3:1", ratio >= 3.0)
        }
    }

    @Test fun bannedHuesAreNotInkOnPaper() {
        val banned = listOf(
            LongboardColors.RiverTeal,
            LongboardColors.MauveHaze,
            LongboardColors.Vermilion,
            LongboardColors.MagentaPink,
            LongboardColors.Blush,
        )
        for (color in banned) {
            assertTrue(paperSafe(color).not())
        }
        val inkOnPaper = longboardContrastPairs().filter { it.background == LongboardColors.Paper }
        for (pair in inkOnPaper) {
            assertTrue("${pair.name} uses a hue that is not text on Paper", paperSafe(pair.text))
        }
    }
}
