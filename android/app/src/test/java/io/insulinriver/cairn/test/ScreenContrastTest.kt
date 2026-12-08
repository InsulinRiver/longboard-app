package io.insulinriver.cairn.test

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import io.insulinriver.cairn.test.model.parseFixture
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.ui.AboutInfo
import io.insulinriver.cairn.test.ui.MealScreen
import io.insulinriver.cairn.test.ui.OverviewScreen
import io.insulinriver.cairn.test.ui.SettingsScreen
import io.insulinriver.cairn.test.ui.contrastRatio
import io.insulinriver.cairn.test.ui.theme.ButtonGallery
import io.insulinriver.cairn.test.ui.theme.ExampleDataLabel
import io.insulinriver.cairn.test.ui.theme.IconGallery
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Contrast of the text that is actually on each screen, against the pixels drawn behind it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenContrastTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi") fun overviewLight() { val shown = example(); check("overview light") { OverviewScreen(shown, {}, {}, {}, useSafeArea = false, onMenu = {}) } }
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi") fun overviewDark() { val shown = example(); check("overview dark") { OverviewScreen(shown, {}, {}, {}, useSafeArea = false, onMenu = {}) } }
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi") fun confirmLight() = check("confirm light") { confirm() }
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi") fun confirmDark() = check("confirm dark") { confirm() }
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi") fun buttonsLight() = check("buttons light") { ButtonGallery() }
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi") fun buttonsDark() = check("buttons dark") { ButtonGallery() }
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi") fun settingsLight() = check("settings light") { settings() }
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi") fun settingsDark() = check("settings dark") { settings() }
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi") fun iconLight() = check("icon light") { IconGallery() }
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi") fun iconDark() = check("icon dark") { IconGallery() }
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi") fun loopLight() = check("loop light") { io.insulinriver.cairn.test.ui.theme.LongboardDock("Today", {}, {}, {}, {}, {}, {}, menuOpen = true) }
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi") fun loopDark() = check("loop dark") { io.insulinriver.cairn.test.ui.theme.LongboardDock("Today", {}, {}, {}, {}, {}, {}, menuOpen = true) }

    private fun check(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.setContent { Box(Modifier.requiredSize(412.dp, 915.dp)) { content() } }
        rule.waitForIdle()
        val pixels = drawCompose().asImageBitmap().toPixelMap()
        val density = rule.activity.resources.displayMetrics.density
        val failures = mutableListOf<String>()
        var lowest = 99.0
        var lowestLabel = ""
        val nodes = rule.onAllNodes(textNodes, useUnmergedTree = true).fetchSemanticsNodes()
        for (node in nodes) {
            val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
            if (label.isBlank()) continue
            val bounds = node.boundsInRoot
            val left = bounds.left.toInt()
            val top = bounds.top.toInt()
            val right = bounds.right.toInt().coerceAtMost(pixels.width - 1)
            val bottom = bounds.bottom.toInt().coerceAtMost(pixels.height - 1)
            if (right <= left || bottom <= top) continue
            val bg = backgroundNear(pixels, left, top, right, bottom)
            val ink = inkInside(pixels, left, top, right, bottom, bg) ?: continue
            val ratio = contrastRatio(ink, bg)
            if (ratio < lowest) {
                lowest = ratio
                lowestLabel = label
            }
            val large = (bottom - top) >= (18f * density).toInt()
            val floor = if (large) 3.0 else 4.5
            if (ratio < floor) failures += "$label ${"%.2f".format(ratio)} (need $floor)"
        }
        assertTrue("$name lowest $lowest on '$lowestLabel'; " + failures.joinToString("; "), failures.isEmpty())
    }

    private fun example() = run {
        val json = (javaClass.classLoader?.getResourceAsStream("example/preview.json")
            ?: rule.activity.assets.open("example/preview.json")).bufferedReader().use { it.readText() }
        val fixture = parseFixture(json)
        present(fixture.snapshot, fixture.now, example = true, banner = null, zone = ZoneId.of("America/Boise"))
    }

    @androidx.compose.runtime.Composable
    private fun confirm() {
        Column {
            ExampleDataLabel()
            MealScreen(
                row = DecisionRow(
                    "example-confirm", "2026-11-20T19:14:00Z", "example-confirm", "ALLOW", "ASK",
                    "all_official", "Example only.", "Was this yours?", "yes", 45, "Example", "allowed", "",
                ),
                lines = listOf(FoodLine("Lunch", 1, "main", 45.0, "Example", null)),
                choices = emptyList(),
                onChoice = {},
                onOpenAaps = {},
                onSaveUsual = {},
                onBack = {},
            )
        }
    }

    @androidx.compose.runtime.Composable
    private fun settings() {
        SettingsScreen(
            site = "https://ns.example.test",
            hasToken = true,
            busy = false,
            message = null,
            aapsChoice = "Loop",
            onSave = { _, _ -> },
            onClear = {},
            onPreview = {},
            onChooseAaps = {},
            onUseStandardAaps = {},
            onClose = {},
            about = AboutInfo("0.4.20-shadow", 26, "example", 0L, "debug", "00:00:00:00"),
            showExampleLabel = true,
        )
    }
}

private val textNodes = SemanticsMatcher("text") { it.config.contains(SemanticsProperties.Text) }

private fun backgroundNear(pixels: androidx.compose.ui.graphics.PixelMap, left: Int, top: Int, right: Int, bottom: Int): Color {
    val midX = (left + right) / 2
    val midY = (top + bottom) / 2
    val samples = listOf(
        pixels.safe(left - 8, midY),
        pixels.safe(right + 8, midY),
        pixels.safe(midX, top - 8),
        pixels.safe(midX, bottom + 8),
    )
    return samples.minBy { colorDistance(it, samples[0]) }
}

private fun inkInside(
    pixels: androidx.compose.ui.graphics.PixelMap,
    left: Int,
    top: Int,
    right: Int,
    bottom: Int,
    bg: Color,
): Color? {
    var best: Color? = null
    var bestDistance = 0.0
    val stepX = ((right - left) / 6).coerceAtLeast(1)
    val stepY = ((bottom - top) / 4).coerceAtLeast(1)
    var y = top
    while (y <= bottom) {
        var x = left
        while (x <= right) {
            val color = pixels.safe(x, y)
            val distance = colorDistance(color, bg)
            if (distance > bestDistance) {
                bestDistance = distance
                best = color
            }
            x += stepX
        }
        y += stepY
    }
    return if (bestDistance < 0.08) null else best
}

private fun androidx.compose.ui.graphics.PixelMap.safe(x: Int, y: Int): Color {
    val xx = x.coerceIn(0, width - 1)
    val yy = y.coerceIn(0, height - 1)
    return this[xx, yy]
}

private fun colorDistance(a: Color, b: Color): Double {
    val dr = (a.red - b.red).toDouble()
    val dg = (a.green - b.green).toDouble()
    val db = (a.blue - b.blue).toDouble()
    return sqrt(dr.pow(2) + dg.pow(2) + db.pow(2))
}

private fun ScreenContrastTest.drawCompose(): Bitmap {
    val density = rule.activity.resources.displayMetrics.density
    val width = (412 * density).toInt()
    val height = (915 * density).toInt()
    val compose = findCompose(rule.activity.window.decorView) ?: rule.activity.window.decorView
    compose.measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
    )
    compose.layout(0, 0, width, height)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    compose.draw(Canvas(bitmap))
    return bitmap
}

private fun findCompose(view: View): View? {
    if (view is ComposeView) return view
    if (view is android.view.ViewGroup) {
        for (i in 0 until view.childCount) {
            val found = findCompose(view.getChildAt(i))
            if (found != null) return found
        }
    }
    return null
}
