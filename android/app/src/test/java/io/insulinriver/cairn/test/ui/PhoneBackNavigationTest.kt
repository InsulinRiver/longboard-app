package io.insulinriver.cairn.test.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.insulinriver.cairn.test.ShadowModel
import io.insulinriver.cairn.test.model.Snapshot
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.onboard.OnboardingBoard
import io.insulinriver.cairn.test.onboard.OnboardingScreen
import io.insulinriver.cairn.test.onboard.OnboardingStep
import io.insulinriver.cairn.test.onboard.stepBack
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.SetupState
import io.insulinriver.cairn.test.shadow.UsualRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class PhoneBackNavigationTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun systemBackFromAapsSettingsReturnsToSettings() {
        val model = showReady()
        openSettingsPage("AAPS & Nightscout")
        rule.onNodeWithText("Nightscout read token").assertIsDisplayed()
        pressSystemBack()
        rule.onNodeWithTag("search-settings").assertIsDisplayed()
        rule.onNodeWithText("Nightscout read token").assertDoesNotExist()
        assertEquals("Settings", model.tab)
        assertFalse(rule.activity.isFinishing)
        saveShot("backnav-after-system.png")
    }

    @Test fun inAppArrowFromAapsSettingsMatchesSystemBack() {
        showReady()
        openSettingsPage("AAPS & Nightscout")
        rule.onNodeWithTag("nav-back").performClick()
        rule.onNodeWithTag("search-settings").assertIsDisplayed()
        rule.onNodeWithText("Nightscout read token").assertDoesNotExist()
        assertFalse(rule.activity.isFinishing)
        saveShot("backnav-after-arrow.png")
    }

    @Test fun backFromEverySettingsSubScreenReturnsToItsParent() {
        showReady()
        listOf("Gmail", "AAPS & Nightscout", "Health Connect", "Meta glasses", "Mail checks", "About & safety").forEach { title ->
            openSettingsPage(title)
            pressSystemBack()
            rule.onNodeWithTag("search-settings").performScrollTo().assertIsDisplayed()
        }
        openSettingsPage("Mail checks")
        rule.onNodeWithText("Mail log").performClick()
        pressSystemBack()
        rule.onNodeWithText("Automatic checks").assertIsDisplayed()
        rule.onNodeWithTag("nav-back").performClick()
        rule.onNodeWithTag("search-settings").performScrollTo().assertIsDisplayed()
        DebugMode.setEnabled(rule.activity, true)
        openSettingsPage("About & safety")
        rule.onNodeWithText("Test past receipts").performClick()
        rule.onNodeWithText("Load recent receipts to inspect them on this phone.").assertIsDisplayed()
        pressSystemBack()
        rule.onNodeWithText("About & safety").assertIsDisplayed()
        rule.onNodeWithTag("nav-back").performClick()
        rule.onNodeWithTag("search-settings").performScrollTo().assertIsDisplayed()
    }

    @Test fun backFromASubScreenInEachOtherTabReturnsToThatRoot() {
        val model = showReady()
        model.rows = listOf(meal("m1"), meal("m2"))
        rule.waitForIdle()
        rule.onNodeWithTag("receipt-m1").performClick()
        rule.onNodeWithText("Open AAPS?").assertIsDisplayed()
        pressSystemBack()
        rule.onNodeWithText("Saved meals").assertIsDisplayed()
        rule.onNodeWithText("Open AAPS?").assertDoesNotExist()
        assertEquals("Today", model.tab)
        assertFalse(rule.activity.isFinishing)

        rule.onNodeWithText("Why").performClick()
        rule.onNodeWithText("Show the 2 receipts").assertIsDisplayed().performClick()
        rule.onNodeWithText("Hide the other receipts").assertIsDisplayed()
        pressSystemBack()
        rule.onNodeWithText("Show the 2 receipts").assertIsDisplayed()
        rule.onNodeWithText("What Longboard did, and why").assertIsDisplayed()
        assertEquals("Why", model.tab)

        rule.onNodeWithText("AAPS").performClick()
        rule.onNodeWithText("Glasses view").performClick()
        rule.onNodeWithText("Connect glasses").assertIsDisplayed()
        pressSystemBack()
        rule.onNodeWithText("Open AAPS").assertIsDisplayed()
        rule.onNodeWithText("Connect glasses").assertDoesNotExist()
        assertEquals("Loop", model.tab)
        assertFalse(rule.activity.isFinishing)
    }

    @Test fun backOnANonTodayRootGoesToTodayAndTodayRootFinishes() {
        val model = showReady()
        rule.onNodeWithText("Why").performClick()
        rule.onNodeWithText("What Longboard did, and why").assertIsDisplayed()
        pressSystemBack()
        rule.onNodeWithText("Gmail isn't connected").assertIsDisplayed()
        assertEquals("Today", model.tab)

        rule.onNodeWithText("AAPS").performClick()
        rule.onNodeWithText("Open AAPS").assertIsDisplayed()
        pressSystemBack()
        assertEquals("Today", model.tab)
        rule.onNodeWithText("Gmail isn't connected").assertIsDisplayed()

        rule.onNodeWithText("Settings").performClick()
        rule.onNodeWithTag("search-settings").assertIsDisplayed()
        pressSystemBack()
        assertEquals("Today", model.tab)
        assertFalse(rule.activity.isFinishing)
        pressSystemBack()
        assertTrue(rule.activity.isFinishing)
    }

    @Test fun reselectPopsToRootAndSwitchingTabsKeepsTheStack() {
        showReady()
        openSettingsPage("AAPS & Nightscout")
        rule.onNodeWithText("Why").performClick()
        rule.onNodeWithText("What Longboard did, and why").assertIsDisplayed()
        rule.onNodeWithText("Settings").performClick()
        rule.onNodeWithText("Nightscout read token").assertIsDisplayed()
        rule.onNodeWithText("Settings").performClick()
        rule.onNodeWithTag("search-settings").assertIsDisplayed()
        rule.onNodeWithText("Nightscout read token").assertDoesNotExist()
    }

    @Test fun photoChooserClosesBeforeTheSaveScreen() {
        val model = showReady()
        model.usuals = listOf(
            UsualRow("u1", "Soup", "", "sig", "2026-11-24T18:00:00Z", "2026-11-24T18:00:00Z", 12, null),
        )
        rule.onNodeWithText("Saved meals").performClick()
        rule.onNodeWithText("Save a meal").performClick()
        rule.onNodeWithText("Add a photo").performClick()
        rule.onNodeWithText("Take a photo").assertIsDisplayed()
        pressSystemBack()
        rule.onNodeWithText("Take a photo").assertDoesNotExist()
        rule.onNodeWithText("Save this meal").assertIsDisplayed()
        assertFalse(rule.activity.isFinishing)
        pressSystemBack()
        rule.onNodeWithText("Save a meal").assertIsDisplayed()
    }

    @Test fun setupIsForwardOnlyAndSafetyBackLeaves() {
        val model = ShadowModel()
        model.setup = SetupState(promise = false, done = false)
        host(model)
        rule.onNodeWithText("I understand").assertIsDisplayed()
        rule.onNodeWithText("Go to today").assertDoesNotExist()
        pressSystemBack()
        assertTrue(rule.activity.isFinishing)
    }

    @Test fun onboardingBackMatchesTheArrowAndClosesNightscoutFirst() {
        var board = OnboardingBoard(step = OnboardingStep.Aaps).let { it.copy(nightscoutOpen = true) }
        assertEquals(OnboardingStep.Aaps, board.stepBack()?.step)
        assertFalse(board.stepBack()!!.nightscoutOpen)
        board = OnboardingBoard(step = OnboardingStep.Gmail)
        assertEquals(OnboardingStep.Aaps, board.stepBack()?.step)
        assertNull(OnboardingBoard(step = OnboardingStep.Health).stepBack())
        rule.setContent {
            OnboardingScreen(
                board = OnboardingBoard(step = OnboardingStep.Gmail),
                live = io.insulinriver.cairn.test.onboard.ConnectionLive(),
                onChange = {},
                onConnectHealth = {},
                onConnectGmail = {},
                onConnectGlasses = {},
                onSaveNightscout = { _, _ -> },
            )
        }
        rule.onNodeWithText("Gmail receipts").assertIsDisplayed()
        assertTrue(rule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
    }

    @Test fun rotationKeepsTheSettingsSubScreen() {
        val tester = StateRestorationTester(rule)
        val model = ShadowModel()
        model.setup = SetupState(promise = true, done = true)
        val presented = present(Snapshot(), Instant.parse("2026-11-24T18:00:00Z"), true, null, ZoneId.of("UTC"))
        tester.setContent {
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
        rule.onNodeWithText("Settings").performClick()
        rule.onNodeWithText("AAPS & Nightscout").performClick()
        rule.onNodeWithText("Nightscout read token").assertIsDisplayed()
        tester.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Nightscout read token").assertIsDisplayed()
        rule.onNodeWithTag("search-settings").assertDoesNotExist()
    }

    @Test fun manifestEnablesPredictiveBack() {
        val manifest = sourceFile("src/main/AndroidManifest.xml")
        assertNotNull(manifest)
        val text = manifest!!.readText()
        assertTrue(text.contains("android:enableOnBackInvokedCallback=\"true\""))
        val nav = sourceFile("src/main/java/io/insulinriver/cairn/test/ui/PhoneNav.kt")!!.readText()
        assertTrue(nav.contains("NavHost"))
        assertFalse(nav.contains("onBackPressed("))
    }

    private fun showReady(): ShadowModel {
        val model = ShadowModel()
        model.setup = SetupState(promise = true, done = true)
        host(model)
        return model
    }

    private fun host(model: ShadowModel) {
        val presented = present(Snapshot(), Instant.parse("2026-11-24T18:00:00Z"), true, null, ZoneId.of("UTC"))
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
        rule.waitForIdle()
    }

    private fun openSettingsPage(title: String) {
        rule.onNodeWithText("Settings").performClick()
        rule.onNodeWithTag("search-settings").assertIsDisplayed()
        rule.onNodeWithText(title).performScrollTo().performClick()
        rule.waitForIdle()
    }

    private fun pressSystemBack() {
        rule.activity.onBackPressedDispatcher.onBackPressed()
        rule.waitForIdle()
    }

    private fun meal(id: String) = DecisionRow(
        id = id,
        recordedAt = Instant.now().toString(),
        messageId = id,
        outcome = "ALLOW",
        shownAs = "SKIP",
        rule = "same",
        reason = "Same reason",
        question = "",
        answer = "yes",
        grams = 10,
        sources = "",
        handoff = "allowed",
        detail = """{"from":"Cafe"}""",
    )

    private fun saveShot(name: String) {
        val dir = File("/opt/cursor/artifacts")
        dir.mkdirs()
        val file = File(dir, name)
        val density = rule.activity.resources.displayMetrics.density
        val widthPx = (412 * density).toInt().coerceAtLeast(1)
        val heightPx = (915 * density).toInt().coerceAtLeast(1)
        val view = rule.activity.window.decorView
        view.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, widthPx, heightPx)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        check(file.length() > 1000) { "missing ${file.path}" }
    }

    private fun sourceFile(path: String): File? {
        val direct = File(path)
        if (direct.isFile) return direct
        val nested = File("android/app/$path")
        if (nested.isFile) return nested
        val app = File("app/$path")
        if (app.isFile) return app
        return null
    }
}
