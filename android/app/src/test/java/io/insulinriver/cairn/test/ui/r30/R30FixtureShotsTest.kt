package io.insulinriver.cairn.test.ui.r30

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.insulinriver.cairn.test.gmail.PullReport
import io.insulinriver.cairn.test.mail.recordPull
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.ui.PrivacyScreen
import io.insulinriver.cairn.test.ui.ShadowScaffold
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

/** EXAMPLE shots for the r30 PR. Written under build/r30-shots, not into the repo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 1f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R30FixtureShotsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun clock() {
        rule.mainClock.autoAdvance = true
        File(rule.activity.applicationContext.filesDir, "cairn/mail-log.txt").delete()
    }

    @Test fun liveTodayDarkFoodCard() {
        rule.setContent {
            ShadowScaffold(tab = "Today", onTab = {}) {
                TodayScreen(
                    rows = listOf(foodRow()),
                    message = null,
                    onOpen = {},
                    onDismiss = {},
                    onClearAll = {},
                    onCheckMail = {},
                    example = false,
                    onWeekly = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("McDonald's", substring = true).assertExists()
        rule.onNodeWithText("Was this order yours?").assertExists()
        rule.onNodeWithText("EXAMPLE DATA").assertDoesNotExist()
        rule.onNodeWithText("I couldn't read this receipt. Count it in AAPS yourself.").assertDoesNotExist()
        save("today-live-dark")
    }

    @Test fun settingsMailLogDarkExpanded() {
        recordPull(
            rule.activity.applicationContext,
            "readonly",
            PullReport(emptyList(), emptyList(), 0, 2, http = 200, nonFoodSkipped = 2),
        )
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
                    page = "maillog",
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("mail-log-toggle").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("mail-log-details").performScrollTo()
        rule.waitForIdle()
        val stored = File(rule.activity.applicationContext.filesDir, "cairn/mail-log.txt").readText()
        assertTrue(stored.lineSequence().any { it == "skipped 2 non-food emails" })
        assertFalse(stored.contains("@"))
        rule.onNodeWithText("skipped 2 non-food emails", substring = true).assertExists()
        rule.onNodeWithTag("mail-log-status").assertTextEquals("Checked 2 emails, no food receipts.")
        save("settings-mail-log-dark")
    }

    private fun save(name: String) {
        val bitmap = drawDecor(rule.activity)
        val dir = File(moduleDir(), "build/r30-shots")
        dir.mkdirs()
        val png = File(dir, "$name.png")
        png.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(png.path, png.length() > 1000)
    }

    private fun foodRow() = DecisionRow(
        id = "live-1",
        recordedAt = "2026-11-28T17:00:00Z",
        messageId = "live-1",
        outcome = "ASK",
        shownAs = "ASK",
        rule = "multiple_of_one_main",
        reason = "EXAMPLE",
        question = "Was this order yours?",
        answer = null,
        grams = null,
        sources = "",
        handoff = "open",
        detail = """{"from":"orders@mcdonalds.example","dateUtc":"2026-11-28T17:00:00Z","body":"EXAMPLE order","proposedAt":1,"usual":""}""",
    )
}
