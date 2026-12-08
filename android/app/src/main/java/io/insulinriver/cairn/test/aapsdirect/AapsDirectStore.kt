package io.insulinriver.cairn.test.aapsdirect

import android.content.Context
import io.insulinriver.cairn.test.model.ChartBolus
import io.insulinriver.cairn.test.model.ChartCarb
import io.insulinriver.cairn.test.model.GlucosePoint
import io.insulinriver.cairn.test.model.Snapshot
import io.insulinriver.cairn.test.model.Stamped
import io.insulinriver.cairn.test.model.Trend
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.Instant

/**
 * On-phone cache of broadcasts already received. This file never opens a
 * connection and never builds an outgoing intent.
 */
class AapsDirectStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun ingest(action: String?, json: String?, receivedAtMillis: Long = System.currentTimeMillis()) {
        if (json.isNullOrBlank()) return
        val cache = load()
        val now = Instant.ofEpochMilli(receivedAtMillis)
        val foodParsed = if (action == AapsBroadcastParser.ACTION_FOOD) AapsBroadcastParser.parseFood(json, now) else null
        val next = when (action) {
            AapsBroadcastParser.ACTION_SGV -> cache.withSgv(AapsBroadcastParser.parseSgv(json, now), receivedAtMillis)
            AapsBroadcastParser.ACTION_FOOD -> cache.withFood(foodParsed!!, receivedAtMillis)
            AapsBroadcastParser.ACTION_DEVICE -> cache.withDevice(AapsBroadcastParser.parseDevice(json, now), receivedAtMillis)
            else -> return
        }
        if (next == cache) return
        prefs.edit().putString(KEY, next.toJson()).apply()
        if (action == AapsBroadcastParser.ACTION_SGV || action == AapsBroadcastParser.ACTION_DEVICE) {
            next.toSnapshot()?.let { snap ->
                runCatching { io.insulinriver.cairn.test.wear.WearGlucoseForwarder.publishSnapshot(app, snap, true) }
            }
        }
    }

    /**
     * Companion extras are display only. This does not call carb read-back,
     * does not build an outgoing intent, and does not change a dose.
     */
    fun ingestCompanion(status: AapsBroadcastParser.Companion, receivedAtMillis: Long = System.currentTimeMillis()) {
        if (!status.hasAnything()) return
        val next = load().withCompanion(status, receivedAtMillis)
        val current = load()
        if (next == current) return
        prefs.edit().putString(KEY, next.toJson()).apply()
        next.toSnapshot()?.let { snap ->
            runCatching { io.insulinriver.cairn.test.wear.WearGlucoseForwarder.publishSnapshot(app, snap, true) }
        }
    }

    fun load(): Cache = Cache.fromJson(prefs.getString(KEY, null))

    fun hasData(): Boolean = load().hasAny()

    fun snapshot(): Snapshot? = load().toSnapshot()

    data class Point(val at: Long, val mgDl: Double, val direction: String?, val delta: Double?)
    data class CarbMark(val at: Long, val grams: Double)
    data class BolusMark(val at: Long, val units: Double)
    data class Stamp(val at: Long, val value: Double)

    data class Cache(
        val receivedAt: Long?,
        val glucose: List<Point>,
        val carbs: List<CarbMark>,
        val boluses: List<BolusMark>,
        val iob: Stamp?,
        val cob: Stamp?,
        val treatmentsJson: String?,
        val reservoirText: String? = null,
        val reservoirAt: Long? = null,
        val profileName: String? = null,
        val profileAt: Long? = null,
        val iobSeries: List<Stamp> = emptyList(),
    ) {
        fun hasAny(): Boolean =
            glucose.isNotEmpty() || carbs.isNotEmpty() || boluses.isNotEmpty() || iob != null || cob != null ||
                reservoirText != null || profileName != null

        fun withSgv(rows: List<AapsBroadcastParser.Sgv>, receivedAtMillis: Long): Cache {
            if (rows.isEmpty()) return this
            val kept = rows.filter { AapsBroadcastParser.stampAccepted(it.at.toEpochMilli(), receivedAtMillis) }
            if (kept.isEmpty()) return copy(receivedAt = receivedAtMillis)
            val merged = (glucose + kept.map { Point(it.at.toEpochMilli(), it.mgDl, it.direction, it.delta) })
                .distinctBy { it.at }
                .sortedBy { it.at }
                .takeLast(GLUCOSE_CAP)
            return copy(receivedAt = receivedAtMillis, glucose = merged)
        }

        fun withFood(food: AapsBroadcastParser.Food, receivedAtMillis: Long): Cache {
            if (food.carbs.isEmpty() && food.boluses.isEmpty()) return this
            val carbsNext = (carbs + food.carbs.map { CarbMark(it.at.toEpochMilli(), it.grams) })
                .distinctBy { it.at to it.grams }
                .sortedBy { it.at }
                .takeLast(EVENT_CAP)
            val bolusNext = (boluses + food.boluses.map { BolusMark(it.at.toEpochMilli(), it.units) })
                .distinctBy { it.at to it.units }
                .sortedBy { it.at }
                .takeLast(EVENT_CAP)
            return copy(
                receivedAt = receivedAtMillis,
                carbs = carbsNext,
                boluses = bolusNext,
                treatmentsJson = food.keptJson,
            )
        }

        fun withDevice(device: AapsBroadcastParser.Device?, receivedAtMillis: Long): Cache {
            if (device == null) return this
            val at = device.at?.toEpochMilli() ?: receivedAtMillis
            return copy(
                receivedAt = receivedAtMillis,
                iob = device.iob?.let { Stamp(at, it) } ?: iob,
                iobSeries = extendIob(at, device.iob),
                cob = device.cob?.let { Stamp(at, it) } ?: cob,
            )
        }

        /** Glucose and trend replace the xDrip row only when the companion stamp is strictly newer. */
        fun withCompanion(status: AapsBroadcastParser.Companion, receivedAtMillis: Long): Cache {
            if (!status.hasAnything()) return this
            val latest = glucose.maxOfOrNull { it.at }
            val reading = status.glucose
            val stamp = reading?.at?.toEpochMilli()
            val glucoseNext = if (reading != null && stamp != null &&
                AapsBroadcastParser.stampAccepted(stamp, receivedAtMillis) &&
                (latest == null || stamp > latest)
            ) {
                (glucose + Point(reading.at.toEpochMilli(), reading.mgDl, reading.direction, reading.delta))
                    .distinctBy { it.at }
                    .sortedBy { it.at }
                    .takeLast(GLUCOSE_CAP)
            } else {
                glucose
            }
            return copy(
                receivedAt = receivedAtMillis,
                glucose = glucoseNext,
                iob = status.iob?.let { Stamp(receivedAtMillis, it) } ?: iob,
                iobSeries = extendIob(receivedAtMillis, status.iob),
                cob = when {
                    status.clearCob -> null
                    status.cob != null -> Stamp(receivedAtMillis, status.cob)
                    else -> cob
                },
                reservoirText = status.reservoirText ?: reservoirText,
                reservoirAt = if (status.reservoirText != null) receivedAtMillis else reservoirAt,
                profileName = status.profileName ?: profileName,
                profileAt = if (status.profileName != null) receivedAtMillis else profileAt,
            )
        }

        fun toSnapshot(): Snapshot? {
            if (!hasAny()) return null
            val latest = glucose.maxByOrNull { it.at }
            return Snapshot(
                units = "mg/dl",
                glucose = latest?.let { Stamped(it.mgDl, Instant.ofEpochMilli(it.at)) },
                trend = trendOf(latest?.direction),
                reportedDelta = latest?.delta,
                history = glucose.map { GlucosePoint(Instant.ofEpochMilli(it.at), it.mgDl) },
                iob = iob?.let { Stamped(it.value, Instant.ofEpochMilli(it.at)) },
                iobHistory = iobSeries.map { io.insulinriver.cairn.test.model.GlucosePoint(Instant.ofEpochMilli(it.at), it.value) },
                cob = cob?.let { Stamped(it.value, Instant.ofEpochMilli(it.at)) },
                deviceAt = receivedAt?.let { Instant.ofEpochMilli(it) },
                carbs = carbs.map { ChartCarb(Instant.ofEpochMilli(it.at), it.grams) },
                boluses = boluses.map { ChartBolus(Instant.ofEpochMilli(it.at), it.units) },
                treatmentsRaw = treatmentsJson ?: if (iob != null) "[]" else null,
                reservoirText = reservoirText,
                reservoirAt = reservoirAt?.let { Instant.ofEpochMilli(it) },
                profileName = profileName,
                profileAt = profileAt?.let { Instant.ofEpochMilli(it) },
            )
        }

        fun extendIob(at: Long, value: Double?): List<Stamp> {
            if (value == null || !value.isFinite()) return iobSeries
            return (iobSeries + Stamp(at, value)).distinctBy { it.at }.sortedBy { it.at }.takeLast(80)
        }

        fun toJson(): String {
            val obj = JSONObject()
            if (receivedAt != null) obj.put("receivedAt", receivedAt)
            obj.put("glucose", JSONArray().apply {
                glucose.forEach { point ->
                    val row = JSONObject().put("at", point.at).put("mgDl", point.mgDl)
                    if (point.direction != null) row.put("direction", point.direction)
                    if (point.delta != null) row.put("delta", point.delta)
                    put(row)
                }
            })
            obj.put("carbs", JSONArray().apply { carbs.forEach { put(JSONObject().put("at", it.at).put("grams", it.grams)) } })
            obj.put("boluses", JSONArray().apply { boluses.forEach { put(JSONObject().put("at", it.at).put("units", it.units)) } })
            iob?.let { obj.put("iob", JSONObject().put("at", it.at).put("value", it.value)) }
            obj.put("iobSeries", JSONArray().apply {
                iobSeries.forEach { put(JSONObject().put("at", it.at).put("value", it.value)) }
            })
            cob?.let { obj.put("cob", JSONObject().put("at", it.at).put("value", it.value)) }
            if (treatmentsJson != null) obj.put("treatmentsJson", treatmentsJson)
            if (reservoirText != null) {
                obj.put("reservoirText", reservoirText)
                reservoirAt?.let { obj.put("reservoirAt", it) }
            }
            if (profileName != null) {
                obj.put("profileName", profileName)
                profileAt?.let { obj.put("profileAt", it) }
            }
            return obj.toString()
        }

        companion object {
            fun fromJson(raw: String?): Cache {
                if (raw.isNullOrBlank()) return EMPTY
                return try {
                    val obj = JSONObject(raw)
                    Cache(
                        receivedAt = if (obj.has("receivedAt")) obj.getLong("receivedAt") else null,
                        glucose = obj.optJSONArray("glucose").points(),
                        carbs = obj.optJSONArray("carbs").carbs(),
                        boluses = obj.optJSONArray("boluses").boluses(),
                        iob = obj.optJSONObject("iob")?.stamp(),
                        iobSeries = obj.optJSONArray("iobSeries").stamps().ifEmpty {
                            listOfNotNull(obj.optJSONObject("iob")?.stamp())
                        },
                        cob = obj.optJSONObject("cob")?.stamp(),
                        treatmentsJson = obj.optString("treatmentsJson", "").ifEmpty { null },
                        reservoirText = obj.optString("reservoirText", "").ifEmpty { null },
                        reservoirAt = if (obj.has("reservoirAt")) obj.optLong("reservoirAt") else null,
                        profileName = obj.optString("profileName", "").ifEmpty { null },
                        profileAt = if (obj.has("profileAt")) obj.optLong("profileAt") else null,
                    )
                } catch (_: Exception) {
                    EMPTY
                }
            }

            private fun JSONArray?.points(): List<Point> {
                if (this == null) return emptyList()
                val out = ArrayList<Point>()
                for (i in 0 until length()) {
                    val row = optJSONObject(i) ?: continue
                    out += Point(row.optLong("at"), row.optDouble("mgDl"), row.optString("direction").ifEmpty { null }, if (row.has("delta") && !row.isNull("delta")) row.optDouble("delta") else null)
                }
                return out
            }

            private fun JSONArray?.carbs(): List<CarbMark> {
                if (this == null) return emptyList()
                return (0 until length()).mapNotNull { index ->
                    val row = optJSONObject(index) ?: return@mapNotNull null
                    CarbMark(row.optLong("at"), row.optDouble("grams"))
                }
            }

            private fun JSONArray?.boluses(): List<BolusMark> {
                if (this == null) return emptyList()
                return (0 until length()).mapNotNull { index ->
                    val row = optJSONObject(index) ?: return@mapNotNull null
                    BolusMark(row.optLong("at"), row.optDouble("units"))
                }
            }

            private fun JSONArray?.stamps(): List<Stamp> {
                if (this == null) return emptyList()
                return (0 until length()).mapNotNull { index -> optJSONObject(index)?.stamp() }
            }

            private fun JSONObject.stamp(): Stamp? {
                if (!has("at") || !has("value")) return null
                return Stamp(optLong("at"), optDouble("value"))
            }
        }
    }

    companion object {
        const val PREFS = "cairn_aaps_direct"
        private const val KEY = "cache"
        /** Six hours at a five-minute cadence is 72 rows. 80 keeps that trace. */
        private const val GLUCOSE_CAP = 80
        private const val EVENT_CAP = 100
        val EMPTY = Cache(null, emptyList(), emptyList(), emptyList(), null, null, null)

        const val LISTENING = "Listening — turn on xDrip+ sync in AAPS Config Builder"

        fun statusLine(receivedAtMillis: Long?, now: Instant): String {
            if (receivedAtMillis == null) return LISTENING
            val minutes = Duration.between(Instant.ofEpochMilli(receivedAtMillis), now).toMinutes()
            if (minutes < 1) return "Connected · last update just now"
            if (minutes < 60) return "Connected · last update ${minutes}m ago"
            return "Connected · last update ${minutes / 60}h ago"
        }
    }
}

private fun trendOf(direction: String?): Trend = when (AapsBroadcastParser.trendName(direction)) {
    "DoubleUp" -> Trend.DoubleUp
    "SingleUp" -> Trend.SingleUp
    "FortyFiveUp" -> Trend.FortyFiveUp
    "Flat" -> Trend.Flat
    "FortyFiveDown" -> Trend.FortyFiveDown
    "SingleDown" -> Trend.SingleDown
    "DoubleDown" -> Trend.DoubleDown
    else -> Trend.Unknown
}
