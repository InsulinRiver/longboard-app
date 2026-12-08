package io.insulinriver.cairn.test.ui.r48

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import io.insulinriver.cairn.test.gmail.NanoReceiptBackend
import io.insulinriver.cairn.test.gmail.NanoSession
import io.insulinriver.cairn.test.gmail.NanoSessions
import io.insulinriver.cairn.test.gmail.PastReceiptInspection
import io.insulinriver.cairn.test.gmail.PastReceiptItemView
import io.insulinriver.cairn.test.gmail.officialCarbTotal
import io.insulinriver.cairn.test.shadow.parseModelJson
import io.insulinriver.cairn.test.ui.DebugMode
import io.insulinriver.cairn.test.ui.DebugReceiptHold
import io.insulinriver.cairn.test.ui.DebugReceiptPage
import io.insulinriver.cairn.test.ui.ShadowScaffold
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp")
class R48DebugReceiptTest {
    @get:Rule
    val rule = createComposeRule()

    @Test fun totalSkipsItemsYouCountYourself() {
        val items = listOf(
            PastReceiptItemView("Small Chocolate Frosty", 1, 49, "Sm chocfrsty"),
            PastReceiptItemView("Mystery side", 2, null, "side"),
        )
        assertEquals(49, officialCarbTotal(items))
        assertEquals(1, items.count { it.carbsG == null })
    }

    @Test fun jsonNullSizeNeverPrintsTheWordNull() {
        val missing = parseModelJson("""{"isReceipt":true,"items":[{"rawText":"choc","normalizedName":"Chocolate Frosty","size":null,"quantity":1}]}""")
        val word = parseModelJson("""{"isReceipt":true,"items":[{"rawText":"choc","normalizedName":"null Chocolate Frosty","size":"null","quantity":1}]}""")
        assertNull(missing!!.items.single().size)
        assertNull(word!!.items.single().size)
        val shown = io.insulinriver.cairn.test.shadow.normalizedItemQuery(word.items.single().size, word.items.single().normalizedName)
        assertFalse(shown.contains("null", ignoreCase = true))
        assertEquals("Chocolate Frosty", shown)
    }

    @Test fun debugTabIsHiddenWhenDebugModeIsOff() {
        DebugMode.setEnabled(RuntimeEnvironment.getApplication(), false)
        rule.setContent { ShadowScaffold(tab = "Today", onTab = {}, showDebug = false) {} }
        rule.onNodeWithText("Debug").assertDoesNotExist()
    }

    @Test fun debugPageShowsTheCarbTotalAndHidesTheLogoUrl() {
        DebugReceiptHold.show(
            PastReceiptInspection(
                title = "Wendy's",
                logo = "https://cdn.wendys.com/logo.png",
                path = "nano",
                confidence = "0.96",
                lines = emptyList(),
                whenText = "Sat Nov 29, 7:42 PM",
                items = listOf(PastReceiptItemView("Small Chocolate Frosty", 1, 49, "Sm chocfrsty")),
            ),
        )
        rule.setContent { DebugReceiptPage() }
        rule.onNodeWithText("Total carbs: 49 g").assertIsDisplayed()
        rule.onNodeWithText("Count yourself").assertDoesNotExist()
        rule.onNodeWithText("https://cdn.wendys.com/logo.png", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Sm chocfrsty").assertIsDisplayed()
    }

    @Test fun nanoClosesEverySessionItOpens() {
        listOf(FeatureStatus.UNAVAILABLE, FeatureStatus.DOWNLOADING, FeatureStatus.DOWNLOADABLE, FeatureStatus.AVAILABLE).forEach { status ->
            val opened = AtomicInteger()
            val closed = AtomicInteger()
            val sessions = NanoSessions {
                opened.incrementAndGet()
                object : NanoSession {
                    override suspend fun checkStatus(): Int = status
                    override suspend fun generateContent(prompt: String): String? = null
                    override suspend fun download(onStep: (DownloadStatus) -> Unit) {}
                    override fun close() { closed.incrementAndGet() }
                }
            }
            val result = Executors.newSingleThreadExecutor().submit<String> {
                NanoReceiptBackend(sessions).parse("1 soup").path
            }.get(5, TimeUnit.SECONDS)
            val deadline = System.nanoTime() + 3_000_000_000L
            if (status == FeatureStatus.DOWNLOADABLE) {
                while (opened.get() < 2 && System.nanoTime() < deadline) Thread.sleep(20)
            }
            while (closed.get() < opened.get() && System.nanoTime() < deadline) Thread.sleep(20)
            assertEquals(opened.get(), closed.get())
            if (status == FeatureStatus.DOWNLOADABLE) assertTrue(opened.get() >= 2) else assertEquals(1, opened.get())
            if (status == FeatureStatus.AVAILABLE || status == FeatureStatus.UNAVAILABLE) assertEquals("nano", result)
            if (status == FeatureStatus.DOWNLOADABLE || status == FeatureStatus.DOWNLOADING) assertEquals("nano_downloading", result)
        }
    }
}
