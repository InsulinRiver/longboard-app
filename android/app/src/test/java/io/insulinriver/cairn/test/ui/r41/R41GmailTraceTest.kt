package io.insulinriver.cairn.test.ui.r41

import android.app.Activity
import android.content.ClipboardManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.insulinriver.cairn.test.ShadowModel
import io.insulinriver.cairn.test.gmail.GmailSignInTrace
import io.insulinriver.cairn.test.gmail.scrubTraceText
import io.insulinriver.cairn.test.ui.DebugMode
import io.insulinriver.cairn.test.ui.PrivacyScreen
import io.insulinriver.cairn.test.ui.SignInDiagnostic
import io.insulinriver.cairn.test.ui.TodayScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp")
class R41GmailTraceTest {
    @get:Rule
    val rule = createComposeRule()

    private val context get() = RuntimeEnvironment.getApplication()

    @Before fun clearTrace() {
        GmailSignInTrace.clear(context)
        DebugMode.setEnabled(context, false)
    }

    @Test fun scrubberRedactsBearerYa29AndEmail() {
        val raw = "Bearer ya29.SECRETTOKEN saw user@gmail.com"
        val scrubbed = scrubTraceText(raw)
        assertFalse(scrubbed.contains("ya29.SECRETTOKEN"))
        assertFalse(scrubbed.contains("user@gmail.com"))
        assertTrue(scrubbed.contains("[redacted-token]"))
        assertTrue(scrubbed.contains("[redacted-email]"))
        val extras = GmailSignInTrace.summarizeExtras(
            listOf(
                "access_token" to "ya29.SECRETTOKEN",
                "account" to "user@gmail.com",
                "status" to 10,
                "note" to "hello user@gmail.com",
            ),
        )
        assertFalse(extras.contains("access_token"))
        assertFalse(extras.contains("account="))
        assertFalse(extras.contains("ya29.SECRETTOKEN"))
        assertFalse(extras.contains("user@gmail.com"))
        assertTrue(extras.contains("status:java.lang.Integer=10"))
        assertTrue(extras.contains("[redacted-email]"))
    }

    @Test fun newConnectOverwritesTheStoredTrace() {
        GmailSignInTrace.begin(context)
        GmailSignInTrace.noteStore(context, "OLD")
        GmailSignInTrace.begin(context)
        val text = GmailSignInTrace.read(context)!!
        assertTrue(text.contains("1 request-built"))
        assertTrue(text.contains("optOutIncludingGrantedScopes=true"))
        assertTrue(text.contains(io.insulinriver.cairn.test.gmail.GMAIL_READONLY_SCOPE))
        assertFalse(text.contains("OLD"))
    }

    @Test fun intentResultNamesOkCanceledAndDataNull() {
        GmailSignInTrace.begin(context)
        GmailSignInTrace.noteIntentResult(context, Activity.RESULT_OK, null)
        val ok = GmailSignInTrace.read(context)!!
        assertTrue(ok.contains("resultCode=RESULT_OK"))
        assertTrue(ok.contains("dataNull=true"))
        GmailSignInTrace.begin(context)
        GmailSignInTrace.noteIntentResult(context, Activity.RESULT_CANCELED, null)
        val canceled = GmailSignInTrace.read(context)!!
        assertTrue(canceled.contains("resultCode=RESULT_CANCELED"))
        assertTrue(canceled.contains("dataNull=true"))
        assertFalse(canceled.contains("RESULT_OK"))
        assertEquals("7", GmailSignInTrace.resultCodeLabel(7))
    }

    @Test fun disconnectClearsTheStoredTrace() {
        GmailSignInTrace.begin(context)
        assertTrue(GmailSignInTrace.read(context)!!.contains("request-built"))
        ShadowModel().disconnectGmail(context)
        assertNull(GmailSignInTrace.read(context))
    }

    @Test fun settingsGmailShowsTheTraceAndCopyAndTodayStaysOneLine() {
        DebugMode.setEnabled(context, true)
        GmailSignInTrace.begin(context)
        GmailSignInTrace.noteStore(context, "Saved")
        rule.setContent {
            PrivacyScreen(
                gmailOn = false,
                onGmail = {},
                onDisconnect = { ShadowModel().disconnectGmail(context) },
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
        rule.onNodeWithText("Last sign-in log").assertIsDisplayed()
        rule.onNodeWithText("6 post-auth-store outcome=Saved", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("copy-sign-in-log").performClick()
        rule.onNodeWithText("Copied").assertIsDisplayed()
        val copied = context.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        assertTrue(copied.contains("request-built"))
        assertFalse(copied.contains("ya29."))
        rule.onNodeWithText("Disconnect Gmail").performClick()
        rule.onNodeWithText("No sign-in log yet.").assertIsDisplayed()
    }

    @Test fun todayKeepsTheOneLineRetry() {
        rule.setContent {
            TodayScreen(
                rows = emptyList(),
                message = "Google sign-in failed. Package io.example.app. Signing SHA-1 AA:BB.",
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
        rule.onNodeWithText("Last sign-in log").assertDoesNotExist()
    }
}
