package io.insulinriver.cairn.test

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import io.insulinriver.cairn.test.ui.AboutInfo
import io.insulinriver.cairn.test.ui.AboutSection
import io.insulinriver.cairn.test.ui.Night
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the Settings About section for a layout check. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w411dp-h640dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AboutPreviewTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun writeAboutSectionPng() {
        val info = AboutInfo(
            versionName = "0.4.5-shadow",
            versionCode = 11,
            gitCommit = "deadbee",
            buildTimeUtcMillis = 1_794_814_200_000L, // 2026-11-16T07:30:00Z
            buildType = "debug",
            signingSha1 = "00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33",
        )
        val widthDp = 411
        val heightDp = 420
        rule.setContent {
            Box(
                Modifier
                    .requiredSize(widthDp.dp, heightDp.dp)
                    .background(Night)
                    .padding(20.dp),
            ) {
                AboutSection(info)
            }
        }
        rule.waitForIdle()
        val density = rule.activity.resources.displayMetrics.density
        val widthPx = (widthDp * density).toInt()
        val heightPx = (heightDp * density).toInt()
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val view = rule.activity.window.decorView
        measureAndDraw(view, widthPx, heightPx, bitmap)
        var colored = countColored(bitmap)
        if (colored < 20) {
            val compose = findComposeView(view)
            if (compose != null) {
                measureAndDraw(compose, widthPx, heightPx, bitmap)
                colored = countColored(bitmap)
            }
        }
        assertTrue("about preview was empty or a flat fill ($colored)", colored > 10)
        val outputs = listOfNotNull(
            System.getenv("CAIRN_ABOUT_PREVIEW_PATH")?.let { File(it) },
            File("build/outputs/preview-settings-about.png"),
            File("../build/outputs/preview-settings-about.png"),
        )
        outputs.forEach { file ->
            file.parentFile?.mkdirs()
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        assertTrue(outputs.any { it.isFile && it.length() > 1000 })
    }

    private fun measureAndDraw(view: View, widthPx: Int, heightPx: Int, bitmap: Bitmap) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, widthPx, heightPx)
        view.draw(Canvas(bitmap))
    }

    private fun countColored(bitmap: Bitmap): Int {
        var colored = 0
        var i = 0
        while (i < 12000) {
            val x = (i * 53) % bitmap.width
            val y = (i * 89) % bitmap.height
            val p = bitmap.getPixel(x, y)
            if (p != 0 && p != 0xFF000000.toInt() && p != 0xFF121212.toInt()) colored += 1
            i += 1
        }
        return colored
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
