package io.insulinriver.cairn.test.glasses

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import io.insulinriver.cairn.test.ui.ShadowScaffold
import io.insulinriver.cairn.test.ui.contrastRatio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabContrastTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun todaySelectedUsesNightIndigoAndTheOthersUseRestInk() {
        val shot = bar("Today")
        val background = backgroundOf(shot)
        val today = inkOf(shot, 0)
        val loop = inkOf(shot, 1)
        assertEquals(selectedInk, today)
        assertEquals(restInk, loop)
        assertTrue(contrastRatio(Color(today), Color(background)) >= 4.5)
        assertTrue(contrastRatio(Color(loop), Color(background)) >= 4.5)
    }

    @Test fun whySelectedUsesNightIndigoAndTodayUsesRestInk() {
        val shot = bar("Why")
        val background = backgroundOf(shot)
        val today = inkOf(shot, 0)
        val why = inkOf(shot, 1)
        assertEquals(restInk, today)
        assertEquals(selectedInk, why)
        assertTrue(contrastRatio(Color(why), Color(background)) >= 4.5)
        assertTrue(contrastRatio(Color(today), Color(background)) >= 4.5)
    }

    /** Light ShadowHost bar. Selected is Night Indigo. Rest is that ink at 0.80 on Paper, as drawn. */
    private val selectedInk = 0xFF1C1951.toInt()
    private val restInk = 0xFF49456D.toInt()

    private fun bar(tab: String): Bitmap {
        rule.setContent {
            ShadowScaffold(tab, {}) {
                Box(Modifier.fillMaxSize())
            }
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
        return shot
    }

    private fun backgroundOf(shot: Bitmap): Int = shot.getPixel(8, shot.height - 8) and 0xFFFFFF

    private fun inkOf(shot: Bitmap, index: Int): Int {
        val background = backgroundOf(shot)
        val column = shot.width / 4
        val left = index * column
        val counts = HashMap<Int, Int>()
        val top = shot.height - (72 * shot.width / 412)
        for (y in top until shot.height) {
            for (x in left until left + column) {
                val rgb = shot.getPixel(x, y) and 0xFFFFFF
                if (distance(rgb, background) < 48) continue
                if (distance(rgb, pillRgb()) < 48) continue
                counts[rgb] = (counts[rgb] ?: 0) + 1
            }
        }
        val ink = counts.maxByOrNull { it.value }?.key ?: background
        return 0xFF000000.toInt() or ink
    }

    private fun pillRgb(): Int {
        val pill = io.insulinriver.cairn.test.ui.theme.navIndicator(false)
        val red = (pill.red * 255f).toInt()
        val green = (pill.green * 255f).toInt()
        val blue = (pill.blue * 255f).toInt()
        return (red shl 16) or (green shl 8) or blue
    }

    private fun distance(a: Int, b: Int): Int {
        val dr = ((a shr 16) and 255) - ((b shr 16) and 255)
        val dg = ((a shr 8) and 255) - ((b shr 8) and 255)
        val db = (a and 255) - (b and 255)
        return maxOf(kotlin.math.abs(dr), kotlin.math.abs(dg), kotlin.math.abs(db))
    }
}
