package io.insulinriver.cairn.test.glasses

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import io.insulinriver.cairn.test.model.Trend
import io.insulinriver.cairn.test.model.parseBodies
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.ui.contrastRatio
import io.insulinriver.cairn.test.ui.glucoseNumberDecision
import io.insulinriver.cairn.test.ui.OverviewScreen
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneGlucoseColorTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val zone = ZoneId.of("UTC")
    private val now = Instant.parse("2026-11-24T18:00:00Z")

    @Test fun rangeBoundariesMatchTheGlassesGate() {
        assertSame("69", false, Trend.Flat, RangeColor.ROSE)
        assertSame("70", false, Trend.Flat, RangeColor.GREEN)
        assertSame("180", false, Trend.Flat, RangeColor.GREEN)
        assertSame("181", false, Trend.Flat, RangeColor.AMBER)
        assertSame("3.8", true, Trend.Flat, RangeColor.ROSE)
        assertSame("3.9", true, Trend.Flat, RangeColor.GREEN)
        assertSame("10.0", true, Trend.Flat, RangeColor.GREEN)
        assertSame("10.1", true, Trend.Flat, RangeColor.AMBER)
    }

    @Test fun tieDyeBandAndTrendUseTheGlassesGate() {
        assertSame("74", false, Trend.Flat, RangeColor.GREEN)
        assertSame("75", false, Trend.Flat, RangeColor.TIE_DYE)
        assertSame("105", false, Trend.Flat, RangeColor.TIE_DYE)
        assertSame("106", false, Trend.Flat, RangeColor.GREEN)
        assertSame("100", false, Trend.DoubleUp, RangeColor.TIE_DYE)
        assertSame("100", false, Trend.SingleUp, RangeColor.TIE_DYE)
        assertSame("100", false, Trend.FortyFiveUp, RangeColor.TIE_DYE)
        assertSame("100", false, Trend.Flat, RangeColor.TIE_DYE)
        assertSame("100", false, Trend.FortyFiveDown, RangeColor.TIE_DYE)
        assertSame("100", false, Trend.SingleDown, RangeColor.GREEN)
        assertSame("100", false, Trend.DoubleDown, RangeColor.GREEN)
        assertSame("100", false, Trend.Unknown, RangeColor.GREEN)
        assertSame("4.2", true, Trend.Flat, RangeColor.TIE_DYE)
        assertSame("5.8", true, Trend.Flat, RangeColor.TIE_DYE)
        assertSame("5.9", true, Trend.Flat, RangeColor.GREEN)
    }

    @Test fun glassesLabelClearsContrast() {
        val onIndigo = contrastRatio(LongboardColors.Mist, LongboardColors.NightIndigo)
        val onBlack = contrastRatio(LongboardColors.Mist, Color.Black)
        assertTrue("Mist on NightIndigo $onIndigo", onIndigo >= 4.5)
        assertTrue("Mist on black $onBlack", onBlack >= 4.5)
    }

    @Test fun lowSheet() = sheet("phone-glucose-low.png", 69, "Flat")

    @Test fun inRangeSheet() = sheet("phone-glucose-in-range.png", 150, "Flat")

    @Test fun tieDyeSheet() = sheet("phone-glucose-tiedye.png", 100, "Flat")

    @Test fun highSheet() = sheet("phone-glucose-high.png", 200, "Flat")

    private fun assertSame(displayed: String, mmol: Boolean, trend: Trend, expected: RangeColor) {
        val phone = glucoseNumberDecision(displayed, mmol, trend)
        val glasses = GlassesEngine.colorForDisplayed(BigDecimal(displayed), !mmol, trend.toNs())
        assertEquals(glasses, phone)
        assertEquals(expected, phone)
    }

    private fun Trend.toNs(): NsTrend? = when (this) {
        Trend.DoubleUp -> NsTrend.DOUBLE_UP
        Trend.SingleUp -> NsTrend.SINGLE_UP
        Trend.FortyFiveUp -> NsTrend.FORTY_FIVE_UP
        Trend.Flat -> NsTrend.FLAT
        Trend.FortyFiveDown -> NsTrend.FORTY_FIVE_DOWN
        Trend.SingleDown -> NsTrend.SINGLE_DOWN
        Trend.DoubleDown -> NsTrend.DOUBLE_DOWN
        Trend.Unknown -> null
    }

    private fun sheet(name: String, mg: Int, direction: String) {
        val stamp = now.minusSeconds(3 * 60)
        val at = now.minusSeconds(2 * 60).toEpochMilli()
        val shown = present(
            parseBodies(
                """{"settings":{"units":"mg/dl"}}""",
                """[{"type":"sgv","sgv":$mg,"date":$at,"direction":"$direction"}]""",
                """[{"created_at":"$stamp","openaps":{"iob":{"iob":0.4,"time":"$stamp"}}}]""",
                "[]",
            ),
            now,
            false,
            null,
            zone,
        )
        rule.setContent {
            OverviewScreen(shown, {}, {}, {}, useSafeArea = false, onMenu = {})
        }
        rule.waitForIdle()
        val density = rule.activity.resources.displayMetrics.density
        val width = (412 * density).toInt()
        val height = (915 * density).toInt()
        val view = rule.activity.window.decorView
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, height)
        val shot = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(shot))
        val file = sheetFile(name)
        file.parentFile?.mkdirs()
        file.outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 1000)
    }

    private fun sheetFile(name: String): File {
        var dir = File(".").absoluteFile
        while (dir.parentFile != null && !File(dir, "docs/glasses-renders").isDirectory) {
            dir = dir.parentFile ?: dir
        }
        return File(dir, "docs/glasses-renders/$name")
    }
}
