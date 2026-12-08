package io.insulinriver.cairn.test.ui.r43

import io.insulinriver.cairn.test.gmail.geminiHeaders
import io.insulinriver.cairn.test.gmail.geminiRequestBody
import io.insulinriver.cairn.test.gmail.hostIsBlockedAddress
import io.insulinriver.cairn.test.gmail.nextLogoUrl
import io.insulinriver.cairn.test.gmail.pickReceiptLogo
import io.insulinriver.cairn.test.shadow.DeterministicReceiptBackend
import io.insulinriver.cairn.test.shadow.LlmReceipt
import io.insulinriver.cairn.test.shadow.OfficialFood
import io.insulinriver.cairn.test.shadow.ReceiptLlmBackend
import io.insulinriver.cairn.test.shadow.ReceiptLlmParser
import io.insulinriver.cairn.test.shadow.alignToCatalog
import io.insulinriver.cairn.test.shadow.carbMatchLabel
import io.insulinriver.cairn.test.shadow.loadItemMap
import io.insulinriver.cairn.test.shadow.loadNutrition
import io.insulinriver.cairn.test.shadow.ParsedReceiptItem
import io.insulinriver.cairn.test.ui.AboutSafetyPage
import io.insulinriver.cairn.test.ui.DebugMode
import io.insulinriver.cairn.test.ui.DebugReceiptPage
import io.insulinriver.cairn.test.ui.PastReceiptsPage
import io.insulinriver.cairn.test.gmail.PastReceiptPreview
import io.insulinriver.cairn.test.gmail.pastReceiptOverride
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp")
class Stage0UniversalParserBacktestTest {
    @get:Rule
    val rule = createComposeRule()

    private val context get() = RuntimeEnvironment.getApplication()

    @Before fun reset() {
        ReceiptLlmParser.resetDefaults()
        DebugMode.setEnabled(context, false)
        pastReceiptOverride = null
    }

    @After fun clear() {
        ReceiptLlmParser.resetDefaults()
        pastReceiptOverride = null
    }

    @Test fun stage0ReportsItemAccuracyAndFallbackPaths() {
        val reader = DeterministicReceiptBackend()
        ReceiptLlmParser.primary = ReceiptLlmBackend { raw ->
            val parsed = reader.parse(raw)
            if (raw.contains("chocfrsty")) parsed.copy(overallConfidence = 0.95) else parsed.copy(overallConfidence = 0.40)
        }
        ReceiptLlmParser.cloud = ReceiptLlmBackend { raw -> reader.parse(raw).copy(overallConfidence = 0.93) }
        val corpus = linkedMapOf<String, List<Gold>>()
        corpus["window.email.txt"] = listOf(Gold("Nettle Soup", 1, 450))
        corpus["pine.email.txt"] = listOf(Gold("Barley Bowl", 1, 750))
        corpus["moss.email.txt"] = listOf(Gold("Lentil Bowl", 1, 500), Gold("Rye Roll", 1, 200))
        corpus["orbit.email.txt"] = listOf(Gold("Comet Tart", 1, 600))
        corpus["lantern.email.txt"] = listOf(Gold("Citrus Cup", 1, 325))
        corpus["copper.photo.txt"] = listOf(Gold("Mint Tea", 2, 300))
        val frosty = "Wendy's\n1 Sm chocfrsty (\$3.09)\nSubtotal \$3.09\n"
        var tp = 0
        var fp = 0
        var fn = 0
        val table = StringBuilder("fixture path expected matched\n")
        corpus.forEach { (file, gold) ->
            val text = File(repoRoot(), "tests/fixtures/stage0-receipts/$file").readText()
            val parsed = ReceiptLlmParser.parse(text)
            val counts = score(gold, parsed)
            tp += counts.first
            fp += counts.second
            fn += counts.third
            table.append("$file ${parsed.path} ${gold.size} ${counts.first}\n")
            assertEquals(file, "cloud", parsed.path)
        }
        val frost = ReceiptLlmParser.parse(frosty)
        val frostGold = listOf(Gold("Small Chocfrsty", 1, 309))
        val frostScore = score(frostGold, frost)
        tp += frostScore.first
        fp += frostScore.second
        fn += frostScore.third
        table.append("wendys-frosty ${frost.path} 1 ${frostScore.first}\n")
        assertEquals("nano", frost.path)
        assertEquals("Small", frost.items.single().size)
        val precision = if (tp + fp == 0) 0.0 else tp.toDouble() / (tp + fp)
        val recall = if (tp + fn == 0) 0.0 else tp.toDouble() / (tp + fn)
        val accuracy = if (tp + fp + fn == 0) 0.0 else tp.toDouble() / (tp + fp + fn)
        table.append("precision=${"%.3f".format(precision)} recall=${"%.3f".format(recall)} accuracy=${"%.3f".format(accuracy)}\n")
        println(table.toString())
        assertTrue(table.toString(), precision >= 0.99 && recall >= 0.99 && accuracy >= 0.99)

        ReceiptLlmParser.primary = ReceiptLlmBackend { throw IllegalStateException("nano down") }
        ReceiptLlmParser.cloud = ReceiptLlmBackend { LlmReceipt(false, "", emptyList(), null, 0.0, "cloud_unconfigured", 0) }
        assertEquals("cloud_unconfigured", ReceiptLlmParser.parse("1 soup 1.00").path)
        ReceiptLlmParser.cloud = ReceiptLlmBackend { throw IllegalStateException("cloud down") }
        assertEquals("nano_failed_cloud_failed", ReceiptLlmParser.parse("1 soup 1.00").path)
    }

    @Test fun frostyUsesVerifiedUkNumbersAndUsSmallCarbs() {
        val nutrition = loadNutrition(asset("nutrition/nutrition.json"), asset("nutrition/manifest.json"))
        val items = loadItemMap(asset("nutrition/item_map.csv"))
        val jr = ParsedReceiptItem("1 Jr. Chocolate Frosty", "Jr. Chocolate Frosty", "Jr.", 1, null, 0.9)
        val small = ParsedReceiptItem("1 Sm chocfrsty", "Small Chocolate Frosty", "Small", 1, 309, 0.9)
        assertEquals("Jr. Chocolate Frosty", alignToCatalog("wendys", jr, items))
        assertFalse(nutrition.containsKey("wendys.uk_jr_chocolate_frosty"))
        assertFalse(nutrition.containsKey("wendys.uk_regular_chocolate_frosty"))
        assertFalse(nutrition.containsKey("wendys.uk_large_chocolate_frosty"))
        assertEquals("Small Chocolate Frosty", alignToCatalog("wendys", small, items))
        val shown = carbMatchLabel("wendys", "Small Chocolate Frosty", nutrition, items)
        assertFalse(shown == "28 g" || shown == "33 g" || shown == "48 g")
        assertFalse(nutrition.containsKey("wendys.us_small_chocolate_frosty"))
        assertEquals("unknown / Count yourself", shown)
    }

    @Test fun cloudRequestKeepsTheKeyOutOfTheUrl() {
        val secret = "test-key-not-real"
        val body = geminiRequestBody("receipt text only")
        val headers = geminiHeaders(secret)
        assertFalse(body.contains(secret))
        assertFalse(io.insulinriver.cairn.test.gmail.GEMINI_GENERATE_URL.contains(secret))
        assertFalse(io.insulinriver.cairn.test.gmail.GEMINI_GENERATE_URL.contains("key="))
        assertEquals(secret, headers["x-goog-api-key"])
    }

    @Test fun logoFollowsSafeHttpsAndReadsAHeaderBanner() {
        assertTrue(hostIsBlockedAddress("10.1.2.3"))
        assertTrue(hostIsBlockedAddress("127.0.0.1"))
        assertNull(nextLogoUrl("https://cdn.cloudfront.net/a.png", "http://cdn.cloudfront.net/b.png"))
        assertNull(nextLogoUrl("https://cdn.cloudfront.net/a.png", "https://10.0.0.8/b.png"))
        assertEquals(
            "https://images.cloudfront.net/logo.png",
            nextLogoUrl("https://mail.example/r", "https://images.cloudfront.net/logo.png"),
        )
        val html = """<html><body><img src="https://d111.cloudfront.net/wendys-header.jpg" alt="Digital Order Receipt" width="640" height="120"></body></html>"""
        val picked = pickReceiptLogo("Wendy's <a@notifications.wendys.com>", html)
        assertEquals("https://d111.cloudfront.net/wendys-header.jpg", picked?.src)
        val css = """<html><body style="background-image:url(https://cdn.wendys.com/mark.png)"><p>EXAMPLE</p></body></html>"""
        val cssPicked = pickReceiptLogo("Wendy's <a@notifications.wendys.com>", css)
        assertEquals("https://cdn.wendys.com/mark.png", cssPicked?.src)
    }

    @Test fun debugModeHidesThePastReceiptToolUntilItIsOn() {
        rule.setContent { AboutSafetyPage(onBack = {}, onPastReceipts = {}) }
        rule.onNodeWithText("Test past receipts").assertDoesNotExist()
        rule.onNodeWithTag("debug-mode").performClick()
        rule.onNodeWithText("Test past receipts").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Gemini API key").performScrollTo().assertIsDisplayed()
    }

    @Test fun pastReceiptInspectionShowsPathAndCarbMatch() {
        DebugMode.setEnabled(context, true)
        pastReceiptOverride = {
            listOf(
                PastReceiptPreview(
                    "frost-1",
                    "Wendy's <a@notifications.wendys.com>",
                    "Digital Order Receipt",
                    "Wendy's\n1 Jr. Chocolate Frosty 2.00\nSubtotal 2.00\n",
                    """<html><body><img src="https://cdn.wendys.com/logo.png" alt="Wendy's logo" width="80"></body></html>""",
                ),
            )
        }
        ReceiptLlmParser.primary = ReceiptLlmBackend { raw ->
            DeterministicReceiptBackend().parse(raw).copy(overallConfidence = 0.96)
        }
        rule.setContent {
            var showDebug by remember { mutableStateOf(false) }
            if (showDebug) DebugReceiptPage() else PastReceiptsPage(onBack = {}, onInspected = { showDebug = true })
        }
        rule.onNodeWithText("Load recent receipts").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("path=nano", substring = true).assertDoesNotExist()
        rule.onNodeWithText("28 g", substring = true).assertDoesNotExist()
        rule.onNodeWithTag("past-frost-1").performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("Total carbs:", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(0, rule.onAllNodesWithText("28 g", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("33 g", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("48 g", substring = true).fetchSemanticsNodes().size)
        rule.onNodeWithText("Total carbs:", substring = true).assertIsDisplayed()
        rule.onNodeWithText("nano", substring = true).assertDoesNotExist()
        rule.onNodeWithText("https://cdn.wendys.com/logo.png", substring = true).assertDoesNotExist()
    }

    private fun score(gold: List<Gold>, parsed: LlmReceipt): Triple<Int, Int, Int> {
        val expected = gold.map { it.name.lowercase() to it.qty }.toMutableList()
        var matched = 0
        var extra = 0
        parsed.items.forEach { item ->
            val key = item.normalizedName.lowercase() to item.quantity
            if (expected.remove(key)) matched += 1 else extra += 1
        }
        return Triple(matched, extra, expected.size)
    }

    private fun repoRoot(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null && !File(dir, "android/app/build.gradle.kts").isFile) dir = dir.parentFile
        return dir ?: error("repo root not found")
    }

    private fun asset(name: String): String = context.assets.open(name).bufferedReader().use { it.readText() }

    private data class Gold(val name: String, val qty: Int, val cents: Int?)
}
