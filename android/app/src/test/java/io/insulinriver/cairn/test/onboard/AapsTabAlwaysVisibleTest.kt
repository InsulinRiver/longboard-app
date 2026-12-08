package io.insulinriver.cairn.test.onboard

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.insulinriver.cairn.test.ShadowModel
import io.insulinriver.cairn.test.model.Snapshot
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.shadow.SetupState
import io.insulinriver.cairn.test.ui.ShadowHost
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.ZoneId

/**
 * The AAPS tab stays in the dock when onboarding was skipped or finished
 * without choosing a connection. The old gate hid it forever in those cases.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AapsTabAlwaysVisibleTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun tabVisibleWhenOnboardingSkipped() {
        showHost(OnboardingBoard(aapsSkipped = true, completed = true))
        listOf("AAPS", "Why", "Settings").forEach { label ->
            rule.onNodeWithText(label).assertIsDisplayed()
        }
        rule.onNodeWithText("AAPS").performClick()
        rule.onNodeWithText("Read only · Dosing stays in AAPS").assertIsDisplayed()
        rule.onNodeWithText("Open AAPS").assertIsDisplayed()
    }

    @Test fun tabVisibleWhenOnboardingAutoCompleted() {
        showHost(OnboardingBoard(completed = true))
        rule.onNodeWithText("AAPS").assertIsDisplayed()
    }

    private fun showHost(board: OnboardingBoard) {
        OnboardingStore.save(rule.activity, board)
        assertFalse(OnboardingStore.aapsTabVisible(rule.activity))
        val model = ShadowModel()
        model.setup = SetupState(promise = true, done = true)
        val presented = present(
            Snapshot(),
            Instant.parse("2026-11-24T18:00:00Z"),
            example = false,
            banner = null,
            zone = ZoneId.of("UTC"),
        )
        rule.setContent {
            ShadowHost(
                model = model,
                presented = presented,
                gmailOn = false,
                onConnectGmail = {},
                onOpenAaps = {},
                onNightscout = {},
                onExample = {},
                onDocs = {},
                onAskNotifications = {},
            )
        }
    }
}
