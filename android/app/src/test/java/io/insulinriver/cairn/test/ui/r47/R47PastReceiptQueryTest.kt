package io.insulinriver.cairn.test.ui.r47

import io.insulinriver.cairn.test.gmail.gmailQuote
import io.insulinriver.cairn.test.gmail.keepsPastReceipt
import io.insulinriver.cairn.test.gmail.parseMessageListPage
import io.insulinriver.cairn.test.gmail.pastReceiptsQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class R47PastReceiptQueryTest {
    @Test fun queryIsRestaurantOnlyAndLooksBackAYear() {
        val all = pastReceiptsQuery(null, null)
        assertFalse(all.contains("subject:receipt"))
        assertFalse(all.contains("order number"))
        assertTrue(all.contains("newer_than:365d"))
        assertTrue(all.contains("-in:sent -in:chat"))
        assertTrue(all.contains("from:wendys"))
        assertTrue(all.contains("from:doordash"))
        assertTrue(all.contains("-from:amazon"))
    }

    @Test fun wendysFilterUsesOnlyWendysSenders() {
        val query = pastReceiptsQuery("wendys", null)
        assertTrue(query.contains("from:wendys"))
        assertFalse(query.contains("from:mcdonalds"))
        assertFalse(query.contains("from:chick-fil-a"))
        assertFalse(query.contains("from:doordash"))
        assertFalse(query.contains("subject:receipt"))
    }

    @Test fun freeTextIsQuotedSoItCannotAddAClause() {
        val raw = "frosty\" OR from:attacker"
        val quoted = gmailQuote(raw)
        val query = pastReceiptsQuery("wendys", raw)
        assertEquals("\"frosty OR from:attacker\"", quoted)
        assertTrue(query.endsWith(" $quoted"))
        val outside = query.removeSuffix(" $quoted")
        assertFalse(outside.contains("from:attacker"))
        assertFalse(outside.contains("subject:receipt"))
    }

    @Test fun billsAreDroppedAndWendysIsKept() {
        assertFalse(keepsPastReceipt("Quantum Fiber <bill@quantumfiber.com>"))
        assertFalse(keepsPastReceipt("AT&T <bill@att.com>"))
        assertTrue(keepsPastReceipt("Wendy's <a@notifications.wendys.com>"))
        assertFalse(keepsPastReceipt("Wendy's <a@notifications.wendys.com>", "mcdonalds"))
        assertTrue(keepsPastReceipt("DoorDash <a@doordash.com>", "other"))
    }

    @Test fun listPageKeepsTheNextToken() {
        val page = parseMessageListPage("""{"messages":[{"id":"abc_1"}],"nextPageToken":"tok_1"}""")
        assertEquals("abc_1", page.messages.single().id)
        assertEquals("tok_1", page.nextPageToken)
    }
}
