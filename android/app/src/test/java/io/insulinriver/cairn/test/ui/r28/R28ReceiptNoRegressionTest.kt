package io.insulinriver.cairn.test.ui.r28

import io.insulinriver.cairn.test.shadow.ExampleData
import io.insulinriver.cairn.test.shadow.Order
import io.insulinriver.cairn.test.shadow.addsUp
import io.insulinriver.cairn.test.shadow.assess
import io.insulinriver.cairn.test.shadow.merchantQuery
import io.insulinriver.cairn.test.shadow.parse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * BASE 1516cb6 values for the synthetic receipts already in the repo.
 * Chain readers other than Sonic stay byte-identical to that SHA.
 */
class R28ReceiptNoRegressionTest {
    @Test fun exampleDataReceiptIsUnchanged() {
        val order = parse(ExampleData.receipt())
        assertEquals(
            listOf(
                "Example Sandwich|2|400|",
                "Example Side|1|100|",
            ).joinToString("\n"),
            summary(order),
        )
        assertEquals(500, order.subtotalCents)
        assertEquals(40, order.taxCents)
        assertEquals(540, order.totalCents)
        assertEquals(0, order.discountCents)
        assertEquals(0, order.discountAfterSubtotalCents)
        assertTrue(addsUp(order))
    }

    @Test fun syntheticWendysReceiptMatchesBase() {
        val body = File("src/test/resources/synthetic-wendys-receipt.txt").readText()
        val order = parse(r28Receipt("wendys", "receipts@wendys.example", body))
        assertEquals(
            listOf(
                "Spcy chk|1|629|No mayo,No shredded lettuce,No tomato,No pickle",
                "Spcy chk|1|809|No mayo,No shredded lettuce,No tomato,No pickle,Add bcn 3pc",
                "Jr fries|1|219|",
            ).joinToString("\n"),
            summary(order),
        )
        assertEquals(1128, order.subtotalCents)
        assertEquals(68, order.taxCents)
        assertEquals(1196, order.totalCents)
        assertEquals(529, order.discountCents)
        assertEquals(0, order.discountAfterSubtotalCents)
        assertTrue(addsUp(order))
    }

    @Test fun syntheticBreakfastReceiptMatchesBase() {
        val body = File("src/test/resources/synthetic-breakfast-receipt.txt").readText()
        val order = parse(r28Receipt("breakfast", "orders@other.example", body))
        assertEquals(
            listOf(
                "Sausage McMuffin with Egg|1|495|",
                "Sausage McMuffin with Egg|1|100|",
                "Hash Browns|1|235|",
                "Large Premium Roast Coffee|1|245|ADD (6) Cream,ADD Espresso Shot,ADD Caramel Syrup,ADD (3) Liquid Sugar",
            ).joinToString("\n"),
            summary(order),
        )
        assertEquals(1075, order.subtotalCents)
        assertEquals(0, order.taxCents)
        assertEquals(1075, order.totalCents)
        assertEquals(0, order.discountCents)
        assertEquals(0, order.discountAfterSubtotalCents)
        assertTrue(addsUp(order))
    }

    @Test fun starbucksEmptyDiscountsHeaderStillAddsUp() {
        val order = parse(r28Receipt("starbucks", FROM_STARBUCKS, STARBUCKS_EMPTY_DISCOUNTS))
        assertEquals(0, order.discountCents)
        assertEquals(0, order.discountAfterSubtotalCents)
        assertTrue(order.discountKnown)
        assertTrue(addsUp(order))
    }

    @Test fun merchantQueryMatchesBaseLiteral() {
        assertEquals(BASE_MERCHANT_QUERY, merchantQuery())
    }

    @Test fun mcdonaldsTaxBlockIsNotParseIncomplete() {
        val receipt = r28Receipt("mcd-assess", FROM_MCDONALDS, MCD_TAXBLOCK)
        val assessed = assess(receipt, ExampleData.nutrition(), ExampleData.items(), ExampleData.mods())
        assertNotEquals("parse_incomplete", assessed.rule)
    }

    private fun summary(order: Order): String = order.items.joinToString("\n") { item ->
        val mods = item.modifiers.joinToString(",") { it.text }
        "${item.name}|${item.qty}|${item.priceCents}|$mods"
    }

    private companion object {
        // r30 tightened merchantQuery. It is no longer the r28 function bytes.
        const val BASE_MERCHANT_QUERY =
            "newer_than:21d -in:sent -in:chat -from:amazon -from:apple.com -from:itunes.com -from:paypal -from:venmo (subject:receipt OR subject:\"order confirmation\" OR subject:\"your order\" OR subject:\"thanks for your order\" OR \"order number\" OR \"order#\" OR \"order #\" OR from:mcdonalds OR from:wendys OR from:chick-fil-a OR from:chickfila OR from:burgerking OR from:bk.com OR from:sonic OR from:starbucks OR from:tacobell OR from:taco-bell OR from:doordash OR from:ubereats OR from:grubhub OR from:postmates OR from:seamless OR from:chownow OR from:toasttab OR from:instacart)"
    }
}
