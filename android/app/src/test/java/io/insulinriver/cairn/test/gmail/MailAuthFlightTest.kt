package io.insulinriver.cairn.test.gmail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

class MailAuthFlightTest {
    @Test fun waitsGrowFromThirtySecondsAndCapAtFifteenMinutes() {
        val random = Random(1)
        val first = MailAuthFlight.waitMillis(1, random)
        assertTrue(first in 24_000L..36_000L)
        val second = MailAuthFlight.waitMillis(2, Random(1))
        assertTrue(second in 48_000L..72_000L)
        val capped = MailAuthFlight.waitMillis(12, Random(1))
        assertTrue(capped <= MailAuthFlight.CAP_MS)
        assertTrue(capped >= MailAuthFlight.CAP_MS - MailAuthFlight.CAP_MS / 5)
    }

    @Test fun aThrownErrorReleasesTheFlight() {
        val flight = MailAuthFlight(clock = { 0L })
        val blown = flight.authorize {
            if (true) throw Error("boom")
            GmailAuthAttempt.Failed("unused", network = true)
        }
        assertTrue(blown.attempt is GmailAuthAttempt.Failed)
        flight.reset()
        var calls = 0
        val next = flight.authorize {
            calls += 1
            GmailAuthAttempt.Token("ok", emptyList())
        }
        assertEquals(1, calls)
        assertTrue(next.attempt is GmailAuthAttempt.Token)
        assertEquals(0L, flight.blockedUntilMs())
    }

    @Test fun backoffStartsWhenTheAttemptEnds() {
        var now = 1_000L
        val flight = MailAuthFlight(random = Random(1), clock = { now })
        flight.authorize {
            now = 5_000L
            GmailAuthAttempt.Failed("down", network = true)
        }
        val until = flight.blockedUntilMs()
        assertTrue(until >= 5_000L + 24_000L)
        assertTrue(until <= 5_000L + 36_000L)
    }

    @Test fun resetLetsTheNextTapThrough() {
        val flight = MailAuthFlight(clock = { 0L })
        flight.authorize { GmailAuthAttempt.Failed("down", network = true) }
        assertTrue(flight.blockedUntilMs() > 0L)
        flight.reset()
        assertEquals(0L, flight.blockedUntilMs())
        var calls = 0
        flight.authorize {
            calls += 1
            GmailAuthAttempt.Token("ok", emptyList())
        }
        assertEquals(1, calls)
    }

    @Test fun successResetsTheWait() {
        var now = 0L
        val flight = MailAuthFlight(random = Random(1), clock = { now })
        val failed = flight.authorize { GmailAuthAttempt.Failed("down", network = true) }
        assertTrue(failed.announce)
        val again = flight.authorize { error("should wait") }
        assertFalse(again.announce)
        now = flight.blockedUntilMs()
        flight.authorize { GmailAuthAttempt.Token("tok", listOf(GMAIL_READONLY_SCOPE)) }
        assertEquals(0L, flight.blockedUntilMs())
        var calls = 0
        val after = flight.authorize {
            calls += 1
            GmailAuthAttempt.Failed("down", network = true)
        }
        assertTrue(after.announce)
        assertEquals(1, calls)
    }

    @Test fun oneAuthorizeServesConcurrentCallers() {
        val flight = MailAuthFlight(clock = { 0L })
        val calls = AtomicInteger(0)
        val leaderIn = CountDownLatch(1)
        val release = CountDownLatch(1)
        val results = arrayOfNulls<AuthFlightOutcome>(2)
        val first = Thread {
            results[0] = flight.authorize {
                calls.incrementAndGet()
                leaderIn.countDown()
                release.await()
                GmailAuthAttempt.Token("shared", listOf(GMAIL_READONLY_SCOPE))
            }
        }
        val second = Thread {
            leaderIn.await()
            results[1] = flight.authorize {
                calls.incrementAndGet()
                GmailAuthAttempt.Token("other", listOf(GMAIL_READONLY_SCOPE))
            }
        }
        first.start()
        leaderIn.await()
        second.start()
        Thread.sleep(50)
        release.countDown()
        first.join(5_000)
        second.join(5_000)
        assertEquals(1, calls.get())
        assertEquals("shared", (results[0]!!.attempt as GmailAuthAttempt.Token).accessToken)
        assertEquals("shared", (results[1]!!.attempt as GmailAuthAttempt.Token).accessToken)
        assertFalse(results[0]!!.announce)
        assertFalse(results[1]!!.announce)
    }
}
