package io.insulinriver.cairn.test.ui.r30

import io.insulinriver.cairn.test.gmail.GmailMessageRef
import io.insulinriver.cairn.test.gmail.processListedMessages
import io.insulinriver.cairn.test.net.GetResult
import io.insulinriver.cairn.test.shadow.UNREADABLE
import io.insulinriver.cairn.test.shadow.isFoodSender
import io.insulinriver.cairn.test.store.ShadowBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

/** A known food sender with no readable receipt still gets the couldn't-read card. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class R30UnknownFoodSenderUnreadableTest {
    private val now: Instant = Instant.parse("2026-11-28T18:00:00Z")

    @Before fun emptyBook() {
        RuntimeEnvironment.getApplication().deleteDatabase("cairn.db")
    }

    @Test fun doordashWithoutAParserBecomesTheUnreadableCard() {
        val raw = """
            From: DoorDash <receipts@doordash.example>
            Subject: Your order
            EXAMPLE this message has no item lines.
        """.trimIndent()
        val mail = exampleMail(raw)
        assertTrue(isFoodSender(mail.from))
        val book = ShadowBook(RuntimeEnvironment.getApplication())
        val report = processListedMessages(
            listOf(GmailMessageRef("dash1")),
            alreadySeen = { false },
            load = { GetResult(200, gmailJson("dash1", mail, now.toEpochMilli()), null) },
            now = now,
            ingest = { book.ingest(it, now) },
        )
        assertEquals(0, report.nonFoodSkipped)
        assertTrue(report.skipped.isEmpty())
        assertEquals(1, report.added.size)
        val row = book.decisions().single()
        assertEquals(UNREADABLE, row.question)
        assertEquals("INFORM", row.shownAs)
        assertEquals("error_fixed_ask", row.rule)
    }

    @Test fun mcdonaldsJunkStillIngests() {
        val raw = """
            From: McDonald's <orders@mcdonalds.example>
            Subject: Your order
            EXAMPLE not a receipt layout.
        """.trimIndent()
        val mail = exampleMail(raw)
        assertTrue(isFoodSender(mail.from))
        val book = ShadowBook(RuntimeEnvironment.getApplication())
        processListedMessages(
            listOf(GmailMessageRef("mcdjunk")),
            alreadySeen = { false },
            load = { GetResult(200, gmailJson("mcdjunk", mail, now.toEpochMilli()), null) },
            now = now,
            ingest = { book.ingest(it, now) },
        )
        val row = book.decisions().single()
        assertEquals(UNREADABLE, row.question)
        assertEquals("INFORM", row.shownAs)
    }
}
