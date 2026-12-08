package io.insulinriver.cairn.test.ui.r28

import io.insulinriver.cairn.test.shadow.Item
import io.insulinriver.cairn.test.shadow.Order
import io.insulinriver.cairn.test.shadow.addsUp
import io.insulinriver.cairn.test.shadow.moneyToken
import io.insulinriver.cairn.test.shadow.parse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZonedDateTime

/** A receipt that does not add up to the cent stays false. No guessed fee, price, or second amount. */
class R28ReceiptNeverGuessesTest {
    @Test fun falseRowsStayFalse() {
        listOf(
            "mcd_taxblock_off_by_one" to mcdTaxOffByOne(),
            "mcd_taxblock_missing_value" to mcdTaxMissingValue(),
            "mcd_two_tax_blocks" to mcdTwoTaxBlocks(),
            "sonic_discount_no_mod_price" to sonicDiscountNoModPrice(),
            "bk_total_two_amounts" to bkTotalTwoAmounts(),
        ).forEach { (name, body) ->
            val from = when {
                name.startsWith("mcd") -> FROM_MCDONALDS
                name.startsWith("sonic") -> FROM_SONIC
                else -> FROM_BURGER_KING
            }
            assertFalse(name, addsUp(parse(r28Receipt(name, from, body))))
        }
    }

    @Test fun oneCentOffItemPriceDoesNotAddUp() {
        val body = MCD_TAXBLOCK.replace("\$2.50", "\$2.51")
        assertFalse(addsUp(parse(r28Receipt("item", FROM_MCDONALDS, body))))
    }

    @Test fun oneCentOffSubtotalDoesNotAddUp() {
        val body = MCD_TAXBLOCK.replace("\$7.39", "\$7.40")
        assertFalse(addsUp(parse(r28Receipt("sub", FROM_MCDONALDS, body))))
    }

    @Test fun oneCentOffTaxDoesNotAddUp() {
        assertFalse(addsUp(parse(r28Receipt("tax", FROM_MCDONALDS, mcdTaxOffByOne()))))
    }

    @Test fun oneCentOffTotalDoesNotAddUp() {
        val body = MCD_TAXBLOCK.replace("\$7.83", "\$7.84")
        assertFalse(addsUp(parse(r28Receipt("total", FROM_MCDONALDS, body))))
    }

    @Test fun oneCentOffDiscountDoesNotAddUp() {
        val sonic = SONIC_DISCOUNT.replace("-\$1.80", "-\$1.81")
        assertFalse(addsUp(parse(r28Receipt("sonic-disc", FROM_SONIC, sonic))))
        val cfa = CFA_MEAL_DISCOUNT.replace("Discounts (\$5.59)", "Discounts (\$5.60)")
        assertFalse(addsUp(parse(r28Receipt("cfa-disc", FROM_CHICK_FIL_A, cfa))))
    }

    @Test fun unknownDeliveryFeeStaysIncomplete() {
        val order = parse(r28Receipt("fee", FROM_MCDONALDS, mcdDeliveryFee()))
        assertFalse(addsUp(order))
        assertEquals(739, order.subtotalCents)
        assertEquals(44, order.taxCents)
        assertEquals(1083, order.totalCents)
    }

    @Test fun unpricedItemWithoutAParentDoesNotAddUp() {
        val order = Order(
            messageId = "child",
            chain = "other",
            store = "Example",
            localTime = ZonedDateTime.parse("2026-10-24T12:00:00-06:00"),
            timeSource = "email",
            orderNumber = null,
            items = listOf(
                Item(name = "Example Meal", qty = 1, priceCents = 500),
                Item(name = "Example Side", qty = 1, parent = null, priceCents = null),
            ),
            subtotalCents = 500,
            taxCents = 0,
            totalCents = 500,
        )
        assertFalse(addsUp(order))
    }

    @Test fun moneyTokenReadsOneLeadingAmountAndRejectsAmbiguousOrPartial() {
        assertNull(moneyToken("\$8.35 and \$2.00 tip"))
        assertEquals(835, moneyToken("\$8.35 Card ending in 0000"))
        assertNull(moneyToken("8.35"))
        assertNull(moneyToken("\$8.3"))
        assertNull(moneyToken(""))
    }
}
