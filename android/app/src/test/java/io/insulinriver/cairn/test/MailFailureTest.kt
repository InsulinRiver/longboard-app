package io.insulinriver.cairn.test

import io.insulinriver.cairn.test.gmail.MailLogStore
import io.insulinriver.cairn.test.gmail.PullReport
import io.insulinriver.cairn.test.gmail.describeMailFailure
import io.insulinriver.cairn.test.gmail.finishListedPull
import io.insulinriver.cairn.test.gmail.gmailErrorInfo
import io.insulinriver.cairn.test.gmail.gmailErrorStatus
import io.insulinriver.cairn.test.gmail.mailLogLine
import io.insulinriver.cairn.test.gmail.pullNote
import io.insulinriver.cairn.test.gmail.scopeNote
import io.insulinriver.cairn.test.net.GetResult
import io.insulinriver.cairn.test.shadow.DecisionRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MailFailureTest {
    @Test fun aRefusedReadSaysWhyAndKeepsTheCodeSeparate() {
        val report = PullReport(emptyList(), emptyList(), 0, 0, failed = true, http = 403, remoteStatus = "PERMISSION_DENIED")
        val words = describeMailFailure(report)
        assertEquals("mail-403", words.code)
        assertTrue(words.sentence.contains("refused"))
        assertFalse(words.sentence.contains("mail-403"))
        assertFalse(words.sentence.contains("Cairn couldn't read Gmail."))
        assertEquals(words.sentence, pullNote(report))
        val unreachable = describeMailFailure(PullReport(emptyList(), emptyList(), 0, 0, failed = true, problem = "unreachable", exceptionClass = "UnknownHostException"))
        assertEquals("mail-unreachable", unreachable.code)
        assertTrue(unreachable.sentence.contains("couldn't reach"))
        val status = gmailErrorStatus("""{"error":{"code":403,"message":"Request had insufficient authentication scopes.","status":"PERMISSION_DENIED"}}""")
        assertEquals("PERMISSION_DENIED", status)
        assertNullMessageDropped()
    }

    @Test fun theMailLogDropsTokensAddressesAndBodies() {
        val line = mailLogLine(
            at = "2026-11-18T20:10:00Z",
            auth = "token-unlisted",
            http = 403,
            problem = null,
            exceptionClass = "IOException",
            remoteStatus = "PERMISSION_DENIED",
            remoteReason = null,
            code = "mail-403",
        )
        assertTrue(line.contains("auth=token-unlisted"))
        assertTrue(line.contains("http=403"))
        assertTrue(line.contains("ex=IOException"))
        assertTrue(line.contains("code=mail-403"))
        assertFalse(line.contains("@"))
        val secret = mailLogLine(
            at = "2026-11-18T20:10:00Z",
            auth = "Bearer ya29.secret-token",
            http = 403,
            problem = "user@example.com",
            exceptionClass = "IOException",
            remoteStatus = "PERMISSION_DENIED",
            remoteReason = null,
            code = "mail-403",
        )
        assertFalse(secret.contains("ya29"))
        assertFalse(secret.contains("Bearer"))
        assertFalse(secret.contains("@"))
        assertFalse(secret.contains("example.com"))
        val dir = File.createTempFile("cairn-mail-log", "").apply { delete(); mkdirs() }
        val store = MailLogStore(File(dir, "mail-log.txt"))
        store.append(secret)
        store.append("saw Bearer ya29.abc and user@example.com")
        store.append("plain auth=token-readonly http=200 code=ok")
        val saved = store.read()
        assertFalse(saved.contains("ya29"))
        assertFalse(saved.contains("Bearer"))
        assertFalse(saved.contains("@"))
        assertTrue(saved.contains("http=200"))
        assertEquals("unlisted", scopeNote(emptyList()))
        assertEquals("readonly", scopeNote(listOf("https://www.googleapis.com/auth/gmail.readonly")))
        assertEquals("readonly-plus", scopeNote(listOf("https://www.googleapis.com/auth/gmail.readonly", "openid")))
        dir.deleteRecursively()
    }

    @Test fun errorReasonIsDistinctFromStatusAndSurvivesAPartialPage() {
        val disabled = """{"error":{"code":403,"message":"do-not-keep","status":"PERMISSION_DENIED","details":[{"reason":"SERVICE_DISABLED"}]}}"""
        val insufficient = """{"error":{"code":403,"message":"do-not-keep","status":"PERMISSION_DENIED","details":[{"reason":"ACCESS_TOKEN_SCOPE_INSUFFICIENT"}]}}"""
        assertEquals("SERVICE_DISABLED", gmailErrorInfo(disabled).reason)
        assertEquals("PERMISSION_DENIED", gmailErrorInfo(disabled).status)
        assertEquals("ACCESS_TOKEN_SCOPE_INSUFFICIENT", gmailErrorInfo(insufficient).reason)
        assertEquals("PERMISSION_DENIED", gmailErrorStatus(insufficient))
        val off = describeMailFailure(failed(403, "PERMISSION_DENIED", "SERVICE_DISABLED"))
        val scope = describeMailFailure(failed(403, "PERMISSION_DENIED", "ACCESS_TOKEN_SCOPE_INSUFFICIENT"))
        val generic = describeMailFailure(failed(403, "PERMISSION_DENIED", ""))
        assertEquals("mail-disabled", off.code)
        assertEquals("mail-scope", scope.code)
        assertEquals("mail-403", generic.code)
        assertFalse(off.sentence == scope.sentence)
        assertFalse(off.sentence.contains("mail-disabled"))
        assertFalse(off.sentence.contains("do-not-keep"))
        val line = mailLogLine(
            "2026-11-18T20:10:00Z",
            "token-readonly",
            403,
            null,
            null,
            "PERMISSION_DENIED",
            "SERVICE_DISABLED",
            "mail-disabled",
        )
        assertTrue(line.contains("reason=SERVICE_DISABLED"))
        assertTrue(line.contains("gmail=PERMISSION_DENIED"))
        val row = DecisionRow("row-1", "2026-11-18T18:00:00Z", "row-1", "ASK", "ASK", "error_fixed_ask", "Asked.", "Was it yours?", null, null, "", "open", "{}")
        val partial = finishListedPull(
            PullReport(listOf(row), emptyList(), 0, 2, note = "Read 1 new receipt."),
            listFailed = true,
            listResult = GetResult(403, "", remoteStatus = "PERMISSION_DENIED", remoteReason = "SERVICE_DISABLED"),
        )
        assertTrue(partial.failed)
        assertEquals("mail-disabled", partial.failureCode)
        assertEquals(1, partial.added.size)
        assertTrue(partial.note.contains("turned off"))
    }

    private fun failed(http: Int, status: String, reason: String) = PullReport(
        emptyList(),
        emptyList(),
        0,
        0,
        failed = true,
        http = http,
        remoteStatus = status,
        remoteReason = reason,
    )

    private fun assertNullMessageDropped() {
        val parsed = gmailErrorStatus("""{"error":{"message":"mailbox secret@example.com body","status":"not a code"}}""")
        assertEquals(null, parsed)
    }
}
