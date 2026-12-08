package io.insulinriver.cairn.test.ui.r29

import io.insulinriver.cairn.test.shadow.Assessed
import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.shadow.UNREADABLE
import io.insulinriver.cairn.test.shadow.visibleOnToday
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
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Already-stored rows. Clock is passed in. No Gmail sign-in. EXAMPLE receipt text only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class R29OldRowCleanupTest {
    private val now: Instant = Instant.parse("2026-11-27T22:00:00Z")

    @Before fun emptyBook() {
        RuntimeEnvironment.getApplication().deleteDatabase("cairn.db")
    }

    @Test fun storedOldEmailsAreDismissedAndKeptForWhy() {
        val book = book()
        val hours = store(book, "old-10h", now.minus(10, ChronoUnit.HOURS), ask())
        val days = store(book, "old-10d", now.minus(10, ChronoUnit.DAYS), ask())
        val n = book.dismissStoredOldEmails(now)
        assertTrue(n >= 2)
        listOf(hours, days).forEach { before ->
            val after = book.decisions().single { it.messageId == before.messageId }
            assertEquals(now.toString(), after.dismissedAt)
            assertFalse(visibleOnToday(after, now))
            assertEquals(before.rule, after.rule)
            assertEquals(before.question, after.question)
        }
        assertTrue(book.decisions().any { it.messageId == "old-10h" })
        assertTrue(book.decisions().any { it.messageId == "old-10d" })
    }

    @Test fun freshAskStaysOnToday() {
        val book = book()
        val fresh = store(book, "fresh-2h", now.minus(2, ChronoUnit.HOURS), ask())
        book.dismissStoredOldEmails(now)
        val after = book.decisions().single { it.messageId == fresh.messageId }
        assertNull(after.dismissedAt)
        assertTrue(visibleOnToday(after, now))
        assertEquals(fresh.rule, after.rule)
        assertEquals(fresh.question, after.question)
    }

    @Test fun secondCallLeavesDismissedAtAlone() {
        val book = book()
        store(book, "old-again", now.minus(10, ChronoUnit.HOURS), ask())
        book.dismissStoredOldEmails(now)
        val first = book.decisions().single { it.messageId == "old-again" }.dismissedAt
        book.dismissStoredOldEmails(now)
        val second = book.decisions().single { it.messageId == "old-again" }.dismissedAt
        assertEquals(now.toString(), first)
        assertEquals(first, second)
    }

    @Test fun twoFreshUnreadableRowsStayUndismissed() {
        val book = book()
        store(book, "unread-a", now.minus(2, ChronoUnit.HOURS), unreadable())
        store(book, "unread-b", now.minus(1, ChronoUnit.HOURS), unreadable())
        book.dismissStoredOldEmails(now)
        val rows = book.decisions().filter { it.messageId.startsWith("unread-") }
        assertEquals(2, rows.size)
        rows.forEach { row ->
            assertNull(row.dismissedAt)
            assertEquals("error_fixed_ask", row.rule)
            assertEquals(UNREADABLE, row.question)
            assertTrue(visibleOnToday(row, now))
        }
    }

    private fun store(book: ShadowBook, id: String, at: Instant, assessed: Assessed) =
        book.remember(Receipt(id, "orders@mcdonalds.example", at.toString(), "EXAMPLE order"), assessed, now, null)

    private fun ask() = Assessed(
        outcome = "ASK",
        shownAs = "ASK",
        rule = "multiple_of_one_main",
        reason = "EXAMPLE",
        question = "Was this order yours?",
        engine = null,
        order = null,
        lines = emptyList(),
        choices = emptyList(),
    )

    private fun unreadable() = Assessed(
        outcome = "ERROR",
        shownAs = "INFORM",
        rule = "error_fixed_ask",
        reason = "EXAMPLE",
        question = UNREADABLE,
        engine = null,
        order = null,
        lines = emptyList(),
        choices = emptyList(),
    )

    private fun book() = ShadowBook(RuntimeEnvironment.getApplication())
}
