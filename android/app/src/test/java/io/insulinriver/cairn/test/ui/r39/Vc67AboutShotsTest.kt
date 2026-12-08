package io.insulinriver.cairn.test.ui.r39

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.insulinriver.cairn.test.ui.AboutSafetyPage
import io.insulinriver.cairn.test.ui.DebugMode
import io.insulinriver.cairn.test.ui.ShadowScaffold
import io.insulinriver.cairn.test.ui.SignInDiagnostic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the version-67 About page and the host dock for review. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h1800dp-night-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Vc67AboutShotsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun aboutPageWithDebugAndDiagnosticsOpen() {
        DebugMode.setEnabled(rule.activity, true)
        SignInDiagnostic.technical = "Package io.example.app. Signing SHA-1 CC:DD. status 10"
        rule.setContent { AboutSafetyPage(onBack = {}) }
        rule.onNodeWithText("Diagnostics").performClick()
        rule.onNodeWithText("Sign-in details and logs").assertIsDisplayed()
        rule.onNodeWithText("Save Gemini key").assertIsDisplayed()
        rule.onNodeWithText("Test past receipts").assertIsDisplayed()
        rule.onNodeWithText("Delete everything").assertIsDisplayed()
        rule.onNodeWithText("GC CONCEPT · EXAMPLE").assertDoesNotExist()
        save("about-debug-expanded.png")
    }

    @Test fun bottomBarIsTodayWhyAapsSettingsDebug() {
        rule.setContent {
            ShadowScaffold("Today", {}, showDebug = true, showAaps = true) {
                Box(Modifier.fillMaxSize())
            }
        }
        val labels = listOf("Today", "Why", "AAPS", "Settings", "Debug")
        val lefts = labels.map { label ->
            label to rule.onNodeWithText(label).fetchSemanticsNode().boundsInRoot.left
        }
        assertEquals(labels, lefts.sortedBy { it.second }.map { it.first })
        save("bottom-bar.png")
    }

    private fun save(name: String) {
        rule.waitForIdle()
        val density = rule.activity.resources.displayMetrics.density
        val width = (412 * density).toInt()
        val height = (1800 * density).toInt()
        val view = rule.activity.window.decorView
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, height)
        val full = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(full))
        val shot = cropToInk(full)
        val file = File(screenDir(), name)
        file.parentFile?.mkdirs()
        file.outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 1000)
    }

    private fun cropToInk(shot: Bitmap): Bitmap {
        val bg = shot.getPixel(shot.width / 2, 8)
        fun empty(y: Int): Boolean {
            var x = 0
            while (x < shot.width) {
                if (shot.getPixel(x, y) != bg) return false
                x += 8
            }
            return true
        }
        var top = 0
        var bottom = shot.height - 1
        while (top < bottom && empty(top)) top++
        while (bottom > top && empty(bottom)) bottom--
        val pad = (16 * rule.activity.resources.displayMetrics.density).toInt()
        val y0 = (top - pad).coerceAtLeast(0)
        val y1 = (bottom + pad).coerceAtMost(shot.height - 1)
        return Bitmap.createBitmap(shot, 0, y0, shot.width, y1 - y0 + 1)
    }

    private fun screenDir(): File {
        var dir = File(".").absoluteFile
        while (dir.parentFile != null && !File(dir, "android/app/build.gradle.kts").isFile) {
            dir = dir.parentFile ?: dir
        }
        return File(dir, "docs/screens/vc67")
    }
}
