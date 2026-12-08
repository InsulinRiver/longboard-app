package io.insulinriver.cairn.test.ui.r29

import io.insulinriver.cairn.test.gmail.InlineImage
import io.insulinriver.cairn.test.gmail.pickReceiptLogo
import io.insulinriver.cairn.test.shadow.chainOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** EXAMPLE HTML only. The picker does not open a connection. */
class R29ReceiptLogoTest {
    @Test fun knownHttpsLogoIsChosen() {
        val picked = pickReceiptLogo(KNOWN_SENDER, LOGO_KNOWN_HTTPS)
        assertEquals("https://www.mcdonalds.example/header-logo.png", picked?.src)
    }

    @Test fun altLogoBeatsAnEarlierDecorativeImage() {
        val picked = pickReceiptLogo(KNOWN_SENDER, LOGO_ALT_WINS)
        assertEquals("https://www.mcdonalds.example/logo.png", picked?.src)
    }

    @Test fun trackerPixelReturnsNull() {
        assertNull(pickReceiptLogo(KNOWN_SENDER, LOGO_TRACKER_PIXEL))
    }

    @Test fun unknownSenderReturnsNull() {
        assertNull(chainOf("orders@other.example"))
        assertNull(pickReceiptLogo("orders@other.example", LOGO_UNKNOWN_SENDER))
    }

    @Test fun httpAndJavascriptReturnNull() {
        assertNull(pickReceiptLogo(KNOWN_SENDER, LOGO_HTTP))
        assertNull(pickReceiptLogo(KNOWN_SENDER, LOGO_JAVASCRIPT))
    }

    @Test fun cidNeedsAMatchingInlinePart() {
        val part = InlineImage(contentId = "ex-logo-001", attachmentId = "ex-attach-001", mime = "image/png")
        val picked = pickReceiptLogo(KNOWN_SENDER, LOGO_CID, listOf(part))
        assertEquals("cid:ex-logo-001", picked?.src)
        assertEquals("ex-attach-001", picked?.attachmentId)
        assertNull(pickReceiptLogo(KNOWN_SENDER, LOGO_CID))
    }

    @Test fun denylistedHostOnAKnownSenderReturnsNull() {
        val html = """<html><body><img src="https://pixel.doubleclick.net/logo.png" alt="logo" width="80" height="80"><p>EXAMPLE order</p></body></html>"""
        assertNull(pickReceiptLogo(KNOWN_SENDER, html))
    }

    @Test fun blankFromIsNotAKnownMerchant() {
        assertNull(chainOf(""))
        assertNull(pickReceiptLogo("", LOGO_KNOWN_HTTPS))
        assertNull(pickReceiptLogo("   ", LOGO_KNOWN_HTTPS))
    }
}
