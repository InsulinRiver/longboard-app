package io.insulinriver.cairn.test.gmail

import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.random.Random

data class AuthFlightOutcome(val attempt: GmailAuthAttempt, val announce: Boolean)

/**
 * One Play Services token refresh at a time, then a wait after a failure.
 * Waits are 30s, 1m, 2m, 4m, … capped at 15 minutes, with a little jitter.
 * A successful token resets the wait. Callers that share a result do not each announce a failure.
 */
class MailAuthFlight(
    private val random: Random = Random.Default,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = ReentrantLock()
    private val idle = lock.newCondition()
    private var inFlight = false
    private var shared: GmailAuthAttempt? = null
    private var failures = 0
    private var blockedUntil = 0L

    fun authorize(block: () -> GmailAuthAttempt): AuthFlightOutcome {
        val now = clock()
        lock.lock()
        try {
            if (now < blockedUntil) {
                return AuthFlightOutcome(
                    GmailAuthAttempt.Failed("Gmail sign-in is waiting to retry.", network = true),
                    announce = false,
                )
            }
            if (inFlight) {
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(25)
                while (inFlight && System.nanoTime() < deadline) {
                    idle.awaitNanos(deadline - System.nanoTime())
                }
                val attempt = shared ?: GmailAuthAttempt.Failed("Gmail sign-in is already running.", network = true)
                return AuthFlightOutcome(attempt, announce = false)
            }
            inFlight = true
            shared = null
        } finally {
            lock.unlock()
        }
        var attempt: GmailAuthAttempt = GmailAuthAttempt.Failed("Gmail sign-in failed.", network = true)
        try {
            attempt = block()
        } catch (_: Throwable) {
            attempt = GmailAuthAttempt.Failed("Gmail sign-in failed.", network = true)
        } finally {
            val finished = clock()
            lock.lock()
            try {
                if (attempt is GmailAuthAttempt.Token) {
                    failures = 0
                    blockedUntil = 0L
                } else if (attempt is GmailAuthAttempt.Failed) {
                    failures += 1
                    blockedUntil = finished + waitMillis(failures, random)
                }
                shared = attempt
                inFlight = false
                idle.signalAll()
            } finally {
                lock.unlock()
            }
        }
        return AuthFlightOutcome(attempt, announce = attempt is GmailAuthAttempt.Failed)
    }

    fun blockedUntilMs(): Long = lock.lock().let {
        try {
            blockedUntil
        } finally {
            lock.unlock()
        }
    }

    fun reset() {
        lock.lock()
        try {
            failures = 0
            blockedUntil = 0L
            inFlight = false
            shared = null
            idle.signalAll()
        } finally {
            lock.unlock()
        }
    }

    companion object {
        val shared = MailAuthFlight()

        fun waitMillis(failureCount: Int, random: Random = Random.Default): Long {
            val steps = (failureCount - 1).coerceAtLeast(0).coerceAtMost(8)
            val base = 30_000L shl steps
            val capped = base.coerceAtMost(CAP_MS)
            val span = capped / 5
            if (span <= 0L) return capped
            val jitter = random.nextLong(-span / 2, span / 2 + 1)
            return (capped + jitter).coerceIn(1_000L, CAP_MS)
        }

        const val CAP_MS = 15L * 60L * 1000L
    }
}
