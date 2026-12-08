package io.insulinriver.cairn.test.ui.r30

import io.insulinriver.cairn.test.gmail.PullReport
import io.insulinriver.cairn.test.mail.recordPull
import io.insulinriver.cairn.test.ui.mailStatusLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import java.time.Instant
import java.time.ZoneId
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** The count line has no sender, address, subject, or body. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class R30MailLogNonFoodTest {
    @Before fun emptyLog() {
        logFile().delete()
    }

    @Test fun twoNonFoodMailsUseThePluralLine() {
        recordPull(RuntimeEnvironment.getApplication(), "readonly", report(2))
        val lines = logFile().readLines().filter { it.isNotBlank() }
        assertEquals(3, lines.size)
        assertTrue(lines[0].contains("code=ok"))
        assertTrue(lines[0].contains("http=200"))
        assertEquals("skipped 2 non-food emails", lines[1])
        assertEquals("banner Checked 2 emails, no food receipts.", lines[2])
        assertFalse(logFile().readText().contains("@"))
        val status = mailStatusLine(logFile().readText(), ZoneId.of("UTC"), Instant.now())
        assertEquals("Checked 2 emails, no food receipts.", status)
    }

    @Test fun oneNonFoodMailUsesTheSingularLine() {
        recordPull(RuntimeEnvironment.getApplication(), "readonly", report(1))
        val lines = logFile().readLines().filter { it.isNotBlank() }
        assertTrue(lines.any { it == "skipped 1 non-food email" })
        assertEquals("Checked 1 email, no food receipts.", mailStatusLine(logFile().readText(), ZoneId.of("UTC"), Instant.now()))
        assertFalse(logFile().readText().contains("@"))
    }

    private fun report(n: Int) = PullReport(
        added = emptyList(),
        skipped = emptyList(),
        alreadySeen = 0,
        listed = n,
        http = 200,
        nonFoodSkipped = n,
    )

    private fun logFile(): File = File(RuntimeEnvironment.getApplication().filesDir, "cairn/mail-log.txt")
}
