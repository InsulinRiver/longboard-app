package io.insulinriver.cairn.test.glasses

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.NonCancellable
import kotlin.coroutines.cancellation.CancellationException

internal enum class HudRegistration { UNKNOWN, REGISTERING, REGISTERED }

internal data class HudLink(val connected: Boolean, val displayCapable: Boolean)

internal const val HUD_COOLDOWN_MS = 25_000L
internal const val HUD_READY_TIMEOUT_MS = 8_000L

/** Skip the 8s wait when Bluetooth, permission, or an in-progress registration blocks a send. */
internal fun autoLaunchBlocked(
    sdk: Int,
    permissionGranted: Boolean,
    bluetoothEnabled: Boolean,
    registrationActive: Boolean,
): Boolean {
    if (registrationActive) return true
    if (!bluetoothEnabled) return true
    if (sdk >= 31 && !permissionGranted) return true
    return false
}

/** Monotonic cooldown. Auto respects both clocks. Manual send does not call [autoAllowed]. */
internal class HudCooldown(
    private val clock: () -> Long = { 0L },
    private val windowMs: Long = HUD_COOLDOWN_MS,
) {
    var now: Long? = null
    var lastAutoAttemptElapsedMs: Long? = null
    var lastSentElapsedMs: Long? = null

    private fun at(explicit: Long?): Long = explicit ?: now ?: clock()

    fun autoAllowed(at: Long? = null): Boolean {
        val moment = at(at)
        val auto = lastAutoAttemptElapsedMs
        val sent = lastSentElapsedMs
        if (auto != null && moment - auto < windowMs) return false
        if (sent != null && moment - sent < windowMs) return false
        return true
    }

    fun markAuto(at: Long? = null) {
        lastAutoAttemptElapsedMs = at(at)
    }

    fun markSent(at: Long? = null) {
        lastSentElapsedMs = at(at)
    }
}

internal fun nextHudError(recordError: Boolean, current: String?, next: String): String? =
    if (recordError) next else current

/**
 * Waits until registration is REGISTERED and some device flow says connected and display-capable.
 * Empty devices and DISCONNECTED/CONNECTING stay in the flow until [timeoutMs].
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun awaitHudDevice(
    registration: Flow<HudRegistration>,
    deviceIds: Flow<List<String>>,
    link: (String) -> Flow<HudLink>,
    timeoutMs: Long = HUD_READY_TIMEOUT_MS,
): Boolean {
    val ready = withTimeoutOrNull(timeoutMs) {
        registration.flatMapLatest { state ->
            if (state != HudRegistration.REGISTERED) {
                flowOf(false)
            } else {
                deviceIds.flatMapLatest { ids ->
                    if (ids.isEmpty()) {
                        flowOf(false)
                    } else {
                        combine(ids.map { id -> link(id) }) { links ->
                            links.any { it.connected && it.displayCapable }
                        }
                    }
                }
            }
        }.first { it }
    }
    return ready == true
}

/** One display session at a time. A manual send cancels an in-flight auto wait. */
internal class HudFlight(private val scope: CoroutineScope) {
    private val mutex = Mutex()
    private var job: Job? = null
    private var manual: Boolean = false

    suspend fun launchAuto(block: suspend () -> Unit): Boolean {
        return mutex.withLock {
            if (job?.isActive == true) return@withLock false
            manual = false
            job = scope.launch { block() }
            true
        }
    }

    suspend fun launchManual(block: suspend () -> Unit): Job {
        val previous = mutex.withLock {
            val current = job
            if (current?.isActive == true) current.cancel()
            job = null
            manual = true
            current
        }
        previous?.join()
        return mutex.withLock {
            scope.launch { block() }.also { job = it }
        }
    }

    fun busy(): Boolean = job?.isActive == true && manual
}

internal suspend fun runHudHold(teardown: suspend () -> Unit, body: suspend () -> Unit) {
    try {
        body()
    } catch (cancel: CancellationException) {
        throw cancel
    } finally {
        withContext(NonCancellable) {
            teardown()
        }
    }
}
