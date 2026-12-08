package io.insulinriver.cairn.test.model

import io.insulinriver.cairn.test.glasses.GlassesEngine
import io.insulinriver.cairn.test.glasses.GlassesStrings
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class RangeBand { High, Low, InRange, Unknown }

enum class LoopKind { Working, Stale, Offline, Unknown }

data class Field(val value: String, val caption: String?, val stale: Boolean)

data class ForecastLine(val name: String, val points: List<GlucosePoint>)

data class ChartModel(
    val points: List<GlucosePoint>,
    val carbs: List<ChartCarb>,
    val boluses: List<ChartBolus>,
    val basals: List<BasalSpan>,
    val iob: List<GlucosePoint>,
    val activity: List<GlucosePoint>,
    val cob: List<GlucosePoint>,
    val forecast: List<ForecastLine>,
    val thresholds: Thresholds?,
    val units: String?,
    val windowStart: Instant,
    val windowEnd: Instant,
    val forecastEnd: Instant,
    val zone: ZoneId,
)

/**
 * Every string the Overview draws. The composable does not format numbers,
 * so tests can lock the words on screen.
 */
data class Presented(
    val example: Boolean,
    val banner: String?,
    val unitsLabel: String?,
    val glucose: Field,
    val rangeLabel: String?,
    val range: RangeBand,
    val trend: Trend,
    val delta: String,
    val delta15: String,
    val delta40: String,
    val iob: Field,
    val cob: Field,
    val basal: Field,
    val basalUnit: String?,
    val profile: String?,
    val autosens: Field,
    /** Uploaded variable sensitivity, one decimal, or null when AAPS did not send it. */
    val variableSens: String?,
    val site: Field,
    val reservoir: Field,
    val insulin: Field,
    val sensor: Field,
    val siteProgress: Float?,
    val insulinProgress: Float?,
    val sensorProgress: Float?,
    val carbsReq: String?,
    val target: String?,
    val loop: LoopKind,
    val sensorPill: String,
    val chart: ChartModel,
)

fun present(
    snapshot: Snapshot,
    now: Instant,
    example: Boolean,
    banner: String?,
    zone: ZoneId,
): Presented {
    val glucoseMg = snapshot.glucose?.let { glucoseForDisplay(it.value, snapshot.units) }
    val glucoseAge = ageView(snapshot.glucose?.at, now)
    val range = rangeOf(glucoseMg, snapshot.thresholds)
    val (dNow, d15, d40) = deltas(snapshot)
    val basal = basalField(snapshot, now)
    val deviceStale = snapshot.deviceAt?.let { ageView(it, now, DEVICE_STALE_AFTER).stale } == true
    val site = spanField(snapshot.siteChangeAt, now, "site change").let { field ->
        if (deviceStale) field.copy(stale = true) else field
    }
    val sensor = spanField(snapshot.sensorAt, now, snapshot.sensorCaption).let { field ->
        if (deviceStale) field.copy(stale = true) else field
    }
    val insulin = spanField(snapshot.insulinChangeAt, now, "insulin change")
    val reservoir = reservoirField(snapshot, now)
    val loop = loopKind(snapshot, now)
    val windowStart = now.minus(CHART_WINDOW)
    val forecast = forecastLines(snapshot.forecast, now)
    val forecastEnd = forecast.flatMap { it.points }.maxOfOrNull { it.at }?.let { end ->
        if (end.isAfter(now)) end else now
    } ?: now
    return Presented(
        example = example,
        banner = banner,
        unitsLabel = prettyUnits(snapshot.units),
        glucose = Field(
            value = snapshot.glucose?.let { formatGlucose(it.value, snapshot.units) } ?: DASH,
            caption = snapshot.glucose?.let { reading ->
                reading.at?.let { glucoseCaption(it, now, glucoseAge, zone) } ?: glucoseAge.compact
            },
            stale = snapshot.glucose != null && glucoseAge.stale,
        ),
        rangeLabel = rangeLabel(range),
        range = range,
        trend = if (snapshot.glucose == null) Trend.Unknown else snapshot.trend,
        delta = formatDelta(dNow, wholeNumbers = !mmolUnits(snapshot.units)),
        delta15 = formatDelta(d15, wholeNumbers = !mmolUnits(snapshot.units)),
        delta40 = formatDelta(d40, wholeNumbers = !mmolUnits(snapshot.units)),
        iob = iobField(snapshot, now),
        cob = numberField(snapshot.cob, now, ::formatCob, DEVICE_STALE_AFTER),
        basal = basal.first,
        basalUnit = basal.second,
        profile = snapshot.profileName,
        autosens = numberField(snapshot.autosensRatio, now, ::formatAutosens, DEVICE_STALE_AFTER),
        variableSens = snapshot.variableSens?.let { formatVariableSens(it.value) },
        site = site,
        reservoir = reservoir,
        insulin = insulin,
        sensor = sensor,
        siteProgress = snapshot.siteChangeAt?.let { spanBarFraction(it, now, SITE_BAR_SCALE) },
        insulinProgress = snapshot.insulinChangeAt?.let { spanBarFraction(it, now, INSULIN_BAR_SCALE) },
        sensorProgress = snapshot.sensorAt?.let { spanBarFraction(it, now, SENSOR_BAR_SCALE) },
        carbsReq = snapshot.carbsReq?.let { formatCarbsReq(it) },
        target = formatTarget(snapshot.thresholds, snapshot.units, snapshot.loopTarget),
        loop = loop,
        sensorPill = DASH,
        chart = ChartModel(
            points = snapshot.history.filter { !it.at.isBefore(windowStart) && !it.at.isAfter(now.plus(FUTURE_SKEW)) },
            carbs = snapshot.carbs.filter { inWindow(it.at, windowStart, now) },
            boluses = snapshot.boluses.filter { inWindow(it.at, windowStart, now) },
            basals = snapshot.basals.filter { it.end.isAfter(windowStart) && it.start.isBefore(now) },
            iob = snapshot.iobHistory.filter { !it.at.isBefore(windowStart) && !it.at.isAfter(now.plus(FUTURE_SKEW)) },
            activity = snapshot.activityHistory.filter { !it.at.isBefore(windowStart) && !it.at.isAfter(now.plus(FUTURE_SKEW)) },
            cob = snapshot.cobHistory.filter { !it.at.isBefore(windowStart) && !it.at.isAfter(now.plus(FUTURE_SKEW)) },
            forecast = forecast,
            thresholds = snapshot.thresholds,
            units = snapshot.units,
            windowStart = windowStart,
            windowEnd = now,
            forecastEnd = forecastEnd,
            zone = zone,
        ),
    )
}

fun blankPresented(banner: String?): Presented {
    val now = Instant.EPOCH.plus(HISTORY_WINDOW)
    return present(Snapshot(), now, example = false, banner = banner, zone = ZoneId.of("UTC"))
}

const val DASH = "\u2014"

/** Visible chart span, closer to the AAPS 4.0 Overview than the 18-hour history window. */
val CHART_WINDOW: Duration = Duration.ofHours(6)

/**
 * Display-only scales for the Status progress bars. These are not clinical change
 * limits and are not remaining-time predictions.
 */
val SITE_BAR_SCALE: Duration = Duration.ofHours(72)
val INSULIN_BAR_SCALE: Duration = Duration.ofHours(72)
val SENSOR_BAR_SCALE: Duration = Duration.ofDays(10)

fun formatCarbsReq(value: Double): String {
    val grams = if (abs(value - value.roundToInt()) < 0.05) value.roundToInt().toString() else String.format(Locale.US, "%.1f", value)
    return "$grams req"
}


/**
 * A product recommendation, not a cited standard.
 * From here the caption says there is no recent reading and gives the local time.
 */
private const val NO_RECENT_READING_MINUTES = 60L

private fun glucoseCaption(at: Instant, now: Instant, age: AgeView, zone: ZoneId): String {
    if (Duration.between(at, now).toMinutes() >= NO_RECENT_READING_MINUTES) {
        val clock = java.time.format.DateTimeFormatter.ofPattern("h:mm a", Locale.US).withZone(zone).format(at)
        return "No recent reading · $clock"
    }
    return age.compact
}

private fun inWindow(at: Instant, start: Instant, end: Instant): Boolean =
    !at.isBefore(start) && !at.isAfter(end)

private fun iobField(snapshot: Snapshot, now: Instant): Field {
    if (snapshot.iob == null && snapshot.treatmentsRaw == null) return Field(DASH, null, stale = false)
    val gate = GlassesEngine.gateIob(
        snapshot.iob?.value,
        snapshot.iob?.at?.toEpochMilli(),
        snapshot.treatmentsRaw,
        now.toEpochMilli(),
    )
    val plain = numberField(snapshot.iob, now, ::formatIob, DEVICE_STALE_AFTER)
    return when (gate) {
        GlassesEngine.IobGate.Unconfirmed -> Field(
            GlassesStrings.CANT_CONFIRM,
            if (plain.value == DASH) null else plain.caption,
            plain.stale,
        )
        GlassesEngine.IobGate.Updating -> Field(GlassesStrings.IOB_UPDATING, plain.caption, stale = false)
        is GlassesEngine.IobGate.Shown -> plain
    }
}

/** Chip words for a confirmed IOB. The age is the caption with the trailing "ago" removed. */
fun iobChipLabel(field: Field): String {
    if (field.value == GlassesStrings.CANT_CONFIRM || field.value == GlassesStrings.IOB_UPDATING || field.value == DASH) {
        return field.value
    }
    val age = field.caption?.removePrefix("stale · ")?.removeSuffix(" ago")?.trim().orEmpty()
    return if (age.isEmpty() || age == "age unknown") "${field.value} U" else "${field.value} U · $age"
}

private fun numberField(
    value: Stamped?,
    now: Instant,
    format: (Double) -> String,
    staleAfter: Duration = STALE_AFTER,
): Field {
    if (value == null) return Field(DASH, null, stale = false)
    val age = ageView(value.at, now, staleAfter)
    return Field(format(value.value), age.long, age.stale)
}

private fun spanField(at: Instant?, now: Instant, caption: String?): Field {
    if (at == null) return Field(DASH, null, stale = false)
    val text = formatSpanCompact(at, now) ?: return Field(DASH, null, stale = false)
    return Field(text, caption, stale = false)
}

private fun reservoirField(snapshot: Snapshot, now: Instant): Field {
    val level = snapshot.reservoirText
    val change = snapshot.insulinChangeAt?.let { formatSpan(it, now) }
    if (level != null) {
        val age = ageView(snapshot.reservoirAt, now, DEVICE_STALE_AFTER)
        val caption = when {
            change != null && age.long.isNotEmpty() -> "changed $change · ${age.long}"
            else -> age.long
        }
        return Field(level, caption, age.stale)
    }
    return Field(DASH, null, stale = false)
}

private fun basalField(snapshot: Snapshot, now: Instant): Pair<Field, String?> {
    if (snapshot.suspended) {
        val age = ageView(snapshot.tempBasal?.at ?: snapshot.profileAt, now)
        return Field("suspended", age.long, age.stale) to null
    }
    snapshot.tempBasal?.let { rate ->
        val age = ageView(rate.at, now, DEVICE_STALE_AFTER)
        return Field(formatBasal(rate.value), age.long, age.stale) to "U/h"
    }
    val enacted = snapshot.enactedTemp
    val minutes = snapshot.enactedTempMinutes
    val start = enacted?.at
    if (enacted != null && minutes != null && start != null) {
        val end = start.plus(Duration.ofMinutes(minutes))
        if (!now.isBefore(start) && now.isBefore(end)) {
            val age = ageView(start, now, DEVICE_STALE_AFTER)
            return Field(formatBasal(enacted.value), age.long, age.stale) to "U/h"
        }
    }
    val profileAge = if (snapshot.profileName != null) ageView(snapshot.profileAt, now) else null
    return Field(DASH, profileAge?.long, profileAge?.stale == true) to null
}

private fun loopKind(snapshot: Snapshot, now: Instant): LoopKind {
    val offline = snapshot.offline.any { !now.isBefore(it.start) && now.isBefore(it.end) }
    if (offline) return LoopKind.Offline
    val at = snapshot.loopAt ?: return LoopKind.Unknown
    return if (ageView(at, now, DEVICE_STALE_AFTER).stale) LoopKind.Stale else LoopKind.Working
}

private fun deltas(snapshot: Snapshot): Triple<Double?, Double?, Double?> {
    val latest = snapshot.glucose ?: return Triple(null, null, null)
    val history = snapshot.history
    val reported = snapshot.reportedDelta
    val short = if (reported != null) reported else previousDelta(latest, history)
    return Triple(short, lookback(latest, history, 15), lookback(latest, history, 40))
}

private fun previousDelta(latest: Stamped, history: List<GlucosePoint>): Double? {
    val at = latest.at ?: return null
    val prev = history
        .asSequence()
        .filter { it.at.isBefore(at) }
        .filter { Duration.between(it.at, at) in Duration.ofMinutes(2)..Duration.ofMinutes(10) }
        .maxByOrNull { it.at }
        ?: return null
    return latest.value - prev.value
}

private fun lookback(latest: Stamped, history: List<GlucosePoint>, minutes: Long): Double? {
    val at = latest.at ?: return null
    val target = at.minus(Duration.ofMinutes(minutes))
    val hit = history
        .asSequence()
        .filter { it.at != at }
        .map { it to Duration.between(it.at, target).abs() }
        .filter { it.second <= Duration.ofSeconds(150) }
        .minByOrNull { it.second }
        ?.first
        ?: return null
    return latest.value - hit.value
}

private fun forecastLines(forecast: Forecast?, now: Instant): List<ForecastLine> {
    if (forecast == null) return emptyList()
    val keepAfter = now.minus(Duration.ofMinutes(10))
    return forecast.series.mapNotNull { series ->
        val points = ArrayList<GlucosePoint>()
        series.values.take(48).forEachIndexed { index, value ->
            val at = forecast.start.plus(Duration.ofMinutes(5L * index))
            if (!at.isBefore(keepAfter)) points += GlucosePoint(at, value)
        }
        if (points.isEmpty()) null else ForecastLine(series.name, points)
    }
}

private fun rangeOf(value: Double?, thresholds: Thresholds?): RangeBand {
    if (value == null || thresholds == null) return RangeBand.Unknown
    return when {
        value > thresholds.targetTop -> RangeBand.High
        value < thresholds.targetBottom -> RangeBand.Low
        else -> RangeBand.InRange
    }
}

private fun rangeLabel(range: RangeBand): String? = when (range) {
    RangeBand.High -> "HIGH"
    RangeBand.Low -> "LOW"
    else -> null
}

/** Nightscout sgv is mg/dL. A mmol profile converts a mg/dL reading; a value already in mmol is left alone. */
fun glucoseForDisplay(value: Double, units: String?): Double {
    val mmol = units?.lowercase(Locale.US)?.startsWith("mmol") == true
    return if (mmol && value >= 36.0) value / 18.0 else value
}

fun formatGlucose(value: Double, units: String?): String {
    val shown = glucoseForDisplay(value, units)
    val u = units?.lowercase(Locale.US)
    return when {
        u != null && u.startsWith("mmol") -> String.format(Locale.US, "%.1f", shown)
        u != null && u.startsWith("mg") -> shown.roundToInt().toString()
        shown % 1.0 == 0.0 -> shown.toInt().toString()
        else -> String.format(Locale.US, "%.1f", shown)
    }
}

fun formatIob(value: Double): String = String.format(Locale.US, "%.2f", value)

fun formatCob(value: Double): String {
    val tenths = (value * 10.0).roundToInt() / 10.0
    return if (tenths % 1.0 == 0.0) tenths.toInt().toString()
    else String.format(Locale.US, "%.1f", tenths)
}

fun formatBasal(value: Double): String = String.format(Locale.US, "%.2f", value)

/**
 * OpenAPS `sensitivityRatio` is a ratio where 1 is normal.
 * Values from 0.2 through 5 are shown as a percent. Anything else is shown
 * as the raw number, with no percent sign, because it is not that ratio.
 */
fun formatVariableSens(value: Double): String = String.format(Locale.US, "%.1f", value)

fun formatAutosens(ratio: Double): String {
    if (ratio in 0.2..5.0) return "${(ratio * 100.0).roundToInt()}%"
    return if (ratio % 1.0 == 0.0) ratio.toInt().toString()
    else String.format(Locale.US, "%.2f", ratio)
}

fun mmolUnits(units: String?): Boolean = units?.lowercase(Locale.US)?.startsWith("mmol") == true

/** mg/dL deltas are whole numbers. mmol/L keeps one decimal. */
fun formatDelta(value: Double?, wholeNumbers: Boolean = false): String {
    if (value == null || !value.isFinite()) return DASH
    val absText = if (wholeNumbers || abs(value) % 1.0 < 0.05 || abs(value - value.roundToInt()) < 0.05) {
        abs(value).roundToInt().toString()
    } else {
        String.format(Locale.US, "%.1f", abs(value))
    }
    return when {
        value < 0.0 -> "\u2212$absText"
        value > 0.0 -> "+$absText"
        else -> "0"
    }
}

fun formatTarget(thresholds: Thresholds?, units: String?, loopTarget: Double? = null): String? {
    if (loopTarget != null) return formatGlucose(loopTarget, units)
    if (thresholds == null) return null
    val bottom = formatGlucose(thresholds.targetBottom, units)
    val top = formatGlucose(thresholds.targetTop, units)
    return if (bottom == top) bottom else "$bottom–$top"
}

fun prettyUnits(units: String?): String? = when (units?.trim()?.lowercase(Locale.US)) {
    "mg/dl" -> "mg/dL"
    "mmol", "mmol/l" -> "mmol/L"
    null, "" -> null
    else -> units.trim().takeIf { it.length <= 12 }
}
