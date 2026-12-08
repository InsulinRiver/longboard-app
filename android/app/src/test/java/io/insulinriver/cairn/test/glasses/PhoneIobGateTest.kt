package io.insulinriver.cairn.test.glasses

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.model.iobChipLabel
import io.insulinriver.cairn.test.model.parseBodies
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.ui.OverviewScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class PhoneIobGateTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val zone = ZoneId.of("UTC")
    private val now = Instant.parse("2026-11-24T18:00:00Z")

    @Test fun staleIobIsNotShown() {
        val stamp = now.minusSeconds(10 * 60)
        val shown = phone(stamp, 0.39, treatments = "[]", enacted = null)
        val gate = GlassesEngine.gateIob(0.39, stamp.toEpochMilli(), "[]", now.toEpochMilli())
        assertTrue(gate is GlassesEngine.IobGate.Unconfirmed)
        assertEquals(GlassesStrings.CANT_CONFIRM, shown.iob.value)
        assertEquals(GlassesStrings.CANT_CONFIRM, iobChipLabel(shown.iob))
        assertFalse(shown.iob.value.contains("0.39"))
    }

    @Test fun enactedIobIsNotThePhoneNumber() {
        val stamp = now.minusSeconds(3 * 60)
        val shown = phone(stamp, uploaded = null, treatments = "[]", enacted = 0.39)
        val gate = GlassesEngine.gateIob(null, null, "[]", now.toEpochMilli())
        assertTrue(gate is GlassesEngine.IobGate.Unconfirmed)
        assertEquals(GlassesStrings.CANT_CONFIRM, shown.iob.value)
        assertFalse(iobChipLabel(shown.iob).contains("0.39"))
    }

    @Test fun bolusNewerThanTheStampSaysUpdating() {
        val stamp = now.minusSeconds(3 * 60)
        val bolusAt = now.minusSeconds(60)
        val treatments = """[{"eventType":"Meal Bolus","insulin":1,"created_at":"$bolusAt"}]"""
        val shown = phone(stamp, 0.39, treatments, enacted = null)
        val gate = GlassesEngine.gateIob(0.39, stamp.toEpochMilli(), treatments, now.toEpochMilli())
        assertTrue(gate is GlassesEngine.IobGate.Updating)
        assertEquals(GlassesStrings.IOB_UPDATING, shown.iob.value)
        assertEquals(GlassesStrings.IOB_UPDATING, iobChipLabel(shown.iob))
        assertFalse(shown.iob.value.contains("0.39"))
    }

    @Test fun nullTreatmentsBodyCantConfirm() {
        val stamp = now.minusSeconds(3 * 60)
        val missing = phone(stamp, 0.39, treatments = null, enacted = null)
        org.junit.Assert.assertEquals(GlassesStrings.CANT_CONFIRM, missing.iob.value)
        val blank = phone(stamp, 0.39, treatments = "", enacted = null)
        org.junit.Assert.assertEquals(GlassesStrings.CANT_CONFIRM, blank.iob.value)
        org.junit.Assert.assertFalse(blank.iob.value.contains("0.39"))
    }

    @Test fun freshIobShowsTheNumberAndItsAge() {
        val stamp = now.minusSeconds(3 * 60)
        val treatments = """[{"eventType":"Meal Bolus","insulin":1,"created_at":"${stamp.minusSeconds(60)}"}]"""
        val shown = phone(stamp, 0.39, treatments, enacted = 1.5)
        val gate = GlassesEngine.gateIob(0.39, stamp.toEpochMilli(), treatments, now.toEpochMilli())
        assertTrue(gate is GlassesEngine.IobGate.Shown)
        assertEquals("0.39", shown.iob.value)
        assertEquals("0.39 U · 3 min", iobChipLabel(shown.iob))
        assertFalse(iobChipLabel(shown.iob).contains("1.5"))
    }

    @Test fun freshSheetShowsTheAgedNumber() {
        sheet("phone-iob-fresh.png", freshPresented())
        rule.onNodeWithText("0.39 U · 3 min").assertIsDisplayed()
    }

    @Test fun staleSheetShowsCantConfirm() {
        sheet("phone-iob-stale.png", phone(now.minusSeconds(11 * 60), 0.39, "[]", null))
        rule.onNodeWithText(GlassesStrings.CANT_CONFIRM).assertIsDisplayed()
        rule.onNodeWithText("0.39", substring = true).assertDoesNotExist()
    }

    @Test fun cantConfirmSheetHidesTheEnactedNumber() {
        sheet("phone-iob-cant-confirm.png", phone(now.minusSeconds(2 * 60), null, "[]", 0.39))
        rule.onNodeWithText(GlassesStrings.CANT_CONFIRM).assertIsDisplayed()
        rule.onNodeWithText("0.39", substring = true).assertDoesNotExist()
    }

    private fun freshPresented() = phone(
        now.minusSeconds(3 * 60),
        0.39,
        """[{"eventType":"Note","created_at":"${now.minusSeconds(30 * 60)}"}]""",
        enacted = 1.5,
    )

    private fun phone(
        stamp: Instant,
        uploaded: Double?,
        treatments: String?,
        enacted: Double?,
    ) = present(parseBodies(null, glucose(), device(stamp, uploaded, enacted), treatments), now, false, null, zone)

    private fun glucose(): String {
        val at = now.minusSeconds(2 * 60).toEpochMilli()
        return """[{"type":"sgv","sgv":142,"date":$at,"direction":"Flat"}]"""
    }

    private fun device(stamp: Instant, uploaded: Double?, enacted: Double?): String {
        val iob = if (uploaded == null) "" else ""","iob":{"iob":$uploaded,"time":"$stamp"}"""
        val enactedJson = if (enacted == null) "" else ""","enacted":{"timestamp":"$stamp","IOB":$enacted}"""
        return """[{"created_at":"$stamp","openaps":{$iob$enactedJson}}]""".replace("\"openaps\":{,", "\"openaps\":{")
    }

    private fun sheet(name: String, shown: io.insulinriver.cairn.test.model.Presented) {
        rule.setContent {
            OverviewScreen(shown, {}, {}, {}, useSafeArea = false, onMenu = {})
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
        val file = sheetFile(name)
        file.parentFile?.mkdirs()
        file.outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 1000)
    }

    private fun sheetFile(name: String): File {
        var dir = File(".").absoluteFile
        while (dir.parentFile != null && !File(dir, "docs/glasses-renders").isDirectory) {
            dir = dir.parentFile ?: dir
        }
        return File(dir, "docs/glasses-renders/$name")
    }
}
