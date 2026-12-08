package io.insulinriver.cairn.test.ui.r42

import android.app.Activity
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Status
import io.insulinriver.cairn.test.gmail.GmailSignInTrace
import io.insulinriver.cairn.test.gmail.grantFailure
import io.insulinriver.cairn.test.ui.AboutSafetyPage
import io.insulinriver.cairn.test.ui.DebugMode
import io.insulinriver.cairn.test.ui.PrivacyScreen
import io.insulinriver.cairn.test.ui.SignInDiagnostic
import io.insulinriver.cairn.test.ui.formatSigningCerts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp")
class R42GmailDebugTest {
    @get:Rule
    val rule = createComposeRule()

    private val context get() = RuntimeEnvironment.getApplication()

    @Before fun reset() {
        GmailSignInTrace.clear(context)
        DebugMode.setEnabled(context, false)
        SignInDiagnostic.technical = null
    }

    @Test fun debugModeDefaultsOffAndHidesTheSignInLog() {
        assertFalse(DebugMode.enabled(context))
        assertEquals(
            SignInDiagnostic.RETRY,
            SignInDiagnostic.todayCopy("Google sign-in failed. Package io.example.app. Signing SHA-1 AA:BB."),
        )
        GmailSignInTrace.begin(context)
        rule.setContent { gmailPage() }
        rule.onNodeWithText("Last sign-in log").assertDoesNotExist()
        rule.onNodeWithTag("copy-sign-in-log").assertDoesNotExist()
        rule.onNodeWithTag("sign-in-log").assertDoesNotExist()
        rule.onNodeWithText("apkSigner", substring = true).assertDoesNotExist()
        rule.onNodeWithText("playServices", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Longboard only reads receipts. It never sends mail.").assertIsDisplayed()
    }

    @Test fun debugModeShowsTheLogAndRefreshesAfterANewTrace() {
        DebugMode.setEnabled(context, true)
        rule.setContent { gmailPage() }
        rule.onNodeWithText("No sign-in log yet.").assertIsDisplayed()
        rule.runOnIdle { GmailSignInTrace.begin(context) }
        rule.waitForIdle()
        rule.onNodeWithText("request-built", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("copy-sign-in-log").assertIsDisplayed()
    }

    @Test fun aboutHidesDiagnosticsUntilDebugModeIsOn() {
        SignInDiagnostic.technical = "Package io.example.app. Signing SHA-1 CC:DD. status 10"
        rule.setContent { AboutSafetyPage(onBack = {}) }
        rule.onNodeWithText("Debug mode").assertIsDisplayed()
        rule.onNodeWithText("Show technical sign-in and app logs").assertIsDisplayed()
        rule.onNodeWithTag("sign-in-diagnostic").assertDoesNotExist()
        rule.onNodeWithText("SHA-1", substring = true).assertDoesNotExist()
        rule.onNodeWithTag("debug-mode").performClick()
        assertTrue(DebugMode.enabled(context))
        rule.onNodeWithTag("sign-in-diagnostic").assertDoesNotExist()
        rule.onNodeWithText("Diagnostics").performClick()
        rule.onNodeWithTag("sign-in-diagnostic").assertIsDisplayed()
        rule.onNodeWithText("SHA-1", substring = true).assertIsDisplayed()
    }

    @Test fun headerListsEveryIndexedCertificate() {
        val line = formatSigningCerts(
            apkSigners = listOf("AA:11"),
            history = listOf("AA:11", "BB:22", "CC:33"),
            legacy = "AA:11",
        )
        assertTrue(line.contains("apkSigner[0]=AA:11"))
        assertTrue(line.contains("history[0]=AA:11"))
        assertTrue(line.contains("history[1]=BB:22"))
        assertTrue(line.contains("history[2]=CC:33"))
        assertTrue(line.contains("legacySignatures0=same-as-history0"))
        val different = formatSigningCerts(listOf("AA:11"), listOf("BB:22"), "CC:33")
        assertTrue(different.contains("legacySignatures0=CC:33"))
        assertTrue(different.contains("apkSigner[0]=AA:11"))
        assertTrue(different.contains("history[0]=BB:22"))
        val missing = formatSigningCerts(emptyList(), emptyList(), null)
        assertTrue(missing.contains("apkSigner=none"))
        assertTrue(missing.contains("history=none"))
        assertTrue(missing.contains("legacySignatures0=unavailable"))
        GmailSignInTrace.begin(context)
        val stored = GmailSignInTrace.read(context)!!
        assertTrue(stored.contains("apkSigner"))
        assertTrue(stored.contains("history"))
        assertTrue(stored.contains("legacySignatures0="))
        assertTrue(stored.contains("signingCertificateHistory="))
    }

    @Test fun canceledResultUnpacksStatusAndParseErrorWithoutSecrets() {
        val extras = GmailSignInTrace.summarizeExtras(
            listOf(
                "gmsStatus" to Status(16, "closed user@gmail.com Bearer ya29.SECRETTOKEN"),
                "flag" to true,
                "access_token" to "ya29.SECRETTOKEN",
                "account" to "user@gmail.com",
                "note" to "hello user@gmail.com",
            ),
        )
        assertTrue(extras.contains("gmsStatus:com.google.android.gms.common.api.Status="))
        assertTrue(extras.contains("statusCode=16"))
        assertTrue(extras.contains("flag:java.lang.Boolean=true"))
        assertTrue(extras.contains("hello [redacted-email]"))
        assertFalse(extras.contains("access_token"))
        assertFalse(extras.contains("account="))
        assertFalse(extras.contains("ya29.SECRETTOKEN"))
        assertFalse(extras.contains("user@gmail.com"))
        assertFalse(extras.contains("Bearer ya29"))

        val error = ApiException(Status(16, "CANCELED user@gmail.com ya29.SECRETTOKEN"))
        error.initCause(IllegalStateException("cause user@gmail.com"))
        val detail = GmailSignInTrace.parseErrorDetail(error)
        assertTrue(detail.contains("class=com.google.android.gms.common.api.ApiException"))
        assertTrue(detail.contains("statusCode=16"))
        assertTrue(detail.contains("statusName=CANCELED"))
        assertTrue(detail.contains("causeClass=java.lang.IllegalStateException"))
        assertFalse(detail.contains("user@gmail.com"))
        assertFalse(detail.contains("ya29.SECRETTOKEN"))

        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        GmailSignInTrace.begin(activity)
        val data = Intent().apply {
            putExtra("flag", true)
            putExtra("access_token", "ya29.SECRETTOKEN")
            putExtra("note", "hello user@gmail.com")
        }
        GmailSignInTrace.noteIntentResult(activity, Activity.RESULT_CANCELED, data)
        grantFailure(activity, data, Activity.RESULT_CANCELED)
        val text = GmailSignInTrace.read(activity)!!
        assertTrue(text.contains("resultCode=RESULT_CANCELED"))
        assertTrue(text.contains("dataNull=false"))
        assertTrue(text.contains("5 parse-intent-"))
        assertTrue(text.contains("flag:"))
        assertFalse(text.contains("ya29.SECRETTOKEN"))
        assertFalse(text.contains("user@gmail.com"))
        assertFalse(text.contains("access_token"))
    }

    @Composable
    private fun gmailPage() {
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
            page = "gmail",
        )
    }
}
