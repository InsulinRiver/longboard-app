package io.insulinriver.cairn.test.glasses

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.meta.wearable.dat.core.types.RegistrationState
import io.insulinriver.cairn.test.model.parseBodies
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.net.GetResult
import io.insulinriver.cairn.test.net.NightscoutTransport
import io.insulinriver.cairn.test.ui.GlassesViewContent
import io.insulinriver.cairn.test.ui.OverviewScreen
import io.insulinriver.cairn.test.ui.linkStatusLine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
class R20SheetTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val now = Instant.parse("2026-11-24T18:05:00Z")

    @Test fun liveNoUnitsSheet() {
        val card = card(GetResult(200, "{}"))
        assertTrue(card.glucoseLine.contains("mg/dL"))
        assertFalse(card.spoken.contains("Can't reach"))
        val bitmap = checkNotNull(CardPainter.draw(card, rule.activity))
        assertFalse(exampleInk(bitmap))
        write(bitmap, "r20-live-no-units.png")
        val phone = phone()
        rule.setContent { OverviewScreen(phone, {}, {}, {}, useSafeArea = false, onMenu = {}) }
        rule.waitForIdle()
        write(decor(), "r20-phone-no-units.png")
    }

    @Test fun exampleSourceSheet() {
        val card = card(GetResult(200, """{"settings":{"units":"mg/dl"}}"""))
        val field = card.javaClass.declaredFields.firstOrNull { it.name == "example" }
        assertNotNull(field)
        field!!.isAccessible = true
        field.set(card, true)
        val bitmap = checkNotNull(CardPainter.draw(card, rule.activity))
        assertTrue(exampleInk(bitmap))
        write(bitmap, "r20-example-data.png")
    }

    @Test fun registeredSendSheet() {
        val status = linkStatusLine(RegistrationState.REGISTERED, null, false)
        assertTrue(status.startsWith("Registered"))
        assertFalse(status.contains("Developer Mode off"))
        assertFalse(status.contains("DISCONNECTED"))
        val sent = lastSent(now.toEpochMilli(), ZoneId.of("UTC"))
        assertTrue(sent.startsWith("Last sent to glasses "))
        rule.setContent {
            GlassesViewContent(
                bitmap = null,
                status = status + "\n" + sent,
                error = null,
                onBack = {},
                onRefresh = {},
                onConnect = {},
                onSend = {},
            )
        }
        rule.waitForIdle()
        write(decor(), "r20-registered-sent.png")
    }

    private fun lastSent(millis: Long, zone: ZoneId): String {
        val method = Class.forName("io.insulinriver.cairn.test.ui.GlassesViewScreenKt").methods
            .firstOrNull { it.name == "lastSentLine" }
        assertNotNull(method)
        return method!!.invoke(null, millis, zone) as String
    }

    private fun card(status: GetResult): GlassesCard {
        val t = now.toEpochMilli()
        val glucoseAt = t - 120_000
        val iobAt = t - 180_000
        val stamp = Instant.ofEpochMilli(iobAt).toString()
        val transport = NightscoutTransport { url, _ ->
            if (url.contains("status.json")) status
            else if (url.contains("entries")) GetResult(200, """[{"type":"sgv","sgv":142,"date":$glucoseAt,"direction":"Flat"}]""")
            else if (url.contains("devicestatus")) GetResult(200, """[{"created_at":"$stamp","openaps":{"iob":{"iob":1.2,"time":"$stamp"}}}]""")
            else GetResult(200, "[]")
        }
        val pull = GlassesFetch.pullWithStatus(transport, "https://ns.example", "example-0123456789abcdef", t)
        val spoken = if (pull.statusOk) spokenWithUnit(GlassesEngine.card(pull.entries, pull.device, pull.treatments, t, pull.unitIsMgdl, if (pull.unitIsMgdl) 70.0 else 3.9, if (pull.unitIsMgdl) 180.0 else 10.0, true).spoken, pull.unitIsMgdl) else GlassesEngine.card(pull.entries, pull.device, pull.treatments, t, pull.unitIsMgdl, 70.0, 180.0, true).spoken
        val engine = GlassesEngine.card(pull.entries, pull.device, pull.treatments, t, pull.unitIsMgdl, if (pull.unitIsMgdl) 70.0 else 3.9, if (pull.unitIsMgdl) 180.0 else 10.0, true)
        return if (pull.statusOk) engine.copy(spoken = spoken) else engine
    }

    private fun phone() = present(
        parseBodies(
            """{"status":"ok"}""",
            """[{"type":"sgv","sgv":142,"date":${now.minusSeconds(120).toEpochMilli()},"direction":"Flat"}]""",
            "[]",
            "[]",
        ),
        now,
        false,
        null,
        ZoneId.of("UTC"),
    )

    private fun exampleInk(bitmap: Bitmap): Boolean {
        var ink = 0
        for (y in 30 until 80) {
            for (x in 420 until 590) {
                val rgb = bitmap.getPixel(x, y) and 0xFFFFFF
                val r = (rgb shr 16) and 0xFF
                val g = (rgb shr 8) and 0xFF
                val b = rgb and 0xFF
                if (b > r + 20 && g > r && b > 40) ink += 1
            }
        }
        return ink > 20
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
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 500)
    }
}
