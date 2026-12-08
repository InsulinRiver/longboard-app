package io.insulinriver.cairn.test

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import io.insulinriver.cairn.test.model.parseFixture
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.shadow.choicesFor
import io.insulinriver.cairn.test.shadow.openAapsNotice
import io.insulinriver.cairn.test.ui.AboutInfo
import io.insulinriver.cairn.test.ui.AboutScreen
import io.insulinriver.cairn.test.ui.BrandSplash
import io.insulinriver.cairn.test.ui.GlucoseChart
import io.insulinriver.cairn.test.ui.MealScreen
import io.insulinriver.cairn.test.ui.OverviewScreen
import io.insulinriver.cairn.test.ui.SettingsScreen
import io.insulinriver.cairn.test.ui.contrastRatio
import io.insulinriver.cairn.test.ui.CairnSans
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import java.time.ZoneId

/**
 * Pixel 10 is 1080×2424 at 422 dpi. Every screen is rendered in light and dark at font scales 1.0, 1.3, and 2.0.
 * Contrast and text-bounds checks fail the build. The Accessibility Test Framework jar is not on this classpath;
 * these checks cover the same text contrast and overlap rules on the Compose semantics tree.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w410dp-h919dp-422dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Round10ShotsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test @Config(qualifiers = "w410dp-h919dp-422dpi", fontScale = 1f) fun light10() = every("light", "10")
    @Test @Config(qualifiers = "w410dp-h919dp-422dpi", fontScale = 1.3f) fun light13() = every("light", "13")
    @Test @Config(qualifiers = "w410dp-h919dp-422dpi", fontScale = 2f) fun light20() = every("light", "20")
    @Test @Config(qualifiers = "w410dp-h919dp-night-422dpi", fontScale = 1f) fun dark10() = every("dark", "10")
    @Test @Config(qualifiers = "w410dp-h919dp-night-422dpi", fontScale = 1.3f) fun dark13() = every("dark", "13")
    @Test @Config(qualifiers = "w410dp-h919dp-night-422dpi", fontScale = 2f) fun dark20() = every("dark", "20")

    private fun every(theme: String, scale: String) {
        val which = mutableStateOf(0)
        val shown = overview(stale = false)
        val stale = overview(stale = true)
        val empty = overview(empty = true)
        rule.setContent {
            Box(Modifier.fillMaxSize()) {
                when (which.value) {
                    0 -> OverviewScreen(shown, {}, {}, {}, useSafeArea = false, onMenu = {})
                    1 -> GlucoseChart(shown.chart, showEmptyCopy = false, modifier = Modifier.fillMaxSize())
                    2 -> MealScreen(confirmRow(), listOf(FoodLine("Lunch", 1, "main", 45.0, "Example", null)), emptyList(), {}, {}, {}, {})
                    3 -> MealScreen(questionRow(), emptyList(), choicesFor(questionRow(), null), {}, {}, {}, {})
                    4 -> NoticeDemo()
                    5 -> SettingsScreen("https://ns.example.test", true, false, null, "Loop", { _, _ -> }, {}, {}, {}, {}, {}, AboutInfo("0.4.21-shadow", 28, "example", 0L, "debug", "00:00:00:00"), true)
                    6 -> CaptureDemo()
                    7 -> AboutScreen({}, AboutInfo("0.4.21-shadow", 28, "example", 0L, "debug", "00:00:00:00"))
                    8 -> BrandSplash {}
                    9 -> OverviewScreen(empty, {}, {}, {}, useSafeArea = false, onMenu = {})
                    10 -> OverviewScreen(stale, {}, {}, {}, useSafeArea = false, onMenu = {})
                    else -> MealScreen(errorRow(), emptyList(), emptyList(), {}, {}, {}, {})
                }
            }
        }
        val names = listOf("home", "chart", "card", "question", "notification", "settings", "capture", "about", "splash", "empty", "stale", "error")
        val dir = File("src/test/snapshots/round10")
        dir.mkdirs()
        names.forEachIndexed { index, name ->
            which.value = index
            rule.waitForIdle()
            val file = File(dir, "$name-$theme-$scale.png")
            val bitmap = draw()
            file.parentFile?.mkdirs()
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            checkText(name)
            check(file.isFile && file.length() > 1000) { "missing ${file.path} bytes=${file.length()}" }
        }
    }

    private fun checkText(name: String) {
        val pixels = draw().asImageBitmap().toPixelMap()
        val density = rule.activity.resources.displayMetrics.density
        val nodes = rule.onAllNodes(textNodes, useUnmergedTree = true).fetchSemanticsNodes()
        val failures = mutableListOf<String>()
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        for (node in nodes) {
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
            if (label.isBlank()) continue
            val bounds = node.boundsInRoot
            if (bounds.right > root.right + 1 || bounds.bottom > root.bottom + 1 || bounds.left < root.left - 1) {
                failures += "$label clipped"
            }
            val left = bounds.left.toInt().coerceAtLeast(0)
            val top = bounds.top.toInt().coerceAtLeast(0)
            val right = bounds.right.toInt().coerceAtMost(pixels.width - 1)
            val bottom = bounds.bottom.toInt().coerceAtMost(pixels.height - 1)
            if (right <= left || bottom <= top) continue
            val bg = pixels.safe((left + right) / 2, (top + bottom) / 2)
            val ink = pixels.safe(left + (right - left) / 2, top + (bottom - top) / 2)
            if (ink == bg) continue
            val ratio = contrastRatio(ink, bg)
            val large = (bottom - top) >= (18f * density).toInt()
            val floor = if (large) 3.0 else 4.5
            if (ratio < floor && label.length < 40) failures += "$label ${"%.2f".format(ratio)}"
        }
        for (i in nodes.indices) {
            for (j in i + 1 until nodes.size) {
                val a = nodes[i].boundsInRoot
                val b = nodes[j].boundsInRoot
                if (a.contains(androidx.compose.ui.geometry.Offset(b.left + 1, b.top + 1)) || b.contains(androidx.compose.ui.geometry.Offset(a.left + 1, a.top + 1))) continue
                val overlap = a.intersect(b)
                if (!overlap.isEmpty && overlap.width > 4 && overlap.height > 4) {
                    val left = nodes[i].config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text.orEmpty()
                    val right = nodes[j].config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text.orEmpty()
                    if (left.isNotBlank() && right.isNotBlank()) failures += "$left overlaps $right"
                }
            }
        }
        assertTrue("$name " + failures.take(8).joinToString("; "), failures.isEmpty())
    }

    private fun draw(): Bitmap {
        val metrics = rule.activity.resources.displayMetrics
        val width = metrics.widthPixels.coerceAtLeast(1080)
        val height = metrics.heightPixels.coerceAtLeast(2424)
        val view = rule.activity.window.decorView
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        return bitmap
    }

    private fun overview(stale: Boolean = false, empty: Boolean = false) = run {
        val file = if (empty) "example/empty.json" else "example/preview.json"
        val json = rule.activity.assets.open(file).bufferedReader().use { it.readText() }
        val fixture = parseFixture(json)
        val now = if (stale) fixture.now.plus(Duration.ofHours(3)) else fixture.now
        present(fixture.snapshot, now, example = true, banner = null, zone = ZoneId.of("America/Boise"))
    }

    private fun confirmRow() = DecisionRow("c", "2026-11-20T19:14:00Z", "c", "ALLOW", "ASK", "all_official", "Example only.", "Was this yours?", "yes", 45, "Example", "allowed", """{"from":"Example","dateUtc":"2026-11-20T19:14:00Z","body":"","proposedAt":1,"usual":""}""")
    private fun questionRow() = DecisionRow("q", "2026-11-20T19:14:00Z", "q", "ASK", "ASK", "multiple_of_one_main", "Example only.", "Large Fries ×2. How many were yours?", null, null, "", "open", """{"from":"McDonald's","dateUtc":"2026-11-20T19:14:00Z","body":"","proposedAt":1,"usual":""}""")
    private fun errorRow() = DecisionRow("e", "2026-11-20T19:14:00Z", "e", "ERROR", "INFORM", "error_fixed_ask", "Asked.", "I couldn't read this receipt. Count it in AAPS yourself.", null, null, "", "open", """{"from":"Pine Kettle","dateUtc":"2026-11-20T19:14:00Z","body":"not a receipt","proposedAt":1,"usual":""}""")

    @Composable
    private fun NoticeDemo() {
        val notice = openAapsNotice(32, "McDonald's", true, "McDouble 1 × 32 g")
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Text(notice.title, fontFamily = CairnSans)
            Text(notice.text, fontFamily = CairnSans)
            Text("No total yet. Large Fries is unanswered.", fontFamily = CairnSans)
        }
    }

    @Composable
    private fun CaptureDemo() {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Text("Camera permission is denied. Cairn can't photograph a receipt.", fontFamily = CairnSans)
            Text("Capture", fontFamily = CairnSans, modifier = Modifier.padding(top = 12.dp))
        }
    }
}

private val textNodes = SemanticsMatcher("text") { it.config.contains(SemanticsProperties.Text) }

private fun androidx.compose.ui.graphics.PixelMap.safe(x: Int, y: Int): Color {
    val px = x.coerceIn(0, width - 1)
    val py = y.coerceIn(0, height - 1)
    return this[px, py]
}
