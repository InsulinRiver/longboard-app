package io.insulinriver.cairn.test.gmail

import io.insulinriver.cairn.test.net.GetResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PastReceiptsDiagTest {
    private class FakeGrant : GmailGrantStore {
        override fun isGranted() = true
        override fun setGranted(value: Boolean) {}
        override fun reconnectNoted() = false
        override fun setReconnectNoted(value: Boolean) {}
    }

    private class FakeAuth : GmailAuthClient {
        override fun authorize() = GmailAuthAttempt.Token("tok", listOf(GMAIL_READONLY_SCOPE))
    }

    @Test fun pastReceiptsLogsReasonAndUsesApiDisabledSentence() {
        val cache = MemoryTokenCache({ 0L })
        val session = Gmail403Session(FakeAuth(), cache, FakeGrant(), MailCheckPlace.FOREGROUND, reuseCachedToken = true)
        val reports = mutableListOf<PullReport>()
        val result = loadPastReceiptsWith(
            session = session,
            get = { _, _ ->
                GetResult(
                    code = 403,
                    body = "",
                    remoteStatus = "PERMISSION_DENIED",
                    remoteReason = "SERVICE_DISABLED",
                )
            },
            query = "from:wendys",
            chain = "all",
            pageToken = null,
            onPullReport = { reports += it },
        )
        assertEquals(sentence403(Gmail403Kind.API_DISABLED).sentence, result.errorNote)
        assertFalse(result.errorNote.orEmpty().contains("Tap Check mail"))
        assertEquals(1, reports.size)
        val line = mailLogLine(
            at = "2026-12-03T19:00:00Z",
            auth = "past-receipts",
            http = reports[0].http,
            problem = reports[0].problem,
            exceptionClass = reports[0].exceptionClass,
            remoteStatus = reports[0].remoteStatus,
            remoteReason = reports[0].remoteReason,
            code = reports[0].failureCode,
            remoteLegacyReason = "accessNotConfigured",
            kind = classify403(reports[0].http, reports[0].remoteStatus, reports[0].remoteReason, reports[0].remoteLegacyReason),
        )
        assertTrue(line.contains("http=403"))
        assertTrue(line.contains("gmail=PERMISSION_DENIED"))
        assertTrue(line.contains("reason=SERVICE_DISABLED"))
        assertTrue(line.contains("legacy=accessNotConfigured"))
        assertTrue(line.contains("kind=API_DISABLED"))
    }

    @Test fun pastReceiptsAbortsBatchOnRateLimitOrDisabled() {
        val cache = MemoryTokenCache({ 0L })
        val session = Gmail403Session(FakeAuth(), cache, FakeGrant(), MailCheckPlace.FOREGROUND, reuseCachedToken = true)
        val listJson = """{"messages":[${(1..20).joinToString(",") { """{"id":"m$it"}""" }}]}"""
        var metaCalls = 0
        val result = loadPastReceiptsWith(
            session = session,
            get = { url, _ ->
                if (url.contains("messages?")) GetResult(200, listJson)
                else {
                    metaCalls += 1
                    GetResult(403, "", remoteStatus = "PERMISSION_DENIED", remoteReason = "rateLimitExceeded")
                }
            },
            query = "from:wendys",
            chain = "all",
            pageToken = null,
        )
        assertEquals(1, metaCalls)
        assertEquals(sentence403(Gmail403Kind.RATE_LIMIT).sentence, result.errorNote)
    }

    @Test fun pastReceiptsPartialFooterCountsFailedMessages() {
        val cache = MemoryTokenCache({ 0L })
        val session = Gmail403Session(FakeAuth(), cache, FakeGrant(), MailCheckPlace.FOREGROUND, reuseCachedToken = true)
        val listJson = """{"messages":[${(1..5).joinToString(",") { """{"id":"m$it"}""" }}]}"""
        var idx = 0
        val result = loadPastReceiptsWith(
            session = session,
            get = { url, _ ->
                if (url.contains("messages?")) {
                    GetResult(200, listJson)
                } else {
                    idx += 1
                    if (idx <= 3) GetResult(500, "")
                    else GetResult(
                        200,
                        """{"id":"m$idx","snippet":"Total $12.34","payload":{"headers":[{"name":"From","value":"orders@wendys.com"},{"name":"Subject","value":"Receipt"},{"name":"Date","value":"Thu, 3 Dec 2026 18:00:00 +0000"}]}}""",
                    )
                }
            },
            query = "from:wendys",
            chain = "all",
            pageToken = null,
        )
        assertEquals(2, result.items.size)
        assertEquals(3, result.partialFailedCount)
        assertEquals("Couldn't read 3 of these emails.", partialFailureFooter(result.partialFailedCount))
    }
}
