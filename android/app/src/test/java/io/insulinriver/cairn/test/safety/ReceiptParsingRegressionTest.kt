package io.insulinriver.cairn.test.safety

import io.insulinriver.cairn.test.gmail.htmlToText
import io.insulinriver.cairn.test.read.ReceiptKind
import io.insulinriver.cairn.test.read.readReceipt
import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.shadow.UNREADABLE
import io.insulinriver.cairn.test.shadow.addsUp
import io.insulinriver.cairn.test.shadow.assess
import io.insulinriver.cairn.test.shadow.parse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for Toast/restaurant email receipts (leading quantity + priced modifiers + tip)
 * and OCR photo receipts containing EMV payment-terminal footer noise.
 */
class ReceiptParsingRegressionTest {

    private val toastBody = """
        Example Grill
        100 Example Way
        Exampletown, ID 83700

        Events

        Check #312 Table 203
        Ordered: 12/5/26 4:19 PM

        2 Water ${'$'}0.00
        2 Dr Pepper ${'$'}8.98
        2 Diet Pepsi ${'$'}8.98
        1 Pepsi Zero Sugar ${'$'}4.49
        1 Cheesy Macaroni Bites ${'$'}10.99
        1 Crispy Chicken Strips ${'$'}12.99
          BBQ
          Tater Tots
        1 Build Your Own ${'$'}13.49
          Potato Bun
          On Side Sauce
          Fried Chicken Patty
          BBQ
          Add American Cheese ${'$'}1.00
          Add Bacon ${'$'}2.00
          French Fries

        Subtotal ${'$'}62.92
        Tax ${'$'}3.78
        Tip ${'$'}5.00
        Total ${'$'}71.70

        Visa xxxxxxxx0000
        Time 12/5/2026, 5:50 PM
        Transaction Type Sale
        Authorization Approved
        Approval Code
        Payment ID zzEX00Example
    """.trimIndent()

    @Test fun toastEmailReceiptParsesItemsModifiersAndTipToTheCent() {
        val receipt = Receipt(
            messageId = "toast-1",
            from = "Example Grill <no-reply@toasttab.com>",
            dateUtc = "2026-12-05T23:50:00Z",
            body = toastBody,
        )
        val order = parse(receipt)
        assertEquals(7, order.items.size)
        assertEquals("Water", order.items[0].name)
        assertEquals(2, order.items[0].qty)
        assertEquals(0, order.items[0].priceCents)
        assertEquals("Dr Pepper", order.items[1].name)
        assertEquals(2, order.items[1].qty)
        assertEquals(898, order.items[1].priceCents)
        val byo = order.items.last()
        assertEquals("Build Your Own", byo.name)
        assertEquals(1649, byo.priceCents)
        assertEquals(listOf("Add American Cheese", "Add Bacon"), byo.modifiers.map { it.text })
        assertEquals(6292, order.subtotalCents)
        assertEquals(378, order.taxCents)
        assertEquals(500, order.tipCents)
        assertEquals(7170, order.totalCents)
        assertEquals("312", order.orderNumber)
        assertTrue(addsUp(order))

        val assessed = assess(receipt, emptyMap(), emptyMap(), emptyMap())
        assertNotEquals("ERROR", assessed.outcome)
        assertNotEquals(UNREADABLE, assessed.question)
        assertEquals(9, assessed.lines.size) // 7 items + 2 priced modifiers
    }

    @Test fun toastHtmlTableSplitReceiptParsesAndAddsUp() {
        val html = """
            <table>
              <tr><td><div>2 Dr Pepper</div></td><td><div>${'$'}8.98</div></td></tr>
              <tr><td><div>1 Build Your Own</div></td><td><div>${'$'}13.49</div></td></tr>
              <tr><td><div>Add American Cheese</div></td><td><div>${'$'}1.00</div></td></tr>
              <tr><td><div>Add Bacon</div></td><td><div>${'$'}2.00</div></td></tr>
              <tr><td><div>Subtotal</div></td><td><div>${'$'}25.47</div></td></tr>
              <tr><td><div>Tax</div></td><td><div>${'$'}1.53</div></td></tr>
              <tr><td><div>Tip</div></td><td><div>${'$'}3.00</div></td></tr>
              <tr><td><div>Total</div></td><td><div>${'$'}30.00</div></td></tr>
            </table>
        """.trimIndent()
        val receipt = Receipt(
            messageId = "toast-html",
            from = "Example Grill <no-reply@toasttab.com>",
            dateUtc = "2026-12-05T23:50:00Z",
            body = htmlToText(html),
        )
        val order = parse(receipt)
        assertEquals(2, order.items.size)
        assertEquals(1649, order.items[1].priceCents)
        assertEquals(300, order.tipCents)
        assertTrue(addsUp(order))
    }

    @Test fun toastReceiptOneCentOffTipDoesNotAddUp() {
        val receipt = Receipt(
            messageId = "toast-off",
            from = "Example Grill <no-reply@toasttab.com>",
            dateUtc = "2026-12-05T23:50:00Z",
            body = toastBody.replace("Tip \$5.00", "Tip \$5.01"),
        )
        assertFalse(addsUp(parse(receipt)))
    }

    @Test fun photoReceiptDropsEmvTerminalFooterAndAddressLines() {
        val ocr = """
            Example Market
            Market Place e Blvd
            1 Coffee ${'$'}2.99
            Subtotal ${'$'}2.99
            Tax ${'$'}0.18
            Total ${'$'}3.17
            App#: D012345
            AID: A0000000031010
            XXXXXXXXXXXX0000
            Seq# 0012
            APPROVED 012345
            AMOUNT : ${'$'}3.17
            3.17
            0.00
            0.18
            1Z0aASXs
        """.trimIndent()
        val cleaned = io.insulinriver.cairn.test.ui.cleanReceiptTextForReader(
            io.insulinriver.cairn.test.read.persistedReceipt(ocr),
        )
        val read = readReceipt(cleaned, ReceiptKind.PHOTO)
        assertEquals("Example Market", read.merchant)
        assertEquals(listOf("Coffee"), read.lines.map { it.name })
        assertEquals(1, read.lines.single().qty)
        assertEquals(299, read.lines.single().lineCents)
        assertTrue("unexpected questions: ${read.questions}", read.questions.isEmpty())
    }

    @Test fun streetAddressAloneIsNotPickedAsMerchant() {
        val ocr = """
            Market Place e Blvd
            App#: D012345
            AID: A0000000031010
            XXXXXXXXXXXX0000
            Seq# 0012
            APPROVED 012345
            AMOUNT : ${'$'}3.17
            3.17
            0.00
            0.18
            1Z0aASXs
        """.trimIndent()
        val cleaned = io.insulinriver.cairn.test.ui.cleanReceiptTextForReader(
            io.insulinriver.cairn.test.read.persistedReceipt(ocr),
        )
        val read = readReceipt(cleaned, ReceiptKind.PHOTO)
        assertNull(read.merchant)
        assertTrue("expected no fake food lines but got ${read.lines}", read.lines.isEmpty())
        assertEquals(listOf("place"), read.questions.map { it.kind })
    }

    @Test fun readRulesHandlesDollarPricesAndPricedModifiers() {
        val body = """
            Example Grill
            100 Example Way
            Exampletown, ID 83700
            2 Dr Pepper ${'$'}8.98
            1 Build Your Own ${'$'}13.49
            Add American Cheese ${'$'}1.00
            Add Bacon ${'$'}2.00
            Subtotal ${'$'}25.47
            Tax ${'$'}1.53
            Tip ${'$'}3.00
            Total ${'$'}30.00
            Visa xxxxxxxx0000
            Transaction Type Sale
            Authorization Approved
            Payment ID zzEX00Example
        """.trimIndent()
        val cleaned = io.insulinriver.cairn.test.ui.cleanReceiptTextForReader(
            io.insulinriver.cairn.test.read.persistedReceipt(body),
        )
        val read = readReceipt(cleaned, ReceiptKind.EMAIL)
        assertEquals("Example Grill", read.merchant)
        assertEquals(listOf("Dr Pepper", "Build Your Own"), read.lines.map { it.name })
        assertEquals(listOf("Add American Cheese", "Add Bacon"), read.lines[1].modifiers)
        assertEquals(1649, read.lines[1].lineCents)
        assertTrue(read.questions.none { it.kind == "subtotal" })
        assertTrue(read.questions.none { it.prompt.contains("Visa") || it.prompt.contains("Payment") || it.prompt.contains("Transaction") })
    }
}
