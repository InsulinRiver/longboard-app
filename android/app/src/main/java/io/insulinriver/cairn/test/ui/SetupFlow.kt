package io.insulinriver.cairn.test.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.shadow.SetupState
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import io.insulinriver.cairn.test.ui.theme.boardInk
import io.insulinriver.cairn.test.ui.theme.boardPaper
import kotlinx.coroutines.delay

const val SETUP_SAFETY_NOTE = "Before you start. Then 3 quick steps, each can be skipped."
const val SETUP_SKIP_NOTE = "Skip is not a yes. This stays off."
const val ENDO_BASELINE_LINE =
    "These numbers are for comparing Longboard's look-backs with your clinic's numbers. They are never used for dosing."

/** Safety acknowledgement lives in two places. A restore turns both off. */
object SafetyFlags {
    private const val PREFS = "cairn"
    private const val SEEN = "guardrail_seen"
    private const val RESTORE = "restore_pending"

    fun seen(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(SEEN, false)

    fun acknowledge(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(SEEN, true).apply()
    }

    fun markRestore(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(RESTORE, true).apply()
    }

    fun restorePending(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(RESTORE, false)

    /** Clears the restore flag and turns both safety flags off. */
    fun resetForRestore(context: Context, current: SetupState): SetupState {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(SEEN, false)
            .putBoolean(RESTORE, false)
            .apply()
        return current.copy(promise = false, done = false)
    }
}

private enum class SetupStep { Restore, Safety, Gmail, GmailDone, Nightscout, NightscoutDone, Notifications }

@Composable
fun SetupFlow(
    setup: SetupState,
    gmailOn: Boolean,
    nightscoutOn: Boolean,
    notificationsOn: Boolean,
    restorePending: Boolean,
    onSave: (SetupState) -> Unit,
    onConnectGmail: () -> Unit,
    onSaveNightscout: (String, String) -> Unit,
    nightscoutError: String?,
    onAskNotifications: () -> Unit,
    preview: String? = null,
) {
    val context = LocalContext.current
    var flash by remember { mutableStateOf<SetupStep?>(null) }
    val step = when (preview) {
        "gmail-done" -> SetupStep.GmailDone
        "nightscout-done" -> SetupStep.NightscoutDone
        else -> null
    } ?: flash ?: when {
        restorePending -> SetupStep.Restore
        !setup.promise -> SetupStep.Safety
        setup.gmail == "unset" && !gmailOn -> SetupStep.Gmail
        setup.nightscout == "unset" && !nightscoutOn -> SetupStep.Nightscout
        setup.notifications == "unset" && !notificationsOn -> SetupStep.Notifications
        else -> SetupStep.Notifications
    }
    LaunchedEffect(gmailOn, nightscoutOn) {
        if (gmailOn && setup.gmail == "unset") {
            flash = SetupStep.GmailDone
            delay(1500)
            onSave(setup.copy(gmail = "connected"))
            flash = null
        } else if (nightscoutOn && setup.nightscout == "unset") {
            flash = SetupStep.NightscoutDone
            delay(1500)
            onSave(setup.copy(nightscout = "connected"))
            flash = null
        }
    }
    if (step != SetupStep.Safety && step != SetupStep.Restore) {
        BackHandler { }
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(boardPaper())
            .padding(20.dp),
    ) {
        when (step) {
            SetupStep.Restore -> {
                Text("Welcome back.", color = boardInk(), fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 34.sp)
                Text("Your meals are here.", color = boardInk(), fontFamily = CairnSans, fontSize = 20.sp, modifier = Modifier.padding(top = 8.dp))
                Text("Sign in to Nightscout and Gmail again.", color = boardInk(), fontFamily = CairnSans, fontSize = 18.sp, modifier = Modifier.padding(top = 8.dp))
                Spacer(Modifier.height(16.dp))
                PlumButton("Next: safety check") { onSave(SafetyFlags.resetForRestore(context, setup)) }
            }
            SetupStep.Safety -> {
                Text("Nothing reaches your loop without you.", color = boardInk(), fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 32.sp)
                SafetyCard()
                Spacer(Modifier.height(16.dp))
                PlumButton("I understand") {
                    SafetyFlags.acknowledge(context)
                    onSave(setup.copy(promise = true))
                }
                Text(SETUP_SAFETY_NOTE, color = boardInk(), fontFamily = CairnSans, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
            }
            SetupStep.Gmail -> StepFrame("1 of 3", "Connect Gmail", "Longboard reads your food receipts.") {
                Note("Longboard only reads receipts. It never sends mail.")
                PlumButton("Connect Gmail", onConnectGmail)
                TextButton("Skip") { onSave(setup.copy(gmail = "skipped")) }
                Text(SETUP_SKIP_NOTE, color = boardInk(), fontFamily = CairnSans, fontSize = 16.sp)
            }
            SetupStep.GmailDone -> StepFrame("1 of 3", "Gmail connected", "Next: Nightscout") {
                TextButton("Next") {
                    flash = null
                    onSave(setup.copy(gmail = "connected"))
                }
            }
            SetupStep.Nightscout -> StepFrame("2 of 3", "Connect Nightscout", "Longboard shows your glucose. Read only.") {
                NightscoutFields(nightscoutError, onSaveNightscout)
                TextButton("Skip") { onSave(setup.copy(nightscout = "skipped")) }
                Text(SETUP_SKIP_NOTE, color = boardInk(), fontFamily = CairnSans, fontSize = 16.sp)
            }
            SetupStep.NightscoutDone -> StepFrame("2 of 3", "Nightscout connected", "Next: Notifications") {
                TextButton("Next") {
                    flash = null
                    onSave(setup.copy(nightscout = "connected"))
                }
            }
            SetupStep.Notifications -> StepFrame("3 of 3", "Allow notifications", "Only when a decision is needed.") {
                Note("No status, \"all good,\" or glucose-rising alerts. Lows and highs stay with AAPS and the CGM app.")
                PlumButton("Allow notifications", onAskNotifications)
                TextButton("Skip") { onSave(setup.copy(notifications = "skipped", done = true, usualNoted = true)) }
                Text(SETUP_SKIP_NOTE, color = boardInk(), fontFamily = CairnSans, fontSize = 16.sp)
            }
        }
    }
    LaunchedEffect(setup.notifications, step) {
        if (step == SetupStep.Notifications && !setup.done && (setup.notifications == "on" || setup.notifications == "skipped")) {
            onSave(setup.copy(done = true, usualNoted = true))
        }
    }
}

fun skippedSetupLine(setup: SetupState): String? {
    val skipped = listOf(setup.gmail, setup.nightscout, setup.notifications).count { it == "skipped" }
    return when (skipped) {
        0 -> null
        1 -> "You skipped 1 step. It is off."
        else -> "You skipped $skipped steps. They are off."
    }
}

@Composable
private fun StepFrame(count: String, title: String, body: String, content: @Composable () -> Unit) {
    Text(count, color = boardInk(), fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 20.sp)
    Text(title, color = boardInk(), fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 32.sp, modifier = Modifier.padding(top = 8.dp))
    Text(body, color = boardInk(), fontFamily = CairnSans, fontSize = 18.sp, modifier = Modifier.padding(top = 8.dp, bottom = 12.dp))
    content()
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        color = boardInk(),
        fontFamily = CairnSans,
        fontSize = 18.sp,
        modifier = Modifier
            .fillMaxWidth()
            .background(LongboardColors.Dusk, RoundedCornerShape(28.dp))
            .padding(16.dp),
    )
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun SafetyCard() {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .border(2.dp, LongboardColors.WarmApricot, RoundedCornerShape(28.dp))
            .padding(16.dp),
    ) {
        Text("Research software. Not FDA-cleared or approved.", color = boardInk(), fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text("Longboard doesn't dose insulin. AAPS stays the dosing app.", color = boardInk(), fontFamily = CairnSans, fontSize = 18.sp, modifier = Modifier.padding(top = 8.dp))
        Text("Longboard sends no bolus and writes no carbs. Check every number before you use it.", color = boardInk(), fontFamily = CairnSans, fontSize = 18.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun NightscoutFields(error: String?, onSave: (String, String) -> Unit) {
    var url by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    Text("Nightscout address", color = boardInk(), fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
    LightField(url) { url = it }
    Text("Your site's web address.", color = boardInk(), fontFamily = CairnSans, fontSize = 16.sp)
    Spacer(Modifier.height(8.dp))
    Text("Read token, optional", color = boardInk(), fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
    LightField(token) { token = it }
    Text("Stays on this phone, in encrypted storage.", color = boardInk(), fontFamily = CairnSans, fontSize = 16.sp)
    if (!error.isNullOrBlank()) {
        Text(error, color = LongboardColors.Crimson, fontFamily = CairnSans, fontSize = 18.sp, modifier = Modifier.padding(top = 8.dp))
    }
    Spacer(Modifier.height(8.dp))
    PlumButton("Connect Nightscout") { onSave(url, token) }
}
