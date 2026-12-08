package io.insulinriver.cairn.test.ui.r25

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.ExampleShadowActivity
import io.insulinriver.cairn.test.shadow.ExampleData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** EXAMPLE DATA must sit below a simulated status-bar clock, not on top of it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp", fontScale = 1f)
class R25BadgeInsetTest {
    @get:Rule
    val rule = createAndroidComposeRule<ExampleShadowActivity>()

    @Before fun clock() {
        rule.mainClock.autoAdvance = true
    }

    @Test fun exampleDataBadgeClearsTheStatusBar() {
        val statusPx = 96
        rule.waitForIdle()
        dispatchStatusBar(rule.activity, statusPx)
        rule.waitForIdle()
        val badge = rule.onNodeWithText(ExampleData.BADGE).fetchSemanticsNode()
        assertEquals(ExampleData.BADGE, "EXAMPLE DATA")
        val top = badge.boundsInRoot.top
        assertTrue(
            "EXAMPLE DATA top ${top}px overlaps the status-bar clock region 0..$statusPx",
            top >= statusPx,
        )
    }
}
