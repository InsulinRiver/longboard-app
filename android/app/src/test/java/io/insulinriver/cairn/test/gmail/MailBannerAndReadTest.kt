package io.insulinriver.cairn.test.gmail

import io.insulinriver.cairn.test.mail.recordPull
import io.insulinriver.cairn.test.net.GetResult
import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.ui.mailStatusLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId
import java.util.Base64

/** Synthetic Gmail JSON only. No personal mail. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MailBannerAndReadTest {
    private val at = 1_700_000_000_000L

    @Before fun emptyLog() {
        java.io.File(RuntimeEnvironment.getApplication().filesDir, "cairn/mail-log.txt").delete()
    }

    @Test fun nonFoodAndAlreadySeenAreNotCouldntRead() {
        val report = processListedMessages(
            listOf(GmailMessageRef("seen"), GmailMessageRef("amazon")),
            alreadySeen = { it == "seen" },
            load = { id ->
                if (id == "seen") error("already seen mail is not fetched")
                GetResult(200, plainMessage(id, "Amazon <orders@amazon.example>", "Order total \$1.00"), null)
            },
            now = Instant.ofEpochMilli(at),
            ingest = { error("non-food is not saved") },
        )
        assertEquals(1, report.alreadySeen)
        assertEquals(1, report.nonFoodSkipped)
        assertTrue(report.skipped.isEmpty())
        assertEquals("Checked 1 email, no food receipts.", report.note)
        assertFalse(report.note.contains("couldn't read"))
    }

    @Test fun bannerAndMailLogHeaderUseTheSameSentence() {
        val skips = List(72) { PullSkip("", "no_body") }
        val report = PullReport(
            added = emptyList(),
            skipped = skips,
            alreadySeen = 0,
            listed = 94,
            http = 200,
            nonFoodSkipped = 22,
            messageHttp = 404,
        ).let { it.copy(note = pullNote(it)) }
        assertEquals("Found 72 emails but they had no message text.", report.note)
        assertFalse(report.note.contains("94"))
        val app = RuntimeEnvironment.getApplication()
        recordPull(app, "token-readonly", report)
        val stored = java.io.File(app.filesDir, "cairn/mail-log.txt").readText()
        assertTrue(stored.contains("reads"))
        assertTrue(stored.contains("no_body=72"))
        assertTrue(stored.contains("message_http=404"))
        assertFalse(stored.contains("@"))
        assertEquals(report.note, mailStatusLine(stored, ZoneId.of("UTC"), Instant.ofEpochMilli(at + 86_400_000)))
        val quiet = PullReport(emptyList(), emptyList(), 0, 94, http = 200, nonFoodSkipped = 94)
            .let { it.copy(note = pullNote(it)) }
        assertEquals("Checked 94 emails, no food receipts.", quiet.note)
        java.io.File(app.filesDir, "cairn/mail-log.txt").delete()
        recordPull(app, "token-readonly", quiet)
        val quietLog = java.io.File(app.filesDir, "cairn/mail-log.txt").readText()
        assertEquals(quiet.note, mailStatusLine(quietLog, ZoneId.of("America/Denver"), Instant.ofEpochMilli(at)))
    }

    @Test fun oneBadMessageDoesNotAbortThePull() {
        val report = processListedMessages(
            listOf(GmailMessageRef("bad"), GmailMessageRef("ok")),
            alreadySeen = { false },
            load = { id ->
                if (id == "bad") throw IllegalStateException("bad payload")
                GetResult(200, plainMessage(id, "Amazon <orders@amazon.example>", "Total \$2.00"), null)
            },
            now = Instant.ofEpochMilli(at),
            ingest = { null },
        )
        assertEquals(listOf("error"), report.skipped.map { it.cause })
        assertEquals(1, report.nonFoodSkipped)
        assertEquals("Found 1 email but couldn't read it.", report.note)
    }

    @Test fun realisticMultipartHtmlAndDatesAreReadable() {
        val html = "<table><tr><td>Hash Browns</td><td>Qty 1</td><td>\$2.35</td></tr></table>"
        val wrapped = b64(html).chunked(40).joinToString("\n")
        val nested = """{"id":"m1","internalDate":"$at","payload":{"mimeType":"multipart/mixed","parts":[{"mimeType":"multipart/alternative","parts":[{"mimeType":"text/plain","body":{"data":"${b64(" ")}"}},{"mimeType":"text/html; charset=UTF-8","body":{"data":"$wrapped"}}]}]}}"""
        val parsed = parseMessage(nested)
        assertTrue(parsed!!.body.contains("Hash Browns"))
        assertEquals(Instant.ofEpochMilli(at).toString(), parsed.dateUtc)
        val numeric = """{"id":"m2","internalDate":$at,"payload":{"mimeType":"text/plain","headers":[{"name":"From","value":"Cafe <orders@cafe.example>"}],"body":{"data":"${b64("Soup Qty 1 \$4.00")}"}}}"""
        assertEquals(Instant.ofEpochMilli(at).toString(), parseMessage(numeric)!!.dateUtc)
        val headerOnly = """{"id":"m3","payload":{"mimeType":"text/plain","headers":[{"name":"From","value":"Cafe <orders@cafe.example>"},{"name":"Date","value":"Tue, 14 Nov 2023 22:13:20 -0000"}],"body":{"data":"${b64("Soup")}"}}}"""
        assertEquals(Instant.parse("2023-11-14T22:13:20Z"), Instant.parse(parseMessage(headerOnly)!!.dateUtc))
        val attached = """{"id":"m4","internalDate":"$at","payload":{"mimeType":"multipart/mixed","headers":[{"name":"From","value":"McDonald's <receipts@mcdonalds.example>"}],"parts":[{"mimeType":"text/html","body":{"size":20,"attachmentId":"att-html"}}]}}"""
        val pending = parseMessage(attached)!!
        assertTrue(pending.body.isBlank())
        assertEquals("att-html", pending.textAttachmentId)
        var seenBody = ""
        val filled = processListedMessages(
            listOf(GmailMessageRef("m4")),
            alreadySeen = { false },
            load = { GetResult(200, attached, null) },
            now = Instant.ofEpochMilli(at),
            ingest = { receipt: Receipt ->
                seenBody = receipt.body
                null
            },
            loadAttachment = { _, _ ->
                GetResult(200, """{"data":"${b64(html)}"}""", null)
            },
        )
        assertTrue(seenBody.contains("Hash Browns"))
        assertEquals(listOf("not_saved"), filled.skipped.map { it.cause })
    }

    @Test fun missingInternalDateDoesNotKeepARawHeader() {
        val json = """{"id":"m5","payload":{"mimeType":"text/plain","headers":[{"name":"Date","value":"not-a-date"}],"body":{"data":"${b64("Hi")}"}}}"""
        assertNull(parseMessage(json)!!.dateUtc)
    }

    private fun plainMessage(id: String, from: String, body: String): String =
        """{"id":"$id","internalDate":"$at","payload":{"mimeType":"text/plain","headers":[{"name":"From","value":"$from"}],"body":{"data":"${b64(body)}"}}}"""

    private fun b64(text: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(text.toByteArray(Charsets.UTF_8))
}
