package io.insulinriver.cairn.test.model

import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import kotlin.math.abs

/**
 * Turns Nightscout JSON into a [Snapshot].
 * A field that is missing, a string where a number belongs, or a timestamp
 * with no time zone is left out. Values are not coerced and not invented.
 *
 * Display sanity caps (not clinical limits) drop impossible numbers instead
 * of clamping them: glucose above 1500, a carb mark above 500 g, a bolus
 * mark above 200 U, a temp basal above 30 U/h.
 */

private const val GLUCOSE_MAX = 1500.0
private const val CARB_MARK_MAX = 500.0
private const val BOLUS_MARK_MAX = 200.0
private const val BASAL_RATE_MAX = 30.0
private const val OFFLINE_MINUTES_MAX = 48L * 60L
private const val FORECAST_STEPS_MAX = 60

private val BOLUS_EVENTS = setOf(
    "Correction Bolus",
    "Meal Bolus",
    "Snack Bolus",
    "Bolus Wizard",
    "Combo Bolus",
    "Bolus",
)

private val TEMP_EVENTS = setOf("Temp Basal", "Temp Basal Start")

private val DIRECTION = mapOf(
    "DoubleUp" to Trend.DoubleUp,
    "SingleUp" to Trend.SingleUp,
    "FortyFiveUp" to Trend.FortyFiveUp,
    "Flat" to Trend.Flat,
    "FortyFiveDown" to Trend.FortyFiveDown,
    "SingleDown" to Trend.SingleDown,
    "DoubleDown" to Trend.DoubleDown,
    "NONE" to Trend.Unknown,
    "NOT COMPUTABLE" to Trend.Unknown,
    "RATE OUT OF RANGE" to Trend.Unknown,
)

/** Dexcom / Nightscout trend codes. 8 and 9 mean no arrow. */
private val TREND_CODE = mapOf(
    1 to Trend.DoubleUp,
    2 to Trend.SingleUp,
    3 to Trend.FortyFiveUp,
    4 to Trend.Flat,
    5 to Trend.FortyFiveDown,
    6 to Trend.SingleDown,
    7 to Trend.DoubleDown,
    8 to Trend.Unknown,
    9 to Trend.Unknown,
)

data class Fixture(val label: String, val now: Instant, val snapshot: Snapshot)

fun parseFixture(json: String): Fixture {
    val obj = JSONObject(json)
    val label = obj.str("label") ?: throw IllegalArgumentException("fixture has no label")
    if (!label.contains("EXAMPLE")) {
        throw IllegalArgumentException("fixture is not labeled as example data")
    }
    val now = parseIso(obj.str("now")) ?: throw IllegalArgumentException("fixture now has no time zone")
    val status = obj.opt("status")?.let { (it as? JSONObject)?.toString() }
    val entries = obj.opt("entries")?.toString()
    val device = obj.opt("devicestatus")?.toString()
    val treatments = obj.opt("treatments")?.toString()
    return Fixture(label, now, parseBodies(status, entries, device, treatments))
}

fun parseBodies(status: String?, entries: String?, device: String?, treatments: String?): Snapshot {
    val notes = mutableListOf<String>()
    val (units, thresholds) = parseStatus(status, notes)
    val points = parseEntries(entries, notes)
    val latest = points.maxByOrNull { it.at }
    val deviceSnap = parseDevice(device, notes)
    val treat = parseTreatments(treatments, notes)
    val glucose = latest?.let { Stamped(it.value, it.at) }
    return Snapshot(
        units = units,
        thresholds = thresholds,
        glucose = glucose,
        trend = latest?.trend ?: Trend.Unknown,
        reportedDelta = latest?.delta,
        history = points.map { GlucosePoint(it.at, it.value) },
        iob = deviceSnap.iob,
        cob = deviceSnap.cob,
        carbsReq = deviceSnap.carbsReq,
        loopTarget = deviceSnap.loopTarget,
        iobHistory = deviceSnap.iobHistory,
        activityHistory = deviceSnap.activityHistory,
        cobHistory = deviceSnap.cobHistory,
        tempBasal = deviceSnap.tempBasal,
        enactedTemp = deviceSnap.enactedTemp,
        enactedTempMinutes = deviceSnap.enactedTempMinutes,
        suspended = deviceSnap.suspended,
        profileName = deviceSnap.profileName,
        profileAt = deviceSnap.profileAt,
        autosensRatio = deviceSnap.autosens,
        variableSens = deviceSnap.variableSens,
        deviceAt = deviceSnap.deviceAt,
        siteChangeAt = treat.siteAt,
        sensorAt = treat.sensorAt,
        sensorCaption = treat.sensorCaption,
        reservoirText = deviceSnap.reservoirText,
        reservoirAt = deviceSnap.reservoirAt,
        insulinChangeAt = treat.insulinAt,
        loopAt = deviceSnap.loopAt,
        offline = treat.offline,
        carbs = treat.carbs,
        boluses = treat.boluses,
        basals = treat.basals,
        forecast = deviceSnap.forecast,
        notes = notes,
        treatmentsRaw = treatments,
    )
}

private data class ParsedPoint(
    val at: Instant,
    val value: Double,
    val trend: Trend,
    val delta: Double?,
)

private data class DeviceParts(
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
    val autosens: Stamped? = null,
    val variableSens: Stamped? = null,
    val deviceAt: Instant? = null,
    /** True when [iob] came from `openaps.iob`, the total AAPS uploads for the overview. */
    val iobUploaded: Boolean = false,
    val activity: GlucosePoint? = null,
    val reservoirText: String? = null,
    val reservoirAt: Instant? = null,
    val loopAt: Instant? = null,
    val forecast: Forecast? = null,
)

private data class TreatmentParts(
    val siteAt: Instant? = null,
    val sensorAt: Instant? = null,
    val sensorCaption: String? = null,
    val insulinAt: Instant? = null,
    val offline: List<OfflineInterval> = emptyList(),
    val carbs: List<ChartCarb> = emptyList(),
    val boluses: List<ChartBolus> = emptyList(),
    val basals: List<BasalSpan> = emptyList(),
)

private fun parseStatus(body: String?, notes: MutableList<String>): Pair<String?, Thresholds?> {
    if (body == null) return null to null
    val obj = jsonObject(body)
    if (obj == null) {
        notes += "Settings weren't readable."
        return null to null
    }
    val settings = obj.optJSONObject("settings")
    val units = settings?.str("units")
    val th = settings?.optJSONObject("thresholds")
    val thresholds = if (th == null) null else {
        val high = th.num("bgHigh")
        val top = th.num("bgTargetTop")
        val bottom = th.num("bgTargetBottom")
        val low = th.num("bgLow")
        if (high != null && top != null && bottom != null && low != null && bottom < top) {
            Thresholds(high, top, bottom, low)
        } else null
    }
    return units to thresholds
}

private fun parseEntries(body: String?, notes: MutableList<String>): List<ParsedPoint> {
    if (body == null) return emptyList()
    val rows = jsonArray(body)
    if (rows == null) {
        notes += "Glucose data wasn't readable."
        return emptyList()
    }
    val out = ArrayList<ParsedPoint>(rows.length())
    for (i in 0 until rows.length()) {
        val row = rows.optJSONObject(i) ?: continue
        val point = parseEntry(row) ?: continue
        out += point
    }
    return out.sortedBy { it.at }.takeLast(500)
}

private fun parseEntry(row: JSONObject): ParsedPoint? {
    val type = row.str("type")
    if (type != null && type != "sgv") return null
    val value = row.num("sgv") ?: return null
    if (value <= 0.0 || value > GLUCOSE_MAX) return null
    val at = epochMillis(row.num("date")) ?: parseIso(row.str("dateString")) ?: return null
    val direction = row.str("direction")
    val trend = when {
        direction != null -> DIRECTION[direction] ?: Trend.Unknown
        else -> {
            val code = row.num("trend")?.toInt()
            if (code != null && row.get("trend") is Number && code.toDouble() == row.num("trend")) {
                TREND_CODE[code] ?: Trend.Unknown
            } else Trend.Unknown
        }
    }
    val delta = row.num("delta")?.takeIf { abs(it) <= 200.0 }
    return ParsedPoint(at, value, trend, delta)
}

private fun parseDevice(body: String?, notes: MutableList<String>): DeviceParts {
    if (body == null) return DeviceParts()
    val rows = jsonArray(body)
    if (rows == null) {
        notes += "Pump status wasn't readable."
        return DeviceParts()
    }
    val ordered = deviceRowsNewestFirst(rows)
    if (ordered.isEmpty()) return DeviceParts()
    val parsed = ordered.map { parseOneDevice(it) }
    val newest = parsed.first()
    // The overview IOB is `openaps.iob` (bolus + basal). A newer suggested/enacted
    // IOB must not replace it. If the newest document is only an uploader ping,
    // keep the newest document that actually carried `openaps.iob`.
    val uploaded = parsed.firstOrNull { it.iobUploaded && it.iob != null }
    val iobSource = uploaded ?: parsed.firstOrNull { it.iob != null } ?: newest
    val iobHistory = ArrayList<GlucosePoint>()
    val activityHistory = ArrayList<GlucosePoint>()
    val cobHistory = ArrayList<GlucosePoint>()
    for (part in parsed.asReversed()) {
        part.iob?.at?.let { iobHistory += GlucosePoint(it, part.iob.value) }
        part.activity?.let { point -> activityHistory += point }
        part.cob?.at?.let { cobHistory += GlucosePoint(it, part.cob.value) }
    }
    return newest.copy(
        iob = iobSource.iob,
        iobUploaded = iobSource.iobUploaded,
        iobHistory = iobHistory.sortedBy { it.at },
        activityHistory = activityHistory.sortedBy { it.at },
        cobHistory = cobHistory.sortedBy { it.at },
        deviceAt = newest.deviceAt,
    )
}

private fun parseOneDevice(chosen: JSONObject): DeviceParts {
    val deviceAt = timeOf(chosen)
    val pump = chosen.optJSONObject("pump")
    val pumpAt = pump?.optJSONObject("status")?.let { parseIso(it.str("timestamp")) } ?: deviceAt
    val extended = pump?.optJSONObject("extended")
    val openaps = chosen.optJSONObject("openaps")
    val suggested = openaps?.optJSONObject("suggested")
    val enacted = openaps?.optJSONObject("enacted")
    val suggestedAt = suggested?.let { timeOf(it) } ?: deviceAt
    val enactedAt = enacted?.let { timeOf(it) } ?: deviceAt
    // AAPS 4 overview IOB is only `openaps.iob.iob`. `suggested.IOB` / `enacted.IOB`
    // are the algorithm's printout and are not shown on the phone.
    val uploadedIob = readUploadedIob(openaps, deviceAt)
    val iob = uploadedIob?.value
    val cob = newer(
        enacted?.num("COB")?.let { Stamped(it, enactedAt) },
        suggested?.num("COB")?.let { Stamped(it, suggestedAt) },
    )
    val autosens = newer(
        enacted?.num("sensitivityRatio")?.let { Stamped(it, enactedAt) },
        suggested?.num("sensitivityRatio")?.let { Stamped(it, suggestedAt) },
    )
    val temp = extended?.num("TempBasalAbsoluteRate")?.let { Stamped(it, pumpAt) }
    val enactedMinutes = enacted?.num("duration")?.toLong()
    val enactedTemp = enacted?.num("rate")?.takeIf { rate ->
        rate >= 0.0 && rate <= BASAL_RATE_MAX && enactedMinutes != null && enactedMinutes > 0
    }?.let { Stamped(it, enactedAt) }
    val suspended = extended != null && extended.has("IsSuspended") && extended.get("IsSuspended") == true
    val profile = extended?.str("ActiveProfile")?.trim()?.takeIf { it.isNotEmpty() && it.length <= 80 }
    val reservoir = pump?.let { reservoirText(it) }
    val loopAt = listOfNotNull(
        suggested?.let { timeOf(it) },
        enacted?.let { timeOf(it) },
    ).maxOrNull()
    val forecast = listOfNotNull(forecastOf(suggested), forecastOf(enacted)).maxByOrNull { it.start }
    val carbsReq = listOfNotNull(
        enacted?.num("carbsReq"),
        enacted?.num("carbsRequired"),
        suggested?.num("carbsReq"),
        suggested?.num("carbsRequired"),
    ).firstOrNull { it >= 0.0 && it <= CARB_MARK_MAX }
    val loopTarget = listOfNotNull(
        enacted?.num("target_bg"),
        suggested?.num("target_bg"),
        singleTarget(enacted),
        singleTarget(suggested),
    ).firstOrNull { it > 0.0 && it <= GLUCOSE_MAX }
    return DeviceParts(
        iob = iob,
        iobUploaded = uploadedIob != null,
        activity = uploadedIob?.activity,
        cob = cob,
        carbsReq = carbsReq,
        loopTarget = loopTarget,
        tempBasal = temp,
        enactedTemp = enactedTemp,
        enactedTempMinutes = if (enactedTemp != null) enactedMinutes else null,
        suspended = suspended,
        profileName = profile,
        profileAt = if (profile != null) pumpAt else null,
        autosens = autosens,
        variableSens = suggested?.num("variable_sens")?.let { Stamped(it, suggestedAt) }
            ?: enacted?.num("variable_sens")?.let { Stamped(it, enactedAt) },
        deviceAt = deviceAt,
        reservoirText = reservoir,
        reservoirAt = if (reservoir != null) pumpAt else null,
        loopAt = loopAt,
        forecast = forecast,
    )
}

/** A loop target only when min and max are the same number. A band is not reduced to a midpoint. */
private fun singleTarget(obj: JSONObject?): Double? {
    if (obj == null) return null
    val min = obj.num("min_bg") ?: return null
    val max = obj.num("max_bg") ?: return null
    return if (min == max) min else null
}

private data class UploadedIob(val value: Stamped, val activity: GlucosePoint?)

/**
 * `openaps.iob` is one object, or an array whose current point is the one nearest
 * the device clock (OpenAPS puts "now" first and later points are predictions).
 * The clock field AAPS writes is `time`, not `timestamp`.
 */
private fun readUploadedIob(openaps: JSONObject?, deviceAt: Instant?): UploadedIob? {
    if (openaps == null || !openaps.has("iob") || openaps.isNull("iob")) return null
    val raw = openaps.get("iob")
    val obj = when (raw) {
        is JSONObject -> raw
        is JSONArray -> currentIobElement(raw, deviceAt) ?: return null
        else -> return null
    }
    val value = obj.num("iob") ?: return null
    val at = iobTime(obj) ?: deviceAt
    val activity = obj.num("activity")?.let { activity ->
        at?.let { GlucosePoint(it, activity) }
    }
    return UploadedIob(Stamped(value, at), activity)
}

private fun currentIobElement(array: JSONArray, deviceAt: Instant?): JSONObject? {
    var best: JSONObject? = null
    var bestDistance = Long.MAX_VALUE
    for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        val at = iobTime(obj)
        if (deviceAt == null || at == null) {
            if (best == null) best = obj
            continue
        }
        if (at.isAfter(deviceAt.plus(FUTURE_SKEW))) continue
        val distance = Duration.between(deviceAt, at).abs().seconds
        if (distance < bestDistance) {
            best = obj
            bestDistance = distance
        }
    }
    return best ?: array.optJSONObject(0)
}

private fun iobTime(obj: JSONObject): Instant? {
    parseIso(obj.str("time"))?.let { return it }
    return timeOf(obj)
}

private fun deviceRowsNewestFirst(rows: JSONArray): List<JSONObject> {
    val stamped = ArrayList<Pair<Instant, JSONObject>>()
    val bare = ArrayList<JSONObject>()
    for (i in 0 until rows.length()) {
        val row = rows.optJSONObject(i) ?: continue
        val at = timeOf(row)
        if (at != null) stamped += at to row else bare += row
    }
    return stamped.sortedByDescending { it.first }.map { it.second } + bare
}

private fun chooseDevice(rows: JSONArray): JSONObject? {
    val stamped = ArrayList<Pair<Instant, JSONObject>>()
    val bare = ArrayList<JSONObject>()
    for (i in 0 until rows.length()) {
        val row = rows.optJSONObject(i) ?: continue
        val at = timeOf(row)
        if (at != null) stamped += at to row else bare += row
    }
    if (stamped.isNotEmpty()) return stamped.maxBy { it.first }.second
    return bare.singleOrNull()
}

/**
 * Omnipod Dash/Eros cannot report a reservoir above 50 U. AAPS 4 stores
 * [OMNIPOD_OVER_50_UNITS] and uploads that integer, while the overview prints "50+".
 * `reservoir_display_override` is the display string when an uploader sends one.
 */
private const val OMNIPOD_OVER_50_UNITS = 75.0

private fun reservoirText(pump: JSONObject): String? {
    val override = pump.str("reservoir_display_override")?.trim()
    if (!override.isNullOrEmpty()) return reservoirDisplay(override)
    if (!pump.has("reservoir") || pump.isNull("reservoir")) return null
    return when (val value = pump.get("reservoir")) {
        is Number -> {
            val n = value.toDouble()
            if (!n.isFinite() || n < 0.0 || n > 500.0) null else reservoirNumber(n)
        }
        is String -> reservoirDisplay(value.trim())
        else -> null
    }
}

private fun reservoirNumber(n: Double): String {
    if (kotlin.math.abs(n - OMNIPOD_OVER_50_UNITS) < 0.51) return "50+ U"
    return formatReservoirNumber(n)
}

private fun reservoirDisplay(text: String): String? {
    if (text.isEmpty() || text.length > 24) return null
    val bare = text.removeSuffix(" U").removeSuffix("U").trim()
    if (bare == "50+" || bare == "50 +") return "50+ U"
    if (bare.matches(Regex("""\d+(\.\d+)?\+"""))) return "$bare U"
    val number = bare.toDoubleOrNull()
    if (number != null && number.isFinite() && number >= 0.0 && number <= 500.0) return reservoirNumber(number)
    return if (text.length <= 16) text else null
}

private fun forecastOf(obj: JSONObject?): Forecast? {
    if (obj == null) return null
    val start = timeOf(obj) ?: return null
    val raw = obj.optJSONObject("predBGs") ?: return null
    val series = ArrayList<NamedSeries>()
    val keys = raw.keys()
    while (keys.hasNext()) {
        val name = keys.next()
        val arr = raw.optJSONArray(name) ?: continue
        val values = ArrayList<Double>()
        for (i in 0 until arr.length()) {
            if (values.size >= FORECAST_STEPS_MAX) break
            val n = arr.opt(i)
            if (n !is Number) break
            val d = n.toDouble()
            if (!d.isFinite()) break
            values += d
        }
        if (values.isNotEmpty()) series += NamedSeries(name, values)
    }
    if (series.isEmpty()) return null
    return Forecast(start, series)
}

private fun parseTreatments(body: String?, notes: MutableList<String>): TreatmentParts {
    if (body == null) return TreatmentParts()
    val rows = jsonArray(body)
    if (rows == null) {
        notes += "Treatments weren't readable."
        return TreatmentParts()
    }
    var site: Instant? = null
    var sensorStart: Instant? = null
    var sensorChange: Instant? = null
    var sensorStop: Instant? = null
    var insulin: Instant? = null
    val offline = ArrayList<OfflineInterval>()
    val carbs = ArrayList<ChartCarb>()
    val boluses = ArrayList<ChartBolus>()
    val basals = ArrayList<BasalSpan>()
    for (i in 0 until rows.length()) {
        val row = rows.optJSONObject(i) ?: continue
        if (row.has("isValid") && row.get("isValid") == false) continue
        val at = timeOf(row) ?: continue
        when (row.str("eventType")) {
            "Site Change" -> if (site == null || at.isAfter(site)) site = at
            "Sensor Start" -> if (sensorStart == null || at.isAfter(sensorStart)) sensorStart = at
            "Sensor Change" -> if (sensorChange == null || at.isAfter(sensorChange)) sensorChange = at
            "Sensor Stop" -> if (sensorStop == null || at.isAfter(sensorStop)) sensorStop = at
            "Insulin Change" -> if (insulin == null || at.isAfter(insulin)) insulin = at
            "OpenAPS Offline" -> {
                val minutes = row.num("duration")?.toLong()
                if (minutes != null && minutes in 1..OFFLINE_MINUTES_MAX) {
                    offline += OfflineInterval(at, at.plus(Duration.ofMinutes(minutes)))
                }
            }
        }
        val event = row.str("eventType")
        val grams = row.num("carbs")
        if (grams != null && grams > 0.0 && grams <= CARB_MARK_MAX) carbs += ChartCarb(at, grams)
        val units = row.num("insulin")
        if (event in BOLUS_EVENTS && units != null && units > 0.0 && units <= BOLUS_MARK_MAX) {
            boluses += ChartBolus(at, units)
        }
        if (event in TEMP_EVENTS) {
            val rate = row.num("absolute") ?: row.num("rate")
            val minutes = row.num("duration")
            if (rate != null && minutes != null && rate >= 0.0 && rate <= BASAL_RATE_MAX &&
                minutes > 0.0 && minutes <= 24.0 * 60.0
            ) {
                basals += BasalSpan(at, at.plus(Duration.ofMinutes(minutes.toLong())), rate)
            }
        }
    }
    val sensorCandidates = listOfNotNull(sensorStart, sensorChange)
    val sensorNewest = sensorCandidates.maxOrNull()
    val sensorAt = if (sensorNewest != null && (sensorStop == null || !sensorStop.isAfter(sensorNewest))) {
        sensorNewest
    } else null
    val sensorCaption = when (sensorAt) {
        null -> null
        sensorStart -> if (sensorChange == null || !sensorChange.isAfter(sensorStart)) "sensor start" else "sensor change"
        else -> "sensor change"
    }
    return TreatmentParts(site, sensorAt, sensorCaption, insulin, offline, carbs, boluses, basals)
}

internal fun newer(a: Stamped?, b: Stamped?): Stamped? {
    if (a == null) return b
    if (b == null) return a
    val tb = b.at
    if (tb != null && (a.at == null || tb.isAfter(a.at))) return b
    return a
}

/**
 * Same order AAPS uses when it reads a treatment back from Nightscout:
 * `date`, then `mills`, then `timestamp`, then `created_at`.
 * `created_at` is sometimes the record time, an hour off the event clock in `mills`.
 */
private fun timeOf(obj: JSONObject): Instant? {
    epochMillis(obj.num("date"))?.let { return it }
    epochMillis(obj.num("mills"))?.let { return it }
    parseIso(obj.str("timestamp"))?.let { return it }
    parseIso(obj.str("created_at"))?.let { return it }
    return null
}

private fun epochMillis(value: Double?): Instant? {
    if (value == null) return null
    val ms = value.toLong()
    if (ms < 1_000_000_000_000L || ms > 100_000_000_000_000L) return null
    return Instant.ofEpochMilli(ms)
}

internal fun parseIso(text: String?): Instant? {
    if (text.isNullOrBlank()) return null
    return try {
        Instant.parse(text)
    } catch (_: Exception) {
        null
    }
}

private fun jsonObject(body: String): JSONObject? = try {
    val trimmed = body.trim()
    if (!trimmed.startsWith("{")) null else JSONObject(trimmed)
} catch (_: Exception) {
    null
}

private fun jsonArray(body: String): JSONArray? = try {
    val trimmed = body.trim()
    when {
        trimmed.startsWith("[") -> JSONArray(trimmed)
        trimmed.startsWith("{") -> JSONArray().put(JSONObject(trimmed))
        else -> null
    }
} catch (_: Exception) {
    null
}

private fun JSONObject.str(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val value = get(key)
    return value as? String
}

private fun JSONObject.num(key: String): Double? {
    if (!has(key) || isNull(key)) return null
    val value = get(key)
    if (value !is Number) return null
    val n = value.toDouble()
    return if (n.isFinite()) n else null
}

private fun formatReservoirNumber(n: Double): String {
    val tenths = kotlin.math.round(n * 10.0) / 10.0
    val text = if (tenths % 1.0 == 0.0) tenths.toInt().toString()
    else String.format(java.util.Locale.US, "%.1f", tenths)
    return "$text U"
}
