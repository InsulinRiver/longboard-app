package io.insulinriver.cairn.test.ui.r28

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.insulinriver.cairn.test.gmail.mailLogLine
import io.insulinriver.cairn.test.ui.PrivacyScreen
import io.insulinriver.cairn.test.ui.ShadowScaffold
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
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.TimeZone

/** EXAMPLE Settings shots for the mail status line. Written under build/r28-shots, not the repo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 1f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R28MailLogShotsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val zone: ZoneId = ZoneId.of("America/Denver")

    @Before fun zone() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/Denver"))
        rule.mainClock.autoAdvance = true
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 1f)
    fun darkCollapsedAllGood() = shot("settings-dark-ok-collapsed", ok = true, open = false)

    @Test fun lightCollapsedAllGood() = shot("settings-light-ok-collapsed", ok = true, open = false)

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 1f)
    fun darkCollapsedUnreachable() = shot("settings-dark-unreachable-collapsed", ok = false, open = false)

    @Test fun lightCollapsedUnreachable() = shot("settings-light-unreachable-collapsed", ok = false, open = false)

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 1f)
    fun darkExpanded() = shot("settings-dark-expanded", ok = true, open = true)

    @Test fun lightExpanded() = shot("settings-light-expanded", ok = true, open = true)

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 2f)
    fun darkCollapsedAllGoodLarge() = shot("settings-dark-ok-collapsed-2x", ok = true, open = false)

    private fun shot(name: String, ok: Boolean, open: Boolean) {
        val today = ZonedDateTime.now(zone).toLocalDate()
        val at305 = today.atTime(LocalTime.of(15, 5)).atZone(zone).toInstant().toString()
        val at210 = today.atTime(LocalTime.of(14, 10)).atZone(zone).toInstant().toString()
        val lines = if (ok) {
            listOf(example(at210, "mail-unreachable", null), example(at305, "ok", 200))
        } else {
            listOf(example(at210, "mail-unreachable", null))
        }
        val file = File(rule.activity.applicationContext.filesDir, "cairn/mail-log.txt")
        file.parentFile?.mkdirs()
        file.writeText(lines.joinToString("\n"))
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
        dispatchStatusBar(rule.activity, (24 * rule.activity.resources.displayMetrics.density).toInt())
        rule.waitForIdle()
        val expected = if (ok) "Mail checked 3:05 PM \u00B7 all good" else "Couldn't reach Gmail at 2:10 PM"
        rule.onNodeWithTag("mail-log-status").performScrollTo().assertTextEquals(expected)
        if (open) {
            rule.onNodeWithTag("mail-log-toggle").performScrollTo().performClick()
            rule.onNodeWithTag("mail-log-copy").performScrollTo().assertTextEquals("Copy mail log")
        }
        rule.waitForIdle()
        val bitmap = drawDecor(rule.activity)
        val dir = File(moduleDir(), "build/r28-shots")
        dir.mkdirs()
        val png = File(dir, "$name.png")
        png.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(png.path, png.length() > 1000)
    }

    private fun example(at: String, code: String, http: Int?): String = mailLogLine(
        at = at,
        auth = "token-readonly",
        http = http,
        problem = if (code == "mail-unreachable") "unreachable" else null,
        exceptionClass = null,
        remoteStatus = null,
        remoteReason = null,
        code = code,
    )
}
