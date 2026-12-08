package io.insulinriver.cairn.test.ui.r29

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.ui.TodayScreen
import io.insulinriver.cairn.test.ui.r26.visibleTexts
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** EXAMPLE card. No cached image, so the mark is a letter. No Gmail sign-in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 1f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R29LogoCardTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun clock() {
        rule.mainClock.autoAdvance = true
    }

    @Test fun letterMarkAndNoExampleBadgeOnLiveToday() {
        rule.setContent {
            TodayScreen(
                rows = listOf(liveRow()),
                message = null,
                onOpen = {},
                onDismiss = {},
                onClearAll = {},
                onCheckMail = {},
                example = false,
                onWeekly = {},
            )
        }
        rule.waitForIdle()
        val texts = visibleTexts(rule)
        assertTrue(texts.toString(), texts.any { it.contains("McDonald's") })
        assertTrue(texts.toString(), texts.any { it.endsWith("mark") })
        assertFalse(texts.any { it.contains("EXAMPLE DATA") })
        rule.onNodeWithText("EXAMPLE DATA").assertDoesNotExist()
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
