package io.insulinriver.cairn.test.glasses

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.selectors.AutoDeviceSelector
import com.meta.wearable.dat.core.types.LinkState
import com.meta.wearable.dat.core.types.RegistrationState
import com.meta.wearable.dat.core.session.DeviceSessionState
import com.meta.wearable.dat.core.voiceinvocations.startVoiceInvocationsStream
import com.meta.wearable.dat.core.voiceinvocations.types.actions.LaunchApp
import com.meta.wearable.dat.display.addDisplay
import com.meta.wearable.dat.display.removeDisplay
import com.meta.wearable.dat.display.types.DisplayConfiguration
import com.meta.wearable.dat.display.types.DisplayState
import com.meta.wearable.dat.display.views.CornerRadius
import com.meta.wearable.dat.display.views.Direction
import com.meta.wearable.dat.display.views.ImageSize
import io.insulinriver.cairn.test.net.HttpsGetTransport
import io.insulinriver.cairn.test.net.NightscoutTransport
import io.insulinriver.cairn.test.store.CredentialStore
import io.insulinriver.cairn.test.ui.redactGlassesError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

object DatWearables {
    private var listening = false
    private var nearbyRequest: ((Activity) -> Unit)? = null
    private var bluetoothAllowed = false
    private var pendingName: String? = null
    private var pending: (() -> Unit)? = null
    private var registrationStarts = 0
    private var registrationActive = false
    private var foregroundInstalled = false
    private var foregroundStarted = 0
    private var wasBackgrounded = true
    private var backgroundJob: kotlinx.coroutines.Job? = null
    private val appScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
    private val cooldown = HudCooldown(clock = { SystemClock.elapsedRealtime() })
    private val flight by lazy { HudFlight(appScope) }

    var wearableReady by mutableStateOf(false)
        private set

    var lastError by mutableStateOf<String?>(null)
        private set

    var lastSentMillis by mutableStateOf<Long?>(null)
        private set

    var fetchReport: String? = null
        private set

    internal fun noteFetch(report: String) {
        fetchReport = report
    }

    fun pendingActionName(): String? = pendingName

    fun registrationStartCount(): Int = registrationStarts

    fun bindNearbyRequest(request: (Activity) -> Unit) {
        nearbyRequest = request
    }

    fun onNearbyPermission(activity: Activity, granted: Boolean) {
        if (!granted) {
            clearPending()
            lastError = GlassesStrings.ALLOW_NEARBY
            wearableReady = false
            return
        }
        bluetoothAllowed = true
        val ready = try {
            prepare(activity)
        } catch (_: Throwable) {
            false
        }
        val action = pending
        clearPending()
        if (ready) {
            try {
                action?.invoke()
            } catch (_: Throwable) {
            }
        }
        bluetoothAllowed = false
    }

    fun prepare(activity: Activity, prompt: Boolean = true): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= 31 &&
            !bluetoothAllowed &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                activity,
                android.Manifest.permission.BLUETOOTH_CONNECT,
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            if (prompt) nearbyRequest?.invoke(activity)
            return false
        }
        if (!wearableReady) {
            try {
                Wearables.initialize(activity.applicationContext)
            } catch (_: Throwable) {
                return false
            }
            wearableReady = true
            if (lastError == GlassesStrings.ALLOW_NEARBY) lastError = null
        }
        return true
    }

    private fun arm(name: String, action: () -> Unit) {
        pendingName = name
        pending = action
    }

    private fun clearPending() {
        pendingName = null
        pending = null
    }

    fun remember(error: Throwable) {
        lastError = redactGlassesError(error)
    }

    /**
     * Sends the existing trend-and-logo card once per process when the phone
     * is already allowed to use Bluetooth and the glasses are already registered.
     * Does not ask for permission and does not start registration.
     */
    /** True process foreground. Rotation keeps [wasBackgrounded] false until the stop settles. */
    fun installForegroundWatch(app: Application) {
        if (foregroundInstalled) return
        foregroundInstalled = true
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                backgroundJob?.cancel()
                val fromBackground = wasBackgrounded
                foregroundStarted += 1
                if (fromBackground) {
                    wasBackgrounded = false
                    val host = activity as? ComponentActivity ?: return
                    autoStartOnLaunch(host)
                }
            }

            override fun onActivityStopped(activity: Activity) {
                foregroundStarted = (foregroundStarted - 1).coerceAtLeast(0)
                if (foregroundStarted == 0) {
                    backgroundJob = appScope.launch {
                        delay(700)
                        if (foregroundStarted == 0) wasBackgrounded = true
                    }
                }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: android.os.Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: android.os.Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    fun autoStartOnLaunch(activity: ComponentActivity) {
        val app = activity.applicationContext
        if (CredentialStore(app).load() == null) return
        if (autoLaunchBlocked(android.os.Build.VERSION.SDK_INT, bluetoothAlreadyGranted(activity), bluetoothEnabled(), registrationActive || registrationInProgress())) return
        if (!cooldown.autoAllowed()) return
        if (!prepare(activity, prompt = false)) return
        cooldown.markAuto()
        appScope.launch {
            flight.launchAuto {
                if (!awaitWearableReady()) {
                    noteHudFailure(recordError = false, IllegalStateException(GlassesStrings.GLASSES_NOT_READY))
                    return@launchAuto
                }
                showOnGlasses(app, speak = false, recordError = false) {}
            }
        }
    }

    private fun bluetoothAlreadyGranted(activity: Activity): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 31) return true
        return androidx.core.content.ContextCompat.checkSelfPermission(
            activity,
            android.Manifest.permission.BLUETOOTH_CONNECT,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    private fun bluetoothEnabled(): Boolean {
        return try {
            val adapter = android.bluetooth.BluetoothAdapter.getDefaultAdapter()
            adapter?.isEnabled == true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun registrationInProgress(): Boolean {
        return try {
            Wearables.registrationState.value == RegistrationState.REGISTERING
        } catch (_: Throwable) {
            false
        }
    }

    private suspend fun awaitWearableReady(): Boolean {
        return try {
            awaitHudDevice(
                registration = Wearables.registrationState.map { state ->
                    when (state) {
                        RegistrationState.REGISTERED -> HudRegistration.REGISTERED
                        RegistrationState.REGISTERING -> HudRegistration.REGISTERING
                        else -> HudRegistration.UNKNOWN
                    }
                },
                deviceIds = Wearables.devices.map { ids -> ids.map { it.toString() } },
                link = { id -> deviceLink(id) },
            )
        } catch (_: Throwable) {
            false
        }
    }

    private fun deviceLink(idText: String): Flow<HudLink> {
        val match = Wearables.devices.value.firstOrNull { it.toString() == idText }
        val flow = match?.let { Wearables.devicesMetadata[it] }
        return flow?.map { device -> HudLink(device.linkState == LinkState.CONNECTED, device.isDisplayCapable()) }
            ?: kotlinx.coroutines.flow.flowOf(HudLink(connected = false, displayCapable = false))
    }

    fun sendNow(activity: ComponentActivity) {
        if (!prepare(activity)) return
        val app = activity.applicationContext
        appScope.launch {
            flight.launchManual {
                try {
                    showOnGlasses(app, speak = false, recordError = true) {}
                } catch (_: Exception) {
                }
            }
        }
    }

    fun connect(activity: Activity) {
        if (!prepare(activity)) {
            arm(GlassesStrings.PENDING_CONNECT) { connect(activity) }
            return
        }
        clearPending()
        try {
            if (Wearables.registrationState.value != RegistrationState.REGISTERED) {
                registrationStarts += 1
                registrationActive = true
                try {
                    Wearables.startRegistration(activity)
                } finally {
                    registrationActive = false
                }
            }
        } catch (_: Throwable) {
        }
    }

    fun onCallback(activity: Activity, intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) return
        val scheme = intent.data?.scheme ?: return
        if (scheme != GlassesStrings.CALLBACK_SCHEME) return
        if (!prepare(activity)) {
            arm(GlassesStrings.PENDING_CALLBACK) { onCallback(activity, intent) }
            return
        }
        clearPending()
        try {
            Wearables.handleIntent(intent) { request ->
                request.continueRegistration(activity)
            }
        } catch (_: Throwable) {
        }
    }

    fun onVoice(activity: ComponentActivity) {
        if (listening) return
        if (!prepare(activity)) {
            arm(GlassesStrings.PENDING_VOICE) { onVoice(activity) }
            return
        }
        clearPending()
        listening = true
        try {
            val stream = Wearables.startVoiceInvocationsStream(AutoDeviceSelector())
            activity.lifecycleScope.launch {
                stream.invocations.collect { invocation ->
                    if (invocation is LaunchApp) answer(activity, invocation)
                }
            }
        } catch (_: Throwable) {
        }
    }

    private suspend fun answer(activity: ComponentActivity, launch: LaunchApp) {
        var answered = false
        val app = activity.applicationContext
        try {
            flight.launchManual {
                showOnGlasses(app, speak = true, recordError = true) {
                    launch.responseHandle.sendSuccess(null)
                    answered = true
                }
            }.join()
        } catch (_: Exception) {
            if (!answered) launch.responseHandle.sendFailure(null)
        }
    }

    private suspend fun showOnGlasses(context: Context, speak: Boolean, recordError: Boolean, onSent: suspend () -> Unit) {
        var session: com.meta.wearable.dat.core.session.DeviceSession? = null
        var display: com.meta.wearable.dat.display.Display? = null
        val speaker = GlassesTts(context.applicationContext)
        runHudHold(
            teardown = {
                try {
                    speaker.shutdown()
                } catch (_: Throwable) {
                }
                try {
                    display?.clearDisplay()
                } catch (_: Throwable) {
                }
                try {
                    session?.removeDisplay()
                } catch (_: Throwable) {
                }
                try {
                    session?.stop()
                } catch (_: Throwable) {
                }
            },
        ) {
            try {
                session = Wearables.createSession(AutoDeviceSelector()).getOrThrow()
                session?.start()
                val started = session ?: return@runHudHold
                withTimeout(15_000) {
                    started.state.first { it == DeviceSessionState.STARTED }
                }
                display = started.addDisplay(DisplayConfiguration()).getOrThrow()
                val shown = display ?: return@runHudHold
                withTimeout(15_000) {
                    shown.state.first { it == DisplayState.STARTED }
                }
                val loaded = CredentialStore(context).load()
                val origin = loaded?.first ?: GlassesStrings.EMPTY
                val token = loaded?.second ?: GlassesStrings.EMPTY
                val now = System.currentTimeMillis()
                presentHud(HttpsGetTransport(), origin, token, now, context, { text ->
                    if (speak) speaker.speak(text)
                }) { bitmap ->
                    shown.sendContent {
                        flexBox(direction = Direction.COLUMN) {
                            image(bitmap = bitmap, sizePreset = ImageSize.FILL, cornerRadius = CornerRadius.NONE)
                        }
                    }
                }
                cooldown.markSent()
                lastSentMillis = System.currentTimeMillis()
                onSent()
                delay(20_000)
            } catch (error: Exception) {
                noteHudFailure(recordError, error)
                if (recordError) throw error
            }
        }
    }

    private fun noteHudFailure(recordError: Boolean, error: Throwable) {
        val text = redactGlassesError(error)
        val next = nextHudError(recordError, lastError, text)
        if (recordError) lastError = next
        else Log.d(GlassesStrings.GLASSES_LOG, text)
    }

}

internal data class HudPicture(val spoken: String, val bitmap: Bitmap, val report: String)

internal fun hudPicture(
    transport: NightscoutTransport,
    origin: String,
    token: String,
    nowMillis: Long,
    context: Context,
): HudPicture {
    val pull = GlassesFetch.pullWithStatus(transport, origin, token, nowMillis)
    val low = if (pull.unitIsMgdl) 70.0 else 3.9
    val high = if (pull.unitIsMgdl) 180.0 else 10.0
    val card = GlassesEngine.card(
        pull.entries,
        pull.device,
        pull.treatments,
        nowMillis,
        pull.unitIsMgdl,
        low,
        high,
        TieDyeConfig.TIEDYE_ENABLED,
    )
    val spoken = if (pull.statusOk) spokenWithUnit(card.spoken, pull.unitIsMgdl) else card.spoken
    val bitmap = CardPainter.draw(card.copy(example = false), context)
        ?: Bitmap.createBitmap(CardPainter.SIZE, CardPainter.SIZE, Bitmap.Config.ARGB_8888)
    DatWearables.noteFetch(pull.report)
    return HudPicture(spoken, bitmap, pull.report)
}

internal suspend fun presentHud(
    transport: NightscoutTransport,
    origin: String,
    token: String,
    nowMillis: Long,
    context: Context,
    speak: (String) -> Unit,
    show: suspend (Bitmap) -> Unit,
) {
    val picture = withContext(Dispatchers.IO) {
        hudPicture(transport, origin, token, nowMillis, context)
    }
    speak(picture.spoken)
    show(picture.bitmap)
}
