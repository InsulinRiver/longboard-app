package io.insulinriver.cairn.test

import io.insulinriver.cairn.test.gmail.GMAIL_READONLY_SCOPE
import io.insulinriver.cairn.test.gmail.PullSkip
import io.insulinriver.cairn.test.gmail.grantsReadonly
import io.insulinriver.cairn.test.gmail.htmlToText
import io.insulinriver.cairn.test.gmail.parseMessage
import io.insulinriver.cairn.test.gmail.processListedMessages
import io.insulinriver.cairn.test.gmail.pullNote
import io.insulinriver.cairn.test.gmail.skipSentence
import io.insulinriver.cairn.test.gmail.GmailMessageRef
import io.insulinriver.cairn.test.net.GetResult
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.shadow.TODAY_WINDOW
import io.insulinriver.cairn.test.shadow.addsUp
import io.insulinriver.cairn.test.shadow.assess
import io.insulinriver.cairn.test.shadow.cardSubtitle
import io.insulinriver.cairn.test.shadow.cardTitle
import io.insulinriver.cairn.test.shadow.loadItemMap
import io.insulinriver.cairn.test.shadow.loadModifierMap
import io.insulinriver.cairn.test.shadow.loadNutrition
import io.insulinriver.cairn.test.shadow.merchantQuery
import io.insulinriver.cairn.test.shadow.parse
import io.insulinriver.cairn.test.shadow.senderDisplay
import io.insulinriver.cairn.test.shadow.visibleOnToday
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant
import java.util.Base64

class ReceiptAwarenessTest {
    private val now = Instant.parse("2026-11-18T17:10:00Z")

    @Test fun genericBreakfastReceiptAddsUpWithoutKnowingTheRestaurant() {
        val body = File("src/test/resources/synthetic-breakfast-receipt.txt").readText()
        assertTrue(body.contains("EXAMPLE"))
        assertFalse(body.contains("auth"))
        assertFalse(Regex("""\d{4,}""").containsMatchIn(body.replace("2026", "")))
        val receipt = Receipt(
            "example-breakfast-1",
            "Receipts <receipts@merchant.example>",
            "2026-11-18T17:07:00Z",
            body,
        )
        assertNull(io.insulinriver.cairn.test.shadow.chainOf(receipt.from))
        val order = parse(receipt)
        assertEquals(4, order.items.size)
        assertEquals("Sausage McMuffin with Egg", order.items[0].name)
        assertEquals(495, order.items[0].priceCents)
        assertEquals(100, order.items[1].priceCents)
        assertEquals(235, order.items[2].priceCents)
        val coffee = order.items[3]
        assertEquals("Large Premium Roast Coffee", coffee.name)
        assertEquals(190 + 55, coffee.priceCents)
        assertTrue(coffee.modifiers.any { it.text.contains("Espresso Shot") })
        assertTrue(coffee.modifiers.any { it.text.contains("Cream") })
        assertTrue(coffee.modifiers.any { it.text.contains("Caramel Syrup") })
        assertTrue(coffee.modifiers.any { it.text.contains("Liquid Sugar") })
        assertEquals(1075, order.items.sumOf { it.priceCents ?: 0 })
        assertEquals(1075, order.subtotalCents)
        assertEquals(1075, order.totalCents)
        assertTrue(addsUp(order))
        assertFalse(order.items.any { "Valid 1x/day" in it.name || "Buy one" in it.name })
    }

    @Test fun unknownBreakfastItemsStayUncounted() {
        val body = File("src/test/resources/synthetic-breakfast-receipt.txt").readText()
        val receipt = Receipt("example-breakfast-1", "Receipts <receipts@merchant.example>", "2026-11-18T17:07:00Z", body)
        val dir = File("src/main/assets/nutrition")
        val assessed = assess(
            receipt,
            loadNutrition(dir.resolve("nutrition.json").readText(), dir.resolve("manifest.json").readText()),
            loadItemMap(dir.resolve("item_map.csv").readText()),
            loadModifierMap(dir.resolve("modifier_map.csv").readText()),
        )
        assertEquals("INFORM", assessed.shownAs)
        assertEquals("inform_with_unknown", assessed.rule)
        assertTrue(assessed.lines.isNotEmpty())
        assertTrue(assessed.lines.all { it.carbsG == null && it.source == null })
    }

    @Test fun todayCopyNeverShowsRawRuleIds() {
        val inform = DecisionRow("1", now.toString(), "1", "INFORM", "INFORM", "inform_with_unknown", "Reason text.", "", null, null, "", "inform", """{"from":"McDonald's <receipts@merchant.example>","dateUtc":"2026-11-18T17:07:00Z","body":"EXAMPLE","proposedAt":1,"usual":""}""")
        assertEquals("Longboard could not count the items on this McDonald's receipt.", cardTitle(inform))
        assertEquals("For your information", cardSubtitle(inform))
        assertFalse(cardTitle(inform).contains("inform_with_unknown"))
        assertFalse(cardSubtitle(inform).contains("INFORM"))
        val ask = DecisionRow("2", now.toString(), "2", "ERROR", "ASK", "error_fixed_ask", "Asked.", "Was the soup yours?", null, null, "", "open", "{}")
        assertEquals("Was the soup yours?", cardTitle(ask))
        assertEquals("Needs a decision", cardSubtitle(ask))
        assertFalse(cardSubtitle(ask).contains("error_fixed_ask"))
        val counted = inform.copy(sources = "official example", rule = "inform_with_unknown")
        assertTrue(cardTitle(counted).contains("counted what it could"))
        assertFalse(cardTitle(counted).contains("inform_with_unknown"))
    }

    @Test fun todayHidesDismissedAndOlderRows() {
        val recent = DecisionRow("a", now.toString(), "a", "ASK", "ASK", "error_fixed_ask", "r", "Was the soup yours?", null, null, "", "open", "{}")
        val old = recent.copy(id = "b", messageId = "b", recordedAt = now.minus(TODAY_WINDOW.plusSeconds(60)).toString())
        val gone = recent.copy(id = "c", messageId = "c", dismissedAt = now.toString())
        assertTrue(visibleOnToday(recent, now))
        assertFalse(visibleOnToday(old, now))
        assertFalse(visibleOnToday(gone, now))
    }

    @Test fun pullNoteExplainsSkipsInsteadOfSilentNoNew() {
        val skip = listOf(PullSkip("McDonald's <receipts@merchant.example>", "no_body"))
        assertEquals("Found 1 McDonald's email but couldn't read it.", skipSentence(skip))
        val empty = processListedMessages(
            listOf(GmailMessageRef("m2")),
            alreadySeen = { false },
            load = { GetResult(200, noBodyPayload(), null) },
            now = now,
            ingest = { error("should not ingest") },
        )
        assertEquals(0, empty.added.size)
        assertEquals(1, empty.skipped.size)
        assertEquals("Found 1 McDonald's email but couldn't read it.", empty.note)
        assertTrue(pullNote(empty).contains("couldn't read"))
        assertFalse(empty.note == "No new receipt.")
    }

    @Test fun htmlOnlyMessageIsReadable() {
        val parsed = parseMessage(htmlOnlyPayload())
        assertNotNull(parsed)
        assertTrue(parsed!!.body.contains("Sausage McMuffin"))
        assertTrue(parsed.body.contains("Qty 1"))
        assertFalse(parsed.body.contains("<td>"))
        assertTrue(senderDisplay(parsed.from).contains("McDonald"))
    }

    @Test fun merchantQueryIsNotLimitedToKnownRestaurants() {
        val q = merchantQuery()
        assertTrue(q.contains("subject:receipt"))
        assertTrue(q.contains("order confirmation"))
        assertTrue(q.contains("from:mcdonalds"))
    }

    @Test fun extraScopesAreAcceptedWhenReadonlyIsPresent() {
        assertTrue(grantsReadonly(listOf(GMAIL_READONLY_SCOPE, "openid", "email")))
        assertTrue(grantsReadonly(listOf(GMAIL_READONLY_SCOPE, "https://www.googleapis.com/auth/userinfo.profile")))
        assertFalse(grantsReadonly(emptyList()))
        assertFalse(grantsReadonly(listOf(GMAIL_READONLY_SCOPE, "https://www.googleapis.com/auth/drive.readonly")))
        assertFalse(grantsReadonly(listOf("https://www.googleapis.com/auth/gmail.modify")))
    }

    @Test fun htmlToTextDropsScriptsAndKeepsRows() {
        val text = htmlToText("<html><script>evil()</script><table><tr><td>Hash Browns</td><td>Qty 1</td><td>${'$'}2.35</td></tr></table></html>")
        assertTrue(text.contains("Hash Browns"))
        assertTrue(text.contains("Qty 1"))
        assertFalse(text.contains("evil"))
        assertFalse(text.contains("<td>"))
    }

    private fun htmlOnlyPayload(): String {
        val html = """
            <html><body><h1>Thanks</h1>
            <table><tr><td>Sausage McMuffin with Egg</td><td>Qty 1</td><td>${'$'}4.95</td></tr></table>
            <script>alert(1)</script>
            </body></html>
        """.trimIndent()
        val raw = Base64.getUrlEncoder().withoutPadding().encodeToString(html.toByteArray())
        return """{"id":"abc","internalDate":"1731954420000","payload":{"mimeType":"text/html","headers":[{"name":"From","value":"McDonald's <receipts@merchant.example>"}],"body":{"data":"$raw"}}}"""
    }

    private fun noBodyPayload(): String =
        """{"id":"abc","internalDate":"1731954420000","payload":{"mimeType":"multipart/alternative","headers":[{"name":"From","value":"McDonald's <receipts@merchant.example>"}],"parts":[]}}"""
}
