package io.insulinriver.cairn.test.ui.r30

import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.shadow.chainOf
import io.insulinriver.cairn.test.shadow.isFoodSender
import io.insulinriver.cairn.test.shadow.isNonFoodSender
import io.insulinriver.cairn.test.shadow.recognizedFoodOrder
import io.insulinriver.cairn.test.shadow.shouldCreateCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sender lists only. No network and no invented prices. */
class R30FoodGateTest {
    private val at = "2026-11-28T18:00:00Z"

    @Test fun retailAndBankMailIsNotACard() {
        listOf(AMAZON_ORDER, APPLE_RECEIPT, BANK_RECEIPT).forEach { raw ->
            val mail = exampleMail(raw)
            val receipt = Receipt("ex", mail.from, at, mail.body)
            assertFalse(mail.from, isFoodSender(mail.from))
            assertFalse(mail.from, shouldCreateCard(receipt))
        }
    }

    @Test fun deliveryKeysAreFoodAndBareUberIsNot() {
        assertTrue(isFoodSender("DoorDash <receipts@doordash.example>"))
        assertTrue(isFoodSender("Uber Eats <receipts@uber.example>"))
        assertTrue(isFoodSender("Uber Eats <receipts@eats.uber.example>"))
        assertTrue(isFoodSender("orders@ubereats.example"))
        assertTrue(isFoodSender("orders@grubhub.example"))
        assertTrue(isFoodSender("orders@postmates.example"))
        assertTrue(isFoodSender("orders@seamless.example"))
        assertTrue(isFoodSender("orders@chownow.example"))
        assertTrue(isFoodSender("orders@toasttab.example"))
        assertTrue(isFoodSender("orders@instacart.example"))
        assertFalse(isFoodSender("Uber <receipts@uber.com>"))
        assertFalse(isFoodSender("Uber <receipts@uber.example>"))
        assertNull(chainOf("receipts@doordash.example"))
        assertNull(chainOf("Uber Eats <receipts@uber.example>"))
    }

    @Test fun knownRestaurantsStayFoodAndRetailStaysOffTheChainList() {
        assertEquals("mcdonalds", chainOf("orders@mcdonalds.example"))
        assertEquals("wendys", chainOf("receipts@wendys.example"))
        assertEquals("chick_fil_a", chainOf("orders@chick-fil-a.example"))
        assertEquals("burger_king", chainOf("orders@burgerking.example"))
        assertEquals("sonic", chainOf("orders@sonicdrivein.example"))
        assertEquals("starbucks", chainOf("orders@starbucks.example"))
        assertNull(chainOf("orders@amazon.example"))
        assertNull(chainOf("receipts@joespizza.example"))
        assertTrue(isNonFoodSender("Amazon <orders@amazon.example>"))
        assertFalse(isNonFoodSender("orders@mcdonalds.example"))
    }

    @Test fun samePizzaBodyIsFoodOnlyWhenTheSenderIsNotDenied() {
        val pizza = exampleMail(UNKNOWN_PIZZA)
        val local = Receipt("pizza", pizza.from, at, pizza.body)
        val amazon = local.copy(from = "Amazon <orders@amazon.example>")
        assertTrue(recognizedFoodOrder(local))
        assertTrue(shouldCreateCard(local))
        assertFalse(recognizedFoodOrder(amazon))
        assertFalse(shouldCreateCard(amazon))
    }
}
