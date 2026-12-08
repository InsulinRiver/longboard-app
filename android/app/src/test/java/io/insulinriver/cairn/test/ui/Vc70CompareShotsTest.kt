package io.insulinriver.cairn.test.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Built screen on the left, reference PNG on the right. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Vc70CompareShotsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun mealInRange() = pair("vc70-t3-in-range", "T3-meal-in-range.png") { PastMealFrame("In range", "No 3 readings in a row outside 70–180 mg/dL.", "ok") }
    @Test fun mealHigh() = pair("vc70-t4-rose-high", "T4-meal-rose-high.png") { PastMealFrame("Rose high", "EXAMPLE. Readings went above 180 mg/dL.", "high") }
    @Test fun mealLow() = pair("vc70-t5-below-54", "T5-meal-below-54.png") { PastMealFrame("Lowest reading below 54", "EXAMPLE. A reading was under 54 mg/dL.", "low") }
    @Test fun savedMeals() = pair("vc70-t8-saved", "T8-saved-meals.png") {
        UsualScreen(rows = emptyList(), onRemove = {})
    }
    @Test fun why() = pair("vc70-w1-why", "W1-why.png") { WhyScreen(emptyList()) }
    @Test fun about() = pair("vc70-b1-about", "B1-about.png") { AboutSafetyPage(onBack = {}) }
    @Test fun aboutTechnical() = pair("vc70-b2-about-technical", "B2-about-technical.png") { AboutSafetyPage(onBack = {}) }
    @Test fun dynamicColor() = pair("vc70-p11-dynamic", "P11-settings-dynamic-color.png") {
        PrivacyScreen(gmailOn = false, onGmail = {}, onDisconnect = {}, onNightscout = {}, onOverview = {}, onExample = {}, onErase = {}, portal = "", onPortal = {}, isf = "", cr = "", basal = "", onIsf = {}, onCr = {}, onBasal = {}, onSaveBaseline = {})
    }
    @Test fun settings() = pair("vc70-p1-settings", "P1-settings.png") {
        PrivacyScreen(
            gmailOn = true,
            onGmail = {},
            onDisconnect = {},
            onNightscout = {},
            onOverview = {},
            onExample = {},
            onErase = {},
            portal = "",
            onPortal = {},
            isf = "",
            cr = "",
            basal = "",
            onIsf = {},
            onCr = {},
            onBasal = {},
            onSaveBaseline = {},
        )
    }
    @Test fun debug() = pair("vc70-d1-debug", "D1-debug.png") { DebugReceiptPage() }

    private fun pair(name: String, designFile: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.setContent { content() }
        rule.waitForIdle()
        val density = rule.activity.resources.displayMetrics.density
        val width = (412 * density).toInt().coerceAtLeast(1)
        val height = (915 * density).toInt().coerceAtLeast(1)
        val view = rule.activity.window.decorView
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        val left = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(left))
        val source = BitmapFactory.decodeFile(designPng(designFile).absolutePath)
        val right = Bitmap.createScaledBitmap(source, width, height, true)
        val both = Bitmap.createBitmap(width * 2 + 16, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(both)
        canvas.drawColor(android.graphics.Color.BLACK)
        canvas.drawBitmap(left, 0f, 0f, null)
        canvas.drawBitmap(right, width + 16f, 0f, null)
        val dir = File("/opt/cursor/artifacts")
        dir.mkdirs()
        File(dir, "$name.png").outputStream().use { both.compress(Bitmap.CompressFormat.PNG, 100, it) }
        check(File(dir, "$name.png").length() > 1000)
    }

    private fun designPng(name: String): File {
        val override = System.getProperty("longboard.repo.root") ?: System.getenv("LONGBOARD_REPO")
        val starts = listOfNotNull(override?.let { File(it) }, File(".").absoluteFile)
        for (start in starts) {
            var dir: File? = start
            while (dir != null) {
                val hit = File(dir, "design/material-v1/png/$name")
                if (hit.isFile) return hit
                dir = dir.parentFile
            }
        }
        error("design png not found: $name")
    }
}
