package io.insulinriver.cairn.test.ui.r28

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import io.insulinriver.cairn.test.gmail.mailLogLine
import io.insulinriver.cairn.test.ui.MailLogBlock
import io.insulinriver.cairn.test.ui.PrivacyScreen
import io.insulinriver.cairn.test.ui.ShadowScaffold
import io.insulinriver.cairn.test.ui.mailStatusLine
import io.insulinriver.cairn.test.ui.r25.drawDecor
import io.insulinriver.cairn.test.ui.r25.hex
import io.insulinriver.cairn.test.ui.r25.near
import io.insulinriver.cairn.test.ui.r26.sampleGlyphOnCard
import io.insulinriver.cairn.test.ui.r26.visibleTexts
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import io.insulinriver.cairn.test.ui.theme.boardPaper
import io.insulinriver.cairn.test.ui.theme.longboardDark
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
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.TimeZone

/** Settings mail log. EXAMPLE lines only. No Gmail sign-in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 1f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R28MailLogUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val zone: ZoneId = ZoneId.of("America/Denver")

    @Before fun reset() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/Denver"))
        rule.mainClock.autoAdvance = true
        logFile().delete()
    }

    @Test fun collapsedShowsStatusAndHidesRawLines() {
        val stored = okLine()
        seed(stored)
        showBlock()
        val expected = mailStatusLine(stored, zone, Instant.now())
        rule.onNodeWithTag("mail-log-status").assertTextEquals(expected)
        rule.onNodeWithTag("mail-log-toggle").assertTextEquals("Show details")
        rule.onNodeWithTag("mail-log-details").assertDoesNotExist()
        rule.onNodeWithTag("mail-log-copy").assertDoesNotExist()
        val visible = visibleTexts(rule).joinToString("\n")
        assertFalse(visible, visible.contains("auth="))
        assertFalse(visible, visible.contains("code="))
        val role = rule.onNodeWithTag("mail-log-toggle").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role)
        assertEquals(Role.Button, role)
        val density = rule.activity.resources.displayMetrics.density
        val height = rule.onNodeWithTag("mail-log-toggle").fetchSemanticsNode().boundsInRoot.height
        assertTrue("toggle height $height", height >= 48f * density - 1f)
    }

    @Test fun toggleRevealsRawLinesAndCopy() {
        val stored = okLine() + "\n" + unreachableLine()
        seed(stored)
        showBlock()
        rule.onNodeWithTag("mail-log-toggle").performClick()
        rule.onNodeWithTag("mail-log-toggle").assertTextEquals("Hide details")
        rule.onNodeWithTag("mail-log-details").assertTextEquals(stored)
        rule.onNodeWithTag("mail-log-copy").assertTextEquals("Copy mail log")
    }

    @Test fun emptyLogHasNoToggle() {
        showBlock()
        rule.onNodeWithTag("mail-log-status").assertTextEquals("No mail checks yet.")
        rule.onNodeWithTag("mail-log-toggle").assertDoesNotExist()
        rule.onNodeWithTag("mail-log-details").assertDoesNotExist()
        rule.onNodeWithTag("mail-log-copy").assertDoesNotExist()
    }

    @Test fun privacyScreenShowsTheSameStatus() {
        val stored = okLine()
        seed(stored)
        val expected = mailStatusLine(stored, zone, Instant.now())
        rule.setContent {
            ShadowScaffold(tab = "Settings", onTab = {}) {
                privacy()
            }
        }
        rule.onNodeWithTag("mail-log-status").performScrollTo().assertTextEquals(expected)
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
        val stored = okLine()
        seed(stored)
        showBlock()
        val status = rule.onNodeWithTag("mail-log-status").fetchSemanticsNode().boundsInRoot
        val toggle = rule.onNodeWithTag("mail-log-toggle").fetchSemanticsNode().boundsInRoot
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        listOf("status" to status, "toggle" to toggle).forEach { (name, bounds) ->
            assertTrue(
                "$name $bounds outside $root",
                bounds.left >= root.left - 1f && bounds.right <= root.right + 1f &&
                    bounds.top >= root.top - 1f && bounds.bottom <= root.bottom + 1f,
            )
        }
        val overlap = status.intersect(toggle)
        assertTrue("$status overlaps $toggle", overlap.isEmpty || overlap.width <= 1f || overlap.height <= 1f)
        val bitmap = drawDecor(rule.activity)
        val ink = if (dark) LongboardColors.PaleSky else LongboardColors.NightIndigo
        val paper = if (dark) LongboardColors.NightIndigo else LongboardColors.Paper
        val sample = sampleGlyphOnCard(bitmap, status, ink, paper)
        assertTrue("status glyph ${hex(sample.glyph)} on ${hex(sample.card)} is ${"%.2f".format(sample.ratio)}:1", sample.foundGlyph && sample.ratio >= 4.5)
        assertTrue("status ink ${hex(sample.glyph)} is not boardInk", near(sample.glyph, ink, tolerance = 48))
        assertTrue("page ${hex(sample.card)}", near(sample.card, paper, tolerance = 24))
    }

    private fun showBlock() {
        rule.setContent {
            Box(Modifier.fillMaxSize().background(boardPaper()).padding(16.dp)) {
                MailLogBlock(onDark = longboardDark())
            }
        }
        rule.waitForIdle()
    }

    @Composable
    private fun privacy() {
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

    private fun seed(text: String) {
        val file = logFile()
        file.parentFile?.mkdirs()
        file.writeText(text)
    }

    private fun logFile(): File = File(rule.activity.applicationContext.filesDir, "cairn/mail-log.txt")

    private fun okLine(): String = mailLogLine(
        at = Instant.now().toString(),
        auth = "token-readonly",
        http = 200,
        problem = null,
        exceptionClass = null,
        remoteStatus = null,
        remoteReason = null,
        code = "ok",
    )

    private fun unreachableLine(): String = mailLogLine(
        at = Instant.now().minusSeconds(60).toString(),
        auth = "token-readonly",
        http = null,
        problem = "unreachable",
        exceptionClass = null,
        remoteStatus = null,
        remoteReason = null,
        code = "mail-unreachable",
    )
}
