package io.insulinriver.cairn.test.ui.r29

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import io.insulinriver.cairn.test.ui.PrivacyScreen
import io.insulinriver.cairn.test.ui.ShadowScaffold
import io.insulinriver.cairn.test.ui.r25.drawDecor
import io.insulinriver.cairn.test.ui.r25.hex
import io.insulinriver.cairn.test.ui.r25.near
import io.insulinriver.cairn.test.ui.r26.sampleGlyphOnCard
import io.insulinriver.cairn.test.ui.r26.visibleTexts
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Settings notification-access row. No Gmail sign-in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 1f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R29MailNotifySettingsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun clock() {
        rule.mainClock.autoAdvance = true
    }

    @Test fun accessOffShowsTheOffSentence() {
        stubAccess(false)
        show()
        rule.onNodeWithTag("mail-notify-status").performScrollTo().assertTextEquals(WAKE)
        rule.onNodeWithTag("mail-notify-settings").performScrollTo()
        assertEquals("Turn on Notification access", description("mail-notify-settings"))
        val role = rule.onNodeWithTag("mail-notify-settings").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role)
        assertEquals(Role.Button, role)
        val density = rule.activity.resources.displayMetrics.density
        val height = rule.onNodeWithTag("mail-notify-settings").fetchSemanticsNode().boundsInRoot.height
        assertTrue("button height $height", height >= 48f * density - 1f)
        assertNoPackageName()
    }

    @Test fun accessOnShowsTheOnSentence() {
        stubAccess(true)
        show()
        rule.onNodeWithTag("mail-notify-status").performScrollTo().assertTextEquals(WAKE)
        rule.onNodeWithTag("mail-notify-settings").performScrollTo()
        assertEquals("Notification access settings", description("mail-notify-settings"))
        assertNoPackageName()
    }

    @Test fun lightTextFitsAndClearsContrast() = fitAndContrast(dark = false)

    @Test
    @Config(qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 2f)
    fun largeLightTextFitsAndClearsContrast() = fitAndContrast(dark = false)

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 1f)
    fun nightTextFitsAndClearsContrast() = fitAndContrast(dark = true)

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 2f)
    fun largeNightTextFitsAndClearsContrast() = fitAndContrast(dark = true)

    private fun fitAndContrast(dark: Boolean) {
        stubAccess(false)
        rule.setContent {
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
        rule.waitForIdle()
        rule.onNodeWithText("Instant wake-up", useUnmergedTree = true).performScrollTo()
        val bitmap = drawDecor(rule.activity)
        val screen = androidx.compose.ui.geometry.Rect(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
        var status = rule.onNodeWithText("Instant wake-up", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        var button = rule.onNodeWithText("Automatic checks", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        for (step in 0 until 12) {
            val bothPlaced = status.height > 1f && button.height > 1f
            val bothInside = bothPlaced &&
                status.top >= -1f && status.bottom <= screen.bottom + 1f &&
                button.top >= -1f && button.bottom <= screen.bottom + 1f &&
                status.left >= -1f && status.right <= screen.right + 1f &&
                button.left >= -1f && button.right <= screen.right + 1f
            if (bothInside) break
            rule.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 240f) }
            rule.waitForIdle()
            status = rule.onNodeWithText("Instant wake-up", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            button = rule.onNodeWithText("Automatic checks", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        }
        assertTrue("status $status button $button screen $screen", status.height > 1f && button.height > 1f)
        listOf("status" to status, "button" to button).forEach { (name, bounds) ->
            assertTrue(
                "$name $bounds outside $screen",
                bounds.left >= screen.left - 1f && bounds.right <= screen.right + 1f &&
                    bounds.top >= screen.top - 1f && bounds.bottom <= screen.bottom + 1f,
            )
        }
        val overlap = status.intersect(button)
        assertTrue("$status overlaps $button", overlap.isEmpty || overlap.width <= 1f || overlap.height <= 1f)
        val shot = drawDecor(rule.activity)
        val ink = LongboardColors.PaleSky
        val paper = LongboardColors.Dusk
        val sample = sampleGlyphOnCard(shot, status, ink, paper)
        assertTrue(
            "status $status glyph ${hex(sample.glyph)} on ${hex(sample.card)} is ${"%.2f".format(sample.ratio)}:1",
            sample.foundGlyph && sample.ratio >= 4.5,
        )
        assertTrue("status ink ${hex(sample.glyph)} is not boardInk", near(sample.glyph, ink, tolerance = 48))
        val buttonSample = sampleGlyphOnCard(shot, button, ink, paper)
        assertTrue(
            "button $button glyph ${hex(buttonSample.glyph)} on ${hex(buttonSample.card)} is ${"%.2f".format(buttonSample.ratio)}:1",
            buttonSample.foundGlyph && buttonSample.ratio >= 4.5,
        )
    }

    private fun show() {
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
    }

    private fun stubAccess(on: Boolean) {
        val value = if (on) {
            "io.insulinriver.cairn.test/io.insulinriver.cairn.test.mail.MailNotifyListener"
        } else {
            ""
        }
        Settings.Secure.putString(rule.activity.contentResolver, "enabled_notification_listeners", value)
    }

    private fun description(tag: String): String {
        val lines = rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
        return lines?.joinToString(" ").orEmpty()
    }

    private fun assertNoPackageName() {
        val joined = visibleTexts(rule).joinToString("\n")
        assertFalse(joined, joined.contains("com.google.android.gm"))
        assertFalse(joined, joined.contains("com.android.vending"))
        assertFalse(joined, joined.contains("com.microsoft"))
    }

    private companion object {
        const val WAKE = "Wake on Gmail notification"
    }
}
