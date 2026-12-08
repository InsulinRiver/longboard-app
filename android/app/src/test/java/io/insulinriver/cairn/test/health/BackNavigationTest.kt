package io.insulinriver.cairn.test.health

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BackNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun backFromSettingsGoesHome() {
        assertEquals("home", dest(showSettings = true, settingsReturn = "overview"))
        assertEquals("home", dest(showSettings = true, settingsReturn = "home"))
        assertEquals("shadow", dest(showSettings = true, settingsReturn = "shadow", showOverview = false))
    }

    @Test fun backFromTheAapsPickerReturnsToSettings() {
        assertEquals("settings", dest(showSettings = true, showAapsPicker = true, settingsReturn = "overview"))
    }

    @Test fun backFromAboutGlassesAndNotBuiltGoesHome() {
        assertEquals("home", dest(showAbout = true))
        assertEquals("home", dest(showGlasses = true, showOverview = true))
        assertEquals("home", dest(otherTab = "Meals"))
    }

    @Test fun backOnHomeIsNotConsumed() {
        val home = dest(showOverview = true)
        assertEquals("unconsumed", home)
        var consumed = false
        compose.setContent {
            BackHandler(enabled = home != "unconsumed") { consumed = true }
        }
        compose.activity.onBackPressedDispatcher.onBackPressed()
        assertFalse(consumed)
        assertTrue(compose.activity.isFinishing)
    }

    @Test fun backClosesShadowLayersBeforeHome() {
        assertEquals("shadow-glasses-closed", dest(openGlasses = true, shadowTab = "Today"))
        assertEquals("shadow-selection-cleared", dest(shadowSelected = "meal-1", shadowTab = "Today"))
        assertEquals("today", dest(shadowTab = "Why"))
        assertEquals("home", dest(shadowTab = "Today", showOverview = false))
        assertEquals("dialog-closed", dest(showSettings = true, confirmClear = true, settingsReturn = "overview"))
        assertEquals("promise", dest(setupStep = "rest"))
        assertEquals("home", dest(setupStep = "promise"))
    }

    @Test fun mainAndShadowRegisterTheHandler() {
        val main = source("src/main/java/io/insulinriver/cairn/test/MainActivity.kt")
        val shadow = source("src/main/java/io/insulinriver/cairn/test/ui/ShadowUi.kt")
        assertTrue(main.contains("BackHandler"))
        assertTrue(main.contains("backDestination"))
        assertTrue(shadow.contains("BackHandler"))
        assertTrue(shadow.contains("backDestination"))
        assertTrue(main.contains("launchMode=\"singleTop\"") || source("src/main/AndroidManifest.xml").contains("android:launchMode=\"singleTop\""))
    }

    private fun dest(
        showSettings: Boolean = false,
        showAbout: Boolean = false,
        showAapsPicker: Boolean = false,
        showGlasses: Boolean = false,
        otherTab: String? = null,
        showOverview: Boolean = false,
        settingsReturn: String = "home",
        confirmClear: Boolean = false,
        shadowTab: String = "Today",
        shadowSelected: String? = null,
        openGlasses: Boolean = false,
        setupStep: String? = null,
    ): String {
        val method = Class.forName("io.insulinriver.cairn.test.ui.ShadowUiKt").methods.firstOrNull { it.name == "backDestination" }
        if (method == null) fail("backDestination is missing")
        return method!!.invoke(
            null,
            showSettings,
            showAbout,
            showAapsPicker,
            showGlasses,
            otherTab,
            showOverview,
            settingsReturn,
            confirmClear,
            shadowTab,
            shadowSelected,
            openGlasses,
            setupStep,
        ) as String
    }

    private fun source(path: String): String {
        val direct = File(path)
        if (direct.isFile) return direct.readText()
        val nested = File("android/app/$path")
        if (nested.isFile) return nested.readText()
        fail("missing $path")
        return ""
    }
}
