package io.insulinriver.cairn.test.ui.r28

import io.insulinriver.cairn.test.gmail.mailLogLine
import io.insulinriver.cairn.test.ui.mailStatusLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/** Plain status sentences. America/Denver, now 2026-11-27T23:30:00Z. */
class R28MailStatusLineTest {
    private val zone: ZoneId = ZoneId.of("America/Denver")
    private val now: Instant = Instant.parse("2026-11-27T23:30:00Z")

    @Test fun okHttp200IsAllGood() {
        assertEquals("Mail checked 3:05 PM \u00B7 all good", status(line("2026-11-27T22:05:27Z", "ok", 200)))
    }

    @Test fun sameClockYesterday() {
        assertEquals(
            "Mail checked yesterday 3:05 PM \u00B7 all good",
            status(line("2026-11-26T22:05:27Z", "ok", 200)),
        )
    }

    @Test fun fiveDaysEarlierUsesTheDate() {
        assertEquals(
            "Mail checked Nov 22, 3:05 PM \u00B7 all good",
            status(line("2026-11-22T22:05:27Z", "ok", 200)),
        )
    }

    @Test fun unreachable() {
        assertEquals("Couldn't reach Gmail at 2:10 PM", status(line("2026-11-27T21:10:00Z", "mail-unreachable", null)))
    }

    @Test fun needsSignIn() {
        listOf("mail-401", "mail-reconnect", "mail-auth").forEach { code ->
            assertEquals(code, "Gmail needs a new sign-in as of 3:05 PM", status(line(OK_AT, code, 401)))
        }
    }

    @Test fun wouldNotRead() {
        listOf("mail-scopes-missing", "mail-scope", "mail-403").forEach { code ->
            assertEquals(code, "Gmail wouldn't let Longboard read mail at 3:05 PM", status(line(OK_AT, code, 403)))
        }
    }

    @Test fun disabled() {
        assertEquals("Gmail is turned off for this project at 3:05 PM", status(line(OK_AT, "mail-disabled", 403)))
    }

    @Test fun rateLimited() {
        assertEquals("Gmail asked Longboard to wait at 3:05 PM", status(line(OK_AT, "mail-429", 429)))
    }

    @Test fun tooLarge() {
        assertEquals("The mail list was too big to read at 3:05 PM", status(line(OK_AT, "mail-too-large", null)))
    }

    @Test fun refused() {
        assertEquals("Longboard stopped the mail request at 3:05 PM", status(line(OK_AT, "mail-refused", null)))
    }

    @Test fun otherCodesDoNotClaimSuccess() {
        listOf("mail-400", "mail-404", "mail-http-500", "mail-unknown", "not-a-known-code").forEach { code ->
            assertEquals(code, "Couldn't finish reading Gmail at 3:05 PM", status(line(OK_AT, code, 400)))
        }
    }

    @Test fun okWithHttp500IsNotAllGood() {
        val text = status(line(OK_AT, "ok", 500))
        assertEquals("Couldn't finish reading Gmail at 3:05 PM", text)
        assertFalse(text.contains("all good"))
    }

    @Test fun onlyTheLastLineCounts() {
        val stored = line("2026-11-27T21:10:00Z", "mail-unreachable", null) + "\n" + line(OK_AT, "ok", 200)
        assertEquals("Mail checked 3:05 PM \u00B7 all good", status(stored))
    }

    @Test fun trailingBlankLineIsIgnored() {
        assertEquals("Mail checked 3:05 PM \u00B7 all good", status(line(OK_AT, "ok", 200) + "\n\n"))
    }

    @Test fun emptyLog() {
        assertEquals("No mail checks yet.", status(""))
        assertEquals("No mail checks yet.", status(" \n\t"))
    }

    @Test fun garbageLine() {
        assertEquals("Mail status unknown", status("not a mail log line"))
    }

    @Test fun secretsInTheStoredLineDoNotLeak() {
        val raw = "$OK_AT auth=Bearer ya29.example person@example.com http=200 code=ok"
        val text = status(raw)
        assertEquals("Mail checked 3:05 PM \u00B7 all good", text)
        assertFalse(text.contains("@"))
        assertFalse(text.contains("Bearer"))
        assertFalse(text.contains("ya29"))
        assertFalse(text.contains("example.com"))
    }

    private fun status(stored: String): String = mailStatusLine(stored, zone, now)

    private fun line(at: String, code: String, http: Int?): String = mailLogLine(
        at = at,
        auth = "token-readonly",
        http = http,
        problem = null,
        exceptionClass = null,
        remoteStatus = null,
        remoteReason = null,
        code = code,
    )

    private companion object {
        const val OK_AT = "2026-11-27T22:05:27Z"
    }
}
