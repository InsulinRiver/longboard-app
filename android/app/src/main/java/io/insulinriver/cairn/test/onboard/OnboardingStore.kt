package io.insulinriver.cairn.test.onboard

import android.content.Context
import io.insulinriver.cairn.test.aapsdirect.AapsDirectStore
import io.insulinriver.cairn.test.store.CredentialStore

/** App preferences for the first-launch wizard. Connections themselves stay where they already live. */
object OnboardingStore {
    private const val PREFS = "cairn"
    private const val DONE = "onboarding_completed"
    private const val SKIP_HEALTH = "onboarding_skip_health_connect"
    private const val SKIP_AAPS = "onboarding_skip_aaps"
    private const val SKIP_GMAIL = "onboarding_skip_gmail"
    private const val SKIP_GLASSES = "onboarding_skip_glasses"
    private const val AAPS_CHOICE = "onboarding_aaps_choice"

    fun load(context: Context): OnboardingBoard {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return OnboardingBoard(
            healthSkipped = prefs.getBoolean(SKIP_HEALTH, false),
            aapsSkipped = prefs.getBoolean(SKIP_AAPS, false),
            gmailSkipped = prefs.getBoolean(SKIP_GMAIL, false),
            glassesSkipped = prefs.getBoolean(SKIP_GLASSES, false),
            aapsChoice = prefs.getString(AAPS_CHOICE, null),
            completed = prefs.getBoolean(DONE, false),
        )
    }

    fun save(context: Context, board: OnboardingBoard) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(DONE, board.completed)
            .putBoolean(SKIP_HEALTH, board.healthSkipped)
            .putBoolean(SKIP_AAPS, board.aapsSkipped)
            .putBoolean(SKIP_GMAIL, board.gmailSkipped)
            .putBoolean(SKIP_GLASSES, board.glassesSkipped)
            .putString(AAPS_CHOICE, board.aapsChoice)
            .apply()
    }

    fun needsWizard(context: Context): Boolean {
        val board = load(context)
        if (board.completed) return false
        val creds = CredentialStore(context)
        val direct = runCatching { AapsDirectStore(context).hasData() }.getOrDefault(false)
        if (alreadyConnected(creds.gmailGranted(), creds.hasCredentials(), direct)) {
            save(context, board.copy(completed = true))
            return false
        }
        return true
    }

    fun live(context: Context, healthOn: Boolean, glassesOn: Boolean): ConnectionLive {
        val creds = CredentialStore(context)
        val direct = runCatching { AapsDirectStore(context).hasData() }.getOrDefault(false)
        return ConnectionLive(
            healthOn = healthOn,
            aapsDirect = direct,
            nightscoutOn = creds.hasCredentials(),
            gmailOn = creds.gmailGranted(),
            glassesOn = glassesOn,
        )
    }

    fun aapsTabVisible(context: Context, localSendReady: Boolean = false): Boolean = try {
        val board = load(context)
        val direct = runCatching { AapsDirectStore(context).hasData() }.getOrDefault(false)
        val ns = runCatching { CredentialStore(context).hasCredentials() }.getOrDefault(false)
        aapsTabVisible(
            aapsChoice = board.aapsChoice,
            aapsSkipped = board.aapsSkipped,
            aapsDirectHasData = direct,
            nightscoutSaved = ns,
            localSendReady = localSendReady,
        )
    } catch (_: Exception) {
        io.insulinriver.cairn.test.gmail.DiagLog.record("aaps_tab prefs_error")
        true
    }
}
