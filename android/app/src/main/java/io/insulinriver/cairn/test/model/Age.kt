package io.insulinriver.cairn.test.model

import java.time.Duration
import java.time.Instant

/** How long a glucose reading can be before the screen marks it stale. */
val STALE_AFTER: Duration = Duration.ofMinutes(15)

/**
 * Pump numbers (IOB, COB, reservoir, basal, autosens) come from devicestatus.
 * AAPS uploads that about once a loop. Older than this, the number stays visible
 * and is marked stale. It is never replaced with a value computed here.
 */
val DEVICE_STALE_AFTER: Duration = Duration.ofMinutes(10)

/** Glucose history drawn on the chart. */
val HISTORY_WINDOW: Duration = Duration.ofHours(18)

/**
 * A clock stamp more than this far in the future is not given an age.
 * Two minutes covers a phone clock that is slightly behind Nightscout.
 */
val FUTURE_SKEW: Duration = Duration.ofMinutes(2)

data class AgeView(
    val long: String,
    val compact: String,
    val stale: Boolean,
)

/**
 * Words for how old a value is. A missing or far-future stamp is "age unknown"
 * and stale, so the number is never shown as if it were fresh.
 */
fun ageView(at: Instant?, now: Instant, staleAfter: Duration = STALE_AFTER): AgeView {
    if (at == null) return unknownAge()
    val age = Duration.between(at, now)
    if (age < Duration.ZERO && age.abs() > FUTURE_SKEW) return unknownAge()
    val shown = if (age.isNegative) Duration.ZERO else age
    val stale = shown >= staleAfter
    val long = formatAgo(shown)
    val compact = formatAgoCompact(shown)
    return if (stale) AgeView("stale · $long", "stale · $compact", true)
    else AgeView(long, compact, false)
}

fun unknownAge() = AgeView("age unknown", "age unknown", stale = true)

/** "4 min ago", "3 hr ago", "2 days ago". Minutes and hours are rounded down. */
fun formatAgo(age: Duration): String {
    val seconds = age.seconds.coerceAtLeast(0)
    if (seconds < 60) return "just now"
    val minutes = seconds / 60
    if (minutes < 60) return "$minutes min ago"
    val hours = minutes / 60
    if (hours < 24) return "$hours hr ago"
    val days = hours / 24
    return if (days == 1L) "1 day ago" else "$days days ago"
}

/** Short form used beside the glucose number: "4m ago". */
fun formatAgoCompact(age: Duration): String {
    val seconds = age.seconds.coerceAtLeast(0)
    if (seconds < 60) return "now"
    val minutes = seconds / 60
    if (minutes < 60) return "${minutes}m ago"
    val hours = minutes / 60
    if (hours < 24) return "${hours}h ago"
    val days = hours / 24
    return "${days}d ago"
}

/**
 * Site or sensor age, as on the mock: "0d 20h", "1d 3h".
 * Under an hour, minutes. A far-future stamp has no age.
 */
fun formatSpan(from: Instant, now: Instant): String? {
    val age = Duration.between(from, now)
    if (age < Duration.ZERO && age.abs() > FUTURE_SKEW) return null
    val shown = if (age.isNegative) Duration.ZERO else age
    val hours = shown.toHours()
    if (hours < 1) return "${shown.toMinutes()} min"
    val days = hours / 24
    val rem = hours % 24
    return "${days}d ${rem}h"
}


/**
 * Site, reservoir-age, or sensor age in the short form AAPS uses: "18h", "2d12h".
 * Under an hour, minutes. A far-future stamp has no age.
 */
fun formatSpanCompact(from: Instant, now: Instant): String? {
    val age = Duration.between(from, now)
    if (age < Duration.ZERO && age.abs() > FUTURE_SKEW) return null
    val shown = if (age.isNegative) Duration.ZERO else age
    val minutes = shown.toMinutes()
    if (minutes < 60) return "${minutes}m"
    val hours = shown.toHours()
    if (hours < 24) return "${hours}h"
    val days = hours / 24
    val rem = hours % 24
    return if (rem == 0L) "${days}d" else "${days}d${rem}h"
}


/**
 * Fill fraction for a status-row age bar. The scale is a display length only
 * (not a clinical change limit and not a remaining-time prediction).
 */
fun spanBarFraction(from: Instant, now: Instant, scale: Duration): Float {
    if (scale.isZero || scale.isNegative) return 0f
    val age = Duration.between(from, now)
    if (age <= Duration.ZERO) return 0f
    val ratio = age.seconds.toDouble() / scale.seconds.toDouble()
    return ratio.coerceIn(0.0, 1.0).toFloat()
}
