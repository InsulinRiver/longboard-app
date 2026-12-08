package io.insulinriver.cairn.test.glasses

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import io.insulinriver.cairn.test.model.FUTURE_SKEW
import io.insulinriver.cairn.test.model.parseBodies
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.ui.OverviewScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R19SheetTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val zone = ZoneId.of("UTC")
    private val now = Instant.parse("2026-11-24T18:00:00Z")

    @Test fun futureStampSheets() {
        val ahead = now.plus(FUTURE_SKEW).plusMillis(1)
        val phone = present(
            parseBodies(
                """{"settings":{"units":"mg/dl"}}""",
                """[{"type":"sgv","sgv":100,"date":${ahead.toEpochMilli()},"direction":"Flat"}]""",
                """[{"created_at":"$ahead","openaps":{"iob":{"iob":1.2,"time":"$ahead"}}}]""",
                "[]",
            ),
            now,
            false,
            null,
            zone,
        )
        org.junit.Assert.assertEquals(GlassesStrings.CANT_CONFIRM, phone.iob.value)
        phoneSheet("phone-future-stamp.png", phone)
        val glucoseAt = ahead.toEpochMilli()
        val iobAt = now.minusSeconds(180)
        val entries = """[{"type":"sgv","sgv":100,"date":$glucoseAt,"direction":"Flat"}]"""
        val device = """[{"created_at":"$iobAt","openaps":{"iob":{"iob":1.2,"time":"$iobAt"}}}]"""
        val card = GlassesEngine.card(entries, device, "[]", now.toEpochMilli(), true, 70.0, 180.0, true)
        org.junit.Assert.assertEquals(RangeColor.NEUTRAL, card.colorToken)
        val bitmap = checkNotNull(CardPainter.draw(card, rule.activity))
        write(bitmap, "glasses-future-stamp.png")
    }

    @Test fun sheet142ShowsTheUnit() = unitSheet(142)

    @Test fun sheet69ShowsTheUnit() = unitSheet(69)

    private fun unitSheet(mg: Int) {
        val at = now.minusSeconds(120)
        val phone = present(
            parseBodies(
                """{"settings":{"units":"mg/dl"}}""",
                """[{"type":"sgv","sgv":$mg,"date":${at.toEpochMilli()},"direction":"Flat"}]""",
                """[{"created_at":"${now.minusSeconds(180)}","openaps":{"iob":{"iob":0.4,"time":"${now.minusSeconds(180)}"}}}]""",
                "[]",
            ),
            now,
            false,
            null,
            zone,
        )
        org.junit.Assert.assertEquals("mg/dL", phone.unitsLabel)
        phoneSheet("phone-$mg-unit.png", phone)
        val entries = """[{"type":"sgv","sgv":$mg,"date":${at.toEpochMilli()},"direction":"Flat"}]"""
        val stamp = now.minusSeconds(180).toString()
        val device = """[{"created_at":"$stamp","openaps":{"iob":{"iob":1.2,"time":"$stamp"}}}]"""
        val card = GlassesEngine.card(entries, device, "[]", now.toEpochMilli(), true, 70.0, 180.0, true)
        org.junit.Assert.assertTrue(card.glucoseLine.contains("mg/dL"))
        write(checkNotNull(CardPainter.draw(card, rule.activity)), "glasses-$mg-unit.png")
    }

    private fun phoneSheet(name: String, shown: io.insulinriver.cairn.test.model.Presented) {
        rule.setContent { OverviewScreen(shown, {}, {}, {}, useSafeArea = false, onMenu = {}) }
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
        write(shot, name)
    }

    private fun write(bitmap: Bitmap, name: String) {
        val file = sheet(name)
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 1000)
    }

    private fun sheet(name: String): File {
        var dir = File(".").absoluteFile
        while (dir.parentFile != null && !File(dir, "docs/glasses-renders").isDirectory) dir = dir.parentFile ?: dir
        return File(dir, "docs/glasses-renders/$name")
    }
}
