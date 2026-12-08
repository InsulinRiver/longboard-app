package io.insulinriver.cairn.test.gmail

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GmailSession403Test {
    @After fun resetSharedAuthFlight() {
        MailAuthFlight.shared.reset()
    }

    private class FakeGrantStore(
        private var granted: Boolean = true,
        private var noted: Boolean = false,
    ) : GmailGrantStore {
        override fun isGranted(): Boolean = granted
        override fun setGranted(value: Boolean) { granted = value }
        override fun reconnectNoted(): Boolean = noted
        override fun setReconnectNoted(value: Boolean) { noted = value }
    }

    private class FakeRevokeStore(
        private var revokeNeeded: Boolean = false,
    ) : ScopeRevokeStore {
        override fun scopeRevokeNeeded(): Boolean = revokeNeeded
        override fun setScopeRevokeNeeded(value: Boolean) { revokeNeeded = value }
    }

    private class FakeAuth(private vararg val tokens: String) : GmailAuthClient {
        var calls = 0
        val cleared = mutableListOf<String>()
        override fun authorize(): GmailAuthAttempt {
            val tok = tokens[calls.coerceAtMost(tokens.lastIndex)]
            calls += 1
            return GmailAuthAttempt.Token(tok, listOf(GMAIL_READONLY_SCOPE))
        }
        override fun clearToken(accessToken: String) {
            cleared += accessToken
        }
    }

    @Test fun scope403RetriesOnceThenReconnect() {
        val auth = FakeAuth("T1", "T2")
        val cache = MemoryTokenCache({ 0L })
        val grants = FakeGrantStore()
        val revoke = FakeRevokeStore()
        val session = Gmail403Session(auth, cache, grants, MailCheckPlace.FOREGROUND, revokeStore = revoke)
        val res = session.use(
            call = { 403 },
            unauthorized = { false },
            forbidden = { Gmail403Kind.SCOPE },
        )
        assertEquals(2, auth.calls)
        assertEquals(listOf("T1", "T2"), auth.cleared)
        assertTrue(res is UseResult.NeedsReconnect)
        assertTrue(revoke.scopeRevokeNeeded())
    }

    @Test fun scope403RecoversOnRetryAndClearsRevokeFlag() {
        val auth = FakeAuth("T1", "T2")
        val cache = MemoryTokenCache({ 0L })
        val grants = FakeGrantStore()
        val revoke = FakeRevokeStore()
        var attempt = 0
        val session = Gmail403Session(auth, cache, grants, MailCheckPlace.FOREGROUND, revokeStore = revoke)
        val res = session.use(
            call = {
                attempt += 1
                if (attempt == 1) 403 else 200
            },
            unauthorized = { false },
            forbidden = { if (it == 403) Gmail403Kind.SCOPE else null },
        )
        assertTrue(res is UseResult.Ready)
        assertEquals(200, (res as UseResult.Ready).value)
        assertFalse(revoke.scopeRevokeNeeded())
    }

    @Test fun disabled403NoRetry() {
        val auth = FakeAuth("T1")
        val cache = MemoryTokenCache({ 0L })
        val grants = FakeGrantStore()
        val revoke = FakeRevokeStore()
        val session = Gmail403Session(auth, cache, grants, MailCheckPlace.FOREGROUND, revokeStore = revoke)
        val res = session.use(
            call = { 403 },
            unauthorized = { false },
            forbidden = { Gmail403Kind.API_DISABLED },
        )
        assertEquals(1, auth.calls)
        assertTrue(auth.cleared.isEmpty())
        assertTrue(res is UseResult.Ready)
        assertFalse(revoke.scopeRevokeNeeded())
        assertTrue(sentence403(Gmail403Kind.API_DISABLED).sentence.contains("Google Cloud"))
    }

    @Test fun unknown403SetsRevokeNeededWithoutRetry() {
        val auth = FakeAuth("T1")
        val cache = MemoryTokenCache({ 0L })
        val grants = FakeGrantStore()
        val revoke = FakeRevokeStore()
        val session = Gmail403Session(auth, cache, grants, MailCheckPlace.FOREGROUND, revokeStore = revoke)
        val res = session.use(
            call = { 403 },
            unauthorized = { false },
            forbidden = { Gmail403Kind.UNKNOWN },
        )
        assertEquals(1, auth.calls)
        assertTrue(res is UseResult.NeedsReconnect)
        assertTrue((res as UseResult.NeedsReconnect).message.contains("Reconnect Gmail"))
        assertTrue(revoke.scopeRevokeNeeded())
    }

    @Test fun tokenFetchFailureIsFailedNotReconnect() {
        val auth = object : GmailAuthClient {
            override fun authorize() = GmailAuthAttempt.Failed("Play Services timed out", network = true)
        }
        val session = Gmail403Session(auth, MemoryTokenCache({ 0L }), FakeGrantStore(), MailCheckPlace.BACKGROUND)
        var calls = 0
        val res = session.use(call = { calls += 1; 200 }, unauthorized = { false }, forbidden = { null })
        assertTrue(res is UseResult.Failed)
        assertEquals(0, calls)
        val plan = io.insulinriver.cairn.test.mail.performMailCheck(false, session) { error("should not pull") }
        assertFalse(plan.needsReconnect)
    }

    @Test fun secondTokenFailureAfter401IsFailedNotReconnect() {
        val auth = object : GmailAuthClient {
            var n = 0
            override fun authorize(): GmailAuthAttempt {
                n += 1
                return if (n == 1) GmailAuthAttempt.Token("T1", listOf(GMAIL_READONLY_SCOPE))
                else GmailAuthAttempt.Failed("Play Services hiccup", network = false)
            }
            override fun clearToken(accessToken: String) {}
        }
        val session = Gmail403Session(auth, MemoryTokenCache({ 0L }), FakeGrantStore(), MailCheckPlace.BACKGROUND)
        val res = session.use(
            call = { PullReport(emptyList(), emptyList(), 0, 0, expired = true, http = 401) },
            unauthorized = { it.expired },
        )
        assertTrue(res is UseResult.Failed)
        assertFalse(res is UseResult.NeedsReconnect)
    }

    @Test fun aSecondCheckWhileOneIsRunningIsNotAReconnect() {
        val outer = Gmail403Session(FakeAuth("T1"), MemoryTokenCache({ 0L }), FakeGrantStore(), MailCheckPlace.FOREGROUND)
        val inner = Gmail403Session(FakeAuth("T2"), MemoryTokenCache({ 0L }), FakeGrantStore(), MailCheckPlace.FOREGROUND)
        var nested: UseResult<Int>? = null
        val res = outer.use(
            call = {
                nested = inner.use(call = { 1 }, unauthorized = { false }, forbidden = { null })
                2
            },
            unauthorized = { false },
            forbidden = { null },
        )
        assertTrue(res is UseResult.Ready)
        assertTrue(nested is UseResult.Failed)
        assertFalse((nested as UseResult.Failed).announce)
        assertFalse((nested as UseResult.Failed).message.contains("Reconnect"))
    }

    @Test fun aFailedTokenRefreshWaitsAndDoesNotAnnounceTheRetry() {
        var now = 1_000_000L
        val flight = MailAuthFlight(clock = { now })
        var calls = 0
        val auth = object : GmailAuthClient {
            override fun authorize(): GmailAuthAttempt {
                calls += 1
                return GmailAuthAttempt.Failed("Play Services timed out", network = true)
            }
        }
        val session = Gmail403Session(
            auth,
            MemoryTokenCache({ 0L }),
            FakeGrantStore(),
            MailCheckPlace.FOREGROUND,
            flight = flight,
        )
        val first = session.use(call = { 1 }, unauthorized = { false }, forbidden = { null })
        assertTrue((first as UseResult.Failed).announce)
        assertEquals(1, calls)
        now += 1_000L
        val second = session.use(call = { 1 }, unauthorized = { false }, forbidden = { null })
        assertFalse((second as UseResult.Failed).announce)
        assertFalse(second.message.contains("Reconnect"))
        assertEquals(1, calls)
        now = flight.blockedUntilMs()
        val third = session.use(call = { 1 }, unauthorized = { false }, forbidden = { null })
        assertTrue((third as UseResult.Failed).announce)
        assertEquals(2, calls)
        val plan = io.insulinriver.cairn.test.mail.performMailCheck(false, session) { error("no pull") }
        assertFalse(plan.needsReconnect)
    }

    @Test fun foregroundReusesCachedTokenWhenEnabledAndBackgroundAlwaysAuthorizes() {
        val fgAuth = FakeAuth("T1")
        val fgCache = MemoryTokenCache({ 0L })
        fgCache.store("CACHED")
        val fgSession = Gmail403Session(fgAuth, fgCache, FakeGrantStore(), MailCheckPlace.FOREGROUND, reuseCachedToken = true)
        repeat(20) {
            val res = fgSession.use(call = { it }, unauthorized = { false }, forbidden = { null })
            assertEquals("CACHED", (res as UseResult.Ready).value)
        }
        assertEquals(0, fgAuth.calls)

        val bgAuth = FakeAuth("T1")
        val bgCache = MemoryTokenCache({ 0L })
        bgCache.store("CACHED")
        val bgSession = Gmail403Session(bgAuth, bgCache, FakeGrantStore(), MailCheckPlace.BACKGROUND, reuseCachedToken = true)
        val res = bgSession.use(call = { it }, unauthorized = { false }, forbidden = { null })
        assertEquals("T1", (res as UseResult.Ready).value)
        assertEquals(1, bgAuth.calls)
    }
}
