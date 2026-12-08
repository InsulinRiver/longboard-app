package io.insulinriver.cairn.test.ui.r39

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import io.insulinriver.cairn.test.ui.ABOUT_SAFETY_COPY
import io.insulinriver.cairn.test.ui.AboutSafetyPage
import io.insulinriver.cairn.test.ui.DebugMode
import io.insulinriver.cairn.test.ui.PrivacyScreen
import io.insulinriver.cairn.test.ui.ShadowScaffold
import io.insulinriver.cairn.test.ui.SignInDiagnostic
import io.insulinriver.cairn.test.ui.TodayScreen
import io.insulinriver.cairn.test.ui.healthContextOn
import io.insulinriver.cairn.test.ui.healthSettingsSubtitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp", fontScale = 1f)
class R39MaterialHomeTest {
    @get:Rule
    val rule = createComposeRule()

    @Test fun bottomBarIsFourTabsWithoutUsual() {
        val picked = mutableStateOf("Today")
        rule.setContent {
            val tab = remember { picked }
            ShadowScaffold(tab.value, { tab.value = it; picked.value = it }) {
                Box(Modifier.fillMaxSize())
            }
        }
        listOf("Today", "AAPS", "Why", "Settings").forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        rule.onNodeWithText("Usual").assertDoesNotExist()
        rule.onNodeWithText("AAPS").performClick()
        assertEquals("Loop", picked.value)
    }

    @Test fun disconnectedTodayHidesStatusClutter() {
        rule.setContent {
            TodayScreen(
                rows = emptyList(),
                message = null,
                onOpen = {},
                onDismiss = {},
                onClearAll = {},
                onCheckMail = {},
                onGlasses = {},
                gmailConnected = false,
                finishSetupCount = 1,
                onWeekly = {},
            )
        }
        rule.onNodeWithText("Gmail isn't connected").assertIsDisplayed()
        rule.onNodeWithText("Connect Gmail").assertIsDisplayed()
        rule.onNodeWithText("Finish setup").assertIsDisplayed()
        rule.onNodeWithText("1 optional item").assertIsDisplayed()
        listOf("Glasses view", "Activity context", "Allow Health Connect", "SHA-1", "Check mail").forEach { text ->
            rule.onNodeWithText(text, substring = true).assertDoesNotExist()
        }
    }

    @Test fun signInDetailStaysOffTodayAndInDiagnostics() {
        val raw = "Google sign-in failed (status 10). Package io.example.app. Signing SHA-1 AA:BB. Register that package and SHA-1 on the Android OAuth client."
        assertEquals(SignInDiagnostic.RETRY, SignInDiagnostic.todayCopy(raw))
        assertTrue(SignInDiagnostic.technical!!.contains("SHA-1"))
        rule.setContent {
            TodayScreen(
                rows = emptyList(),
                message = raw,
                onOpen = {},
                onDismiss = {},
                onClearAll = {},
                onCheckMail = {},
                gmailConnected = false,
                onWeekly = {},
            )
        }
        rule.onNodeWithText(SignInDiagnostic.RETRY).assertIsDisplayed()
        rule.onNodeWithText("SHA-1", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Package io.example.app", substring = true).assertDoesNotExist()
    }

    @Test fun safetySentenceStaysExact() {
        assertEquals(
            "Research software. Not FDA-cleared or approved. Longboard doesn't dose insulin. Check every number before you use it. Nothing here writes to Nightscout, AAPS, or Gmail.",
            ABOUT_SAFETY_COPY,
        )
        rule.setContent { AboutSafetyPage(onBack = {}) }
        rule.onNodeWithText(ABOUT_SAFETY_COPY).assertIsDisplayed()
        rule.onNodeWithText("GC CONCEPT · EXAMPLE").assertDoesNotExist()
    }

    @Test fun diagnosticsShowsTheStoredSignInLine() {
        DebugMode.setEnabled(org.robolectric.RuntimeEnvironment.getApplication(), true)
        SignInDiagnostic.technical = "Package io.example.app. Signing SHA-1 CC:DD. status 10"
        rule.setContent { AboutSafetyPage(onBack = {}) }
        rule.onNodeWithText("Diagnostics").assertIsDisplayed().performClick()
        rule.onNodeWithText("SHA-1", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Longboard doesn't dose insulin.", substring = true).assertIsDisplayed()
    }

    @Test fun settingsRowsSearchAndMailChecks() {
        val page = mutableStateOf("root")
        rule.setContent {
            val current = remember { page }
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
                page = current.value,
                onPage = { current.value = it; page.value = it },
            )
        }
        listOf("Gmail", "AAPS & Nightscout", "Health Connect", "Meta glasses", "Mail checks", "Example meals", "About & safety").forEach {
            rule.onNodeWithText(it).performScrollTo().assertIsDisplayed()
        }
        rule.onNodeWithText("Activity context · Off").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Glucose & activity").assertDoesNotExist()
        rule.onNodeWithTag("search-settings").performTextInput("Mail")
        rule.onNodeWithText("Mail checks").assertIsDisplayed()
        rule.onNodeWithText("Health Connect").assertDoesNotExist()
        rule.onNodeWithText("Mail checks").performClick()
        rule.waitForIdle()
        assertEquals("mail", page.value)
    }

    @Test fun mailChecksPageShowsSwitchesAndTheLog() {
        rule.setContent {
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
        rule.onNodeWithText("Automatic checks").assertIsDisplayed()
        rule.onNodeWithText("On open and every 15 min").assertIsDisplayed()
        rule.onNodeWithText("Instant wake-up").assertIsDisplayed()
        rule.onNodeWithText("Wake on Gmail notification").assertIsDisplayed()
        rule.onNodeWithText("Mail log").assertIsDisplayed()
        rule.onNodeWithText("Longboard only reads receipts. It never sends mail.").assertIsDisplayed()
        rule.onNodeWithText("GC CONCEPT · EXAMPLE").assertDoesNotExist()
    }

    @Test fun healthSubtitleNeverSaysGlucose() {
        assertEquals("Activity context · Off", healthSettingsSubtitle(false))
        assertEquals("Activity context · On", healthSettingsSubtitle(true))
        assertFalse(healthSettingsSubtitle(false).contains("Glucose"))
        assertNull(healthContextOn(null).takeIf { it })
    }
}
