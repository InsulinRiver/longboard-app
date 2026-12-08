package io.insulinriver.cairn.test

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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

/** Same overview render at font scale 1.3, for the layout check. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 1.3f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OverviewLargeFontPreviewTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun writeLargeFontPreview() {
        val json = checkNotNull(
            javaClass.classLoader?.getResourceAsStream("example/preview.json")
                ?: rule.activity.assets.open("example/preview.json"),
        ).bufferedReader().use { it.readText() }
        val fixture = parseFixture(json)
        val shown = present(fixture.snapshot, fixture.now, example = true, banner = null, zone = ZoneId.of("America/Boise"))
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
                    onAbout = {},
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
        val compose = findComposeView(view)
        if (compose != null) {
            compose.measure(
                View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY),
            )
            compose.layout(0, 0, widthPx, heightPx)
            compose.draw(Canvas(bitmap))
        }
        val file = previewFile("overview-font-1.3.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.isFile && file.length() > 1000)
    }

    private fun findComposeView(view: View): View? {
        if (view is ComposeView) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                findComposeView(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }
}
