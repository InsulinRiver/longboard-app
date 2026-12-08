package io.insulinriver.cairn.test

import io.insulinriver.cairn.test.gmail.ConsentTicket
import io.insulinriver.cairn.test.gmail.GMAIL_READONLY_SCOPE
import io.insulinriver.cairn.test.gmail.GmailAuthAttempt
import io.insulinriver.cairn.test.gmail.GmailAuthClient
import io.insulinriver.cairn.test.gmail.GmailGrantStore
import io.insulinriver.cairn.test.gmail.GmailSession
import io.insulinriver.cairn.test.gmail.MailCheckPlace
import io.insulinriver.cairn.test.gmail.MemoryTokenCache
import io.insulinriver.cairn.test.gmail.PullReport
import io.insulinriver.cairn.test.gmail.RECONNECT_MESSAGE
import io.insulinriver.cairn.test.gmail.RECONNECT_NOTICE
import io.insulinriver.cairn.test.gmail.UseResult
import io.insulinriver.cairn.test.gmail.gmailButtonLabel
import io.insulinriver.cairn.test.gmail.migratedGmailGrant
import io.insulinriver.cairn.test.gmail.pullNote
import io.insulinriver.cairn.test.mail.performMailCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Gmail sign-in, with a fake in place of Play Services.
 * Tokens here are made-up. No mailbox and no account is contacted.
 */
class GmailRefreshTest {
    @Test fun silentRefreshUsesTheNewTokenAndKeepsTheGrant() {
        val seen = mutableListOf<String>()
        val cache = MemoryTokenCache({ 0L })
        cache.store("old-token")
        val flag = FakeGrant(on = true)
        val auth = ScriptedAuth(
            GmailAuthAttempt.Token("fresh-token", listOf(GMAIL_READONLY_SCOPE, "openid", "email")),
        )
        val session = session(auth, cache, flag, MailCheckPlace.FOREGROUND)
        val result = session.use(
            call = { token ->
                seen += token
                okReport()
            },
            unauthorized = { it.expired },
        )
        assertEquals(listOf("fresh-token"), seen)
        assertEquals(1, auth.calls)
        assertTrue(result is UseResult.Ready)
        assertEquals("No new receipt.", (result as UseResult.Ready).value.note)
        assertEquals("fresh-token", cache.current())
        assertTrue(flag.on)
        assertFalse(flag.writes.contains(false))
        assertNull(session.consent)
    }

    @Test fun needsConsentInTheForegroundShowsAButtonAndDoesNotLaunch() {
        val ticket = RecordingTicket()
        val flag = FakeGrant(on = true)
        val auth = ScriptedAuth(GmailAuthAttempt.NeedsConsent(ticket))
        val session = session(auth, MemoryTokenCache({ 0L }), flag, MailCheckPlace.FOREGROUND)
        val result = session.use(call = { error("mail should not be read") }, unauthorized = { false })
        val needs = result as UseResult.NeedsReconnect
        assertTrue(needs.showButton)
        assertFalse(needs.postNotice)
        assertEquals(RECONNECT_MESSAGE, needs.message)
        assertFalse(ticket.launched)
        assertTrue(flag.on)
        assertFalse(flag.writes.contains(false))
        assertEquals("Reconnect Gmail", gmailButtonLabel(needsReconnect = true, gmailOn = true))
    }

    @Test fun needsConsentInTheWorkerPostsOneNoticeAndDoesNotLaunch() {
        val ticket = RecordingTicket()
        val flag = FakeGrant(on = true)
        val auth = ScriptedAuth(
            GmailAuthAttempt.NeedsConsent(ticket),
            GmailAuthAttempt.NeedsConsent(ticket),
        )
        val session = session(auth, MemoryTokenCache({ 0L }), flag, MailCheckPlace.BACKGROUND)
        val first = performMailCheck(mailOff = false, session) { error("mail should not be read") }
        assertTrue(first.needsReconnect)
        assertTrue(first.postReconnectNotice)
        assertNull(first.report)
        assertFalse(ticket.launched)
        val second = performMailCheck(mailOff = false, session) { error("mail should not be read") }
        assertTrue(second.needsReconnect)
        assertFalse(second.postReconnectNotice)
        assertFalse(ticket.launched)
        assertTrue(flag.on)
        assertFalse(flag.writes.contains(false))
        assertEquals(RECONNECT_NOTICE, "Tap to reconnect Gmail.")
        val worker = source("mail/MailCheckWorker.kt")
        assertTrue(worker.contains("MailCheckPlace.BACKGROUND"))
        assertTrue(worker.contains("announceReconnect"))
        assertFalse(worker.contains("startActivity"))
        assertFalse(worker.contains(".launch("))
        assertFalse(worker.contains("clearGmail"))
    }

    @Test fun a401ThenAFreshTokenRetriesOnce() {
        val seen = mutableListOf<String>()
        var tries = 0
        val cache = MemoryTokenCache({ 0L })
        val flag = FakeGrant(on = true)
        val auth = ScriptedAuth(
            GmailAuthAttempt.Token("token-a", listOf(GMAIL_READONLY_SCOPE)),
            GmailAuthAttempt.Token("token-b", listOf(GMAIL_READONLY_SCOPE, "openid")),
        )
        val session = session(auth, cache, flag, MailCheckPlace.FOREGROUND)
        val result = session.use(
            call = { token ->
                seen += token
                tries += 1
                if (tries == 1) expiredReport() else okReport()
            },
            unauthorized = { it.expired },
        )
        assertEquals(listOf("token-a", "token-b"), seen)
        assertEquals(listOf("token-a"), auth.cleared)
        assertEquals(2, auth.calls)
        assertTrue(result is UseResult.Ready)
        assertEquals("token-b", cache.current())
        assertTrue(flag.on)
        assertFalse(flag.writes.contains(false))
    }

    @Test fun two401sAskToReconnectAndDoNotLaunch() {
        val ticket = RecordingTicket()
        val cache = MemoryTokenCache({ 0L })
        val flag = FakeGrant(on = true)
        val auth = ScriptedAuth(
            GmailAuthAttempt.Token("token-a", listOf(GMAIL_READONLY_SCOPE)),
            GmailAuthAttempt.Token("token-b", listOf(GMAIL_READONLY_SCOPE)),
        )
        val session = session(auth, cache, flag, MailCheckPlace.FOREGROUND)
        val result = session.use(call = { expiredReport() }, unauthorized = { it.expired })
        val needs = result as UseResult.NeedsReconnect
        assertTrue(needs.showButton)
        assertFalse(needs.postNotice)
        assertEquals(RECONNECT_MESSAGE, needs.message)
        assertFalse(ticket.launched)
        assertNull(cache.current())
        assertEquals(listOf("token-a", "token-b"), auth.cleared)
        assertTrue(flag.on)
        assertFalse(flag.writes.contains(false))
        assertEquals(2, auth.calls)

        val workerFlag = FakeGrant(on = true)
        val workerAuth = ScriptedAuth(
            GmailAuthAttempt.Token("token-a", listOf(GMAIL_READONLY_SCOPE)),
            GmailAuthAttempt.Token("token-b", listOf(GMAIL_READONLY_SCOPE)),
        )
        val worker = session(workerAuth, MemoryTokenCache({ 0L }), workerFlag, MailCheckPlace.BACKGROUND)
        val plan = performMailCheck(mailOff = false, worker) { expiredReport() }
        assertTrue(plan.needsReconnect)
        assertTrue(plan.postReconnectNotice)
        assertTrue(workerFlag.on)
        assertFalse(workerFlag.writes.contains(false))
    }

    @Test fun a401ThenConsentAsksToReconnectWithoutLaunching() {
        val ticket = RecordingTicket()
        val cache = MemoryTokenCache({ 0L })
        val flag = FakeGrant(on = true)
        val auth = ScriptedAuth(
            GmailAuthAttempt.Token("token-a", listOf(GMAIL_READONLY_SCOPE)),
            GmailAuthAttempt.NeedsConsent(ticket),
        )
        val foreground = session(auth, cache, flag, MailCheckPlace.FOREGROUND)
        val shown = foreground.use(call = { expiredReport() }, unauthorized = { it.expired }) as UseResult.NeedsReconnect
        assertTrue(shown.showButton)
        assertFalse(ticket.launched)
        assertNull(cache.current())
        assertTrue(flag.on)
        assertFalse(flag.writes.contains(false))

        val workerTicket = RecordingTicket()
        val workerFlag = FakeGrant(on = true)
        val workerAuth = ScriptedAuth(
            GmailAuthAttempt.Token("token-a", listOf(GMAIL_READONLY_SCOPE)),
            GmailAuthAttempt.NeedsConsent(workerTicket),
        )
        val worker = session(workerAuth, MemoryTokenCache({ 0L }), workerFlag, MailCheckPlace.BACKGROUND)
        val plan = performMailCheck(mailOff = false, worker) { expiredReport() }
        assertTrue(plan.needsReconnect)
        assertTrue(plan.postReconnectNotice)
        assertFalse(workerTicket.launched)
        assertTrue(workerFlag.on)
        assertFalse(workerFlag.writes.contains(false))
    }

    @Test fun expiryDoesNotClearTheGrantedFlag() {
        var now = 1_000L
        val cache = MemoryTokenCache(clock = { now }, ttlMs = 1_000L)
        val flag = FakeGrant(on = true)
        cache.store("hour-token")
        assertEquals("hour-token", cache.current())
        now += 1_000L
        assertNull(cache.current())
        assertTrue(flag.on)
        assertTrue(flag.writes.isEmpty())
        val auth = ScriptedAuth(GmailAuthAttempt.Token("fresh-token", listOf(GMAIL_READONLY_SCOPE)))
        val session = session(auth, cache, flag, MailCheckPlace.FOREGROUND)
        val result = session.use(call = { okReport() }, unauthorized = { it.expired })
        assertTrue(result is UseResult.Ready)
        assertEquals("fresh-token", cache.current())
        assertTrue(flag.on)
        assertEquals(listOf(true), flag.writes)
        assertTrue(migratedGmailGrant(hadAccessToken = false, setupGmail = "needs_reconnect"))
        assertTrue(migratedGmailGrant(hadAccessToken = true, setupGmail = "unset"))
        assertFalse(migratedGmailGrant(hadAccessToken = false, setupGmail = "connected"))
        assertFalse(migratedGmailGrant(hadAccessToken = false, setupGmail = "skipped"))
    }

    @Test fun copyNeverSaysTheGrantWasRemovedOrShowsARuleId() {
        val expired = expiredReport()
        assertEquals(RECONNECT_MESSAGE, pullNote(expired))
        assertFalse(pullNote(expired).contains("removed"))
        assertFalse(pullNote(expired).contains("lost"))
        assertFalse(RECONNECT_MESSAGE.contains("_"))
        assertFalse(RECONNECT_NOTICE.contains("_"))
        val model = source("ShadowModel.kt")
        assertFalse(model.contains("was removed"))
        assertFalse(model.contains("lost Gmail"))
        assertFalse(model.contains("onGrantExpired"))
        val store = source("store/CredentialStore.kt")
        assertTrue(store.contains("KEY_GMAIL_GRANTED"))
        assertFalse(store.contains("putString(KEY_GMAIL"))
        val auth = source("gmail/GmailAuth.kt")
        assertTrue(auth.contains("class PlayServicesGmailAuth"))
        assertTrue(auth.contains(": GmailAuthClient"))
        assertTrue(auth.contains("readonlyAuthorizationRequest"))
        assertTrue(auth.contains("setRequestedScopes"))
        assertFalse(auth.contains("requestOfflineAccess"))
        assertFalse(auth.contains("gmail.modify"))
    }

    @Test fun aTokenWithoutReadonlyIsNotUsedAndDoesNotClearTheGrant() {
        var pulled = false
        val flag = FakeGrant(on = true)
        val auth = ScriptedAuth(
            GmailAuthAttempt.Token("other-token", listOf("https://www.googleapis.com/auth/gmail.modify")),
        )
        val session = session(auth, MemoryTokenCache({ 0L }), flag, MailCheckPlace.FOREGROUND)
        val result = session.use(
            call = {
                pulled = true
                okReport()
            },
            unauthorized = { it.expired },
        )
        assertFalse(pulled)
        assertTrue(result is UseResult.Failed)
        assertTrue(flag.on)
        assertFalse(flag.writes.contains(false))
    }

    @Test fun mailCheckSkipsAuthorizeWhenGmailIsOff() {
        val auth = ScriptedAuth()
        val session = session(auth, MemoryTokenCache({ 0L }), FakeGrant(on = false), MailCheckPlace.BACKGROUND)
        val plan = performMailCheck(mailOff = false, session) { error("mail should not be read") }
        assertFalse(plan.needsReconnect)
        assertNull(plan.report)
        assertEquals(0, auth.calls)
        val skipped = performMailCheck(
            mailOff = true,
            session(ScriptedAuth(GmailAuthAttempt.Token("fresh-token", listOf(GMAIL_READONLY_SCOPE))), MemoryTokenCache({ 0L }), FakeGrant(true), MailCheckPlace.BACKGROUND),
        ) { error("mail should not be read") }
        assertNull(skipped.report)
    }

    @Test fun anEmptyScopeListAsksToReconnectAndDoesNotReadMail() {
        var pulled = false
        val flag = FakeGrant(on = true)
        val auth = ScriptedAuth(GmailAuthAttempt.Token("example-access-token", emptyList()))
        val session = session(auth, MemoryTokenCache({ 0L }), flag, MailCheckPlace.FOREGROUND)
        val result = session.use(call = { pulled = true; okReport() }, unauthorized = { it.expired })
        assertFalse(pulled)
        assertTrue(result is UseResult.NeedsReconnect)
        assertTrue((result as UseResult.NeedsReconnect).showButton)
        assertFalse(flag.writes.contains(true))
        assertTrue(flag.on)
        assertFalse(io.insulinriver.cairn.test.gmail.GmailGrant("example-access-token", emptyList(), null).toString().contains("example-access-token"))
        assertFalse(GmailAuthAttempt.Token("example-access-token", emptyList()).toString().contains("example-access-token"))
    }

    @Test fun aScopeBeyondReadonlyAndIdentityIsRejected() {
        var pulled = false
        val auth = ScriptedAuth(
            GmailAuthAttempt.Token(
                "example-access-token",
                listOf(GMAIL_READONLY_SCOPE, "https://www.googleapis.com/auth/drive.readonly"),
            ),
        )
        val session = session(auth, MemoryTokenCache({ 0L }), FakeGrant(on = true), MailCheckPlace.BACKGROUND)
        val result = session.use(call = { pulled = true; okReport() }, unauthorized = { false })
        assertFalse(pulled)
        assertTrue(result is UseResult.Failed)
    }

    @Test fun aNetworkFailureOnTheRetryDoesNotAskToReconnect() {
        val flag = FakeGrant(on = true)
        val auth = ScriptedAuth(
            GmailAuthAttempt.Token("token-a", listOf(GMAIL_READONLY_SCOPE)),
            GmailAuthAttempt.Failed(
                "Cairn couldn't reach Google sign-in. Gmail stays connected on this phone.",
                network = true,
            ),
        )
        val session = session(auth, MemoryTokenCache({ 0L }), flag, MailCheckPlace.BACKGROUND)
        val plan = performMailCheck(mailOff = false, session) { expiredReport() }
        assertFalse(plan.needsReconnect)
        assertFalse(plan.postReconnectNotice)
        assertFalse(flag.reconnectNoted())
        assertTrue(flag.on)
    }

    private fun session(
        auth: GmailAuthClient,
        cache: MemoryTokenCache,
        flag: GmailGrantStore,
        place: MailCheckPlace,
    ) = GmailSession(auth, cache, flag, place)

    private fun okReport() = PullReport(emptyList(), emptyList(), 0, 0, note = "No new receipt.")

    private fun expiredReport() = PullReport(emptyList(), emptyList(), 0, 0, expired = true, note = RECONNECT_MESSAGE)

    private fun source(path: String): String {
        val direct = File("src/main/java/io/insulinriver/cairn/test/$path")
        if (direct.isFile) return direct.readText()
        return File("app/src/main/java/io/insulinriver/cairn/test/$path").readText()
    }

    private class RecordingTicket : ConsentTicket {
        var launched = false
        override fun launch() {
            launched = true
        }
    }

    private class FakeGrant(var on: Boolean) : GmailGrantStore {
        val writes = mutableListOf<Boolean>()
        private var noted = false
        override fun isGranted(): Boolean = on
        override fun setGranted(value: Boolean) {
            writes += value
            on = value
        }
        override fun reconnectNoted(): Boolean = noted
        override fun setReconnectNoted(value: Boolean) {
            noted = value
        }
    }

    private class ScriptedAuth(private vararg val steps: GmailAuthAttempt) : GmailAuthClient {
        var calls = 0
        val cleared = mutableListOf<String>()
        override fun authorize(): GmailAuthAttempt {
            val step = steps.getOrNull(calls) ?: error("authorize called too many times")
            calls += 1
            return step
        }
        override fun clearToken(accessToken: String) {
            cleared += accessToken
        }
    }
}
