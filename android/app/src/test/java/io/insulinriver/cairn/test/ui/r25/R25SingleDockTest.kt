package io.insulinriver.cairn.test.ui.r25

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.model.blankPresented
import io.insulinriver.cairn.test.ui.OverviewScreen
import io.insulinriver.cairn.test.ui.ShadowScaffold
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Hosted Overview must keep a single dock. The visible AAPS label replaces Loop.
 * EXAMPLE profile data only.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp", fontScale = 1f)
class R25SingleDockTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun clock() {
        rule.mainClock.autoAdvance = true
    }

    @Test fun hostedOverviewHasOneDockAndOpenAaps() {
        val shown = blankPresented(null).copy(profile = "EXAMPLE", example = true)
        rule.setContent {
            // Same host path as ShadowUi: tab id stays "Loop", the inner dock stays off.
            ShadowScaffold(tab = "Loop", onTab = {}) {
                OverviewScreen(
                    presented = shown,
                    onOpenAaps = {},
                    onSettings = {},
                    onOtherTab = {},
                    useSafeArea = false,
                    showDock = false,
                )
            }
        }
        rule.waitForIdle()
        val labels = listOf("Today", "AAPS", "Why", "Settings")
        labels.forEach { label ->
            val count = rule.onAllNodesWithText(label).fetchSemanticsNodes().size
            assertEquals("$label count", 1, count)
        }
        assertEquals("Loop is not a tab label", 0, rule.onAllNodesWithText("Loop").fetchSemanticsNodes().size)
        rule.onNodeWithText("Open AAPS").assertExists()
        rule.onNodeWithText("EXAMPLE").assertExists()
    }

    @Test fun standaloneOverviewSelectsAaps() {
        val shown = blankPresented(null).copy(profile = "EXAMPLE", example = true)
        rule.setContent {
            OverviewScreen(
                presented = shown,
                onOpenAaps = {},
                onSettings = {},
                onOtherTab = {},
            )
        }
        rule.waitForIdle()
        listOf("Today", "AAPS", "Why", "Settings").forEach { label ->
            assertEquals("$label count", 1, rule.onAllNodesWithText(label).fetchSemanticsNodes().size)
        }
        assertEquals("Loop is not a tab label", 0, rule.onAllNodesWithText("Loop").fetchSemanticsNodes().size)
        rule.onNodeWithTag("dock-selected-AAPS", useUnmergedTree = true).assertExists()
    }

    @Test fun profilePlateStillSaysLoop() {
        rule.setContent {
            OverviewScreen(
                presented = blankPresented(null),
                onOpenAaps = {},
                onSettings = {},
                onOtherTab = {},
                useSafeArea = false,
            )
        }
        rule.waitForIdle()
        rule.onNodeWithText("PROFILE").assertExists()
        assertEquals(
            "the PROFILE plate is the only Loop",
            1,
            rule.onAllNodesWithText("Loop").fetchSemanticsNodes().size,
        )
    }
}
