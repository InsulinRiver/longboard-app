package io.insulinriver.cairn.test.ui.r28

import io.insulinriver.cairn.test.gmail.PullReport
import io.insulinriver.cairn.test.gmail.PullSkip
import io.insulinriver.cairn.test.gmail.pullNote
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.OLD_RECEIPT_REASON
import io.insulinriver.cairn.test.store.reportWithoutQuietOld
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Quiet old rows leave report.added. They are not relabeled as unreadable, and failure notes stay. */
class R28OldEmailNoNotifyTest {
    private val now: Instant = Instant.parse("2026-11-27T22:00:00Z")

    @Test fun mixedReportKeepsOnlyTheFreshReceipt() {
        val skip = PullSkip("orders@other.example", "no_body")
        val report = PullReport(
            added = listOf(quiet("old-1"), fresh("fresh-1")),
            skipped = listOf(skip),
            alreadySeen = 1,
            listed = 3,
            note = "Read 2 new receipts. Found 1 email but couldn't read it.",
        )
        val out = reportWithoutQuietOld(report)
        assertEquals(listOf(fresh("fresh-1")), out.added)
        assertEquals(listOf(skip), out.skipped)
        assertEquals(pullNote(report.copy(added = listOf(fresh("fresh-1")))), out.note)
        assertTrue(out.note.contains("Read 1 new receipt."))
    }

    @Test fun onlyQuietRowsBecomeNoNewReceipt() {
        val report = PullReport(
            added = listOf(quiet("old-1"), quiet("old-2")),
            skipped = emptyList(),
            alreadySeen = 0,
            listed = 2,
            note = "Read 2 new receipts.",
        )
        val out = reportWithoutQuietOld(report)
        assertTrue(out.added.isEmpty())
        assertTrue(out.skipped.isEmpty())
        assertEquals("No new receipt.", out.note)
    }

    @Test fun skippedListIsNotUsedForQuietRows() {
        val skipped = listOf(PullSkip("orders@sonicdrivein.example", "unreadable"))
        val report = PullReport(listOf(quiet("old-1")), skipped, 0, 2, note = "Read 1 new receipt.")
        val out = reportWithoutQuietOld(report)
        assertEquals(skipped, out.skipped)
        assertTrue(out.added.isEmpty())
        assertTrue(out.skipped.none { it.cause.contains("old") })
        assertEquals(pullNote(report.copy(added = emptyList())), out.note)
    }

    @Test fun failedAndExpiredReportsKeepTheirNote() {
        val failed = PullReport(
            added = listOf(quiet("old-1"), fresh("fresh-1")),
            skipped = emptyList(),
            alreadySeen = 0,
            listed = 2,
            failed = true,
            note = "Longboard couldn't finish reading Gmail.",
            failureCode = "mail-http-500",
        )
        val failedOut = reportWithoutQuietOld(failed)
        assertEquals(listOf(fresh("fresh-1")), failedOut.added)
        assertEquals(failed.note, failedOut.note)
        assertEquals(failed.skipped, failedOut.skipped)
        assertTrue(failedOut.failed)

        val expired = failed.copy(
            failed = false,
            expired = true,
            note = "Gmail needs to be connected again. Tap Reconnect Gmail.",
            failureCode = "mail-401",
        )
        val expiredOut = reportWithoutQuietOld(expired)
        assertEquals(listOf(fresh("fresh-1")), expiredOut.added)
        assertEquals(expired.note, expiredOut.note)
        assertTrue(expiredOut.expired)
    }

    private fun quiet(id: String): DecisionRow = DecisionRow(
        id = id,
        recordedAt = now.toString(),
        messageId = id,
        outcome = "SKIP",
        shownAs = "SKIP",
        rule = "old_receipt",
        reason = OLD_RECEIPT_REASON,
        question = "",
        answer = null,
        grams = null,
        sources = "",
        handoff = "skip",
        detail = "{}",
        dismissedAt = now.toString(),
    )

    private fun fresh(id: String): DecisionRow = DecisionRow(
        id = id,
        recordedAt = now.toString(),
        messageId = id,
        outcome = "ASK",
        shownAs = "ASK",
        rule = "parse_incomplete",
        reason = "EXAMPLE reason",
        question = "Was this yours?",
        answer = null,
        grams = null,
        sources = "",
        handoff = "open",
        detail = "{}",
        dismissedAt = null,
    )
}
