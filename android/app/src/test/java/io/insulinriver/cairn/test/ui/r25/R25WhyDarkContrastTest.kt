package io.insulinriver.cairn.test.ui.r25

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.ui.CardWhite
import io.insulinriver.cairn.test.ui.ShadowScaffold
import io.insulinriver.cairn.test.ui.WhyScreen
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Dark Why uses a Dusk card on Night Indigo, including the status-bar strip. EXAMPLE rows only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-night", fontScale = 1f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R25WhyDarkContrastTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun clock() {
        rule.mainClock.autoAdvance = true
    }

    @Test fun whyDarkCardsAreDuskAndTheStatusStripIsNight() {
        val reason = "The order had more than one of the same main item, so Longboard asks how many were the user's instead of guessing."
        rule.setContent {
            ShadowScaffold(tab = "Why", onTab = {}) {
                WhyScreen(
                    listOf(
                        DecisionRow(
                            id = "example-why",
                            recordedAt = "2026-10-24T18:23:00Z",
                            messageId = "example-why",
                            outcome = "ASK",
                            shownAs = "ASK",
                            rule = "multiple_of_one_main",
                            reason = reason,
                            question = "How many of the Example Sandwich were yours?",
                            answer = null,
                            grams = null,
                            sources = "",
                            handoff = "open",
                            detail = """{"from":"Example Cafe","dateUtc":"2026-10-24T18:23:00Z","body":"EXAMPLE","proposedAt":1}""",
                        ),
                    ),
                )
            }
        }
        rule.waitForIdle()
        val statusPx = 72
        dispatchStatusBar(rule.activity, statusPx)
        rule.waitForIdle()
        val why = mainFile("src/main/java/io/insulinriver/cairn/test/ui/ShadowUi.kt").readText()
        val body = why.substringAfter("fun WhyScreen").substringBefore("\nfun ")
        assertFalse("WhyScreen paints CardWhite", body.contains("CardWhite"))
        val bitmap = drawDecor(rule.activity)
        val status = bitmap.getPixel(24, 8)
        val node = rule.onNodeWithText("instead of guessing", substring = true).fetchSemanticsNode()
        val cardX = (node.boundsInRoot.left - 10f).toInt().coerceIn(0, bitmap.width - 1)
        val cardY = node.boundsInRoot.center.y.toInt().coerceIn(0, bitmap.height - 1)
        val card = bitmap.getPixel(cardX, cardY)
        val cream = near(status, LongboardColors.Paper) || near(status, CardWhite)
        val cardOnCream = near(card, CardWhite) || near(card, LongboardColors.Paper)
        val dusk = near(card, LongboardColors.Dusk)
        val night = near(status, LongboardColors.NightIndigo)
        assertFalse("Pale Sky must not sit on CardWhite / cream. card=${hex(card)}", cardOnCream && pale(card))
        assertTrue(
            "status strip ${hex(status)} should be Night Indigo (cream=$cream); card ${hex(card)} should be Dusk (dusk=$dusk)",
            night && dusk && !cream && !cardOnCream,
        )
    }

    private fun pale(pixel: Int): Boolean = near(pixel, LongboardColors.PaleSky)
}
