package io.insulinriver.cairn.test.ui.r26

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.ui.CardWhite
import io.insulinriver.cairn.test.ui.ShadowScaffold
import io.insulinriver.cairn.test.ui.WhyScreen
import io.insulinriver.cairn.test.ui.contrastRatio
import io.insulinriver.cairn.test.ui.r25.dispatchStatusBar
import io.insulinriver.cairn.test.ui.r25.drawDecor
import io.insulinriver.cairn.test.ui.r25.hex
import io.insulinriver.cairn.test.ui.r25.mainFile
import io.insulinriver.cairn.test.ui.r25.near
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import io.insulinriver.cairn.test.ui.theme.v2Action
import io.insulinriver.cairn.test.ui.theme.v2Body
import io.insulinriver.cairn.test.ui.theme.v2Card
import io.insulinriver.cairn.test.ui.theme.v2Meta
import io.insulinriver.cairn.test.ui.theme.whyContrastPairs
import io.insulinriver.cairn.test.ui.theme.whyForbiddenContrastPairs
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Glyph versus the card under that glyph. Sampling the card fill beside the text is not enough:
 * Pale Sky on CardWhite is 1.18:1 and a card-only sample never sees the ink.
 * EXAMPLE row only. Expected to pass on ff72df8.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 1f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R26WhyContrastPixelTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun clock() {
        rule.mainClock.autoAdvance = true
    }

    @Test fun whyTokensMeetAaAndThePaleOnCreamPairDoesNot() {
        val names = whyContrastPairs().map { it.name }
        assertTrue(
            names.toString(),
            names.containsAll(
                listOf(
                    "Mist on Dusk",
                    "Pale Sky on Dusk",
                    "Paper on Dusk",
                    "Mist on Night Indigo",
                    "Night Indigo on Paper",
                    "Plum on Paper",
                ),
            ),
        )
        whyContrastPairs().forEach { pair ->
            val ratio = contrastRatio(pair.text, pair.background)
            assertTrue("${pair.name} $ratio", ratio >= 4.5)
        }
        val banned = whyForbiddenContrastPairs().map { it.name }
        assertTrue(banned.toString(), banned.containsAll(listOf("Pale Sky on Paper", "Pale Sky on CardWhite")))
        whyForbiddenContrastPairs().forEach { pair ->
            val ratio = contrastRatio(pair.text, pair.background)
            assertTrue("${pair.name} is the 0.5.2 failure ($ratio)", ratio < 3.0)
        }
        val why = mainFile("src/main/java/io/insulinriver/cairn/test/ui/ShadowUi.kt").readText()
        val body = why.substringAfter("fun WhyScreen").substringBefore("\nfun ")
        assertFalse("WhyScreen paints CardWhite", body.contains("CardWhite"))
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-xxhdpi")
    fun nightGlyphsClearAaOnDusk() = glyphs(dark = true)

    @Test
    @Config(qualifiers = "w412dp-h915dp-xxhdpi")
    fun lightGlyphsClearAaOnPaper() = glyphs(dark = false)

    private fun glyphs(dark: Boolean) {
        rule.setContent {
            ShadowScaffold(tab = "Why", onTab = {}) {
                WhyScreen(listOf(askRow()))
            }
        }
        rule.waitForIdle()
        dispatchStatusBar(rule.activity, (24 * rule.activity.resources.displayMetrics.density).toInt())
        rule.waitForIdle()
        val bitmap = drawDecor(rule.activity)
        val card = v2Card(dark)
        val title = sample("Asked", v2Action(dark), card, bitmap)
        val reason = sample("instead of guessing", v2Body(dark), card, bitmap)
        val answer = sample("Not answered yet", v2Meta(dark), card, bitmap)
        listOf("action" to title, "reason" to reason, "answer" to answer).forEach { (name, sample) ->
            assertTrue(
                "$name glyph ${hex(sample.glyph)} on card ${hex(sample.card)} is ${"%.2f".format(sample.ratio)}:1; need >= 4.5",
                sample.foundGlyph && sample.ratio >= 4.5 && !near(sample.glyph, card, tolerance = 12),
            )
            assertTrue(
                "$name card ${hex(sample.card)} should be ${if (dark) "Dusk" else "Paper"}",
                near(sample.card, card, tolerance = 24),
            )
        }
        if (dark) {
            assertFalse("night card is Paper", near(reason.card, LongboardColors.Paper))
            assertFalse("night card is CardWhite", near(reason.card, CardWhite))
            assertTrue("night card is Dusk ${hex(reason.card)}", near(reason.card, LongboardColors.Dusk))
            val status = bitmap.getPixel(24, 8)
            assertTrue("night status strip ${hex(status)}", near(status, LongboardColors.NightIndigo))
        } else {
            assertTrue("light card is Paper ${hex(reason.card)}", near(reason.card, LongboardColors.Paper))
            assertFalse("light card is Dusk", near(reason.card, LongboardColors.Dusk))
        }
    }

    private fun sample(label: String, ink: Color, card: Color, bitmap: android.graphics.Bitmap): GlyphSample {
        val bounds = rule.onNodeWithText(label, substring = true).fetchSemanticsNode().boundsInRoot
        return sampleGlyphOnCard(bitmap, bounds, ink, card)
    }
}
