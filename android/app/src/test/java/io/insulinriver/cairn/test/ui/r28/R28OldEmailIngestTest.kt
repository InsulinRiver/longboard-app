package io.insulinriver.cairn.test.ui.r28

import io.insulinriver.cairn.test.shadow.ExampleData
import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.shadow.visibleOnToday
import io.insulinriver.cairn.test.ui.decisionPending
import io.insulinriver.cairn.test.store.ShadowBook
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
import java.time.Duration
import java.time.Instant

/** Real ShadowBook.ingest. Clock is proposedAt, never Instant.now(). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class R28OldEmailIngestTest {
    private val now: Instant = Instant.parse("2026-11-27T22:00:00Z")

    @Before fun emptyBook() {
        RuntimeEnvironment.getApplication().deleteDatabase("cairn.db")
    }

    @Test fun twoHoursOldKeepsTheExistingAssessResult() {
        assertFresh("fresh-2h", now.minus(Duration.ofHours(2)))
    }

    @Test fun exactlyThreeHoursIsStillFresh() {
        assertFresh("fresh-3h", now.minus(Duration.ofHours(3)))
    }

    @Test fun oneMillisecondPastThreeHoursIsQuiet() {
        val row = book().ingest(example("old-3h", now.minus(Duration.ofHours(3)).minusMillis(1)), now)!!
        assertQuiet(row)
    }

    @Test fun tenDayOldEmailIsQuietAndKeptForWhy() {
        val stored = book()
        val row = stored.ingest(example("old-10d", now.minus(Duration.ofDays(10))), now)!!
        assertQuiet(row)
        val again = stored.decisions().single { it.messageId == "old-10d" }
        assertEquals("old_receipt", again.rule)
        assertEquals(row.dismissedAt, again.dismissedAt)
    }

    @Test fun unparseableDateIsQuiet() {
        val receipt = ExampleData.receipt().copy(messageId = "bad-date", dateUtc = "not-a-date")
        assertQuiet(book().ingest(receipt, now)!!)
    }

    @Test fun secondIngestOfTheSameMessageReturnsNull() {
        val stored = book()
        val receipt = example("once", now.minus(Duration.ofDays(2)))
        assertQuiet(stored.ingest(receipt, now)!!)
        assertNull(stored.ingest(receipt, now))
    }

    private fun assertFresh(id: String, at: Instant) {
        val stored = book()
        val receipt = example(id, at)
        val assessed = stored.look(receipt)
        val row = stored.ingest(receipt, now)!!
        assertEquals(assessed.shownAs, row.shownAs)
        assertEquals(assessed.rule, row.rule)
        assertFalse(row.rule == "old_receipt")
        assertNull(row.dismissedAt)
        assertTrue(visibleOnToday(row, now))
    }

    private fun assertQuiet(row: io.insulinriver.cairn.test.shadow.DecisionRow) {
        assertEquals("old_receipt", row.rule)
        assertEquals("SKIP", row.shownAs)
        assertEquals("Old receipt, not asked", row.reason)
        assertEquals("skip", row.handoff)
        assertNull(row.answer)
        assertNull(row.grams)
        assertEquals(now.toString(), row.dismissedAt)
        assertFalse(visibleOnToday(row, now))
        assertFalse(decisionPending(row))
    }

    private fun example(id: String, at: Instant): Receipt =
        ExampleData.receipt().copy(messageId = id, dateUtc = at.toString())

    private fun book(): ShadowBook = ShadowBook(RuntimeEnvironment.getApplication())
}
