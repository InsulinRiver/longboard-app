package io.insulinriver.cairn.test.ui.r30

import io.insulinriver.cairn.test.shadow.isFoodSender
import io.insulinriver.cairn.test.shadow.parse
import io.insulinriver.cairn.test.shadow.shouldCreateCard
import io.insulinriver.cairn.test.ui.r28.BK_TOTAL_TRAILING
import io.insulinriver.cairn.test.ui.r28.CFA_MEAL_DISCOUNT
import io.insulinriver.cairn.test.ui.r28.FROM_BURGER_KING
import io.insulinriver.cairn.test.ui.r28.FROM_CHICK_FIL_A
import io.insulinriver.cairn.test.ui.r28.FROM_MCDONALDS
import io.insulinriver.cairn.test.ui.r28.FROM_SONIC
import io.insulinriver.cairn.test.ui.r28.FROM_STARBUCKS
import io.insulinriver.cairn.test.ui.r28.MCD_TAXBLOCK
import io.insulinriver.cairn.test.ui.r28.SONIC_DISCOUNT
import io.insulinriver.cairn.test.ui.r28.STARBUCKS_EMPTY_DISCOUNTS
import io.insulinriver.cairn.test.ui.r28.r28Receipt
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Existing synthetic restaurant samples. The private Stage 0 receipts stay out of the repo. */
class R30RestaurantSamplesStillParseTest {
    @Test fun eachSupportedRestaurantSampleStillParses() {
        val wendys = File("src/test/resources/synthetic-wendys-receipt.txt").readText()
        val breakfast = File("src/test/resources/synthetic-breakfast-receipt.txt").readText()
        val samples = listOf(
            "wendys" to r28Receipt("wendys", "Wendy's <receipts@wendys.example>", wendys),
            "breakfast" to r28Receipt("breakfast", FROM_MCDONALDS, breakfast),
            "mcdonalds" to r28Receipt("mcdonalds", FROM_MCDONALDS, MCD_TAXBLOCK),
            "chick-fil-a" to r28Receipt("cfa", FROM_CHICK_FIL_A, CFA_MEAL_DISCOUNT),
            "burger-king" to r28Receipt("bk", FROM_BURGER_KING, BK_TOTAL_TRAILING),
            "sonic" to r28Receipt("sonic", FROM_SONIC, SONIC_DISCOUNT),
            "starbucks" to r28Receipt("starbucks", FROM_STARBUCKS, STARBUCKS_EMPTY_DISCOUNTS),
        )
        samples.forEach { (label, receipt) ->
            val order = parse(receipt)
            assertTrue(label, order.items.isNotEmpty())
            assertTrue(label, isFoodSender(receipt.from))
            assertTrue(label, shouldCreateCard(receipt))
        }
    }
}
