package io.insulinriver.cairn.test.glasses

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.activity.ComponentActivity
import io.insulinriver.cairn.test.ShadowModel
import io.insulinriver.cairn.test.model.Snapshot
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.shadow.SetupState
import io.insulinriver.cairn.test.ui.ShadowHost
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlassesBackTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun systemBackReturnsToToday() {
        val model = ShadowModel()
        model.setup = SetupState(promise = true, done = true)
        val presented = present(Snapshot(), Instant.parse("2026-11-24T18:00:00Z"), true, null, ZoneId.of("UTC"))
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
        rule.onNodeWithText("Settings").performClick()
        rule.onNodeWithText("Meta glasses").performScrollTo().performClick()
        rule.onNodeWithText("Glasses view").performClick()
        rule.onNodeWithText("Connect glasses").assertIsDisplayed()
        rule.activity.onBackPressedDispatcher.onBackPressed()
        rule.onNodeWithText("Glasses view").assertIsDisplayed()
        rule.onNodeWithText("Connect glasses").assertDoesNotExist()
        org.junit.Assert.assertEquals("Settings", model.tab)
    }
}
