package io.insulinriver.cairn.test.ui.r27

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.ui.Plum
import io.insulinriver.cairn.test.ui.ShadowScaffold
import io.insulinriver.cairn.test.ui.contrastRatio
import io.insulinriver.cairn.test.ui.r25.dispatchStatusBar
import io.insulinriver.cairn.test.ui.r25.drawDecor
import io.insulinriver.cairn.test.ui.r25.hex
import io.insulinriver.cairn.test.ui.r25.mainFile
import io.insulinriver.cairn.test.ui.r25.near
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import io.insulinriver.cairn.test.ui.theme.v2Card
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * ShadowHost tab labels use Settings body ink on the nav fill.
 * Selected is full opacity. Unselected is the same hue at 0.75–0.85 alpha.
 * Expected to fail on ab42dae, where the row still paints Theme Plum and Violet Ridge.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 1f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R27TabColorContrastTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun clock() {
        rule.mainClock.autoAdvance = true
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-xxhdpi")
    fun darkTodaySelectedIsPaleSkyOnDusk() = tabs(dark = true, selected = "Today")

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-xxhdpi")
    fun darkSettingsSelectedIsPaleSkyOnDusk() = tabs(dark = true, selected = "Settings")

    @Test fun lightTodaySelectedIsNightIndigoOnPaper() = tabs(dark = false, selected = "Today")

    @Test fun lightSettingsSelectedIsNightIndigoOnPaper() = tabs(dark = false, selected = "Settings")

    @Test fun tabInkPairsAreRegisteredOnTheNavFill() {
        val src = mainFile("src/main/java/io/insulinriver/cairn/test/ui/theme/LongboardColors.kt").readText()
        listOf(
            "fun tabInk(",
            "selected tab on dusk",
            "rest tab on dusk",
            "selected tab on paper",
            "rest tab on paper",
        ).forEach { token ->
            assertTrue("missing $token", src.contains(token))
        }
    }

    private fun tabs(dark: Boolean, selected: String) {
        rule.setContent {
            ShadowScaffold(tab = selected, onTab = {}) {
                Box(Modifier.fillMaxSize())
            }
        }
        rule.waitForIdle()
        dispatchStatusBar(rule.activity, (24 * rule.activity.resources.displayMetrics.density).toInt())
        rule.waitForIdle()
        val bitmap = drawDecor(rule.activity)
        val nav = if (dark) LongboardColors.NavSurface else LongboardColors.Paper
        val ink = if (dark) LongboardColors.PaleSky else LongboardColors.NightIndigo
        val rest = if (dark) LongboardColors.Mist else LongboardColors.NightIndigo
        listOf("Today", "AAPS", "Why", "Settings").forEach { label ->
            val bounds = rule.onNodeWithText(label).fetchSemanticsNode().boundsInRoot
            val sample = sampleInk(bitmap, bounds, nav)
            assertTrue(
                "$label nav ${hex(sample.nav)} should be ${if (dark) "Dusk" else "Paper"}",
                near(sample.nav, nav, tolerance = 24),
            )
            val ratio = contrastRatio(pixelColor(sample.ink), pixelColor(sample.nav))
            if (label == selected) {
                assertTrue(
                    "$label selected ${hex(sample.ink)} should be full ${if (dark) "Pale Sky" else "Night Indigo"} on ${hex(sample.nav)}",
                    near(sample.ink, ink, tolerance = 24),
                )
                assertTrue("$label selected contrast $ratio", ratio >= 4.5)
            } else {
                assertTrue(
                    "$label rest ${hex(sample.ink)} on ${hex(sample.nav)} is ${"%.2f".format(ratio)}:1; need >= 4.5",
                    ratio >= 4.5,
                )
                assertTrue(
                    "$label rest ${hex(sample.ink)} is not body ink at alpha 0.75-0.85",
                    matchesRest(sample.ink, rest, nav),
                )
                if (dark) {
                    assertFalse("$label is still Theme Plum ${hex(sample.ink)}", near(sample.ink, Plum, tolerance = 24))
                    assertFalse(
                        "$label is still VioletRidge ${hex(sample.ink)}",
                        near(sample.ink, LongboardColors.VioletRidge, tolerance = 24),
                    )
                }
            }
        }
        rule.onNodeWithTag("nav-indicator", useUnmergedTree = true).assertExists()
    }

    private fun matchesRest(pixel: Int, ink: Color, nav: Color): Boolean {
        var hundredths = 65
        while (hundredths <= 85) {
            if (near(pixel, blend(ink, nav, hundredths / 100f), tolerance = 20)) return true
            hundredths += 1
        }
        return false
    }

    private fun blend(over: Color, under: Color, alpha: Float): Color {
        val a = alpha.coerceIn(0f, 1f)
        return Color(
            over.red * a + under.red * (1f - a),
            over.green * a + under.green * (1f - a),
            over.blue * a + under.blue * (1f - a),
        )
    }

    private data class InkSample(val ink: Int, val nav: Int)

    private fun sampleInk(bitmap: Bitmap, bounds: androidx.compose.ui.geometry.Rect, navColor: Color): InkSample {
        val left = bounds.left.toInt().coerceIn(0, bitmap.width - 1)
        val right = bounds.right.toInt().coerceIn(left + 1, bitmap.width)
        val top = bounds.top.toInt().coerceIn(0, bitmap.height - 1)
        val bottom = bounds.bottom.toInt().coerceIn(top + 1, bitmap.height)
        var nav = bitmap.getPixel(left, (bounds.top.toInt() - 4).coerceIn(0, bitmap.height - 1))
        var navScore = channelDistance(nav, navColor)
        var yScan = (top - 16).coerceAtLeast(0)
        val yEnd = (bottom + 8).coerceAtMost(bitmap.height)
        while (yScan < yEnd) {
            var xScan = (left - 8).coerceAtLeast(0)
            val xEnd = (right + 8).coerceAtMost(bitmap.width)
            while (xScan < xEnd) {
                val pixel = bitmap.getPixel(xScan, yScan)
                val score = channelDistance(pixel, navColor)
                if (score < navScore) {
                    navScore = score
                    nav = pixel
                }
                xScan += 2
            }
            yScan += 2
        }
        // The Mint underline sits just under the selected label. Skip it so the sample is the glyph.
        val glyphBottom = (bottom - 4).coerceAtLeast(top + 1)
        var ink = nav
        var best = -1
        var y = top
        while (y < glyphBottom) {
            var x = left
            while (x < right) {
                val pixel = bitmap.getPixel(x, y)
                if (channelDistance(pixel, LongboardColors.Mint) <= 36) {
                    x += 1
                    continue
                }
                val dist = channelDistance(pixel, pixelColor(nav))
                if (dist > best) {
                    best = dist
                    ink = pixel
                }
                x += 1
            }
            y += 1
        }
        return InkSample(ink, nav)
    }

    private fun channelDistance(pixel: Int, color: Color): Int {
        return abs(android.graphics.Color.red(pixel) - (color.red * 255f).toInt()) +
            abs(android.graphics.Color.green(pixel) - (color.green * 255f).toInt()) +
            abs(android.graphics.Color.blue(pixel) - (color.blue * 255f).toInt())
    }

    private fun pixelColor(pixel: Int): Color = Color(
        android.graphics.Color.red(pixel) / 255f,
        android.graphics.Color.green(pixel) / 255f,
        android.graphics.Color.blue(pixel) / 255f,
    )
}
