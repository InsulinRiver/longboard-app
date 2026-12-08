package io.insulinriver.cairn.test.ui.r38

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.gmail.LogoCache
import io.insulinriver.cairn.test.gmail.pickReceiptLogo
import io.insulinriver.cairn.test.gmail.runLogoBackfill
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.UsualRow
import io.insulinriver.cairn.test.shadow.chainOf
import io.insulinriver.cairn.test.ui.MealScreen
import io.insulinriver.cairn.test.ui.TodayScreen
import io.insulinriver.cairn.test.ui.UsualScreen
import io.insulinriver.cairn.test.ui.WhyScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Synthetic EXAMPLE HTML only. No network and no real mail. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class R38ReceiptLogoTest {
    @get:Rule
    val rule = createComposeRule()

    @Test fun wendysCdnLogoIsKeptWhenTheAltNamesTheChain() {
        val html = """<html><body><img src="https://images.cdn.example/assets/aaa.jpg" alt="Wendy's" width="600"><p>EXAMPLE</p></body></html>"""
        val picked = pickReceiptLogo("Wendy's Order <mywendys@notifications.wendys.com>", html)
        assertEquals("https://images.cdn.example/assets/aaa.jpg", picked?.src)
    }

    @Test fun tacoBellCdnLogoAndChainKey() {
        assertEquals("taco_bell", chainOf("Taco Bell <receipts@tacobell.com>"))
        assertEquals("taco_bell", chainOf("orders@taco-bell.example"))
        val html = """<html><body><img src="https://images.cdn.example/tb.jpg" alt="Taco Bell" width="80"><p>EXAMPLE</p></body></html>"""
        val picked = pickReceiptLogo("Taco Bell <receipts@tacobell.com>", html)
        assertEquals("https://images.cdn.example/tb.jpg", picked?.src)
    }

    @Test fun bundledMcdonaldsTestHtmlStillPicksTheNewsletterMark() {
        val html = fixture("src/main/assets/testmail/mcdonalds-mobile-order-test.redacted.html")
        val picked = pickReceiptLogo("McDonald's <orders@mcdonalds.example>", html)
        assertEquals("https://example.invalid/example-mark.png", picked?.src)
    }

    @Test fun unknownForeignCdnTinyAndTrackerStayOut() {
        val foreign = """<html><body><img src="https://images.cdn.example/logo.jpg" alt="logo" width="80"></body></html>"""
        assertNull(pickReceiptLogo("Cafe <orders@other.example>", foreign))
        val tiny = """<html><body><img src="https://www.mcdonalds.example/p.gif" alt="logo" width="1" height="1"></body></html>"""
        assertNull(pickReceiptLogo("orders@mcdonalds.example", tiny))
        val tracker = """<html><body><img src="https://pixel.doubleclick.net/logo.png" alt="McDonald's" width="80"></body></html>"""
        assertNull(pickReceiptLogo("orders@mcdonalds.example", tracker))
    }

    @Test fun compactLabeledLogoBeatsAWideBanner() {
        val html = """<html><body>
            <img src="https://images.cdn.example/hero.jpg" alt="Wendy's" width="600">
            <img src="https://images.cdn.example/mark.jpg" alt="Wendy's logo" width="80">
            </body></html>"""
        val picked = pickReceiptLogo("Wendy's <a@notifications.wendys.com>", html)
        assertEquals("https://images.cdn.example/mark.jpg", picked?.src)
    }

    @Test fun cacheWritesMessageAndChainAndReadsLegacyCacheDir() {
        val app = RuntimeEnvironment.getApplication()
        val legacy = LogoCache(app.cacheDir)
        legacy.remember("old-id", "https://example.test/a.png", PNG)
        val durable = LogoCache.open(app)
        assertTrue(durable.read("old-id")!!.isNotEmpty())
        durable.remember("msg-1", "https://example.test/b.png", PNG, "taco_bell")
        assertTrue(durable.read("msg-1")!!.isNotEmpty())
        assertTrue(durable.readByChain("taco_bell")!!.isNotEmpty())
        assertTrue(File(app.filesDir, "receipt-logos").isDirectory)
    }

    @Test fun backfillCapsAtFiveSkipsCachedAndRemembersMisses() {
        val dir = File(RuntimeEnvironment.getApplication().cacheDir, "r38-backfill").apply { mkdirs() }
        val cache = LogoCache(dir)
        cache.remember("cached", "src", PNG)
        val loaded = mutableListOf<String>()
        val ids = listOf("cached", "a", "b", "c", "d", "e")
        val gets = runLogoBackfill(cache, ids) { id ->
            loaded += id
            false
        }
        assertEquals(5, gets)
        assertEquals(listOf("a", "b", "c", "d", "e"), loaded)
        val again = runLogoBackfill(cache, ids) { id ->
            loaded += id
            false
        }
        assertEquals(0, again)
    }

    @Test fun rowsShowTheMarkAndRereadWhenRefreshChanges() {
        val app = RuntimeEnvironment.getApplication()
        LogoCache.open(app).remember("wendys-1", "https://example.test/w.png", PNG, "wendys")
        val row = row("wendys-1", """{"from":"Wendy's <a@notifications.wendys.com>"}""")
        val fresh = row("fresh-1", """{"from":"Starbucks <a@starbucks.example>"}""")
        var screen by mutableIntStateOf(0)
        var refresh by mutableIntStateOf(0)
        rule.setContent {
            when (screen) {
                0 -> TodayScreen(listOf(row), null, {}, {}, {}, {}, onWeekly = {})
                1 -> WhyScreen(listOf(row))
                2 -> UsualScreen(listOf(UsualRow("usual-1", "Lunch", "wendys", "sig", "2026-11-29T00:00:00Z"))) {}
                else -> MealScreen(fresh, emptyList(), emptyList(), {}, {}, {}, {}, logoRefresh = refresh)
            }
        }
        rule.onNodeWithContentDescription("Wendy's mark").assertIsDisplayed()
        screen = 1
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Wendy's mark").assertIsDisplayed()
        screen = 2
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Wendy's mark").assertIsDisplayed()
        screen = 3
        rule.waitForIdle()
        rule.onNodeWithText("Starbucks").assertIsDisplayed()
        LogoCache.open(app).remember("fresh-1", "https://example.test/f.png", PNG, "starbucks")
        refresh = 1
        rule.waitForIdle()
        rule.onNodeWithText("Starbucks").assertDoesNotExist()
        rule.onNodeWithContentDescription("Starbucks mark").assertIsDisplayed()
    }

    private fun row(id: String, detail: String) = DecisionRow(
        id = id,
        recordedAt = "2026-11-29T12:00:00Z",
        messageId = id,
        outcome = "ASK",
        shownAs = "ASK",
        rule = "mixed_mains",
        reason = "EXAMPLE",
        question = "Was this yours?",
        answer = null,
        grams = null,
        sources = "",
        handoff = "ask",
        detail = detail,
    )

    private fun fixture(path: String): String {
        val file = listOf(File(path), File("app/$path")).first { it.isFile }
        return file.readText()
    }

    private companion object {
        val PNG = java.util.Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==",
        )
    }
}
