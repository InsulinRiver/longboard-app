package io.insulinriver.cairn.test

import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.io.File
import io.insulinriver.cairn.test.aaps.aapsOpenMessage
import io.insulinriver.cairn.test.aaps.openSavedAaps
import io.insulinriver.cairn.test.model.blankPresented
import io.insulinriver.cairn.test.model.parseFixture
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.ui.OverviewScreen
import java.time.Duration
import java.time.ZoneId

/** Layout preview from the built-in example file. Ignores any incoming extras. */
class ExampleOverviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyCairnBars()
        showExample(shift = Duration.ZERO, asset = "example/overview.json")
    }
}

/** Same example, with the clock moved forward so the values are stale. */
class ExampleStaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyCairnBars()
        showExample(shift = Duration.ofHours(3), asset = "example/overview.json")
    }
}

/** Example file with no readings, so every value is a dash. */
class ExampleEmptyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyCairnBars()
        showExample(shift = Duration.ZERO, asset = "example/empty.json")
    }
}

private fun ComponentActivity.showExample(shift: Duration, asset: String) {
    val presented = try {
        val json = assets.open(asset).bufferedReader().use { it.readText() }
        val fixture = parseFixture(json)
        present(
            fixture.snapshot,
            fixture.now.plus(shift),
            example = true,
            banner = null,
            zone = ZoneId.of("UTC"),
        )
    } catch (_: Exception) {
        blankPresented("Example data couldn't be read.")
    }
    setContent {
        var note by remember { mutableStateOf<String?>(null) }
        OverviewScreen(
            presented = presented,
            onOpenAaps = { note = aapsOpenMessage(openSavedAaps(this)) },
            onSettings = null,
            onOtherTab = {},
            note = note,
        )
    }
    captureWhenDrawn()
}

/** Writes the rendered example window so a debug pull can save it. Example data only. */
private fun ComponentActivity.captureWhenDrawn() {
    window.decorView.postDelayed({
        val view = window.decorView
        val w = view.width
        val h = view.height
        val note = File(filesDir, "${javaClass.simpleName}.txt")
        if (w <= 0 || h <= 0) {
            note.writeText("no size")
            return@postDelayed
        }
        val drawn = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(drawn))
        File(filesDir, "${javaClass.simpleName}-draw.png").outputStream().use {
            drawn.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        val copied = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        PixelCopy.request(window, copied, { code ->
            note.writeText("pixelcopy=$code ${w}x$h")
            if (code == PixelCopy.SUCCESS) {
                File(filesDir, "${javaClass.simpleName}.png").outputStream().use {
                    copied.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }, Handler(Looper.getMainLooper()))
    }, 1200)
}
