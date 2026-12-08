package io.insulinriver.cairn.test.ui.r27

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.ui.PrivacyScreen
import io.insulinriver.cairn.test.ui.ShadowScaffold
import io.insulinriver.cairn.test.ui.TodayScreen
import io.insulinriver.cairn.test.ui.r25.dispatchStatusBar
import io.insulinriver.cairn.test.ui.r25.drawDecor
import io.insulinriver.cairn.test.ui.r25.moduleDir
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** EXAMPLE ShadowHost tab shots. Not a sign-in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 1f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R27TabFixtureShotsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun clock() {
        rule.mainClock.autoAdvance = true
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-xxhdpi")
    fun darkTodaySelected() = today("tab-today-dark")

    @Test fun lightTodaySelected() = today("tab-today-light")

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-xxhdpi")
    fun darkSettingsSelected() = settings("tab-settings-dark")

    @Test fun lightSettingsSelected() = settings("tab-settings-light")

    private fun today(name: String) {
        rule.setContent {
            ShadowScaffold(tab = "Today", onTab = {}) {
                TodayScreen(
                    rows = emptyList(),
                    message = null,
                    onOpen = {},
                    onDismiss = {},
                    onClearAll = {},
                    onCheckMail = {},
                    example = true,
                    onWeekly = {},
                )
            }
        }
        settle()
        rule.onNodeWithText("AAPS").assertExists()
        rule.onNodeWithText("Loop").assertDoesNotExist()
        rule.onNodeWithText("EXAMPLE DATA").assertExists()
        rule.onNodeWithText("Watching for receipts").assertExists()
        rule.onNodeWithText("No new meals right now").assertExists()
        save(name)
    }

    private fun settings(name: String) {
        rule.setContent {
            ShadowScaffold(tab = "Settings", onTab = {}) {
                PrivacyScreen(
                    gmailOn = false,
                    onGmail = {},
                    onDisconnect = {},
                    onNightscout = {},
                    onOverview = {},
                    onExample = {},
                    onErase = {},
                    portal = "clinic@example.test",
                    onPortal = {},
                    isf = "EXAMPLE",
                    cr = "EXAMPLE",
                    basal = "EXAMPLE",
                    onIsf = {},
                    onCr = {},
                    onBasal = {},
                    onSaveBaseline = {},
                )
            }
        }
        settle()
        assertTrue(rule.onAllNodesWithText("AAPS").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("Loop").assertDoesNotExist()
        rule.onNodeWithText("Search Settings").assertExists()
        rule.onNodeWithText("Activity context · Off").assertExists()
        rule.onNodeWithText("About & safety").assertExists()
        rule.onNodeWithText("Glucose & activity").assertDoesNotExist()
        save(name)
    }

    private fun settle() {
        dispatchStatusBar(rule.activity, (24 * rule.activity.resources.displayMetrics.density).toInt())
        rule.waitForIdle()
    }

    private fun save(name: String) {
        val bitmap = drawDecor(rule.activity)
        val dir = File(moduleDir(), "build/r27-shots")
        dir.mkdirs()
        val file = File(dir, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.path, file.length() > 1000)
    }
}
