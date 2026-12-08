package io.insulinriver.cairn.test.shadow

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Local clock with a label. Never a raw UTC timestamp. */
fun labeledLocalTime(time: ZonedDateTime): String {
    val clock = time.format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
    val day = time.format(DateTimeFormatter.ofPattern("MMM d", Locale.US))
    return "Receipt $clock · $day"
}

fun labeledLocalTime(iso: String, zone: ZoneId = ZoneId.systemDefault()): String? {
    val instant = runCatching { Instant.parse(iso) }.getOrNull() ?: return null
    return labeledLocalTime(instant.atZone(zone))
}

const val UNREADABLE = "I couldn't read this receipt. Count it in AAPS yourself."

/**
 * What a question shows, in the notification and on the meal screen.
 * Place and time, then each item as read, then a question that names those items.
 */
fun questionBlock(order: Order, source: String, countItem: String? = null, mixed: Boolean = false): String {
    if (order.items.isEmpty()) return UNREADABLE
    val place = order.store.takeIf { it.isNotBlank() }
    val head = listOfNotNull(place, labeledLocalTime(order.localTime), source).joinToString(", ")
    val items = order.items.joinToString("\n") { item ->
        val unsure = item.priceCents == null || item.qtySource != "printed"
        val shown = "${item.qty} ${item.name}"
        if (unsure) "$shown (not sure)" else shown
    }
    val ask = when {
        countItem != null -> "How many of the $countItem were yours?"
        mixed -> "Which of these were yours?"
        else -> namedQuestion(order.items.map { it.name })
    }
    return head + "\n" + items + "\n" + ask
}

fun namedQuestion(names: List<String>): String {
    val the = names.map { "the $it" }
    return when (the.size) {
        0 -> UNREADABLE
        1 -> "Was ${the[0]} yours?"
        2 -> "Were ${the[0]} and ${the[1]} both yours?"
        else -> "Were " + the.dropLast(1).joinToString(", ") + ", and " + the.last() + " yours?"
    }
}
