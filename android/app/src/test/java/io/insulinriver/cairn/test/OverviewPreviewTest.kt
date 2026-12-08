package io.insulinriver.cairn.test

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import io.insulinriver.cairn.test.model.parseFixture
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.ui.OverviewScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId

/**
 * Renders the Overview with the made-up preview fixture and writes a PNG.
 * This is layout-review only; the numbers are not a real person's data.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OverviewPreviewTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun writePreviewPngFromFakeFixture() {
        val json = checkNotNull(javaClass.classLoader?.getResourceAsStream("example/preview.json") ?: rule.activity.assets.open("example/preview.json"))
            .bufferedReader().use { it.readText() }
        assertTrue(json.contains("EXAMPLE DATA"))
        assertTrue(json.contains("Made-up"))
        val fixture = parseFixture(json)
        val shown = present(
            fixture.snapshot,
            fixture.now,
            example = true,
            banner = null,
            zone = ZoneId.of("America/Boise"),
        )
        val widthDp = 412
        val heightDp = 915
        rule.setContent {
            Box(Modifier.requiredSize(widthDp.dp, heightDp.dp)) {
                OverviewScreen(
                    presented = shown,
                    onOpenAaps = {},
                    onSettings = {},
                    onOtherTab = {},
                    useSafeArea = false,
                    onMenu = {},
                )
            }
        }
        rule.waitForIdle()
        val density = rule.activity.resources.displayMetrics.density
        val widthPx = (widthDp * density).toInt()
        val heightPx = (heightDp * density).toInt()
        val view = rule.activity.window.decorView
        view.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, widthPx, heightPx)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        assertTrue(bitmap.width == widthPx && bitmap.height == heightPx)
        var colored = 0
        var i = 0
        while (i < bitmap.width * bitmap.height && colored < 80) {
            val x = (i * 97) % bitmap.width
            val y = ((i * 97) / bitmap.width) % bitmap.height
            if (bitmap.getPixel(x, y) != 0 && bitmap.getPixel(x, y) != 0xFF000000.toInt()) colored += 1
            i += 1
            if (i > 20000) break
        }
        // Also try drawing the first ComposeView child if the decor view came out empty.
        if (colored < 20) {
            val compose = findComposeView(view)
            if (compose != null) {
                compose.measure(
                    View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY),
                )
                compose.layout(0, 0, widthPx, heightPx)
                compose.draw(Canvas(bitmap))
            }
        }
        colored = 0
        i = 0
        while (i < 12000) {
            val x = (i * 53) % bitmap.width
            val y = (i * 89) % bitmap.height
            val p = bitmap.getPixel(x, y)
            if (p != 0 && p != 0xFF000000.toInt() && p != 0xFF121212.toInt()) colored += 1
            i += 1
        }
        assertTrue("preview was empty or a flat fill", colored > 10)
        val file = previewFile("overview-normal.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.isFile && file.length() > 1000)
    }

    private fun findComposeView(view: View): View? {
        if (view is ComposeView) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = findComposeView(view.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }
}
