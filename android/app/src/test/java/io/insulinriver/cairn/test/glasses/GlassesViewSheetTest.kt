package io.insulinriver.cairn.test.glasses

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import io.insulinriver.cairn.test.net.GetResult
import io.insulinriver.cairn.test.net.NightscoutTransport
import io.insulinriver.cairn.test.ui.GlassesViewContent
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.net.URI
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlassesViewSheetTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun normalFixtureSheet() {
        val now = Instant.parse("2026-11-24T18:00:00Z").toEpochMilli()
        val picture = hudPicture(NormalGet(now), "https://ns.example", "glasses-0123456789abcdef", now, rule.activity)
        rule.setContent {
            GlassesViewContent(
                bitmap = picture.bitmap,
                status = "Not connected",
                error = null,
                onBack = {},
                onRefresh = {},
                onConnect = {},
                onSend = {},
            )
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
        val file = sheet("glasses-view.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        org.junit.Assert.assertTrue(file.length() > 1000)
    }

    private fun sheet(name: String): File {
        var dir = File(".").absoluteFile
        while (dir.parentFile != null && !File(dir, "docs/glasses-renders").isDirectory) {
            dir = dir.parentFile ?: dir
        }
        return File(dir, "docs/glasses-renders/$name")
    }
}

private class NormalGet(private val now: Long) : NightscoutTransport {
    override fun get(url: String, token: String): GetResult {
        val body = when (URI(url).path) {
            "/api/v1/status.json" -> """{"settings":{"units":"mg/dl"}}"""
            "/api/v1/entries.json" -> {
                val older = listOf(180 to 128, 120 to 134, 60 to 138, 20 to 141)
                val rows = older.joinToString(",") { (ago, mg) ->
                    """{"type":"sgv","sgv":$mg,"date":${now - ago * 60_000L}}"""
                }
                val at = now - 3 * 60_000L
                "[$rows,{\"type\":\"sgv\",\"sgv\":142,\"date\":$at,\"direction\":\"Flat\"}]"
            }
            "/api/v1/devicestatus.json" -> {
                val at = now - 4 * 60_000L
                val stamp = Instant.ofEpochMilli(at).toString()
                """[{"created_at":"$stamp","openaps":{"iob":{"iob":1.2,"time":"$stamp"}}}]"""
            }
            "/api/v1/treatments.json" -> "[]"
            else -> return GetResult(404, "")
        }
        return GetResult(200, body)
    }
}
