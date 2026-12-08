package io.insulinriver.cairn.test.gmail

import io.insulinriver.cairn.test.mail.shouldAppendApiDisabled
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Gmail403Test {
    @Test fun legacyReasonParsed() {
        val body = """{"error":{"code":403,"errors":[{"reason":"insufficientPermissions"}],"status":"PERMISSION_DENIED"}}"""
        val info = gmailErrorInfo(body)
        assertEquals("PERMISSION_DENIED", info.status)
        assertNull(info.reason)
        assertEquals("insufficientPermissions", info.legacyReason)
        assertEquals(Gmail403Kind.SCOPE, classify403(403, info.status, info.reason, info.legacyReason))
    }

    @Test fun detailsReasonStillWins() {
        assertEquals(
            Gmail403Kind.API_DISABLED,
            classify403(403, "PERMISSION_DENIED", "SERVICE_DISABLED", "accessNotConfigured"),
        )
        assertEquals(
            Gmail403Kind.API_DISABLED,
            classify403(403, "PERMISSION_DENIED", "SERVICE_DISABLED", "rateLimitExceeded"),
        )
    }

    @Test fun malformedOrHtml403BodyClassifiesUnknownWithoutThrowing() {
        for (raw in listOf("<html><body>403 Forbidden</body></html>", """{"error":""", "", "   ")) {
            val info = gmailErrorInfo(raw)
            assertNull(info.status)
            assertNull(info.reason)
            assertNull(info.legacyReason)
            assertEquals(Gmail403Kind.UNKNOWN, classify403(403, info.status, info.reason, info.legacyReason))
        }
    }

    @Test fun messageTextNeverKept() {
        val body = """{"error":{"code":403,"message":"user reader@x.com failed","status":"PERMISSION_DENIED","errors":[{"reason":"rateLimitExceeded"}]}}"""
        val info = gmailErrorInfo(body)
        assertFalse(info.status.orEmpty().contains("@"))
        assertFalse(info.reason.orEmpty().contains("@"))
        assertFalse(info.legacyReason.orEmpty().contains("@"))
        assertEquals(Gmail403Kind.RATE_LIMIT, classify403(403, info.status, info.reason, info.legacyReason))
    }

    @Test fun unknown403SentenceAndCode() {
        val kind = classify403(403, "PERMISSION_DENIED", null, null)
        assertEquals(Gmail403Kind.UNKNOWN, kind)
        val words = sentence403(kind!!)
        assertEquals("mail-403", words.code)
        assertTrue(words.sentence.contains("didn't say why"))
    }

    @Test fun revokeOnlyFromForegroundTapAndNoNewScopes() {
        val root = File("src/main/java/io/insulinriver/cairn/test")
        val allKotlin = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val revokeFiles = allKotlin.filter { it.readText().contains("revokeAccess") }.map { it.name }
        assertEquals(listOf("Gmail403.kt"), revokeFiles)
        val workerText = File(root, "mail/MailCheckWorker.kt").readText()
        assertFalse(workerText.contains("revokeAccess"))
        assertFalse(workerText.contains("revokeGmailAccess"))
        val scopeHits = allKotlin.flatMap { file ->
            Regex("""https://www\.googleapis\.com/auth/gmail\.[A-Za-z0-9._-]+""")
                .findAll(file.readText())
                .map { it.value }
                .toList()
        }.distinct()
        assertEquals(listOf("https://www.googleapis.com/auth/gmail.readonly"), scopeHits)
    }

    @Test fun todayCheckAndWorkerGoThrough403SessionAndReconnectRevokesFirst() {
        val root = File("src/main/java/io/insulinriver/cairn/test")
        val model = File(root, "ShadowModel.kt").readText()
        val worker = File(root, "mail/MailCheckWorker.kt").readText()
        val past = File(root, "ui/PastReceiptsPage.kt").readText()
        val settings = File(root, "ui/MaterialHome.kt").readText()
        assertTrue(model.contains("Gmail403Session("))
        assertTrue(model.contains("gmailScopeRevokeNeeded()"))
        assertTrue(model.contains("result.value.http in 200..299 && !result.value.failed"))
        assertTrue(worker.contains("Gmail403Session("))
        assertFalse(worker.contains("revokeGmailAccess"))
        assertTrue(past.contains("Reconnect Gmail"))
        assertTrue(settings.contains("onReconnectGmail = onGmail"))
        val steps = mutableListOf<String>()
        reconnectThenSignIn(true, { done -> steps += "revoke"; done() }, { steps += "ask" })
        assertEquals(listOf("revoke", "ask"), steps)
        reconnectThenSignIn(false, { done -> steps += "revoke"; done() }, { steps += "ask" })
        assertEquals(listOf("revoke", "ask", "ask"), steps)
        assertTrue(past.contains("setGmailScopeRevokeNeeded(true)"))
        assertTrue(worker.contains("DAILY_LIMIT"))
        assertTrue(worker.contains("pullOk"))
        assertFalse(File(root, "gmail/PastReceipts.kt").readText().contains("GmailSession("))
    }

    @Test fun copyAndButtonAgreeForEveryKind() {
        for (kind in Gmail403Kind.entries) {
            val reconnect = kindShowsReconnect(kind)
            assertTrue(kind.name, copyAgreesWithButton(kind, needsReconnect = reconnect, gmailOn = true))
            assertFalse(kind.name, copyAgreesWithButton(kind, needsReconnect = !reconnect, gmailOn = true))
        }
        assertTrue(sentence403(Gmail403Kind.DAILY_LIMIT).sentence.contains("tomorrow"))
        assertFalse(sentence403(Gmail403Kind.DAILY_LIMIT).sentence.contains("15 minutes"))
        assertTrue(sentence403(Gmail403Kind.RATE_LIMIT).sentence.contains("15 minutes"))
        assertEquals(Gmail403Kind.RATE_LIMIT, classify403(429, null, null, null))
        assertEquals(
            Gmail403Kind.API_DISABLED,
            classify403(403, "PERMISSION_DENIED", "SERVICE_DISABLED", "insufficientPermissions"),
        )
        assertEquals(Gmail403Kind.DAILY_LIMIT, classify403(403, "PERMISSION_DENIED", null, "dailyLimitExceeded"))
    }

    @Test fun productionBodyWiresLegacyReasonAndProjectNumber() {
        val body = """
            {"error":{"code":403,"message":"do-not-keep reader@x.com","status":"PERMISSION_DENIED","errors":[{"message":"disabled","domain":"usageLimits","reason":"accessNotConfigured"}],"details":[{"@type":"type.googleapis.com/google.rpc.ErrorInfo","reason":"SERVICE_DISABLED","domain":"googleapis.com","metadata":{"consumer":"projects/123456789012","service":"gmail.googleapis.com"}}]}}
        """.trim()
        val padded = body + "x".repeat(5_000)
        val read = readAtMost(java.io.ByteArrayInputStream(padded.toByteArray()), 4_000)
        assertTrue(read.length <= 4_000)
        val info = gmailErrorInfo(read)
        assertEquals("SERVICE_DISABLED", info.reason)
        assertEquals("accessNotConfigured", info.legacyReason)
        assertEquals("123456789012", info.projectNumber)
        assertFalse(info.reason.orEmpty().contains("@"))
        val thrown = errorInfoOrEmpty { throw java.io.IOException("closed") }
        assertEquals(Gmail403Kind.UNKNOWN, classify403(403, thrown.status, thrown.reason, thrown.legacyReason))
        val listed = PullReport(emptyList(), emptyList(), 0, 0, failed = true).withListResult(
            io.insulinriver.cairn.test.net.GetResult(
                403,
                "",
                remoteStatus = info.status,
                remoteReason = info.reason,
                remoteLegacyReason = info.legacyReason,
                projectNumber = info.projectNumber,
            ),
        )
        assertEquals("accessNotConfigured", listed.remoteLegacyReason)
        assertEquals("123456789012", listed.projectNumber)
        val line = mailLogLine(
            "2026-12-04T00:00:00Z",
            "past-receipts",
            403,
            null,
            null,
            listed.remoteStatus,
            listed.remoteReason,
            "mail-disabled",
            listed.remoteLegacyReason,
            Gmail403Kind.API_DISABLED,
            listed.projectNumber,
        )
        assertTrue(line.contains("legacy=accessNotConfigured"))
        assertTrue(line.contains("project=123456789012"))
        assertFalse(line.contains("reader@"))
    }

    @Test fun persistedAccountAndRevokeFlagAndTokenDrop() {
        lastGmailAccount = null
        val store = object : ScopeRevokeStore {
            var name: String? = "reader@example.com"
            var needed = true
            override fun scopeRevokeNeeded() = needed
            override fun setScopeRevokeNeeded(value: Boolean) { needed = value }
            override fun gmailAccountName() = name
            override fun setGmailAccountName(value: String?) { name = value }
        }
        GmailReconnectMemory.persist = store
        try {
            assertEquals("reader@example.com", revokeAccountName())
            assertTrue(shouldRevokeBeforeSignIn(reconnecting = false, scopeRevokeNeeded = true))
            assertFalse(shouldRevokeBeforeSignIn(reconnecting = false, scopeRevokeNeeded = false))
            val cache = MemoryTokenCache({ 0L })
            cache.store("stale-token")
            dropCachedGmailToken(cache)
            assertNull(cache.current())
        } finally {
            GmailReconnectMemory.persist = null
            lastGmailAccount = null
        }
    }

    @Test fun doubleTapAndRevokeTimeoutAndLogThrottle() {
        assertTrue(MailActionGate.enterCheck())
        assertFalse(MailActionGate.enterCheck())
        MailActionGate.leaveCheck()
        assertTrue(MailActionGate.enterReconnect())
        assertFalse(MailActionGate.enterReconnect())
        MailActionGate.leaveReconnect()
        val hit = java.util.concurrent.atomic.AtomicBoolean(false)
        val cancel = armRevokeTimeout(30L) { hit.set(true) }
        Thread.sleep(80)
        assertTrue(hit.get())
        cancel()
        assertFalse(shouldAppendApiDisabled("kind=API_DISABLED", Gmail403Kind.API_DISABLED))
        assertTrue(shouldAppendApiDisabled("kind=SCOPE", Gmail403Kind.API_DISABLED))
        assertTrue(shouldAppendApiDisabled("kind=API_DISABLED", Gmail403Kind.SCOPE))
        val dir = File.createTempFile("mail-log-sync", "").apply { delete(); mkdirs() }
        val store = MailLogStore(File(dir, "mail-log.txt"))
        val threads = (1..8).map { n ->
            Thread { repeat(20) { store.append("line-$n") } }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        assertEquals(40, store.read().lineSequence().count { it.isNotBlank() })
        dir.deleteRecursively()
    }
}
