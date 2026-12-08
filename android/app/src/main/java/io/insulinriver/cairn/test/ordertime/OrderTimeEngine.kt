package io.insulinriver.cairn.test.ordertime

import io.insulinriver.cairn.test.shadow.OfficialCatalog
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

data class EventDetail(
    val order: ParsedOrder? = null,
    val index: Int = 0,
    val count: Int = 0,
    val reportedZone: ZoneId? = null,
    val cgm: CgmState = CgmState.NOT_VISIBLE,
    val note: String? = null,
)

/**
 * Pending meal, then a prompt only after pickup, delivery, or Eating now.
 * Looks right stores the confirmation on the phone. It does not write carbs,
 * a bolus, or a treatment anywhere else. Expiry does not open a screen.
 */
class OrderTimeEngine(
    private val clock: () -> Instant,
    private val catalog: OfficialCatalog,
    initial: List<OrderMeal> = emptyList(),
    var readerEnabled: Boolean = true,
    private val deviceZone: ZoneId = ZoneId.of("America/Denver"),
) {
    private val meals = initial.toMutableList()

    fun meals(): List<OrderMeal> = meals.toList()

    fun apply(event: MealEvent, mealId: String? = null, detail: EventDetail = EventDetail()): StepResult {
        if (event == MealEvent.ORDER_PLACED) return place(detail.order, detail.reportedZone)
        syncExpiry()
        val meal = meals.firstOrNull { it.id == mealId } ?: return StepResult()
        val current = meals.first { it.id == meal.id }
        return when (event) {
            MealEvent.ORDER_PLACED -> result(current, duplicate = true)
            MealEvent.PICKED_UP, MealEvent.DELIVERED, MealEvent.EATING_NOW -> prompt(current)
            MealEvent.SHARE_ANSWERED -> share(current, detail)
            MealEvent.LOOKS_RIGHT -> confirm(current, detail)
            MealEvent.CANCELLED, MealEvent.REFUNDED, MealEvent.EDITED -> cancel(current)
            MealEvent.EXPIRED -> result(meals.first { it.id == current.id })
        }
    }

    fun onReceipt(chainId: String, orderId: String?, fingerprint: String?): StepResult {
        val match = meals.firstOrNull { meal ->
            meal.chainId == chainId && (
                (!orderId.isNullOrBlank() && orderId == meal.orderId) ||
                    (!fingerprint.isNullOrBlank() && fingerprint == meal.fingerprint)
                )
        } ?: return StepResult()
        return result(match, duplicate = true)
    }

    fun revise(mealId: String, index: Int, name: String? = null, count: Int? = null): StepResult {
        val meal = meals.firstOrNull { it.id == mealId } ?: return StepResult()
        if (meal.phase != OrderPhase.PROMPTING) return result(meal)
        if (index !in meal.items.indices) return result(meal)
        val items = meal.items.toMutableList()
        if (!name.isNullOrBlank()) items[index] = items[index].copy(name = name)
        val claimed = meal.claimed.toMutableList()
        if (count != null) claimed[index] = count.coerceIn(0, items[index].qty)
        val updated = meal.copy(items = items, claimed = claimed, grams = null, provenance = null, noOfficial = false)
        replace(updated)
        return result(updated, carbPrompt = true)
    }

    private fun place(order: ParsedOrder?, reportedZone: ZoneId?): StepResult {
        if (order == null || order.items.isEmpty() || order.label != OrderTimeParser.LABEL) return StepResult(warning = OrderTimeCopy.QUIET_TEXT)
        val now = clock()
        val problem = clockProblem(now, order.orderTime, reportedZone)
        if (problem != null) return StepResult(warning = problem)
        val existing = findDuplicate(order)
        if (existing != null) return result(existing, duplicate = true)
        val fingerprint = orderFingerprint(order.chainId, order.items)
        val meal = OrderMeal(
            id = UUID.randomUUID().toString(),
            chainId = order.chainId,
            displayName = order.displayName,
            packageName = order.packageName,
            orderId = order.orderId,
            fingerprint = fingerprint,
            orderTime = order.orderTime,
            phase = OrderPhase.PENDING,
            items = order.items,
            claimed = List(order.items.size) { -1 },
            passedOrdered = true,
        )
        meals += meal
        return result(meal, stagedNew = true)
    }

    private fun prompt(meal: OrderMeal): StepResult {
        if (!readerEnabled) return result(meal)
        if (meal.phase == OrderPhase.EXPIRED || meal.phase == OrderPhase.CANCELLED) return result(meal)
        if (meal.phase == OrderPhase.CONFIRMED) return result(meal, duplicate = true)
        if (meal.phase == OrderPhase.PROMPTING) return result(meal, carbPrompt = true, duplicate = true)
        if (meal.phase != OrderPhase.PENDING) return result(meal)
        val updated = meal.copy(phase = OrderPhase.PROMPTING)
        replace(updated)
        return result(updated, carbPrompt = true)
    }

    private fun share(meal: OrderMeal, detail: EventDetail): StepResult {
        if (meal.phase != OrderPhase.PROMPTING) return result(meal)
        if (detail.index !in meal.items.indices) return result(meal)
        val claimed = meal.claimed.toMutableList()
        claimed[detail.index] = detail.count.coerceIn(0, meal.items[detail.index].qty)
        val updated = meal.copy(claimed = claimed, grams = null, noOfficial = false, provenance = null)
        replace(updated)
        return result(updated, carbPrompt = true)
    }

    private fun confirm(meal: OrderMeal, detail: EventDetail): StepResult {
        if (meal.phase == OrderPhase.CONFIRMED) return result(meal, duplicate = true)
        if (meal.phase != OrderPhase.PROMPTING) return result(meal)
        if (detail.cgm == CgmState.STALE || detail.cgm == CgmState.FAULTED) {
            val updated = meal.copy(warning = OrderTimeCopy.STALE_CGM)
            replace(updated)
            return result(updated, warning = OrderTimeCopy.STALE_CGM, carbPrompt = true)
        }
        if (meal.claimed.any { it < 0 }) return result(meal, carbPrompt = true)
        if (meal.claimed.all { it == 0 }) return result(meal)
        val quote = OrderTimeGrams.quote(catalog, meal.chainId, meal.displayName, meal.items, meal.claimed)
        if (!quote.complete || quote.grams == null) {
            val updated = meal.copy(noOfficial = true, grams = null, provenance = null)
            replace(updated)
            return result(updated, noOfficial = true)
        }
        val now = clock()
        val updated = meal.copy(
            phase = OrderPhase.CONFIRMED,
            confirmedAt = now,
            grams = quote.grams,
            provenance = quote.provenance,
            noOfficial = false,
            warning = null,
        )
        replace(updated)
        return result(updated)
    }

    private fun cancel(meal: OrderMeal): StepResult {
        if (meal.phase == OrderPhase.CONFIRMED) {
            val updated = meal.copy(alert = OrderTimeCopy.CANCEL_ALERT)
            replace(updated)
            return result(updated, alert = OrderTimeCopy.CANCEL_ALERT)
        }
        if (meal.phase == OrderPhase.CANCELLED || meal.phase == OrderPhase.EXPIRED) return result(meal)
        val updated = meal.copy(phase = OrderPhase.CANCELLED, grams = null, provenance = null)
        replace(updated)
        return result(updated)
    }

    private fun syncExpiry() {
        val now = clock()
        val limit = OrderTimeConfig.PENDING_EXPIRY
        for (index in meals.indices) {
            val meal = meals[index]
            if (meal.phase == OrderPhase.PENDING && !now.isBefore(meal.orderTime.plus(limit))) {
                meals[index] = meal.copy(phase = OrderPhase.EXPIRED)
            }
        }
    }

    private fun findDuplicate(order: ParsedOrder): OrderMeal? {
        val fingerprint = orderFingerprint(order.chainId, order.items)
        return meals.firstOrNull { meal ->
            if (meal.chainId != order.chainId) return@firstOrNull false
            if (!order.orderId.isNullOrBlank() && order.orderId == meal.orderId) return@firstOrNull true
            meal.fingerprint == fingerprint &&
                kotlin.math.abs(java.time.Duration.between(meal.orderTime, order.orderTime).seconds) <=
                OrderTimeConfig.PENDING_EXPIRY.seconds
        }
    }

    private fun clockProblem(now: Instant, orderTime: Instant, reportedZone: ZoneId?): String? {
        if (orderTime.isAfter(now.plus(OrderTimeConfig.FUTURE_SKEW))) return OrderTimeCopy.CLOCK_FUTURE
        if (orderTime.isBefore(now.minus(OrderTimeConfig.FAR_PAST))) return OrderTimeCopy.CLOCK_PAST
        if (reportedZone != null) {
            val reported = reportedZone.rules.getOffset(now)
            val device = deviceZone.rules.getOffset(now)
            if (reported != device) return OrderTimeCopy.CLOCK_ZONE
        }
        return null
    }

    private fun replace(meal: OrderMeal) {
        val index = meals.indexOfFirst { it.id == meal.id }
        if (index >= 0) meals[index] = meal
    }

    private fun result(
        meal: OrderMeal,
        stagedNew: Boolean = false,
        carbPrompt: Boolean = false,
        duplicate: Boolean = false,
        noOfficial: Boolean = meal.noOfficial,
        alert: String? = meal.alert,
        warning: String? = meal.warning,
    ) = StepResult(
        meal = meal,
        stagedNew = stagedNew,
        carbPrompt = carbPrompt,
        duplicate = duplicate,
        noOfficial = noOfficial,
        alert = alert,
        warning = warning,
    )
}
