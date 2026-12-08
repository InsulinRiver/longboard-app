package io.insulinriver.cairn.test.model

import java.time.Instant

/** One sensor glucose, in the site's own units. Not converted. */
data class GlucosePoint(val at: Instant, val value: Double)

data class Thresholds(
    val high: Double,
    val targetTop: Double,
    val targetBottom: Double,
    val low: Double,
)

data class Stamped(val value: Double, val at: Instant?)

data class ChartCarb(val at: Instant, val grams: Double)

data class ChartBolus(val at: Instant, val units: Double)

data class BasalSpan(val start: Instant, val end: Instant, val unitsPerHour: Double)

data class OfflineInterval(val start: Instant, val end: Instant)

data class NamedSeries(val name: String, val values: List<Double>)

data class Forecast(val start: Instant, val series: List<NamedSeries>)

enum class Trend {
    DoubleUp, SingleUp, FortyFiveUp, Flat, FortyFiveDown, SingleDown, DoubleDown, Unknown,
}

/**
 * What a Nightscout read contained. Empty fields stay null.
 * Nothing here is calculated as a dose.
 */
data class Snapshot(
    val units: String? = null,
    val thresholds: Thresholds? = null,
    val glucose: Stamped? = null,
    val trend: Trend = Trend.Unknown,
    val reportedDelta: Double? = null,
    val history: List<GlucosePoint> = emptyList(),
    val iob: Stamped? = null,
    val cob: Stamped? = null,
    val carbsReq: Double? = null,
    val loopTarget: Double? = null,
    val iobHistory: List<GlucosePoint> = emptyList(),
    val activityHistory: List<GlucosePoint> = emptyList(),
    val cobHistory: List<GlucosePoint> = emptyList(),
    val tempBasal: Stamped? = null,
    val enactedTemp: Stamped? = null,
    val enactedTempMinutes: Long? = null,
    val suspended: Boolean = false,
    val profileName: String? = null,
    val profileAt: Instant? = null,
    val autosensRatio: Stamped? = null,
    /** `openaps.suggested.variable_sens` when AAPS uploaded it. Not derived. */
    val variableSens: Stamped? = null,
    /** Clock of the devicestatus the pump numbers came from. */
    val deviceAt: Instant? = null,
    val siteChangeAt: Instant? = null,
    val sensorAt: Instant? = null,
    val sensorCaption: String? = null,
    val reservoirText: String? = null,
    val reservoirAt: Instant? = null,
    val insulinChangeAt: Instant? = null,
    val loopAt: Instant? = null,
    val offline: List<OfflineInterval> = emptyList(),
    val carbs: List<ChartCarb> = emptyList(),
    val boluses: List<ChartBolus> = emptyList(),
    val basals: List<BasalSpan> = emptyList(),
    val forecast: Forecast? = null,
    val notes: List<String> = emptyList(),
    /** Treatments body the IOB chip hands to the glasses proof. Not a dose. */
    val treatmentsRaw: String? = null,
)
