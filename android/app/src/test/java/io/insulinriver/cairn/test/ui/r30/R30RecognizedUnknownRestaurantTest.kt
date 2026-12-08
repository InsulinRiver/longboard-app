package io.insulinriver.cairn.test.ui.r30

import io.insulinriver.cairn.test.gmail.GmailMessageRef
import io.insulinriver.cairn.test.gmail.processListedMessages
import io.insulinriver.cairn.test.net.GetResult
import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.shadow.isFoodSender
import io.insulinriver.cairn.test.shadow.isNonFoodSender
import io.insulinriver.cairn.test.shadow.parse
import io.insulinriver.cairn.test.shadow.shouldCreateCard
import io.insulinriver.cairn.test.store.ShadowBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

/** An unknown local restaurant can still become a card. The same body from Amazon cannot. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class R30RecognizedUnknownRestaurantTest {
    private val now: Instant = Instant.parse("2026-11-28T18:00:00Z")

    @Before fun emptyBook() {
        RuntimeEnvironment.getApplication().deleteDatabase("cairn.db")
    }

    @Test fun joesPizzaBecomesACardAndAmazonDoesNot() {
        val pizza = exampleMail(UNKNOWN_PIZZA)
        val local = Receipt("pizza1", pizza.from, now.toString(), pizza.body)
        assertFalse(isFoodSender(local.from))
        val order = parse(local)
        assertTrue(order.items.isNotEmpty())
        assertTrue(order.items.any { it.priceCents != null })
        assertNotNull(order.totalCents)
        assertTrue(shouldCreateCard(local))

        val amazonBody = local.copy(messageId = "amzpizza", from = "Amazon <orders@amazon.example>")
        assertTrue(isNonFoodSender(amazonBody.from))
        assertFalse(shouldCreateCard(amazonBody))

        val book = ShadowBook(RuntimeEnvironment.getApplication())
        val added = processListedMessages(
            listOf(GmailMessageRef("pizza1")),
            alreadySeen = { false },
            load = { GetResult(200, gmailJson("pizza1", pizza, now.toEpochMilli()), null) },
            now = now,
            ingest = { book.ingest(it, now) },
        )
        assertEquals(1, added.added.size)
        assertEquals(0, added.nonFoodSkipped)
        assertEquals(1, book.decisions().size)

        val dropped = processListedMessages(
            listOf(GmailMessageRef("amzpizza")),
            alreadySeen = { false },
            load = {
                GetResult(
                    200,
                    gmailJson("amzpizza", pizza.copy(from = "Amazon <orders@amazon.example>"), now.toEpochMilli()),
                    null,
                )
            },
            now = now,
            ingest = { book.ingest(it, now) },
        )
        assertEquals(0, dropped.added.size)
        assertEquals(1, dropped.nonFoodSkipped)
        assertEquals("Checked 1 email, no food receipts.", dropped.note)
        assertFalse(dropped.note.contains("couldn't read"))
        assertEquals(1, book.decisions().size)
    }
}
