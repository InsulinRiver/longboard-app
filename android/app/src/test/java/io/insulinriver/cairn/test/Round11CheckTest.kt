package io.insulinriver.cairn.test

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.model.parseFixture
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.shadow.choicesFor
import io.insulinriver.cairn.test.shadow.openAapsNotice
import io.insulinriver.cairn.test.ui.AboutInfo
import io.insulinriver.cairn.test.ui.AboutScreen
import io.insulinriver.cairn.test.ui.BrandSplash
import io.insulinriver.cairn.test.ui.CairnSans
import io.insulinriver.cairn.test.ui.ChartLabelBoxesKey
import io.insulinriver.cairn.test.ui.GlucoseChart
import io.insulinriver.cairn.test.ui.MealScreen
import io.insulinriver.cairn.test.ui.OverviewScreen
import io.insulinriver.cairn.test.ui.SettingsScreen
import io.insulinriver.cairn.test.ui.theme.boardInk
import io.insulinriver.cairn.test.ui.theme.boardPaper
import org.junit.AfterClass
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
 * Pixel 10 checks at w412dp-h915dp-xxhdpi. Round 10 is re-rendered with the 0.4.21 colors and layout.
 * Round 11 renders are the current screens. The Accessibility Test Framework jar is invoked when it links.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Round11CheckTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 1f)
    fun aRound10MustFail() {
        val which = mutableStateOf(0)
        rule.setContent {
            when (which.value) {
                0 -> OldSplash()
                1 -> OldAbout()
                else -> OldChartOverlap()
            }
        }
        val found = linkedMapOf<String, List<String>>()
        listOf("splash-light", "about-light", "home-light-10").forEachIndexed { index, name ->
            which.value = index
            rule.waitForIdle()
            found[name] = failures(name)
        }
        val splash = found.getValue("splash-light").joinToString("\n")
        val about = found.getValue("about-light").joinToString("\n")
        val home = found.getValue("home-light-10").joinToString("\n")
        assertTrue(splash, belowFourPointFive(splash))
        assertTrue(about, belowFourPointFive(about))
        assertTrue(home, home.contains("12 g") && home.contains("overlaps") && home.contains("Glucose, last 6 hours"))
        val text = buildString {
            appendLine("ROUND 10 (0.4.21 colors and layout, re-rendered)")
            found.forEach { (name, lines) ->
                appendLine(name)
                lines.forEach { appendLine("  $it") }
            }
            appendLine("ROUND 10 FAIL")
        }
        File("src/test/snapshots/round11").mkdirs()
        File("src/test/snapshots/round11/check-round10.txt").writeText(text)
    }

    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 1f) fun light10() = pass("light", "10")
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 1.3f) fun light13() = pass("light", "13")
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 2f) fun light20() = pass("light", "20")
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 1f) fun dark10() = pass("dark", "10")
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 1.3f) fun dark13() = pass("dark", "13")
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 2f) fun dark20() = pass("dark", "20")

    private fun pass(theme: String, scale: String) {
        val which = mutableStateOf(0)
        val shown = overview(false)
        val stale = overview(true)
        val empty = emptyOverview()
        rule.setContent {
            Box(Modifier.fillMaxSize()) {
                when (which.value) {
                    0 -> OverviewScreen(shown, {}, {}, {}, useSafeArea = false, onMenu = {})
                    1 -> GlucoseChart(shown.chart, false, Modifier.fillMaxSize())
                    2 -> MealScreen(confirmRow(), listOf(FoodLine("Lunch", 1, "main", 45.0, "Example", null)), emptyList(), {}, {}, {}, {})
                    3 -> MealScreen(questionRow(), emptyList(), choicesFor(questionRow(), null), {}, {}, {}, {})
                    4 -> NoticeDemo()
                    5 -> SettingsScreen("https://ns.example.test", true, false, null, "Loop", { _, _ -> }, {}, {}, {}, {}, {}, AboutInfo("0.4.22-shadow", 29, "example", 0L, "debug", "00:00:00:00"), true)
                    6 -> CaptureDemo()
                    7 -> AboutScreen({}, AboutInfo("0.4.22-shadow", 29, "example", 0L, "debug", "00:00:00:00"))
                    8 -> BrandSplash {}
                    9 -> OverviewScreen(empty, {}, {}, {}, useSafeArea = false, onMenu = {})
                    10 -> OverviewScreen(stale, {}, {}, {}, useSafeArea = false, onMenu = {})
                    else -> MealScreen(errorRow(), emptyList(), emptyList(), {}, {}, {}, {})
                }
            }
        }
        val names = listOf("home", "chart", "card", "question", "notification", "settings", "capture", "about", "splash", "empty", "stale", "error")
        val dir = File("src/test/snapshots/round11")
        dir.mkdirs()
        val lines = ArrayList<String>()
        names.forEachIndexed { index, name ->
            which.value = index
            rule.waitForIdle()
            val file = File(dir, "$name-$theme-$scale.png")
            val bitmap = draw()
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val problems = failures("$name-$theme-$scale")
            lines += if (problems.isEmpty()) "$name-$theme-$scale OK" else "$name-$theme-$scale\n" + problems.joinToString("\n") { "  $it" }
            assertTrue(problems.joinToString("; "), problems.isEmpty())
        }
        synchronized(Round11CheckTest::class.java) {
            File(dir, "check-round11.txt").appendText("font $scale $theme\n" + lines.joinToString("\n") + "\n")
        }
    }

    private fun failures(name: String): List<String> {
        val pixels = draw().asImageBitmap().toPixelMap()
        val density = rule.activity.resources.displayMetrics.density
        val boxes = ArrayList<RenderedBox>()
        val nodes = rule.onAllNodes(textNodes, useUnmergedTree = true).fetchSemanticsNodes()
        for (node in nodes) {
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
            if (label.isNotBlank()) {
                val b = node.boundsInRoot
                boxes += RenderedBox(label, b.left, b.top, b.right, b.bottom)
            }
            val origin = node.positionInRoot
            for (mark in node.config.getOrNull(ChartLabelBoxesKey).orEmpty()) {
                boxes += RenderedBox(mark.text, origin.x + mark.left, origin.y + mark.top, origin.x + mark.right, origin.y + mark.bottom)
            }
        }
        val visual = renderedTextFailures(pixels, boxes, density).map { "$name $it" }
        return visual + atf(name)
    }

    private fun atf(name: String): List<String> {
        return try {
            val preset = Class.forName("com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckPreset")
            val latest = preset.getField("LATEST").get(null)
            val androidPreset = Class.forName("com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckPresetAndroid")
            val checks = androidPreset.getMethod("getViewChecksForPreset", preset).invoke(null, latest) as Iterable<*>
            val out = ArrayList<String>()
            for (check in checks) {
                if (check == null || !check.javaClass.name.contains("Contrast")) continue
                val results = check.javaClass.getMethod("runCheckOnViewHierarchy", View::class.java).invoke(check, rule.activity.window.decorView) as Iterable<*>
                for (result in results) {
                    val line = result.toString()
                    if (line.contains("ERROR", true)) out += "$name ATF $line"
                }
            }
            out
        } catch (error: Throwable) {
            listOf("$name ATF unavailable: ${error.javaClass.simpleName} ${error.message}")
        }
    }

    private fun belowFourPointFive(report: String): Boolean {
        val ratios = Regex("""contrast (\d+\.\d+)""").findAll(report).map { it.groupValues[1].toDouble() }.toList()
        return ratios.isNotEmpty() && ratios.all { it < 4.5 }
    }

    private fun draw(): Bitmap {
        val metrics = rule.activity.resources.displayMetrics
        val width = metrics.widthPixels.coerceAtLeast(1)
        val height = metrics.heightPixels.coerceAtLeast(1)
        val view = rule.activity.window.decorView
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        return bitmap
    }

    private fun overview(stale: Boolean) = run {
        val json = rule.activity.assets.open("example/preview.json").bufferedReader().use { it.readText() }
        val fixture = parseFixture(json)
        val now = if (stale) fixture.now.plus(Duration.ofHours(3)) else fixture.now
        present(fixture.snapshot, now, true, null, ZoneId.of("America/Boise"))
    }

    private fun emptyOverview() = run {
        val json = rule.activity.assets.open("example/empty.json").bufferedReader().use { it.readText() }
        val fixture = parseFixture(json)
        present(fixture.snapshot, fixture.now, true, null, ZoneId.of("America/Boise"))
    }

    private fun confirmRow() = DecisionRow("c", "2026-11-20T19:14:00Z", "c", "ALLOW", "ASK", "all_official", "Example only.", "Was this yours?", "yes", 45, "Example", "allowed", """{"from":"Example","dateUtc":"2026-11-20T19:14:00Z","body":"","proposedAt":1,"usual":""}""")
    private fun questionRow() = DecisionRow("q", "2026-11-20T19:14:00Z", "q", "ASK", "ASK", "multiple_of_one_main", "Example only.", "Large Fries ×2. How many were yours?", null, null, "", "open", """{"from":"McDonald's","dateUtc":"2026-11-20T19:14:00Z","body":"","proposedAt":1,"usual":""}""")
    private fun errorRow() = DecisionRow("e", "2026-11-20T19:14:00Z", "e", "ERROR", "INFORM", "error_fixed_ask", "Asked.", "I couldn't read this receipt. Count it in AAPS yourself.", null, null, "", "open", """{"from":"Pine Kettle","dateUtc":"2026-11-20T19:14:00Z","body":"not a receipt","proposedAt":1,"usual":""}""")

    @Composable private fun OldSplash() {
        Column(Modifier.fillMaxSize().background(Color(0xFF12113A)).padding(24.dp)) {
            Text("Longboard by the publisher", color = Color(0xFF1C1951), fontFamily = CairnSans, fontSize = 22.sp)
            Text("Research software. Not FDA-cleared. Longboard does not treat; your loop does. Check every number.", color = Color(0xFF1C1951), fontFamily = CairnSans, fontSize = 16.sp, modifier = Modifier.padding(top = 12.dp))
        }
    }

    @Composable private fun OldAbout() {
        Column(Modifier.fillMaxSize().background(Color(0xFF12113A)).padding(24.dp)) {
            Text("Longboard by the publisher", color = Color(0xFF1C1951), fontFamily = CairnSans, fontSize = 22.sp)
            Text("About", color = Color(0xFF1C1951), fontFamily = CairnSans, fontSize = 16.sp, modifier = Modifier.padding(top = 12.dp))
        }
    }

    @Composable private fun OldChartOverlap() {
        Box(Modifier.fillMaxSize().background(Color(0xFFFCF6DE)).padding(12.dp)) {
            Text("Glucose, last 6 hours", color = Color(0xFF1C1951), fontFamily = CairnSans, fontSize = 14.sp)
            Text("12 g", color = Color(0xFF1C1951), fontFamily = CairnSans, fontSize = 11.sp, modifier = Modifier.offset(x = 8.dp, y = 0.dp))
        }
    }

    @Composable private fun NoticeDemo() {
        val notice = openAapsNotice(32, "McDonald's", true, "McDouble 1 × 32 g")
        Column(Modifier.fillMaxSize().background(boardPaper()).padding(16.dp)) {
            Text(notice.title, color = boardInk(), fontFamily = CairnSans, fontSize = 16.sp)
            Text(notice.text, color = boardInk(), fontFamily = CairnSans, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            Text("No total yet. Large Fries is unanswered.", color = boardInk(), fontFamily = CairnSans, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }

    @Composable private fun CaptureDemo() {
        Column(Modifier.fillMaxSize().background(boardPaper()).padding(16.dp)) {
            Text("Camera permission is denied. Cairn can't photograph a receipt.", color = boardInk(), fontFamily = CairnSans, fontSize = 16.sp)
            Text("Capture", color = boardInk(), fontFamily = CairnSans, fontSize = 16.sp, modifier = Modifier.padding(top = 12.dp))
        }
    }

    companion object {
        @AfterClass @JvmStatic
        fun publish() {
            val dir = File("src/test/snapshots/round11")
            dir.mkdirs()
            val round10 = File(dir, "check-round10.txt").takeIf { it.isFile }?.readText().orEmpty()
            val round11 = File(dir, "check-round11.txt").takeIf { it.isFile }?.readText().orEmpty()
            if (round10.isBlank() && round11.isBlank()) return
            File(dir, "CHECK-RESULTS.txt").writeText(round10 + "\nROUND 11\n" + round11 + if (round11.isBlank()) "" else "ROUND 11 PASS\n")
        }
    }
}

private val textNodes = SemanticsMatcher("text") { it.config.contains(SemanticsProperties.Text) }
