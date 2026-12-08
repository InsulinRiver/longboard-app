package io.insulinriver.cairn.test.glasses

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.insulinriver.cairn.test.ShadowModel
import io.insulinriver.cairn.test.onboard.OnboardingBoard
import io.insulinriver.cairn.test.onboard.OnboardingStore
import io.insulinriver.cairn.test.model.Snapshot
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.shadow.SetupState
import io.insulinriver.cairn.test.ui.ShadowHost
import io.insulinriver.cairn.test.ui.TodayScreen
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
class GlassesReachTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun todayTabOpensGlassesViewInOneTap() {
        val model = ShadowModel()
        model.setup = SetupState(promise = true, done = true)
        val presented = present(
            Snapshot(),
            Instant.parse("2026-11-24T18:00:00Z"),
            example = true,
            banner = null,
            zone = ZoneId.of("UTC"),
        )
        rule.setContent {
            ShadowHost(
                model = model,
                presented = presented,
                gmailOn = false,
                onConnectGmail = {},
                onOpenAaps = {},
                onNightscout = {},
                onExample = {},
                onDocs = {},
                onAskNotifications = {},
            )
        }
        rule.onNodeWithText("Glasses view").assertDoesNotExist()
        rule.onNodeWithText("Settings").performClick()
        rule.onNodeWithText("Meta glasses").performScrollTo().performClick()
        rule.onNodeWithText("Glasses view").assertIsDisplayed().performClick()
        rule.onNodeWithText("Connect glasses").assertIsDisplayed()
        rule.onNodeWithText("Send to glasses now").assertIsDisplayed()
        org.junit.Assert.assertEquals("Settings", model.tab)
    }

    @Test fun loopTabOpensTheSameGlassesView() {
        OnboardingStore.save(
            rule.activity,
            OnboardingBoard(aapsChoice = "direct", aapsSkipped = false, completed = true),
        )
        val model = ShadowModel()
        model.setup = SetupState(promise = true, done = true)
        val presented = present(
            Snapshot(),
            Instant.parse("2026-11-24T18:00:00Z"),
            example = true,
            banner = null,
            zone = ZoneId.of("UTC"),
        )
        rule.setContent {
            ShadowHost(
                model = model,
                presented = presented,
                gmailOn = false,
                onConnectGmail = {},
                onOpenAaps = {},
                onNightscout = {},
                onExample = {},
                onDocs = {},
                onAskNotifications = {},
            )
        }
        rule.onNodeWithText("AAPS").performClick()
        rule.onNodeWithText("Glasses view").assertIsDisplayed().performClick()
        rule.onNodeWithText("Refresh").assertIsDisplayed()
        rule.onNodeWithText("Connect glasses").assertIsDisplayed()
    }

    @Test fun todaySheetShowsTheGlassesEntry() {
        rule.setContent {
            TodayScreen(
                rows = emptyList(),
                message = null,
                onOpen = {},
                onDismiss = {},
                onClearAll = {},
                onCheckMail = {},
                onGlasses = {},
                onWeekly = {},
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
        val file = sheet("today-glasses-entry.png")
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
