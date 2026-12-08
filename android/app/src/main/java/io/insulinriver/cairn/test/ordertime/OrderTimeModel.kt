package io.insulinriver.cairn.test.ordertime

import java.time.Duration
import java.time.Instant

enum class OrderPhase {
    ORDERED,
    PENDING,
    PROMPTING,
    CONFIRMED,
    EXPIRED,
    CANCELLED,
}

enum class MealEvent {
    ORDER_PLACED,
    PICKED_UP,
    DELIVERED,
    CANCELLED,
    REFUNDED,
    EDITED,
    EATING_NOW,
    SHARE_ANSWERED,
    LOOKS_RIGHT,
    EXPIRED,
}

enum class CgmState { NOT_VISIBLE, FRESH, STALE, FAULTED }

enum class ParseKind { CONFIRMATION, PASSWORD, PAYMENT, UNREADABLE }

data class OrderItem(
    val name: String,
    val qty: Int,
    val modifiers: List<String> = emptyList(),
)

data class ParsedOrder(
    val packageName: String,
    val chainId: String,
    val displayName: String,
    val orderId: String?,
    val orderTime: Instant,
    val items: List<OrderItem>,
    val label: String,
)

data class OrderMeal(
    val id: String,
    val chainId: String,
    val displayName: String,
    val packageName: String,
    val orderId: String?,
    val fingerprint: String,
    val orderTime: Instant,
    val phase: OrderPhase,
    val items: List<OrderItem>,
    val claimed: List<Int>,
    val confirmedAt: Instant? = null,
    val grams: Double? = null,
    val provenance: String? = null,
    val alert: String? = null,
    val warning: String? = null,
    val noOfficial: Boolean = false,
    val passedOrdered: Boolean = false,
)

data class StepResult(
    val meal: OrderMeal? = null,
    val stagedNew: Boolean = false,
    val carbPrompt: Boolean = false,
    val duplicate: Boolean = false,
    val noOfficial: Boolean = false,
    val alert: String? = null,
    val warning: String? = null,
    val wroteCarbs: Boolean = false,
    val wroteBolus: Boolean = false,
    val wroteNightscout: Boolean = false,
) {
    val phase: OrderPhase? get() = meal?.phase
    val grams: Double? get() = meal?.grams

    fun visibleText(): String = listOfNotNull(alert, warning, meal?.provenance, meal?.alert).joinToString("\n")
}

object OrderTimeConfig {
    val PENDING_EXPIRY: Duration = Duration.ofHours(4)
    val FAR_PAST: Duration = Duration.ofHours(24)
    val FUTURE_SKEW: Duration = Duration.ofMinutes(2)
}

fun orderFingerprint(chainId: String, items: List<OrderItem>): String {
    val body = items.map { item ->
        val mods = item.modifiers.map { OrderTimeGrams.normalize(it) }.sorted().joinToString(",")
        "${OrderTimeGrams.normalize(item.name)}x${item.qty}:$mods"
    }.sorted().joinToString("|")
    return "$chainId|$body"
}
