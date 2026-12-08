package io.insulinriver.cairn.test.ordertime

import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.store.ShadowBook
import io.insulinriver.cairn.test.store.eraseCairn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class OrderTimeWiringTest {
    @Test fun deleteEverythingRemovesOrderTimeRecords() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = DeviceOrderPrefs(context)
        prefs.setDisclosureAccepted(true)
        prefs.setAppEnabled("com.mcdonalds.app", true)
        OrderTimeFileStore(context).save(listOf(meal()))
        eraseCairn(context)
        assertTrue(OrderTimeFileStore(context).load().isEmpty())
        assertFalse(DeviceOrderPrefs(context).disclosureAccepted())
        assertFalse(DeviceOrderPrefs(context).appEnabled("com.mcdonalds.app"))
    }

    @Test fun receiptEmailDoesNotStageASecondMealOrCountAsPickup() {
        val context = RuntimeEnvironment.getApplication()
        OrderTimeFileStore(context).save(listOf(meal()))
        val book = ShadowBook(context)
        val receipt = Receipt(
            "synthetic-mail",
            "McDonald's <orders@us.mcdonalds.com>",
            "2026-12-03T20:00:00Z",
            "Order SYN-MCD-45 Big Mac",
        )
        assertNull(book.ingest(receipt, Instant.parse("2026-12-03T20:00:00Z")))
        assertTrue(book.decisions().isEmpty())
        val stored = OrderTimeFileStore(context).load().single()
        assertEquals(OrderPhase.PENDING, stored.phase)
        assertEquals("SYN-MCD-45", stored.orderId)
    }

    private fun meal() = OrderMeal(
        id = "meal-1",
        chainId = "mcdonalds",
        displayName = "McDonald's",
        packageName = "com.mcdonalds.app",
        orderId = "SYN-MCD-45",
        fingerprint = "mcdonalds|big macx1:",
        orderTime = Instant.parse("2026-12-03T19:00:00Z"),
        phase = OrderPhase.PENDING,
        items = listOf(OrderItem("Big Mac", 1)),
        claimed = listOf(-1),
        passedOrdered = true,
    )
}
