package io.insulinriver.cairn.test.glasses

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import io.insulinriver.cairn.test.ui.GlassesViewContent
import io.insulinriver.cairn.test.ui.ShadowScaffold
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R21SheetTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun hudHeaderAfter() {
        val card = paint()
        assertTrue(LongboardMark.matches(card))
        write(card, "r21-hud-header.png")
    }

    @Test fun glassesViewAfter() {
        val card = paint()
        assertTrue(LongboardMark.matches(card))
        rule.setContent {
            GlassesViewContent(card, "Registered", null, {}, {}, {}, {})
        }
        rule.waitForIdle()
        write(decor(), "r21-glasses-view.png")
    }

    @Test fun bottomBarTodaySelected() {
        val shot = bar("Today")
        assertTrue(TabInk.bodyInk(shot, active = 0))
        write(shot, "r21-tab-today.png")
    }

    @Test fun bottomBarWhySelected() {
        val shot = bar("Why")
        assertTrue(TabInk.bodyInk(shot, active = 1))
        write(shot, "r21-tab-why.png")
    }

    private fun paint(): Bitmap {
        val card = GlassesCard(
            "Glucose 142, steady, 2 minutes ago.",
            "142 mg/dL, steady, 2 min ago",
            "IOB 1.2 U, 3 min ago",
            RangeColor.GREEN,
            RangeColor.NEUTRAL,
            null,
        )
        return checkNotNull(CardPainter.draw(card, rule.activity))
    }

    private fun bar(tab: String): Bitmap {
        rule.setContent {
            ShadowScaffold(tab, {}) { Box(Modifier.fillMaxSize()) }
        }
        rule.waitForIdle()
        return decor()
    }

    private fun decor(): Bitmap {
        val density = rule.activity.resources.displayMetrics.density
        val width = (412 * density).toInt()
        val height = (915 * density).toInt()
        val view = rule.activity.window.decorView
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        val shot = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(shot))
        return shot
    }

    private fun write(bitmap: Bitmap, name: String) {
        var dir = File(".").absoluteFile
        while (dir.parentFile != null && !File(dir, "docs/glasses-renders").isDirectory) dir = dir.parentFile ?: dir
        val file = File(dir, "docs/glasses-renders/$name")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 500)
    }
}

internal object LongboardMark {
    fun matches(card: Bitmap): Boolean {
        val file = repo("design/longboard-v3.2/assets/longboard-board-v2-1024.png")
        val source = android.graphics.BitmapFactory.decodeFile(file.path)
        val board = android.graphics.Bitmap.createScaledBitmap(source, 72, 72, true)
        var missed = 0
        for (y in 0 until 72) {
            for (x in 0 until 72) {
                val ref = board.getPixel(x, y)
                if ((ref ushr 24) < 240) continue
                val got = card.getPixel(31 + x, 17 + y)
                if (delta(got, ref) > 12) missed += 1
            }
        }
        return missed < 40
    }

    private fun delta(a: Int, b: Int): Int {
        val dr = kotlin.math.abs(((a shr 16) and 255) - ((b shr 16) and 255))
        val dg = kotlin.math.abs(((a shr 8) and 255) - ((b shr 8) and 255))
        val db = kotlin.math.abs((a and 255) - (b and 255))
        return maxOf(dr, dg, db)
    }

    private fun repo(rel: String): java.io.File {
        var dir = java.io.File(".").absoluteFile
        while (dir.parentFile != null && !java.io.File(dir, rel).isFile) dir = dir.parentFile ?: dir
        return java.io.File(dir, rel)
    }
}

internal object TabInk {
    fun bodyInk(shot: Bitmap, active: Int): Boolean {
        val labels = (0 until 4).map { ink(shot, it) }
        val selected = 0xFF1C1951.toInt()
        val rest = 0xFF49456D.toInt()
        return labels[active] == selected && labels.filterIndexed { i, _ -> i != active }.all { it == rest }
    }

    private fun ink(shot: Bitmap, index: Int): Int {
        val background = shot.getPixel(8, shot.height - 8) and 0xFFFFFF
        val column = shot.width / 4
        val counts = HashMap<Int, Int>()
        val top = shot.height - (72 * shot.width / 412)
        for (y in top until shot.height) {
            for (x in index * column until (index + 1) * column) {
                val rgb = shot.getPixel(x, y) and 0xFFFFFF
                val dr = kotlin.math.abs(((rgb shr 16) and 255) - ((background shr 16) and 255))
                val dg = kotlin.math.abs(((rgb shr 8) and 255) - ((background shr 8) and 255))
                val db = kotlin.math.abs((rgb and 255) - (background and 255))
                if (maxOf(dr, dg, db) < 48) continue
                val pill = io.insulinriver.cairn.test.ui.theme.navIndicator(false)
                val pr = (pill.red * 255f).toInt()
                val pg = (pill.green * 255f).toInt()
                val pb = (pill.blue * 255f).toInt()
                if (maxOf(kotlin.math.abs(((rgb shr 16) and 255) - pr), kotlin.math.abs(((rgb shr 8) and 255) - pg), kotlin.math.abs((rgb and 255) - pb)) < 48) continue
                counts[rgb] = (counts[rgb] ?: 0) + 1
            }
        }
        return 0xFF000000.toInt() or (counts.maxByOrNull { it.value }?.key ?: background)
    }
}
