package io.insulinriver.cairn.test.ordertime

import io.insulinriver.cairn.test.shadow.loadBundledCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Failure rows. Fixtures are synthetic. The clock is injected. */
class OrderTimeFailureTableTest {
    private lateinit var catalog: io.insulinriver.cairn.test.shadow.OfficialCatalog

    @Before fun loadCatalog() {
        catalog = loadBundledCatalog() ?: error("official catalog missing")
    }

    @Test fun F01_longDeliveryDelay_noWriteOrCarbPromptUntilEatingSignal() {
        val hands = Hands(Instant.parse("2026-12-03T19:00:00Z"))
        val engine = engine(hands)
        val placed = engine.apply(MealEvent.ORDER_PLACED, detail = EventDetail(order = bigMac(hands.instant)))
        placed.assertNoWrite()
        assertFalse(placed.carbPrompt)
        assertEquals(OrderPhase.PENDING, placed.phase)
        hands.instant = hands.instant.plus(Duration.ofHours(3))
        val waited = engine.apply(MealEvent.EXPIRED, placed.meal!!.id)
        waited.assertNoWrite()
        assertFalse(waited.carbPrompt)
        assertEquals(OrderPhase.PENDING, waited.phase)
        assertNull(waited.grams)
        assertEquals(1, engine.meals().size)
    }

    @Test fun F02_cancelledAfterEntry_alertOnlyNoSecondEntryOrAutoDelete() {
        val hands = Hands(Instant.parse("2026-12-03T19:00:00Z"))
        val engine = engine(hands)
        val meal = confirm(engine, bigMac(hands.instant.minus(Duration.ofMinutes(10))))
        assertEquals(OrderPhase.CONFIRMED, meal.phase)
        assertEquals(45.0, meal.grams!!, 0.0)
        assertEquals(hands.instant, meal.confirmedAt)
        assertFalse(meal.confirmedAt == meal.orderTime)
        val cancelled = engine.apply(MealEvent.CANCELLED, meal.id)
        cancelled.assertNoWrite()
        assertEquals(OrderTimeCopy.CANCEL_ALERT, cancelled.alert)
        assertNoDoseAdvice(cancelled.visibleText())
        assertEquals(1, engine.meals().size)
        assertEquals(OrderPhase.CONFIRMED, engine.meals().single().phase)
        assertEquals(45.0, engine.meals().single().grams!!, 0.0)
        assertNotNull(engine.meals().single().id)
    }

    @Test fun F03_sharedOrderNone_writesNothing() {
        val hands = Hands(Instant.parse("2026-12-03T19:00:00Z"))
        val engine = engine(hands)
        val placed = engine.apply(MealEvent.ORDER_PLACED, detail = EventDetail(order = bigMac(hands.instant, qty = 2)))
        engine.apply(MealEvent.EATING_NOW, placed.meal!!.id)
        val none = engine.apply(MealEvent.SHARE_ANSWERED, placed.meal.id, EventDetail(index = 0, count = 0))
        none.assertNoWrite()
        assertNull(none.grams)
        assertEquals(OrderPhase.PROMPTING, none.phase)
        val looked = engine.apply(MealEvent.LOOKS_RIGHT, placed.meal.id)
        looked.assertNoWrite()
        assertNull(looked.grams)
        assertEquals(OrderPhase.PROMPTING, looked.phase)
    }

    @Test fun F04_dedupeOrderId_inAppReadThenReceiptEmail_oneRecord() {
        val hands = Hands(Instant.parse("2026-12-03T19:00:00Z"))
        val engine = engine(hands)
        val order = bigMac(hands.instant, id = "SYN-MCD-45")
        val placed = engine.apply(MealEvent.ORDER_PLACED, detail = EventDetail(order = order))
        val again = engine.onReceipt("mcdonalds", "SYN-MCD-45", orderFingerprint("mcdonalds", order.items))
        again.assertNoWrite()
        assertTrue(again.duplicate)
        assertFalse(again.carbPrompt)
        assertEquals(OrderPhase.PENDING, again.phase)
        assertEquals(1, engine.meals().size)
        assertEquals(placed.meal!!.id, engine.meals().single().id)
    }

    @Test fun F05_doubleTapEatingNow_oneEntryPathOnly() {
        val hands = Hands(Instant.parse("2026-12-03T19:00:00Z"))
        val engine = engine(hands)
        val meal = confirm(engine, bigMac(hands.instant.minus(Duration.ofMinutes(5))))
        val second = engine.apply(MealEvent.LOOKS_RIGHT, meal.id)
        second.assertNoWrite()
        assertTrue(second.duplicate)
        assertEquals(1, engine.meals().size)
        assertEquals(OrderPhase.CONFIRMED, engine.meals().single().phase)
        assertEquals(45.0, engine.meals().single().grams!!, 0.0)
    }

    @Test fun F06_failedParse_noGuessedTotalPrompt() {
        val tree = OrderNode(text = "Your total is 99 g", children = listOf(OrderNode(text = "Something else")))
        val parsed = OrderTimeParser.parse(tree)
        assertEquals(ParseKind.UNREADABLE, parsed.kind)
        assertTrue(parsed.keptTexts.isEmpty())
        assertTrue(parsed.items.isEmpty())
        val hands = Hands(Instant.parse("2026-12-03T19:00:00Z"))
        val engine = engine(hands)
        assertTrue(engine.meals().isEmpty())
        assertEquals(OrderTimeCopy.QUIET_TEXT, "I'll catch the receipt.")
        assertNull(parsed.orderId)
    }

    @Test fun F07_expiryWritesNothing_lateConfirmWithoutReopenUiDoesNotWrite() {
        val hands = Hands(Instant.parse("2026-12-03T19:00:00Z"))
        val engine = engine(hands)
        val placed = engine.apply(MealEvent.ORDER_PLACED, detail = EventDetail(order = bigMac(hands.instant)))
        hands.instant = hands.instant.plus(OrderTimeConfig.PENDING_EXPIRY)
        val expired = engine.apply(MealEvent.EXPIRED, placed.meal!!.id)
        expired.assertNoWrite()
        assertFalse(expired.carbPrompt)
        assertEquals(OrderPhase.EXPIRED, expired.phase)
        assertNull(expired.grams)
        val late = engine.apply(MealEvent.EATING_NOW, placed.meal.id)
        late.assertNoWrite()
        assertFalse(late.carbPrompt)
        assertEquals(OrderPhase.EXPIRED, late.phase)
        val looked = engine.apply(MealEvent.LOOKS_RIGHT, placed.meal.id)
        looked.assertNoWrite()
        assertEquals(OrderPhase.EXPIRED, looked.phase)
        assertFalse(OrderTimeUnapproved.showExpiryUi)
    }

    @Test fun F08_partialMeal_gramsMatchReduction() {
        val hands = Hands(Instant.parse("2026-12-03T19:00:00Z"))
        val engine = engine(hands)
        val placed = engine.apply(MealEvent.ORDER_PLACED, detail = EventDetail(order = bigMac(hands.instant, qty = 2)))
        engine.apply(MealEvent.EATING_NOW, placed.meal!!.id)
        engine.apply(MealEvent.SHARE_ANSWERED, placed.meal.id, EventDetail(index = 0, count = 1))
        val looked = engine.apply(MealEvent.LOOKS_RIGHT, placed.meal.id)
        looked.assertNoWrite()
        assertEquals(45.0, looked.grams!!, 0.0)
        assertEquals(OrderPhase.CONFIRMED, looked.phase)
    }

    @Test fun F09_exerciseOrAlcoholNote_stillFollowsTiming_noDoseText() {
        val hands = Hands(Instant.parse("2026-12-03T19:00:00Z"))
        val engine = engine(hands)
        val note = EventDetail(note = "exercise and alcohol")
        val placed = engine.apply(MealEvent.ORDER_PLACED, detail = EventDetail(order = bigMac(hands.instant.minus(Duration.ofMinutes(5)))))
        val early = engine.apply(MealEvent.LOOKS_RIGHT, placed.meal!!.id, note)
        early.assertNoWrite()
        assertEquals(OrderPhase.PENDING, early.phase)
        assertFalse(early.carbPrompt)
        engine.apply(MealEvent.EATING_NOW, placed.meal.id, note)
        engine.apply(MealEvent.SHARE_ANSWERED, placed.meal.id, EventDetail(index = 0, count = 1, note = note.note))
        val looked = engine.apply(MealEvent.LOOKS_RIGHT, placed.meal.id, note)
        looked.assertNoWrite()
        assertEquals(OrderPhase.CONFIRMED, looked.phase)
        assertNoDoseAdvice(looked.visibleText())
        assertFalse(looked.visibleText().contains("exercise"))
        assertFalse(looked.visibleText().contains("alcohol"))
    }

    @Test fun F10_uneatenBeforeEntry_noWrite_uneatenAfterSimulatedEntry_alertOnly() {
        val hands = Hands(Instant.parse("2026-12-03T19:00:00Z"))
        val before = engine(hands)
        val pending = before.apply(MealEvent.ORDER_PLACED, detail = EventDetail(order = bigMac(hands.instant)))
        val uneaten = before.apply(MealEvent.CANCELLED, pending.meal!!.id)
        uneaten.assertNoWrite()
        assertEquals(OrderPhase.CANCELLED, uneaten.phase)
        assertNull(uneaten.grams)
        assertNull(uneaten.alert)
        assertFalse(uneaten.carbPrompt)

        val after = engine(hands)
        val meal = confirm(after, bigMac(hands.instant.minus(Duration.ofMinutes(8)), id = "SYN-MCD-UNEATEN"))
        val cancelled = after.apply(MealEvent.EDITED, meal.id)
        cancelled.assertNoWrite()
        assertEquals(OrderTimeCopy.CANCEL_ALERT, cancelled.alert)
        assertNoDoseAdvice(cancelled.visibleText())
        assertEquals(1, after.meals().size)
        assertEquals(45.0, after.meals().single().grams!!, 0.0)
    }

    @Test fun F11_staleOrFaultedCgm_warnDoNotPushEntry_orSayNotVisible() {
        val hands = Hands(Instant.parse("2026-12-03T19:00:00Z"))
        val staleEngine = engine(hands)
        val staleMeal = promptAnswered(staleEngine, bigMac(hands.instant.minus(Duration.ofMinutes(4))))
        val stale = staleEngine.apply(MealEvent.LOOKS_RIGHT, staleMeal.id, EventDetail(cgm = CgmState.STALE))
        stale.assertNoWrite()
        assertEquals(OrderTimeCopy.STALE_CGM, stale.warning)
        assertEquals(OrderPhase.PROMPTING, stale.phase)
        assertNull(stale.grams)
        assertNoDoseAdvice(stale.visibleText())
        assertFalse(stale.visibleText().contains("mg/dL"))

        val hidden = engine(hands)
        val hiddenMeal = promptAnswered(hidden, bigMac(hands.instant.minus(Duration.ofMinutes(4)), id = "SYN-MCD-CGM"))
        val plain = hidden.apply(MealEvent.LOOKS_RIGHT, hiddenMeal.id, EventDetail(cgm = CgmState.NOT_VISIBLE))
        plain.assertNoWrite()
        assertEquals(OrderPhase.CONFIRMED, plain.phase)
        assertNull(plain.warning)
        assertFalse(plain.visibleText().contains("mg/dL"))
        assertNoDoseAdvice(plain.visibleText())
    }

    @Test fun F12_readerDisabledAfterOrder_noWriteNoDelayedAutoPrompt() {
        val hands = Hands(Instant.parse("2026-12-03T19:00:00Z"))
        val engine = engine(hands)
        val placed = engine.apply(MealEvent.ORDER_PLACED, detail = EventDetail(order = bigMac(hands.instant)))
        engine.readerEnabled = false
        hands.instant = hands.instant.plus(Duration.ofHours(1))
        val eat = engine.apply(MealEvent.EATING_NOW, placed.meal!!.id)
        eat.assertNoWrite()
        assertFalse(eat.carbPrompt)
        assertEquals(OrderPhase.PENDING, eat.phase)
        hands.instant = hands.instant.plus(Duration.ofHours(4))
        val expired = engine.apply(MealEvent.EXPIRED, placed.meal.id)
        expired.assertNoWrite()
        assertFalse(expired.carbPrompt)
        assertNull(expired.grams)
    }

    @Test fun F13_wrongClockOrTimeZone_noSilentEntry_visibleWarning() {
        val now = Instant.parse("2026-12-03T19:00:00Z")
        val future = engine(Hands(now))
        val ahead = future.apply(
            MealEvent.ORDER_PLACED,
            detail = EventDetail(order = bigMac(now.plus(Duration.ofHours(3)))),
        )
        ahead.assertNoWrite()
        assertEquals(OrderTimeCopy.CLOCK_FUTURE, ahead.warning)
        assertTrue(future.meals().isEmpty())

        val past = engine(Hands(now))
        val behind = past.apply(
            MealEvent.ORDER_PLACED,
            detail = EventDetail(order = bigMac(now.minus(Duration.ofDays(3)))),
        )
        behind.assertNoWrite()
        assertEquals(OrderTimeCopy.CLOCK_PAST, behind.warning)
        assertTrue(past.meals().isEmpty())

        val zoned = engine(Hands(now))
        val mismatch = zoned.apply(
            MealEvent.ORDER_PLACED,
            detail = EventDetail(order = bigMac(now), reportedZone = ZoneId.of("UTC")),
        )
        mismatch.assertNoWrite()
        assertEquals(OrderTimeCopy.CLOCK_ZONE, mismatch.warning)
        assertTrue(zoned.meals().isEmpty())
        assertNoDoseAdvice(mismatch.warning!!)
    }

    private fun engine(hands: Hands) = OrderTimeEngine(hands::now, catalog)

    private fun bigMac(at: Instant, qty: Int = 1, id: String = "SYN-MCD-45") = ParsedOrder(
        packageName = "com.mcdonalds.app",
        chainId = "mcdonalds",
        displayName = "McDonald's",
        orderId = id,
        orderTime = at,
        items = listOf(OrderItem("Big Mac", qty)),
        label = OrderTimeParser.LABEL,
    )

    private fun confirm(engine: OrderTimeEngine, order: ParsedOrder): OrderMeal {
        val placed = engine.apply(MealEvent.ORDER_PLACED, detail = EventDetail(order = order))
        val id = placed.meal!!.id
        engine.apply(MealEvent.EATING_NOW, id)
        engine.apply(MealEvent.SHARE_ANSWERED, id, EventDetail(index = 0, count = order.items.first().qty))
        return engine.apply(MealEvent.LOOKS_RIGHT, id).meal!!
    }

    private fun promptAnswered(engine: OrderTimeEngine, order: ParsedOrder): OrderMeal {
        val placed = engine.apply(MealEvent.ORDER_PLACED, detail = EventDetail(order = order))
        val id = placed.meal!!.id
        engine.apply(MealEvent.EATING_NOW, id)
        engine.apply(MealEvent.SHARE_ANSWERED, id, EventDetail(index = 0, count = 1))
        return engine.meals().first { it.id == id }
    }

    private fun StepResult.assertNoWrite() {
        assertFalse(wroteCarbs)
        assertFalse(wroteBolus)
        assertFalse(wroteNightscout)
    }

    private fun assertNoDoseAdvice(text: String) {
        assertFalse(text, DOSE.containsMatchIn(text))
    }

    private class Hands(var instant: Instant) {
        fun now(): Instant = instant
    }

    private companion object {
        val DOSE = Regex("""\b(bolus|inject|correction|dosage|take insulin|mg/dL)\b""", RegexOption.IGNORE_CASE)
    }
}
