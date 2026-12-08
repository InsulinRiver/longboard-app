package io.insulinriver.cairn.test.ui.r26

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.ui.ShadowScaffold
import io.insulinriver.cairn.test.ui.WhyScreen
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Human Why lines. Raw rule ids and `Answer: — · inform` stay off the screen. EXAMPLE rows only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp", fontScale = 1f)
class R26WhyHumanCopyTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun clock() {
        rule.mainClock.autoAdvance = true
    }

    @Test fun lightWhyUsesHumanLines() = humanCopy()

    @Test
    @Config(qualifiers = "w412dp-h915dp-night")
    fun nightWhyUsesHumanLines() = humanCopy()

    private fun humanCopy() {
        rule.setContent {
            ShadowScaffold(tab = "Why", onTab = {}) {
                WhyScreen(
                    listOf(
                        unreadableRow("quiet", "Example Cafe", "2026-11-27T18:00:00Z"),
                        askRow(answer = null),
                        askRow(id = "example-yes", from = "Example Bakery", dateUtc = "2026-11-27T14:00:00Z", answer = "yes"),
                    ),
                )
            }
        }
        rule.waitForIdle()
        val texts = visibleTexts(rule)
        assertNoRawWhyIds(texts)
        rule.onNodeWithText("Stayed quiet").assertExists()
        rule.onNodeWithText(UNREADABLE_REASON).assertExists()
        rule.onNodeWithText("No question asked").assertExists()
        assertTrue(texts.any { it == "Asked" })
        rule.onNodeWithText("Not answered yet").assertExists()
        rule.onNodeWithText("You answered yes").assertExists()
        rule.onNodeWithText("Example Cafe", substring = true).assertExists()
        assertTrue(texts.any { it == "AAPS" })
        rule.onNodeWithText("Loop").assertDoesNotExist()
    }
}
