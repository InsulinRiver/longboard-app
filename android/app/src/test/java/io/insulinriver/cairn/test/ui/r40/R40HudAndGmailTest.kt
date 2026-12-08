package io.insulinriver.cairn.test.ui.r40

import io.insulinriver.cairn.test.glasses.HUD_COOLDOWN_MS
import io.insulinriver.cairn.test.glasses.HudCooldown
import io.insulinriver.cairn.test.glasses.HudFlight
import io.insulinriver.cairn.test.glasses.HudLink
import io.insulinriver.cairn.test.glasses.HudRegistration
import io.insulinriver.cairn.test.glasses.awaitHudDevice
import io.insulinriver.cairn.test.glasses.autoLaunchBlocked
import io.insulinriver.cairn.test.glasses.nextHudError
import io.insulinriver.cairn.test.glasses.runHudHold
import io.insulinriver.cairn.test.gmail.formatGmailSignInFailure
import io.insulinriver.cairn.test.gmail.scrubStatusMessage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

class R40HudAndGmailTest {
    @Test fun coldStartWaitsForRegisteredDisplay() = runBlocking {
        val registration = MutableStateFlow(HudRegistration.UNKNOWN)
        val ids = MutableStateFlow(emptyList<String>())
        val link = MutableStateFlow(HudLink(connected = false, displayCapable = false))
        val result = async {
            awaitHudDevice(registration, ids, { link }, timeoutMs = 2_000)
        }
        delay(40)
        assertFalse(result.isCompleted)
        registration.value = HudRegistration.REGISTERED
        ids.value = listOf("rayban")
        delay(40)
        assertFalse(result.isCompleted)
        link.value = HudLink(connected = true, displayCapable = true)
        assertTrue(result.await())
    }

    @Test fun timeoutWhenTheDeviceNeverConnects() = runBlocking {
        val ready = awaitHudDevice(
            MutableStateFlow(HudRegistration.UNKNOWN),
            MutableStateFlow(emptyList()),
            { flowOf(HudLink(connected = false, displayCapable = false)) },
            timeoutMs = 40,
        )
        assertFalse(ready)
    }

    @Test fun manualSendPreemptsAnAutoWait() = runBlocking {
        val scope = CoroutineScope(coroutineContext)
        val flight = HudFlight(scope)
        val entered = CompletableDeferred<Unit>()
        assertTrue(flight.launchAuto {
            entered.complete(Unit)
            awaitCancellation()
        })
        entered.await()
        val manual = AtomicBoolean(false)
        flight.launchManual { manual.set(true) }.join()
        assertTrue(manual.get())
    }

    @Test fun autoDoesNotStartDuringAnActiveSend() = runBlocking {
        val scope = CoroutineScope(coroutineContext)
        val flight = HudFlight(scope)
        val release = CompletableDeferred<Unit>()
        flight.launchManual { release.await() }
        assertFalse(flight.launchAuto { error("auto ran") })
        release.complete(Unit)
        Unit
    }

    @Test fun autoCooldownUsesBothClocksAndManualDoesNot() {
        val clock = HudCooldown()
        clock.now = 0L
        clock.markSent()
        clock.now = HUD_COOLDOWN_MS - 1
        assertFalse(clock.autoAllowed())
        clock.now = HUD_COOLDOWN_MS
        assertTrue(clock.autoAllowed())
        clock.markAuto()
        clock.now = HUD_COOLDOWN_MS + HUD_COOLDOWN_MS - 1
        assertFalse(clock.autoAllowed())
        clock.now = HUD_COOLDOWN_MS + HUD_COOLDOWN_MS
        assertTrue(clock.autoAllowed())
    }

    @Test fun silentAutoLeavesTheErrorAndManualRecordsIt() {
        assertEquals("kept", nextHudError(recordError = false, current = "kept", next = "timeout"))
        assertNull(nextHudError(recordError = false, current = null, next = "timeout"))
        assertEquals("status 8", nextHudError(recordError = true, current = null, next = "status 8"))
    }

    @Test fun teardownRunsAfterCancellation() = runBlocking {
        val torn = AtomicBoolean(false)
        val scope = CoroutineScope(coroutineContext)
        val job = scope.launch {
            runHudHold(teardown = { torn.set(true) }) {
                awaitCancellation()
            }
        }
        delay(20)
        job.cancelAndJoin()
        assertTrue(torn.get())
    }

    @Test fun bluetoothOffOrRegistrationSkipsImmediately() {
        assertTrue(autoLaunchBlocked(sdk = 31, permissionGranted = true, bluetoothEnabled = false, registrationActive = false))
        assertTrue(autoLaunchBlocked(sdk = 31, permissionGranted = false, bluetoothEnabled = true, registrationActive = false))
        assertTrue(autoLaunchBlocked(sdk = 29, permissionGranted = false, bluetoothEnabled = true, registrationActive = true))
        assertFalse(autoLaunchBlocked(sdk = 31, permissionGranted = true, bluetoothEnabled = true, registrationActive = false))
        assertFalse(autoLaunchBlocked(sdk = 29, permissionGranted = false, bluetoothEnabled = true, registrationActive = false))
    }

    @Test fun status8DoesNotClaimSha1RegistrationAndStatus10Does() {
        val leaked = "ya29.SECRETTOKEN user@example.com Internal error"
        val eight = formatGmailSignInFailure(
            statusText = "8",
            statusCode = 8,
            packageName = "io.insulinriver.cairn.test",
            signingSha1 = "AA:BB",
            stage = "authorize-bg",
            statusMessage = leaked,
            errorClass = "ApiException",
        )
        assertTrue(eight.contains("stage authorize-bg"))
        assertTrue(eight.contains("status 8"))
        assertTrue(eight.contains("ApiException"))
        assertTrue(eight.contains("io.insulinriver.cairn.test"))
        assertTrue(eight.contains("AA:BB"))
        assertTrue(eight.contains("Internal error"))
        assertFalse(eight.contains("Register that package and SHA-1"))
        assertFalse(eight.contains("ya29.SECRETTOKEN"))
        assertFalse(eight.contains("user@example.com"))
        val ten = formatGmailSignInFailure(
            statusText = "10",
            statusCode = 10,
            packageName = "io.insulinriver.cairn.test",
            signingSha1 = "AA:BB",
            stage = "intent-result 0",
            statusMessage = "DEVELOPER_ERROR",
            errorClass = "ApiException",
        )
        assertTrue(ten.contains("status 10"))
        assertTrue(ten.contains("Register that package and SHA-1"))
        assertTrue(ten.contains("stage intent-result 0"))
        assertEquals("Internal error", scrubStatusMessage(leaked))
    }
}
