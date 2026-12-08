package io.insulinriver.cairn.test.ui.r26

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.insulinriver.cairn.test.ui.WhyScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Identical unreadable INFORM rows collapse to one card. ff72df8 still paints one full card per row,
 * so the stack assertions fail there. Display only. EXAMPLE rows only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp", fontScale = 1f)
class R26WhyCollapseDuplicatesTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun clock() {
        rule.mainClock.autoAdvance = true
    }

    @Test fun oneUnreadableRowIsNotAGroup() {
        rule.setContent {
            WhyScreen(listOf(unreadableRow("only", "Example Cafe", "2026-11-27T18:00:00Z")))
        }
        rule.waitForIdle()
        rule.onNodeWithText("Stayed quiet").assertExists()
        rule.onNodeWithText(UNREADABLE_REASON).assertExists()
        rule.onNodeWithText("No question asked").assertExists()
        rule.onNodeWithText("receipts", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Show the", substring = true).assertDoesNotExist()
        assertNoRawWhyIds(visibleTexts(rule))
    }

    @Test fun identicalUnreadableRowsCollapseToOneCardWithACount() {
        rule.setContent { WhyScreen(stackedWhyRows()) }
        rule.waitForIdle()
        val texts = visibleTexts(rule)
        assertNoRawWhyIds(texts)
        assertEquals(
            "unreadable reason should be painted once for the whole stack",
            1,
            rule.onAllNodesWithText(UNREADABLE_REASON, useUnmergedTree = true).fetchSemanticsNodes().size,
        )
        rule.onNodeWithText("3 receipts").assertExists()
        assertTrue(texts.any { it == "Stayed quiet" })
        assertTrue(texts.any { it == "No question asked" })
        rule.onNodeWithText("Asked").assertExists()
        rule.onNodeWithText(ASK_REASON).assertExists()
        rule.onNodeWithText("Not answered yet").assertExists()
        rule.onNodeWithText("Showed a total").assertExists()
        rule.onNodeWithText(SHOWED_TOTAL_REASON).assertExists()
        rule.onNodeWithText(OTHER_QUIET_REASON).assertExists()
        rule.onNodeWithText("Example Cafe", substring = true).assertExists()
        rule.onNodeWithText("Example Diner", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Example Grill", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Example Bakery", substring = true).assertExists()
        rule.onNodeWithText("Example Noodle", substring = true).assertExists()
        rule.onNodeWithText("Example Counter", substring = true).assertExists()
        rule.onNodeWithText("Show the 3 receipts").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Example Diner", substring = true).assertExists()
        rule.onNodeWithText("Example Grill", substring = true).assertExists()
        rule.onNodeWithText("Example Cafe", substring = true).assertExists()
        rule.onNodeWithText("3 receipts").assertExists()
        assertEquals(
            1,
            rule.onAllNodesWithText(UNREADABLE_REASON, useUnmergedTree = true).fetchSemanticsNodes().size,
        )
        assertNoRawWhyIds(visibleTexts(rule))
    }

    @Test fun anAnswerKeepsThatRowOutOfTheQuietGroup() {
        val quiet = unreadableRow("quiet", "Example Cafe", "2026-11-27T18:00:00Z")
        val answered = quiet.copy(
            id = "answered",
            messageId = "answered",
            answer = "yes",
            recordedAt = "2026-11-27T17:30:00Z",
            detail = exampleDetail("Example Diner", "2026-11-27T17:30:00Z"),
        )
        rule.setContent { WhyScreen(listOf(quiet, answered)) }
        rule.waitForIdle()
        rule.onNodeWithText("2 receipts").assertDoesNotExist()
        rule.onNodeWithText("You answered yes").assertExists()
        rule.onNodeWithText("No question asked").assertExists()
        rule.onNodeWithText("Example Cafe", substring = true).assertExists()
        rule.onNodeWithText("Example Diner", substring = true).assertExists()
    }
}
