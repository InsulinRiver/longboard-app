package io.insulinriver.cairn.test.aapsdirect

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.Locale

/**
 * Pure parse of the three xDrip-sync broadcasts stock AndroidAPS already emits.
 * Invalid rows are dropped. Nothing here is sent anywhere.
 */
object AapsBroadcastParser {
    const val ACTION_FOOD = "info.nightscout.client.NEW_FOOD"
    const val ACTION_SGV = "info.nightscout.client.NEW_SGV"
    const val ACTION_DEVICE = "info.nightscout.client.NEW_DEVICESTATUS"

    /**
     * AAPS Config Builder → External Companion Apps.
     * `Intents.AAPS_BROADCAST` in core/interfaces/.../receivers/Intents.kt.
     * The payload is plain extras, not a JSON string. Display only.
     */
    const val ACTION_STATUS = "info.nightscout.androidaps.status"

    const val EXTRA_FOOD = "treatments"
    const val EXTRA_SGV = "sgvs"
    const val EXTRA_DEVICE = "devicestatus"

    private const val GLUCOSE_MAX = 1000.0
    private const val CARB_MAX = 1000.0
    private const val INSULIN_MAX = 100.0
    const val MAX_ROWS = 500
    const val FUTURE_SKEW_MS = 2L * 60L * 1000L

    data class Sgv(val mgDl: Double, val at: Instant, val direction: String?, val delta: Double?)
    data class Carb(val grams: Double, val at: Instant)
    data class Bolus(val units: Double, val at: Instant)
    data class Food(val carbs: List<Carb>, val boluses: List<Bolus>, val keptJson: String)
    data class Device(val iob: Double?, val cob: Double?, val at: Instant?)

    /**
     * Display-only companion numbers. Never a dose, a target, or a calculation input.
     * `clearCob` is AAPS `cob == -1` (displayCob was null). Overview `high`/`low` are
     * range marks, not the loop target, so Target stays unset.
     */
    data class Companion(
        val glucose: Sgv? = null,
        val iob: Double? = null,
        val cob: Double? = null,
        val clearCob: Boolean = false,
        val reservoirText: String? = null,
        val profileName: String? = null,
    ) {
        fun hasAnything(): Boolean =
            glucose != null || iob != null || cob != null || clearCob || reservoirText != null || profileName != null
    }

    /**
     * xDrip-sync rows from AAPS `GV.toXdripJson()` in
     * plugins/sync/src/androidMain/kotlin/app/aaps/plugins/sync/xdrip/extensions/GlucoseValueExtension.kt:
     * device, mills, isValid, mgdl, direction. `direction` is `TrendArrow.text`
     * (core/data/.../model/TrendArrow.kt): Flat, FortyFiveUp, SingleUp, DoubleUp, TripleUp,
     * FortyFiveDown, SingleDown, DoubleDown, TripleDown, NONE.
     * Older Nightscout words (NOT COMPUTABLE, RATE OUT OF RANGE) stay unknown.
     * A row that still uses sgv/date is kept. `mills` is accepted beside `date` in [instant].
     */
    fun parseSgv(json: String?, now: Instant? = null): List<Sgv> {
        val rows = arrayOf(json) ?: return emptyList()
        if (rows.length() > MAX_ROWS) return emptyList()
        val out = ArrayList<Sgv>()
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            if (!isValid(row)) continue
            val mg = number(row, "sgv") ?: number(row, "mgdl") ?: continue
            if (mg <= 0.0 || mg > GLUCOSE_MAX) continue
            val at = instant(row) ?: continue
            if (now != null && at.toEpochMilli() > now.toEpochMilli() + FUTURE_SKEW_MS) continue
            val delta = number(row, "delta")?.takeIf { it.isFinite() && kotlin.math.abs(it) <= GLUCOSE_MAX }
            val direction = row.optString("direction", "").trim().ifEmpty { null }
            out += Sgv(mg, at, direction, delta)
        }
        return out
    }

    fun parseFood(json: String?, now: Instant? = null): Food {
        val rows = arrayOf(json) ?: return Food(emptyList(), emptyList(), "[]")
        if (rows.length() > MAX_ROWS) return Food(emptyList(), emptyList(), "[]")
        val carbs = ArrayList<Carb>()
        val boluses = ArrayList<Bolus>()
        val kept = JSONArray()
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            if (!isValid(row)) continue
            val at = instant(row) ?: continue
            if (now != null && at.toEpochMilli() > now.toEpochMilli() + FUTURE_SKEW_MS) continue
            val grams = number(row, "carbs")
            val insulin = number(row, "insulin")
            var used = false
            if (grams != null && grams > 0.0 && grams <= CARB_MAX) {
                carbs += Carb(grams, at)
                used = true
            }
            if (insulin != null && insulin > 0.0 && insulin <= INSULIN_MAX) {
                boluses += Bolus(insulin, at)
                used = true
            }
            if (used) kept.put(row)
        }
        return Food(carbs, boluses, kept.toString())
    }

    fun parseDevice(json: String?, now: Instant? = null): Device? {
        val rows = arrayOf(json) ?: return null
        if (rows.length() > MAX_ROWS) return null
        var best: Device? = null
        var bestAt = Long.MIN_VALUE
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            if (!isValid(row)) continue
            val at = instant(row)
            if (now != null && at != null && at.toEpochMilli() > now.toEpochMilli() + FUTURE_SKEW_MS) continue
            val iob = iobOf(row)?.takeIf { kotlin.math.abs(it) <= INSULIN_MAX }
            val cob = cobOf(row)?.takeIf { it >= 0.0 && it <= CARB_MAX }
            if (iob == null && cob == null) continue
            val stamp = at?.toEpochMilli() ?: Long.MIN_VALUE
            if (best == null || stamp >= bestAt) {
                best = Device(iob, cob, at)
                bestAt = stamp
            }
        }
        return best
    }

    /** True only when the row explicitly says it is not valid. A missing flag stays. */
    fun isValid(row: JSONObject): Boolean {
        if (!row.has("isValid") || row.isNull("isValid")) return true
        return when (val raw = row.opt("isValid")) {
            is Boolean -> raw
            is String -> !raw.equals("false", ignoreCase = true)
            is Number -> raw.toInt() != 0
            else -> true
        }
    }

    private fun iobOf(row: JSONObject): Double? {
        val openaps = row.optJSONObject("openaps")
        val nested = openaps?.optJSONObject("iob")
        if (nested != null) return number(nested, "iob")
        val loop = row.optJSONObject("loop")?.optJSONObject("iob")
        if (loop != null) return number(loop, "iob")
        return number(row, "iob")
    }

    private fun cobOf(row: JSONObject): Double? {
        val suggested = row.optJSONObject("openaps")?.optJSONObject("suggested")
        if (suggested != null) {
            number(suggested, "COB")?.let { return it }
            number(suggested, "cob")?.let { return it }
        }
        val nested = row.optJSONObject("openaps")?.optJSONObject("iob")
        if (nested != null) number(nested, "cob")?.let { return it }
        return number(row, "cob")
    }

    private fun arrayOf(json: String?): JSONArray? {
        val text = json?.trim().orEmpty()
        if (text.isEmpty() || text == "null") return null
        return try {
            when {
                text.startsWith("[") -> JSONArray(text)
                text.startsWith("{") -> {
                    val obj = JSONObject(text)
                    obj.optJSONArray("treatments")
                        ?: obj.optJSONArray("sgvs")
                        ?: obj.optJSONArray("devicestatus")
                        ?: JSONArray().put(obj)
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun number(row: JSONObject, key: String): Double? {
        if (!row.has(key) || row.isNull(key)) return null
        val value = when (val raw = row.opt(key)) {
            is Number -> raw.toDouble()
            is String -> raw.trim().toDoubleOrNull()
            else -> null
        } ?: return null
        return value.takeIf { it.isFinite() }
    }

    private fun instant(row: JSONObject): Instant? {
        number(row, "date")?.let { return millis(it) }
        number(row, "mills")?.let { return millis(it) }
        val created = row.optString("created_at", "").trim()
        if (created.isEmpty()) return null
        parseInstant(created)?.let { return it }
        val zoned = created.replace(Regex("([+-]\\d{2})(\\d{2})$"), "$1:$2")
        return parseInstant(zoned)
    }

    private fun millis(value: Double): Instant? {
        if (value < 1_000_000_000_000.0 || value > 4_000_000_000_000.0) return null
        return Instant.ofEpochMilli(value.toLong())
    }

    private fun parseInstant(text: String): Instant? = try {
        Instant.parse(text)
    } catch (_: Exception) {
        null
    }

    /**
     * Bounds for the companion extras. Out-of-range numbers are dropped, not clamped.
     * A cob of -1 clears COB (`displayCob` was null in TizenPlugin.iobCob). A missing cob is left alone.
     */
    fun companionFromNumbers(
        glucoseMgDl: Double? = null,
        glucoseAtMillis: Long? = null,
        slopeArrow: String? = null,
        deltaMgDl: Double? = null,
        receivedAtMillis: Long? = null,
        iob: Double? = null,
        cob: Double? = null,
        reservoirUnits: Double? = null,
        profile: String? = null,
    ): Companion {
        val glucose = companionGlucose(glucoseMgDl, glucoseAtMillis, slopeArrow, deltaMgDl, receivedAtMillis)
        val iobOk = iob?.takeIf { it.isFinite() && it in -20.0..50.0 }
        val clearCob = cob != null && cob == -1.0
        val cobOk = cob?.takeIf { it.isFinite() && it in 0.0..500.0 }
        val reservoir = reservoirUnits?.takeIf { it.isFinite() && it in 0.0..400.0 }?.let { reservoirLabel(it) }
        return Companion(
            glucose = glucose,
            iob = iobOk,
            cob = cobOk,
            clearCob = clearCob,
            reservoirText = reservoir,
            profileName = profileLabel(profile),
        )
    }

    /** A stamp further ahead than this is dropped so it cannot become the newest reading. */
    const val FUTURE_STAMP_MS = 5L * 60L * 1000L

    fun stampAccepted(atMillis: Long, receivedAtMillis: Long): Boolean =
        atMillis <= receivedAtMillis + FUTURE_STAMP_MS

    private fun companionGlucose(
        mgDl: Double?,
        atMillis: Long?,
        slope: String?,
        delta: Double?,
        receivedAtMillis: Long?,
    ): Sgv? {
        if (mgDl == null || atMillis == null) return null
        if (!mgDl.isFinite() || mgDl !in 20.0..600.0) return null
        if (atMillis < 1_000_000_000_000L || atMillis > 4_000_000_000_000L) return null
        if (receivedAtMillis != null && atMillis > receivedAtMillis + FUTURE_STAMP_MS) return null
        val keptDelta = delta?.takeIf { it.isFinite() && kotlin.math.abs(it) <= 600.0 }
        val direction = slope?.trim()?.take(40)?.ifEmpty { null }
        return Sgv(mgDl, Instant.ofEpochMilli(atMillis), direction, keptDelta)
    }

    private fun reservoirLabel(units: Double): String {
        val tenths = kotlin.math.round(units * 10.0) / 10.0
        val text = if (tenths % 1.0 == 0.0) tenths.toInt().toString() else String.format(Locale.US, "%.1f", tenths)
        return "$text U"
    }

    private fun profileLabel(raw: String?): String? {
        val text = raw?.trim()?.lineSequence()?.firstOrNull()?.trim().orEmpty()
        if (text.isEmpty() || text.length > 80) return null
        if (text.any { it.isISOControl() }) return null
        return text
    }

    fun trendName(direction: String?): String? = when (direction?.trim()?.lowercase(Locale.US)) {
        "tripleup", "triple up" -> "DoubleUp"
        "doubleup", "double up" -> "DoubleUp"
        "singleup", "single up" -> "SingleUp"
        "fortyfiveup", "forty five up", "45up" -> "FortyFiveUp"
        "flat" -> "Flat"
        "fortyfivedown", "forty five down", "45down" -> "FortyFiveDown"
        "singledown", "single down" -> "SingleDown"
        "doubledown", "double down" -> "DoubleDown"
        "tripledown", "triple down" -> "DoubleDown"
        "none", "not computable", "rate out of range" -> "Unknown"
        null, "" -> null
        else -> null
    }
}
