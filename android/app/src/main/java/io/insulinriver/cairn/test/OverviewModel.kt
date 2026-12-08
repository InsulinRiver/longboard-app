package io.insulinriver.cairn.test

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.insulinriver.cairn.test.aapsdirect.AapsDirectStore
import io.insulinriver.cairn.test.aapsdirect.AapsMerge
import io.insulinriver.cairn.test.model.Presented
import io.insulinriver.cairn.test.model.Snapshot
import io.insulinriver.cairn.test.model.blankPresented
import io.insulinriver.cairn.test.model.outcomeToPresented
import io.insulinriver.cairn.test.model.parseBodies
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.net.Decision
import io.insulinriver.cairn.test.net.HttpsGetTransport
import io.insulinriver.cairn.test.net.NightscoutBackoff
import io.insulinriver.cairn.test.net.NightscoutReader
import io.insulinriver.cairn.test.store.CredentialStore
import io.insulinriver.cairn.test.wear.WearGlucoseForwarder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

class OverviewModel : ViewModel() {
    enum class Gate { Unknown, NeedsSetup, Ready }

    var gate by mutableStateOf(Gate.Unknown)
    var presented by mutableStateOf(blankPresented("Reading AAPS on this phone…"))
    var loading by mutableStateOf(false)
    private var job: Job? = null
    private val backoff = NightscoutBackoff()

    fun syncGate(context: Context) {
        val hasNs = CredentialStore(context).hasCredentials()
        val ready = hasNs || AapsDirectStore(context).hasData()
        if (gate == Gate.Unknown) {
            presented = blankPresented(if (hasNs) "Reading Nightscout…" else "Reading AAPS on this phone…")
        }
        gate = if (ready) Gate.Ready else Gate.NeedsSetup
    }

    fun refresh(context: Context) {
        val app = context.applicationContext
        val store = CredentialStore(app)
        if (!store.hasCredentials()) {
            val aaps = AapsDirectStore(app).snapshot()
            if (aaps == null) {
                gate = Gate.NeedsSetup
                loading = false
                WearGlucoseForwarder.publish(app, null, null, false)
                return
            }
            gate = Gate.Ready
            presented = present(aaps, Instant.now(), example = false, banner = null, zone = ZoneId.systemDefault())
            WearGlucoseForwarder.publishSnapshot(app, aaps, true)
            loading = false
            return
        }
        gate = Gate.Ready
        job?.cancel()
        job = viewModelScope.launch {
            loading = true
            val next = withContext(Dispatchers.IO) { read(store, app) }
            if (!isActive) return@launch
            presented = next
            loading = false
        }
    }

    fun save(context: Context, url: String, token: String, done: (Decision) -> Unit) {
        val app = context.applicationContext
        viewModelScope.launch {
            val decision = withContext(Dispatchers.IO) {
                try {
                    CredentialStore(app).saveIfReadOnly(url, token)
                } catch (_: Exception) {
                    Decision(false, "Couldn't check the token, so nothing was saved.")
                }
            }
            if (decision.ok) {
                clearBackoff(app)
                backoff.untilMs = 0
                gate = Gate.Ready
                refresh(app)
            }
            done(decision)
        }
    }

    fun clear(context: Context) {
        val app = context.applicationContext
        CredentialStore(app).clear()
        val aaps = AapsDirectStore(app).snapshot()
        if (aaps != null) {
            gate = Gate.Ready
            presented = present(aaps, Instant.now(), example = false, banner = null, zone = ZoneId.systemDefault())
        } else {
            gate = Gate.NeedsSetup
            presented = blankPresented(null)
        }
        loading = false
    }

    private fun read(store: CredentialStore, app: Context): Presented {
        val creds = store.load() ?: run {
            val shown = fromAapsOrBlank(app, "Turn on xDrip+ sync in AAPS, or add a Nightscout site in Settings.")
            val held = AapsDirectStore(app).snapshot()
            if (held != null) WearGlucoseForwarder.publishSnapshot(app, held, true)
            else WearGlucoseForwarder.publish(app, null, null, false)
            return shown
        }
        return try {
            val now = Instant.now()
            backoff.untilMs = appBackoff(app)
            val outcome = NightscoutReader(HttpsGetTransport()).read(creds.first, creds.second, now, backoff)
            saveBackoff(app, backoff)
            val zone = ZoneId.systemDefault()
            val aaps = AapsDirectStore(app).snapshot()
            val bodies = outcome.snapshotBodies
            if (bodies == null) {
                if (aaps != null) WearGlucoseForwarder.publishSnapshot(app, aaps, false)
                else WearGlucoseForwarder.publish(app, null, null, false)
                return if (aaps == null) blankPresented(outcome.banner) else present(aaps, now, example = false, banner = outcome.banner, zone = zone)
            }
            WearGlucoseForwarder.publish(
                app,
                bodies[io.insulinriver.cairn.test.net.PATH_ENTRIES],
                bodies[io.insulinriver.cairn.test.net.PATH_DEVICE],
                true,
            )
            if (aaps == null) return outcomeToPresented(outcome, now, zone)
            val nightscout = parseBodies(bodies[io.insulinriver.cairn.test.net.PATH_STATUS], bodies[io.insulinriver.cairn.test.net.PATH_ENTRIES], bodies[io.insulinriver.cairn.test.net.PATH_DEVICE], bodies[io.insulinriver.cairn.test.net.PATH_TREATMENTS])
            val banner = nightscoutBanner(outcome.banner, nightscout)
            present(AapsMerge.merge(nightscout, aaps), now, example = false, banner = banner, zone = zone)
        } catch (_: Exception) {
            fromAapsOrBlank(app, "Couldn't read Nightscout (unexpected error).")
        }
    }

    private fun fromAapsOrBlank(app: Context, banner: String): Presented {
        val aaps = AapsDirectStore(app).snapshot() ?: return blankPresented(banner)
        return present(aaps, Instant.now(), example = false, banner = banner, zone = ZoneId.systemDefault())
    }
}

private fun nightscoutBanner(outcomeBanner: String?, snapshot: Snapshot): String? = when {
    outcomeBanner != null && snapshot.notes.isNotEmpty() -> outcomeBanner + " " + snapshot.notes.joinToString(" ")
    outcomeBanner != null -> outcomeBanner
    snapshot.notes.isNotEmpty() -> snapshot.notes.joinToString(" ")
    else -> null
}

private const val BACKOFF_PREFS = "cairn_ns_backoff"

fun appBackoff(context: Context): Long =
    context.applicationContext.getSharedPreferences(BACKOFF_PREFS, Context.MODE_PRIVATE).getLong("until", 0L)

fun saveBackoff(context: Context, backoff: NightscoutBackoff) {
    context.applicationContext.getSharedPreferences(BACKOFF_PREFS, Context.MODE_PRIVATE)
        .edit().putLong("until", backoff.untilMs).apply()
}

fun clearBackoff(context: Context) {
    context.applicationContext.getSharedPreferences(BACKOFF_PREFS, Context.MODE_PRIVATE)
        .edit().remove("until").apply()
}
