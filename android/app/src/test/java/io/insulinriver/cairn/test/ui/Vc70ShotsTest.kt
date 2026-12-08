package io.insulinriver.cairn.test.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import io.insulinriver.cairn.test.ShadowModel
import io.insulinriver.cairn.test.aapsdirect.AapsBroadcastParser
import io.insulinriver.cairn.test.aapsdirect.AapsDirectStore
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.shadow.SetupState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.ZoneId

/** Synthetic frames for the vc70 bundle. No personal health data. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Vc70ShotsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun safety() = flow("vc70-s1-safety", SetupState())
    @Test fun gmail() = flow("vc70-s2-gmail", SetupState(promise = true))
    @Test fun gmailConnected() = flow("vc70-s3-gmail-connected", SetupState(promise = true), preview = "gmail-done")
    @Test fun nightscout() = flow("vc70-s4-nightscout", SetupState(promise = true, gmail = "skipped"))
    @Test fun nightscoutError() = flow("vc70-s5-nightscout-error", SetupState(promise = true, gmail = "connected"), "Couldn't connect. Try again.")
    @Test fun nightscoutConnected() = flow("vc70-s6-nightscout-connected", SetupState(promise = true, gmail = "connected"), preview = "nightscout-done")
    @Test fun notifications() = flow("vc70-s7-notifications", SetupState(promise = true, gmail = "skipped", nightscout = "skipped"))
    @Test fun restore() = flow("vc70-s8-restore", SetupState(promise = true, done = true), restore = true, gmail = true, nightscout = true, notifications = true)

    private fun flow(name: String, setup: SetupState, error: String? = null, restore: Boolean = false, gmail: Boolean = false, nightscout: Boolean = false, notifications: Boolean = false, preview: String? = null) {
        shot(name) {
            SetupFlow(setup, gmail, nightscout, notifications, restore, {}, {}, { _, _ -> }, error, {}, preview)
        }
    }

    @Test fun aapsBroadcast() {
        shotOverview("vc70-aaps-6h", spike = false)
    }

    @Test fun aapsSpike() {
        shotOverview("vc70-aaps-spike-400", spike = true)
    }

    private fun shotOverview(name: String, spike: Boolean) {
        val app = rule.activity.application
        val end = Instant.parse("2026-12-07T18:00:00Z")
        val count = if (spike) 10 else 72
        val store = AapsDirectStore(app)
        repeat(count) { index ->
            val at = end.minusSeconds((count - 1L - index) * 5L * 60L).toEpochMilli()
            val mg = if (spike) 50.0 + index * (350.0 / 9.0) else 108.0 + kotlin.math.sin(index / 8.0) * 22.0
            val direction = if (spike && index == count - 1) "DoubleUp" else "Flat"
            store.ingest(
                AapsBroadcastParser.ACTION_SGV,
                """[{"device":"G6","mills":$at,"isValid":true,"mgdl":$mg,"direction":"$direction"}]""",
                at,
            )
            store.ingestCompanion(AapsBroadcastParser.companionFromNumbers(iob = 0.6 + index * 0.02, cob = 12.0, profile = "Example Loop"), at)
        }
        val presented = present(store.snapshot()!!, end, example = true, banner = null, zone = ZoneId.of("UTC"))
        shot(name) {
            OverviewScreen(presented, {}, {}, {}, useSafeArea = false, onMenu = {}, showDock = false)
        }
    }

    @Test fun todayAfterSetup() {
        shot("vc70-today") {
            TodayScreen(
                rows = emptyList(),
                message = null,
                onOpen = {},
                onDismiss = {},
                onClearAll = {},
                onCheckMail = {},
                gmailConnected = true,
                finishSetupCount = 1,
                onWeekly = {},
            )
        }
    }

    @Test fun aapsSettings() {
        shot("vc70-settings-aaps") {
            PrivacyScreen(
                gmailOn = false,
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
                page = "aaps",
            )
        }
    }

    @Test fun mailChecks() {
        val app = rule.activity.application
        val log = File(app.filesDir, "cairn/mail-log.txt")
        log.parentFile?.mkdirs()
        log.writeText("2026-12-07T18:00:00Z code=ok http=200\nbanner Checked 3 emails, no food receipts.\n")
        shot("vc70-mail-checks") {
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
                page = "mail",
            )
        }
    }

    private fun shot(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.setContent { content() }
        rule.waitForIdle()
        val dir = File("/opt/cursor/artifacts")
        dir.mkdirs()
        val file = File(dir, "$name.png")
        val density = rule.activity.resources.displayMetrics.density
        val width = (412 * density).toInt().coerceAtLeast(1)
        val height = (915 * density).toInt().coerceAtLeast(1)
        val view = rule.activity.window.decorView
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        check(file.length() > 1000)
    }
}
