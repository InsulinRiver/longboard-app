package io.insulinriver.cairn.test.ui.r30

import io.insulinriver.cairn.test.gmail.GmailMessageRef
import io.insulinriver.cairn.test.gmail.PullReport
import io.insulinriver.cairn.test.gmail.processListedMessages
import io.insulinriver.cairn.test.net.GetResult
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.UNREADABLE
import io.insulinriver.cairn.test.shadow.shouldCreateCard
import io.insulinriver.cairn.test.store.ShadowBook
import io.insulinriver.cairn.test.store.reportWithoutQuietOld
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

/** Amazon, Apple, and bank mail are loaded, then dropped. No card and no couldn't-read skip. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class R30NonFoodProducesNoCardTest {
    private val now: Instant = Instant.parse("2026-11-28T18:00:00Z")

    @Before fun emptyBook() {
        RuntimeEnvironment.getApplication().deleteDatabase("cairn.db")
    }

    @Test fun listedNonFoodMailProducesNoCard() {
        val book = ShadowBook(RuntimeEnvironment.getApplication())
        val mails = listOf(
            "amazon1" to AMAZON_ORDER,
            "apple1" to APPLE_RECEIPT,
            "bank1" to BANK_RECEIPT,
        )
        mails.forEach { (_, raw) ->
            val mail = exampleMail(raw)
            val receipt = io.insulinriver.cairn.test.shadow.Receipt("check", mail.from, now.toString(), mail.body)
            assertFalse(mail.from, shouldCreateCard(receipt))
        }
        val report = processListedMessages(
            mails.map { GmailMessageRef(it.first) },
            alreadySeen = { false },
            load = { id ->
                val raw = mails.first { it.first == id }.second
                GetResult(200, gmailJson(id, exampleMail(raw), now.toEpochMilli()), null)
            },
            now = now,
            ingest = { receipt -> book.ingest(receipt, now) },
        )
        assertTrue(report.skipped.isEmpty())
        assertEquals(3, report.nonFoodSkipped)
        assertEquals("Checked 3 emails, no food receipts.", report.note)
        assertFalse(report.note.contains("couldn't read"))
        assertEquals(0, report.added.size)
        assertTrue(book.decisions().isEmpty())
        assertTrue(book.decisions().none { it.question == UNREADABLE })
        assertTrue(book.decisions().none { it.shownAs == "INFORM" })
    }

    @Test fun quietFilterKeepsTheNonFoodCount() {
        val quiet = DecisionRow(
            id = "old-1",
            recordedAt = now.toString(),
            messageId = "old-1",
            outcome = "SKIP",
            shownAs = "SKIP",
            rule = "old_receipt",
            reason = "Old receipt, not asked",
            question = "",
            answer = null,
            grams = null,
            sources = "",
            handoff = "skip",
            detail = "{}",
            dismissedAt = now.toString(),
        )
        val out = reportWithoutQuietOld(
            PullReport(listOf(quiet), emptyList(), 0, 1, http = 200, nonFoodSkipped = 2),
        )
        assertTrue(out.added.isEmpty())
        assertEquals(2, out.nonFoodSkipped)
        assertEquals("Checked 2 emails, no food receipts.", out.note)
    }
}
