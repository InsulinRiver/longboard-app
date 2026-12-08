package io.insulinriver.cairn.test.ui.r69

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.insulinriver.cairn.test.gmail.LogoCache
import io.insulinriver.cairn.test.gmail.PastReceiptInspection
import io.insulinriver.cairn.test.gmail.PastReceiptItemView
import io.insulinriver.cairn.test.gmail.fetchAndCacheLogo
import io.insulinriver.cairn.test.gmail.logoBytesForTest
import io.insulinriver.cairn.test.gmail.pickReceiptLogo
import io.insulinriver.cairn.test.shadow.CatalogKey1
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.Key1Answer
import io.insulinriver.cairn.test.shadow.Key1Status
import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.shadow.installAbbrevCsv
import io.insulinriver.cairn.test.shadow.interpretReceipt
import io.insulinriver.cairn.test.shadow.parseOfficialCatalog
import io.insulinriver.cairn.test.store.ShadowBook
import io.insulinriver.cairn.test.ui.DebugReceiptHold
import io.insulinriver.cairn.test.ui.DebugReceiptPage
import io.insulinriver.cairn.test.ui.ReceiptMark
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.TimeZone
import androidx.compose.ui.test.SemanticsMatcher

/**
 * Fictional clock text on the debug card: Thu Jan 1, 12:00 PM.
 * The after shot runs the real picker, transport, cache, and debug card.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h1800dp-night-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Vc69DebugShotsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var previousZone: TimeZone? = null

    @Before fun denver() {
        previousZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/Denver"))
        logoBytesForTest = null
        File(rule.activity.filesDir, "receipt-logos").deleteRecursively()
        File(rule.activity.cacheDir, "receipt-logos").deleteRecursively()
    }

    @After fun restore() {
        logoBytesForTest = null
        previousZone?.let { TimeZone.setDefault(it) }
    }

    @Test fun plainTextCardStillSaysCountYourself() {
        DebugReceiptHold.show(
            PastReceiptInspection(
                title = "Wendy's",
                logo = "",
                path = "nano",
                confidence = "0.90",
                lines = emptyList(),
                whenText = "Thu Jan 1, 12:00 PM",
                items = listOf(
                    PastReceiptItemView("Example Patty", 1, null, "Example Patty"),
                    PastReceiptItemView("No sauce", 1, null, "No sauce"),
                    PastReceiptItemView("Sample Side", 1, null, "Sample Side"),
                ),
            ),
        )
        rule.setContent { DebugReceiptPage() }
        rule.onNodeWithText("No sauce").assertIsDisplayed()
        rule.onNodeWithText("Total carbs: Count yourself").assertIsDisplayed()
    }

    @Test fun productionCardShowsTheReceiptLogoAndNames() {
        val root = repoRoot()
        installAbbrevCsv(File(root, "android/app/src/main/assets/nutrition/abbrev_tokens.csv").readText())
        val catalog = parseOfficialCatalog(
            File(root, "android/app/src/main/assets/nutrition/official/catalog.json").readText(),
        )
        val body = File(root, "android/app/src/test/resources/receipts/example-2099-04-01/scrubbed.txt").readText()
        val html = File(root, "android/app/src/test/resources/receipts/example-2099-04-01/synthetic-html.html").readText()
        val from = "\"Wendy's Order\" <mywendys@notifications.wendys.com>"
        val picked = pickReceiptLogo(from, html)
        assertNotNull(picked)
        assertEquals("https://cdn.example.test/example-mark.png", picked!!.src)
        val header = wideJpeg()
        var calls = 0
        logoBytesForTest = { url ->
            calls += 1
            if ('?' in url) null else header
        }
        val cache = LogoCache.open(rule.activity)
        val label = fetchAndCacheLogo(cache, "example-2099-04-01", from, html)
        assertEquals(1, calls)
        assertNotNull(label)
        assertFalse(label!!.contains("?"))
        assertTrue(cache.read("example-2099-04-01")!!.isNotEmpty())
        val receipt = Receipt("example-2099-04-01", from, "2099-04-01T19:00:00Z", body, html)
        val echo = CatalogKey1 { _, candidates ->
            val id = candidates.firstOrNull()?.id
            if (id == null) Key1Answer(Key1Status.NONE, null) else Key1Answer(Key1Status.CANDIDATE, id)
        }
        val assessed = interpretReceipt(receipt, emptyMap(), emptyMap(), emptyMap(), catalog = catalog, key1 = echo)
        assertTrue(assessed.lines.filter { it.parent == null }.all { it.carbsG == null })
        val row = ShadowBook.decisionRow(receipt, assessed, java.time.Instant.parse(receipt.dateUtc), null)
        DebugReceiptHold.show(
            PastReceiptInspection(
                title = "Wendy's",
                logo = label,
                path = "rules",
                confidence = "rules",
                lines = emptyList(),
                whenText = "Thu Jan 1, 12:00 PM",
                items = emptyList(),
                decision = row,
                mealLines = assessed.lines,
                assessed = assessed,
                rawBody = body,
                key1Status = "agree",
            ),
        )
        rule.setContent { DebugReceiptPage() }
        rule.onNodeWithText("Total carbs: Count yourself").assertIsDisplayed()
        rule.onNodeWithText("157 g").assertDoesNotExist()
        rule.onNodeWithText("Open AAPS?").assertDoesNotExist()
        rule.onNodeWithText("Save this meal").assertDoesNotExist()
        rule.onNodeWithTag("receipt-banner").assertIsDisplayed()
        rule.onNodeWithTag("receipt-house").assertDoesNotExist()
        rule.onNode(wendyImage()).assertIsDisplayed()
        rule.onNodeWithText("Raw lines").assertIsDisplayed().performClick()
    }

    @Test fun mealCardWithoutALogoKeepsTheHouseIcon() {
        val root = repoRoot()
        installAbbrevCsv(File(root, "android/app/src/main/assets/nutrition/abbrev_tokens.csv").readText())
        val catalog = parseOfficialCatalog(
            File(root, "android/app/src/main/assets/nutrition/official/catalog.json").readText(),
        )
        val body = File(root, "android/app/src/test/resources/receipts/example-2099-04-01/scrubbed.txt").readText()
        val receipt = Receipt(
            "example-no-logo",
            "\"Example Cafe\" <orders@wendys.example>",
            "2099-04-01T19:00:00Z",
            body,
            "<html><body><p>no logo</p></body></html>",
        )
        val echo = CatalogKey1 { _, candidates ->
            val id = candidates.firstOrNull()?.id
            if (id == null) Key1Answer(Key1Status.NONE, null) else Key1Answer(Key1Status.CANDIDATE, id)
        }
        val assessed = interpretReceipt(receipt, emptyMap(), emptyMap(), emptyMap(), catalog = catalog, key1 = echo)
        val row = ShadowBook.decisionRow(receipt, assessed, java.time.Instant.parse(receipt.dateUtc), null)
        DebugReceiptHold.show(
            PastReceiptInspection(
                title = "Wendy's",
                logo = "",
                path = "rules",
                confidence = "rules",
                lines = emptyList(),
                whenText = "",
                items = emptyList(),
                decision = row,
                mealLines = assessed.lines,
                assessed = assessed,
                rawBody = body,
                key1Status = "agree",
            ),
        )
        rule.setContent { DebugReceiptPage() }
        rule.onNodeWithTag("receipt-house").assertIsDisplayed()
        rule.onNodeWithTag("receipt-banner").assertDoesNotExist()
        rule.onNodeWithText("Total carbs: Count yourself").assertIsDisplayed()
        rule.onNodeWithText("157 g").assertDoesNotExist()
    }

    @Test fun bannerAndSquareUseDifferentSlots() {
        val cache = LogoCache.open(rule.activity)
        cache.remember("banner-id", "https://example.test/banner.jpg", wideJpeg(), null)
        cache.remember("square-id", "https://example.test/square.png", png(), null)
        val banner = row("banner-id")
        val square = row("square-id")
        var which by mutableIntStateOf(0)
        rule.setContent {
            if (which == 0) {
                ReceiptMark(banner, 1, 72.dp, showName = true)
            } else if (which == 1) {
                ReceiptMark(square, 1, 72.dp, showName = true)
            } else {
                ReceiptMark(banner, 1, 48.dp, showName = false)
            }
        }
        rule.onNodeWithTag("receipt-banner").assertIsDisplayed()
        rule.onNode(wendyImage()).assertIsDisplayed()
        rule.onNodeWithTag("receipt-house").assertDoesNotExist()
        which = 1
        rule.waitForIdle()
        rule.onNodeWithTag("receipt-mark").assertIsDisplayed()
        rule.onNodeWithTag("receipt-banner").assertDoesNotExist()
        rule.onNodeWithTag("receipt-house").assertDoesNotExist()
        which = 2
        rule.waitForIdle()
        rule.onNodeWithTag("receipt-house").assertIsDisplayed()
        rule.onNodeWithTag("receipt-banner").assertDoesNotExist()
    }

    private fun wendyImage() = SemanticsMatcher("Wendy's mark image") { node ->
        val desc = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        val role = node.config.getOrNull(SemanticsProperties.Role)
        desc.any { it == "Wendy's mark" } && role == Role.Image
    }

    private fun row(id: String) = DecisionRow(
        id = id,
        recordedAt = "2026-11-26T04:09:49Z",
        messageId = id,
        outcome = "ASK",
        shownAs = "ASK",
        rule = "mixed_mains",
        reason = "EXAMPLE",
        question = "Which of these were yours?",
        answer = null,
        grams = null,
        sources = "",
        handoff = "open",
        detail = """{"from":"Wendy's <a@notifications.wendys.com>"}""",
    )

    private fun wideJpeg(): ByteArray {
        val bitmap = Bitmap.createBitmap(400, 40, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.RED)
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, stream)
        return stream.toByteArray()
    }

    private fun png(): ByteArray {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.BLUE)
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        return stream.toByteArray()
    }

    private fun save(name: String) {
        rule.waitForIdle()
        val density = rule.activity.resources.displayMetrics.density
        val width = (412 * density).toInt()
        val height = (1800 * density).toInt()
        val view = rule.activity.window.decorView
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, height)
        val full = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(full))
        val file = File(repoRoot(), "docs/screens/vc69/$name")
        file.parentFile?.mkdirs()
        file.outputStream().use { full.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 1000)
    }

    private fun repoRoot(): File {
        var dir = File(".").absoluteFile
        while (dir.parentFile != null && !File(dir, "android/app/build.gradle.kts").isFile) {
            dir = dir.parentFile ?: dir
        }
        return dir
    }
}
