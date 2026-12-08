package io.insulinriver.cairn.test.ui.r29

import io.insulinriver.cairn.test.mail.isGmailPackage
import io.insulinriver.cairn.test.mail.shouldEnqueuePull
import io.insulinriver.cairn.test.mail.shouldWake
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Pure wake rules. The clock is passed in. No Instant.now(). */
class R29MailWakeTest {
    private val now: Instant = Instant.parse("2026-11-27T22:00:00Z")

    @Test fun gmailPackagesAreExact() {
        assertTrue(isGmailPackage("com.google.android.gm"))
        assertTrue(isGmailPackage("com.google.android.gm.lite"))
        assertFalse(isGmailPackage("com.google.android.gm.evil"))
        assertFalse(isGmailPackage("com.microsoft.office.outlook"))
        assertFalse(isGmailPackage("com.android.vending"))
        assertFalse(isGmailPackage(""))
    }

    @Test fun wakeNeedsGmailMailCheckAndGrant() {
        assertTrue(shouldWake("com.google.android.gm", mailCheckOn = true, gmailGranted = true))
        assertTrue(shouldWake("com.google.android.gm.lite", mailCheckOn = true, gmailGranted = true))
        assertFalse(shouldWake("com.google.android.gm", mailCheckOn = false, gmailGranted = true))
        assertFalse(shouldWake("com.google.android.gm", mailCheckOn = true, gmailGranted = false))
        assertFalse(shouldWake("com.google.android.gm", mailCheckOn = false, gmailGranted = false))
        assertFalse(shouldWake("com.android.vending", mailCheckOn = true, gmailGranted = true))
    }

    @Test fun enqueueIsDebouncedToFiveSeconds() {
        assertTrue(shouldEnqueuePull(null, now))
        assertFalse(shouldEnqueuePull(now, now))
        assertFalse(shouldEnqueuePull(now.minusSeconds(4), now))
        assertTrue(shouldEnqueuePull(now.minusSeconds(5), now))
        assertTrue(shouldEnqueuePull(now.minusSeconds(6), now))
    }
}
