package io.insulinriver.cairn.test.gmail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UserTapResetsMailFlightTest {
    @Test fun connectAndCheckResetTheFlightBeforeTheyRun() {
        val phone = File("src/main/java/io/insulinriver/cairn/test/ui/PhoneNav.kt").readText()
        val activity = File("src/main/java/io/insulinriver/cairn/test/MainActivity.kt").readText()
        assertTrue(phone.contains("MailAuthFlight.shared.reset()"))
        assertTrue(phone.contains("model.checkMail(context)"))
        assertTrue(activity.contains("MailAuthFlight.shared.reset()"))
        assertTrue(activity.contains("connectGmail(activity, gmailLauncher)"))
        val flight = MailAuthFlight(clock = { 0L })
        flight.authorize { GmailAuthAttempt.Failed("down", network = true) }
        assertTrue(flight.blockedUntilMs() > 0L)
        flight.reset()
        assertEquals(0L, flight.blockedUntilMs())
    }
}
