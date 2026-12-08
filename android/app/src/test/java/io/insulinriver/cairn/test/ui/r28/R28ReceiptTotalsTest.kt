package io.insulinriver.cairn.test.ui.r28

import io.insulinriver.cairn.test.shadow.addsUp
import io.insulinriver.cairn.test.shadow.parse
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Exact cents for the r28 receipt shapes. Rows that were false on BASE 1516cb6
 * fail there because tax, total, discount, or an add-on price is not read.
 */
class R28ReceiptTotalsTest {
    @Test fun eachFixtureMatchesTheParseTable() {
        rows.forEach { row ->
            val order = parse(r28Receipt(row.name, row.from, row.body))
            val itemSum = order.items.sumOf { it.priceCents ?: 0 }
            assertEquals("${row.name} itemSum", row.itemSum, itemSum)
            assertEquals("${row.name} subtotal", row.sub, order.subtotalCents)
            assertEquals("${row.name} tax", row.tax, order.taxCents)
            assertEquals("${row.name} total", row.total, order.totalCents)
            assertEquals("${row.name} discount before subtotal", row.discBefore, order.discountCents)
            assertEquals("${row.name} discount after subtotal", row.discAfter, order.discountAfterSubtotalCents)
            assertEquals("${row.name} addsUp", row.addsUp, addsUp(order))
        }
    }

    private data class Row(
        val name: String,
        val from: String,
        val body: String,
        val itemSum: Int,
        val sub: Int?,
        val tax: Int?,
        val total: Int?,
        val discBefore: Int,
        val discAfter: Int,
        val addsUp: Boolean,
    )

    private val rows = listOf(
        Row("mcd_taxblock", FROM_MCDONALDS, MCD_TAXBLOCK, 739, 739, 44, 783, 0, 0, true),
        Row("mcd_with_savings", FROM_MCDONALDS, mcdWithSavings(), 739, 739, 44, 783, 0, 0, true),
        Row("mcd_taxblock_off_by_one", FROM_MCDONALDS, mcdTaxOffByOne(), 739, 739, 45, 783, 0, 0, false),
        Row("mcd_taxblock_missing_value", FROM_MCDONALDS, mcdTaxMissingValue(), 739, 739, null, 783, 0, 0, false),
        Row("mcd_two_tax_blocks", FROM_MCDONALDS, mcdTwoTaxBlocks(), 739, 739, null, 783, 0, 0, false),
        Row("sonic_discount", FROM_SONIC, SONIC_DISCOUNT, 1238, 1238, 63, 1121, 0, 180, true),
        Row("sonic_discount_two_digit", FROM_SONIC, sonicDiscountTwoDigit(), 1238, 1238, 63, 1121, 0, 180, true),
        Row("sonic_discount_no_mod_price", FROM_SONIC, sonicDiscountNoModPrice(), 1138, 1238, 63, 1121, 0, 180, false),
        Row("cfa_meal_discount", FROM_CHICK_FIL_A, CFA_MEAL_DISCOUNT, 1757, 1198, 72, 1270, 559, 0, true),
        Row("cfa_meal_children", FROM_CHICK_FIL_A, CFA_MEAL_CHILDREN, 1135, 1135, 68, 1203, 0, 0, true),
        Row("bk_total_trailing", FROM_BURGER_KING, BK_TOTAL_TRAILING, 788, 788, 47, 835, 0, 0, true),
        Row("bk_total_two_amounts", FROM_BURGER_KING, bkTotalTwoAmounts(), 788, 788, 47, null, 0, 0, false),
        Row("generic_inline", FROM_OTHER, GENERIC_INLINE, 965, 965, 52, 917, 0, 100, true),
        Row("starbucks_empty_discounts", FROM_STARBUCKS, STARBUCKS_EMPTY_DISCOUNTS, 525, 525, 35, 560, 0, 0, true),
    )
}
