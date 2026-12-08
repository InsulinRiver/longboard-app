package io.insulinriver.cairn.test.ui.r29

import android.graphics.Bitmap
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import io.insulinriver.cairn.test.health.mapActivity
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.ui.PrivacyScreen
import io.insulinriver.cairn.test.ui.ShadowScaffold
import io.insulinriver.cairn.test.ui.PrivacyScreen
import io.insulinriver.cairn.test.ui.TodayScreen
import io.insulinriver.cairn.test.ui.r25.drawDecor
import io.insulinriver.cairn.test.ui.r25.moduleDir
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** EXAMPLE shots for the r29 PR. Written under build/, not into the repo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 1f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R29FixtureShotsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun clock() {
        rule.mainClock.autoAdvance = true
    }

    @Test fun liveTodayLight() = today(dark = false, example = false, "today-live-light")

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 1f)
    fun liveTodayDark() = today(dark = true, example = false, "today-live-dark")

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 2f)
    fun liveTodayDarkLarge() = today(dark = true, example = false, "today-live-dark-2")

    @Test fun exampleTodayLight() = today(dark = false, example = true, "today-example-light")

    @Test fun caloriesLight() {
        val now = java.time.Instant.parse("2026-11-27T22:00:00Z").toEpochMilli()
        val view = mapActivity(
            "available",
            arrayOf("calories"),
            null, null, null, null, null, null,
            565.4642756890423,
            null,
            now,
            "America/Denver",
        )
        rule.setContent {
            PrivacyScreen(
                gmailOn = false,
                onGmail = {},
                onDisconnect = {},
                onNightscout = {},
                onOverview = {},
                onExample = {},
                onErase = {},
                portal = "",
                onPortal = {},
                isf = "",
                cr = "",
                basal = "",
                onIsf = {},
                onCr = {},
                onBasal = {},
                onSaveBaseline = {},
                page = "health",
                activityContext = view,
            )
        }
        rule.waitForIdle()
        rule.onNodeWithText("Active calories today, 565").assertExists()
        rule.onNodeWithText("EXAMPLE DATA").assertDoesNotExist()
        save("activity-calories-565")
    }

    @Test fun settingsOffLight() = settings(on = false, "settings-notify-off")

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 1f)
    fun settingsOnDark() = settings(on = true, "settings-notify-on-dark")

    @Test fun settingsOnLight() = settings(on = true, "settings-notify-on")

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 2f)
    fun settingsOffDarkLarge() = settings(on = false, "settings-notify-off-dark-2")

    private fun today(dark: Boolean, example: Boolean, name: String) {
        dark.let { }
        rule.setContent {
            ShadowScaffold(tab = "Today", onTab = {}) {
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
        }
        rule.waitForIdle()
        val badge = rule.onAllNodes(androidx.compose.ui.test.hasText("EXAMPLE DATA"))
        if (example) assertTrue(badge.fetchSemanticsNodes().isNotEmpty())
        else assertFalse(badge.fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("McDonald's", substring = true).assertExists()
        save(name)
    }

    private fun settings(on: Boolean, name: String) {
        val value = if (on) {
            "io.insulinriver.cairn.test/io.insulinriver.cairn.test.mail.MailNotifyListener"
        } else {
            ""
        }
        Settings.Secure.putString(rule.activity.contentResolver, "enabled_notification_listeners", value)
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
                    page = "mail",
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Instant wake-up").performScrollTo().assertExists()
        rule.onNodeWithTag("mail-notify-status").performScrollTo().assertExists()
        save(name)
    }

    private fun save(name: String) {
        val bitmap = drawDecor(rule.activity)
        val dir = File(moduleDir(), "build/r29-shots")
        dir.mkdirs()
        val png = File(dir, "$name.png")
        png.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(png.path, png.length() > 1000)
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
