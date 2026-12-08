package io.insulinriver.cairn.test.shadow

import java.util.Locale

/**
 * Whether a listed mail may become a Today card.
 * Delivery keys are not chain parsers. Bare "uber" is a ride receipt and is not a key.
 */
private val FOOD_DELIVERY_KEYS = listOf(
    "doordash",
    "ubereats",
    "uber eats",
    "eats.uber",
    "grubhub",
    "postmates",
    "seamless",
    "chownow",
    "toasttab",
    "instacart",
)

/** Safety net for a sender that is not already a known food sender. */
private val NON_FOOD_KEYS = listOf(
    "amazon",
    "apple.com",
    "itunes.com",
    "paypal",
    "venmo",
    "chase.com",
    "wellsfargo",
    "bankofamerica",
    "capitalone",
    "americanexpress",
    "discover.com",
    "comcast",
    "xfinity",
    "verizon",
    "att.com",
    "t-mobile",
    "tmobile",
)

fun isFoodSender(from: String): Boolean {
    if (chainOf(from) != null) return true
    val s = from.lowercase(Locale.US)
    return FOOD_DELIVERY_KEYS.any { s.contains(it) }
}

fun isNonFoodSender(from: String): Boolean {
    if (isFoodSender(from)) return false
    val s = from.lowercase(Locale.US)
    return NON_FOOD_KEYS.any { s.contains(it) }
}

/**
 * Path for a sender that is not on the food-sender list.
 * A parse failure is not a food order. Prices and the total come only from the parser.
 */
fun recognizedFoodOrder(rec: Receipt): Boolean {
    if (isNonFoodSender(rec.from)) return false
    val order = try {
        parse(rec)
    } catch (_: ParseException) {
        return false
    }
    if (order.items.isEmpty()) return false
    if (order.items.none { it.priceCents != null }) return false
    return order.totalCents != null
}

fun shouldCreateCard(rec: Receipt): Boolean = isFoodSender(rec.from) || recognizedFoodOrder(rec)
