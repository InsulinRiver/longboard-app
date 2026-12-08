package io.insulinriver.cairn.test.ui.r29

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.ui.TodayScreen
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Live Today hides the badge. Example Today shows it. No sign-in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp", fontScale = 1f)
class R29ExampleBadgeTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun clock() {
        rule.mainClock.autoAdvance = true
    }

    @Test fun liveTodayHasNoExampleBadge() {
        show(example = false)
        rule.onNodeWithText("EXAMPLE DATA").assertDoesNotExist()
    }

    @Test fun exampleTodayShowsTheBadge() {
        show(example = true)
        rule.onNodeWithText("EXAMPLE DATA").assertExists()
    }

    private fun show(example: Boolean) {
        rule.setContent {
            TodayScreen(
                rows = listOf(liveRow()),
                message = null,
                onOpen = {},
                onDismiss = {},
                onClearAll = {},
                onCheckMail = {},
                example = example,
                onWeekly = {},
            )
        }
        rule.waitForIdle()
    }

    private fun liveRow() = DecisionRow(
        id = "live-1",
        recordedAt = "2026-11-27T21:00:00Z",
        messageId = "live-1",
        outcome = "ASK",
        shownAs = "ASK",
        rule = "error_fixed_ask",
        reason = "EXAMPLE",
        question = "Was this order yours?",
        answer = null,
        grams = null,
        sources = "",
        handoff = "open",
        detail = """{"from":"orders@mcdonalds.example","dateUtc":"2026-11-27T21:00:00Z","body":"EXAMPLE order","proposedAt":1,"usual":""}""",
    )
}
