package io.insulinriver.cairn.test.ui.r30

import io.insulinriver.cairn.test.shadow.Assessed
import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.shadow.UNREADABLE
import io.insulinriver.cairn.test.store.ShadowBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

/** Already-stored couldn't-read rows from non-food senders are dismissed. Why keeps the row. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class R30NonFoodCleanupTest {
    private val now: Instant = Instant.parse("2026-11-28T18:00:00Z")

    @Before fun emptyBook() {
        RuntimeEnvironment.getApplication().deleteDatabase("cairn.db")
    }

    @Test fun nonFoodUnreadableIsDismissedAndFoodRowsStay() {
        val book = book()
        val retail = store(book, "retail", "Amazon <orders@amazon.example>", unreadable())
        val foodUnread = store(book, "mcd", "orders@mcdonalds.example", unreadable())
        val foodAsk = store(book, "ask", "orders@mcdonalds.example", ask())
        val n = book.dismissStoredNonFoodUnreadable(now)
        assertEquals(1, n)
        val retailAfter = book.decisions().single { it.messageId == retail.messageId }
        assertEquals(now.toString(), retailAfter.dismissedAt)
        assertEquals(retail.rule, retailAfter.rule)
        assertEquals(retail.question, retailAfter.question)
        assertEquals(retail.detail, retailAfter.detail)
        listOf(foodUnread, foodAsk).forEach { before ->
            val after = book.decisions().single { it.messageId == before.messageId }
            assertNull(after.dismissedAt)
            assertEquals(before.rule, after.rule)
            assertEquals(before.question, after.question)
        }
        assertEquals(0, book.dismissStoredNonFoodUnreadable(now))
        assertEquals(now.toString(), book.decisions().single { it.messageId == "retail" }.dismissedAt)
    }

    private fun store(book: ShadowBook, id: String, from: String, assessed: Assessed) =
        book.remember(Receipt(id, from, now.toString(), "EXAMPLE order"), assessed, now, null)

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
