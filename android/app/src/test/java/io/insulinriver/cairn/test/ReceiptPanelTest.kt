package io.insulinriver.cairn.test

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import io.insulinriver.cairn.test.net.NightscoutBackoff
import io.insulinriver.cairn.test.ui.ReceiptPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ReceiptPanelTest {
    @get:Rule
    val rule = createComposeRule()

    @Test fun anEmptyPasteShowsTheUnreadableLine() {
        rule.setContent { ReceiptPanel() }
        rule.onNodeWithText("Paste mail").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Read receipt").performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("I couldn't read this receipt. Count it in AAPS yourself.").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("I couldn't read this receipt. Count it in AAPS yourself.").assertExists()
        assertEquals(0, rule.onAllNodesWithText("Open AAPS").fetchSemanticsNodes().size)
    }

    @Test fun aKnownItemHidesTheCitedNumberUntilTheDose() {
        rule.setContent { ReceiptPanel() }
        rule.onNodeWithText("Paste mail").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("receipt-paste").performTextReplacement("McDonald's\n1 McDouble® 4.00\nSubtotal 4.00\n")
        rule.onNodeWithText("Read receipt").performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("Both/All").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Both/All").performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("1 x 32 g", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText("Official nutrition info from McDonald's", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertEquals(0, rule.onAllNodesWithText("Longboard's estimate", substring = true).fetchSemanticsNodes().size)
    }

    @Test fun aNewTokenClearsTheSavedPause() {
        val app = RuntimeEnvironment.getApplication()
        saveBackoff(app, NightscoutBackoff(System.currentTimeMillis() + 60_000))
        assertTrue(appBackoff(app) > 0L)
        clearBackoff(app)
        assertEquals(0L, appBackoff(app))
    }
}
