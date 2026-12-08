package io.insulinriver.cairn.test.glasses

import io.insulinriver.cairn.test.model.FUTURE_SKEW
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant

object GlassesEngine {
    private const val STALE_MS = 15L * 60L * 1000L
    private const val HOUR_MS = 60L * 60L * 1000L
    private const val IOB_STALE_MS = 10L * 60L * 1000L
    private const val PROOF_MS = 5L * 60L * 1000L
    private const val PAGE = 200
    private const val HIGH_CODE = 401.0
    private const val LOW_CODE = 39.0

    private val bolusEvents = setOf(
        GlassesStrings.EV_CORRECTION,
        GlassesStrings.EV_MEAL,
        GlassesStrings.EV_SNACK,
        GlassesStrings.EV_WIZARD,
        GlassesStrings.EV_COMBO,
        GlassesStrings.EV_BOLUS,
        GlassesStrings.EV_SMB,
    )

    fun card(
        entries: String?,
        device: String?,
        treatments: String?,
        nowMillis: Long,
        unitIsMgdl: Boolean,
        rangeLow: Double,
        rangeHigh: Double,
        tieDyeEnabled: Boolean,
    ): GlassesCard {
        if (entries == null || device == null || treatments == null) return offline()
        val history = readEntries(entries)
        val latest = history.maxByOrNull { it.at }
        val iob = readIob(device)
        val glucose = glucosePart(latest, nowMillis, unitIsMgdl, rangeLow, rangeHigh, tieDyeEnabled)
        val iobPart = iobPart(iob, treatments, nowMillis)
        val spoken = when {
            glucose.kind == Kind.OFFLINE -> GlassesStrings.CANT_REACH
            else -> join(glucose.spoken, iobPart.spoken)
        }
        val graph = if (glucose.showGraph) {
            val times = LongArray(history.size) { history[it].at }
            val values = DoubleArray(history.size) { history[it].mgdl }
            val pins = IntArray(history.size) { history[it].pin }
            GlassesGraphMath.model(times, values, pins, nowMillis, !unitIsMgdl)
        } else {
            null
        }
        return GlassesCard(spoken, glucose.hud, iobPart.hud, glucose.color, RangeColor.NEUTRAL, graph)
    }

    private fun offline() = GlassesCard(
        GlassesStrings.CANT_REACH,
        GlassesStrings.CANT_REACH,
        GlassesStrings.EMPTY,
        RangeColor.NEUTRAL,
        RangeColor.NEUTRAL,
        null,
    )

    private fun glucosePart(
        latest: Point?,
        nowMillis: Long,
        unitIsMgdl: Boolean,
        rangeLow: Double,
        rangeHigh: Double,
        tieDyeEnabled: Boolean,
    ): GlucosePart {
        if (latest == null || latest.limit == Limit.UNKNOWN) return cantRead()
        if (latest.at - nowMillis > FUTURE_SKEW.toMillis()) return cantRead()
        val ageMs = kotlin.math.abs(nowMillis - latest.at)
        val ages = ageWords(ageMs / 1000L)
        if (ageMs >= STALE_MS) {
            val phrase = if (ageMs >= HOUR_MS) GlassesStrings.OVER_AN_HOUR else ages.spoken
            val hud = GlassesStrings.NO_RECENT + phrase + GlassesStrings.PERIOD
            return GlucosePart(Kind.STALE, hud, hud, RangeColor.NEUTRAL, false)
        }
        if (latest.limit == Limit.HIGH) {
            val hud = GlassesStrings.READS_HIGH + ages.spoken
            return GlucosePart(Kind.LIMIT, hud, hud, RangeColor.AMBER, true)
        }
        if (latest.limit == Limit.LOW) {
            val hud = GlassesStrings.READS_LOW + ages.spoken
            return GlucosePart(Kind.LIMIT, hud, hud, RangeColor.ROSE, true)
        }
        if (latest.limit == Limit.UNKNOWN) return cantRead()
        val shown = display(latest.mgdl, unitIsMgdl)
        val color = colorOf(shown, unitIsMgdl, rangeLow, rangeHigh, latest.trend, tieDyeEnabled)
        val word = latest.trend?.let { trendWord(it) }
        val hudRest = if (word == null) ages.hud else word + GlassesStrings.COMMA_SPACE + ages.hud
        val spokenRest = if (word == null) ages.spoken else word + GlassesStrings.COMMA_SPACE + ages.spoken
        val unit = if (unitIsMgdl) GlassesStrings.MGDL else GlassesStrings.MMOL
        val hud = shown.text + GlassesStrings.SPACE + unit + GlassesStrings.COMMA_SPACE + hudRest
        val spoken = GlassesStrings.GLUCOSE + shown.text + GlassesStrings.COMMA_SPACE + spokenRest + GlassesStrings.PERIOD
        return GlucosePart(Kind.NUMBER, spoken, hud, color, true)
    }

    private fun cantRead() = GlucosePart(
        Kind.UNREAD,
        GlassesStrings.CANT_READ,
        GlassesStrings.CANT_READ,
        RangeColor.NEUTRAL,
        false,
    )

    private fun iobPart(iob: Iob?, treatments: String, nowMillis: Long): Line {
        return when (val gate = gateIob(iob?.units, iob?.at, treatments, nowMillis)) {
            IobGate.Unconfirmed -> Line(GlassesStrings.CANT_CONFIRM, GlassesStrings.CANT_CONFIRM)
            IobGate.Updating -> Line(GlassesStrings.IOB_UPDATING, GlassesStrings.IOB_UPDATING)
            is IobGate.Shown -> numberLine(gate.units, gate.ageSeconds)
        }
    }

    /**
     * The one IOB fail-closed decision. The glasses HUD and the phone chip both call this.
     * A null treatments body, a parse failure, an IOB 10 minutes old or older, or a page
     * that does not reach 5 minutes before the stamp cannot be confirmed. A bolus newer
     * than the stamp is still settling.
     */
    fun gateIob(units: Double?, atMillis: Long?, treatments: String?, nowMillis: Long): IobGate {
        if (units == null || atMillis == null || treatments == null) return IobGate.Unconfirmed
        if (atMillis - nowMillis > FUTURE_SKEW.toMillis()) return IobGate.Unconfirmed
        val ageMs = nowMillis - atMillis
        if (ageMs >= IOB_STALE_MS) return IobGate.Unconfirmed
        val rows = readRows(treatments) ?: return IobGate.Unconfirmed
        if (!proof(rows, atMillis)) return IobGate.Unconfirmed
        if (rows.any { it.bolus && it.at > atMillis }) return IobGate.Updating
        return IobGate.Shown(units, ageMs / 1000L)
    }

    private fun numberLine(units: Double, ageSeconds: Long): Line {
        val ages = ageWords(ageSeconds)
        val digits = formatIob(units)
        val body = if (digits.negative) GlassesStrings.MINUS_WORD + digits.text else digits.text
        val hudBody = (if (digits.negative) GlassesStrings.MINUS else GlassesStrings.EMPTY) + digits.text
        val spoken = GlassesStrings.IOB + body + GlassesStrings.UNITS + GlassesStrings.COMMA_SPACE + ages.spoken + GlassesStrings.PERIOD
        val hud = GlassesStrings.IOB + hudBody + GlassesStrings.U + GlassesStrings.COMMA_SPACE + ages.hud
        return Line(spoken, hud)
    }

    private fun proof(rows: List<Row>, iobAt: Long): Boolean {
        if (rows.size < PAGE) return true
        val oldest = rows.minOfOrNull { it.at } ?: return false
        return oldest <= iobAt - PROOF_MS
    }

    /** Same range and tie-dye gate the HUD uses, for a number already rounded for display. */
    fun colorForDisplayed(number: BigDecimal, unitIsMgdl: Boolean, trend: NsTrend?): RangeColor {
        val low = if (unitIsMgdl) 70.0 else 3.9
        val high = if (unitIsMgdl) 180.0 else 10.0
        return colorOf(Shown(number, number.toPlainString()), unitIsMgdl, low, high, trend, TieDyeConfig.TIEDYE_ENABLED)
    }

    private fun colorOf(
        shown: Shown,
        unitIsMgdl: Boolean,
        rangeLow: Double,
        rangeHigh: Double,
        trend: NsTrend?,
        tieDyeEnabled: Boolean,
    ): RangeColor {
        val low = BigDecimal(rangeLow.toString())
        val high = BigDecimal(rangeHigh.toString())
        val value = shown.number
        if (value < low) return RangeColor.ROSE
        if (value > high) return RangeColor.AMBER
        if (tieDyeEnabled && trend != null && trend in TieDyeConfig.TIEDYE_TRENDS && inBand(value, unitIsMgdl)) {
            return RangeColor.TIE_DYE
        }
        return RangeColor.GREEN
    }

    private fun inBand(value: BigDecimal, unitIsMgdl: Boolean): Boolean {
        val low = if (unitIsMgdl) BigDecimal.valueOf(TieDyeConfig.TIEDYE_MIN_MGDL.toLong()) else BigDecimal(TieDyeConfig.TIEDYE_MIN_MMOL.toString())
        val high = if (unitIsMgdl) BigDecimal.valueOf(TieDyeConfig.TIEDYE_MAX_MGDL.toLong()) else BigDecimal(TieDyeConfig.TIEDYE_MAX_MMOL.toString())
        return value >= low && value <= high
    }

    private fun display(mgdl: Double, unitIsMgdl: Boolean): Shown {
        val whole = BigDecimal(mgdl.toString()).setScale(0, RoundingMode.HALF_UP)
        val number = if (unitIsMgdl) whole else whole.divide(BigDecimal.valueOf(18L), 1, RoundingMode.HALF_UP)
        return Shown(number, number.toPlainString())
    }

    private fun formatIob(value: Double): Signed {
        val raw = BigDecimal(value.toString())
        val tenth = BigDecimal.valueOf(1, 1)
        val places = if (raw.abs() < tenth) 2 else 1
        val scaled = raw.setScale(places, RoundingMode.HALF_UP)
        if (scaled.compareTo(BigDecimal.ZERO) == 0) return Signed(GlassesStrings.ZERO, false)
        return Signed(scaled.abs().setScale(places).toPlainString(), scaled.signum() < 0)
    }

    private fun ageWords(seconds: Long): Ages {
        if (seconds < 60L) return Ages(GlassesStrings.UNDER_A_MINUTE, GlassesStrings.UNDER_A_MINUTE)
        val minutes = seconds / 60L
        if (minutes >= 60L) return Ages(GlassesStrings.OVER_AN_HOUR, GlassesStrings.OVER_AN_HOUR)
        if (minutes == 1L) return Ages(GlassesStrings.ONE + GlassesStrings.MINUTE_AGO, GlassesStrings.ONE + GlassesStrings.MIN_AGO)
        val n = minutes.toString()
        return Ages(n + GlassesStrings.MINUTES_AGO, n + GlassesStrings.MIN_AGO)
    }

    private fun trendWord(trend: NsTrend): String = when (trend) {
        NsTrend.DOUBLE_UP -> GlassesStrings.RISING_FAST
        NsTrend.SINGLE_UP -> GlassesStrings.RISING
        NsTrend.FORTY_FIVE_UP -> GlassesStrings.RISING_SLOWLY
        NsTrend.FLAT -> GlassesStrings.STEADY
        NsTrend.FORTY_FIVE_DOWN -> GlassesStrings.FALLING_SLOWLY
        NsTrend.SINGLE_DOWN -> GlassesStrings.FALLING
        NsTrend.DOUBLE_DOWN -> GlassesStrings.FALLING_FAST
    }

    private fun join(glucose: String, iob: String): String {
        if (glucose.endsWith(GlassesStrings.PERIOD)) return glucose + GlassesStrings.SPACE + iob
        return glucose + GlassesStrings.PERIOD_SPACE + iob
    }

    private fun readEntries(body: String): List<Point> {
        val rows = arrayOf(body) ?: return emptyList()
        val out = ArrayList<Point>()
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val type = text(row, GlassesStrings.KEY_TYPE)
            if (type != null && type != GlassesStrings.TYPE_SGV) continue
            val at = instantOf(row) ?: continue
            val raw = row.opt(GlassesStrings.KEY_SGV)
            val point = when (raw) {
                is String -> when {
                    raw.equals(GlassesStrings.SENSOR_HIGH, true) -> Point(at, HIGH_CODE, 1, null, Limit.HIGH)
                    raw.equals(GlassesStrings.SENSOR_LOW, true) -> Point(at, LOW_CODE, 2, null, Limit.LOW)
                    else -> Point(at, 0.0, 0, null, Limit.UNKNOWN)
                }
                is Number -> {
                    val mg = raw.toDouble()
                    if (!mg.isFinite()) continue
                    when (mg) {
                        HIGH_CODE -> Point(at, mg, 1, trendOf(row), Limit.HIGH)
                        LOW_CODE -> Point(at, mg, 2, trendOf(row), Limit.LOW)
                        else -> {
                            if (mg <= 0.0) continue
                            Point(at, mg, 0, trendOf(row), null)
                        }
                    }
                }
                else -> continue
            }
            out += point
        }
        return out
    }

    private fun readIob(body: String): Iob? {
        val rows = arrayOf(body) ?: return null
        var best: Iob? = null
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val openaps = row.optJSONObject(GlassesStrings.KEY_OPENAPS) ?: continue
            if (!openaps.has(GlassesStrings.KEY_IOB) || openaps.isNull(GlassesStrings.KEY_IOB)) continue
            val raw = openaps.get(GlassesStrings.KEY_IOB)
            val obj = when (raw) {
                is JSONObject -> raw
                is JSONArray -> if (raw.length() == 0) continue else raw.optJSONObject(0) ?: continue
                else -> continue
            }
            val value = number(obj, GlassesStrings.KEY_IOB) ?: continue
            val at = instantOf(obj) ?: instantOf(row) ?: continue
            if (best == null || at > best.at) best = Iob(value, at)
        }
        return best
    }

    private fun readRows(body: String): List<Row>? {
        val rows = arrayOf(body) ?: return null
        val out = ArrayList<Row>()
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val at = instantOf(row) ?: continue
            val event = text(row, GlassesStrings.KEY_EVENT)
            out += Row(at, event != null && event in bolusEvents)
        }
        return out
    }

    private fun trendOf(row: JSONObject): NsTrend? = when (text(row, GlassesStrings.KEY_DIRECTION)) {
        GlassesStrings.DIR_DOUBLE_UP -> NsTrend.DOUBLE_UP
        GlassesStrings.DIR_SINGLE_UP -> NsTrend.SINGLE_UP
        GlassesStrings.DIR_FORTY_FIVE_UP -> NsTrend.FORTY_FIVE_UP
        GlassesStrings.DIR_FLAT -> NsTrend.FLAT
        GlassesStrings.DIR_FORTY_FIVE_DOWN -> NsTrend.FORTY_FIVE_DOWN
        GlassesStrings.DIR_SINGLE_DOWN -> NsTrend.SINGLE_DOWN
        GlassesStrings.DIR_DOUBLE_DOWN -> NsTrend.DOUBLE_DOWN
        else -> null
    }

    private fun arrayOf(body: String): JSONArray? = try {
        val trimmed = body.trim()
        if (!trimmed.startsWith(GlassesStrings.ARRAY_OPEN)) null else JSONArray(trimmed)
    } catch (_: Exception) {
        null
    }

    private fun instantOf(obj: JSONObject): Long? {
        number(obj, GlassesStrings.KEY_DATE)?.let { millis ->
            val ms = millis.toLong()
            if (ms > 1_000_000_000_000L) return ms
        }
        number(obj, GlassesStrings.KEY_MILLS)?.let { millis ->
            val ms = millis.toLong()
            if (ms > 1_000_000_000_000L) return ms
        }
        iso(text(obj, GlassesStrings.KEY_TIME))?.let { return it }
        iso(text(obj, GlassesStrings.KEY_TIMESTAMP))?.let { return it }
        iso(text(obj, GlassesStrings.KEY_CREATED))?.let { return it }
        iso(text(obj, GlassesStrings.KEY_DATE_STRING))?.let { return it }
        return null
    }

    private fun iso(text: String?): Long? {
        if (text.isNullOrEmpty()) return null
        return try {
            Instant.parse(text).toEpochMilli()
        } catch (_: Exception) {
            null
        }
    }

    private fun text(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val value = obj.get(key)
        return value as? String
    }

    private fun number(obj: JSONObject, key: String): Double? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val value = obj.get(key)
        return (value as? Number)?.toDouble()?.takeIf { it.isFinite() }
    }

    private data class Point(val at: Long, val mgdl: Double, val pin: Int, val trend: NsTrend?, val limit: Limit?)
    private data class Iob(val units: Double, val at: Long)
    private data class Row(val at: Long, val bolus: Boolean)
    private data class Ages(val spoken: String, val hud: String)
    private data class Shown(val number: BigDecimal, val text: String)
    private data class Signed(val text: String, val negative: Boolean)
    private data class Line(val spoken: String, val hud: String)

    sealed class IobGate {
        data object Unconfirmed : IobGate()
        data object Updating : IobGate()
        data class Shown(val units: Double, val ageSeconds: Long) : IobGate()
    }
    private data class GlucosePart(val kind: Kind, val spoken: String, val hud: String, val color: RangeColor, val showGraph: Boolean)
    private enum class Kind { NUMBER, LIMIT, STALE, UNREAD, OFFLINE }
    private enum class Limit { HIGH, LOW, UNKNOWN }
}
