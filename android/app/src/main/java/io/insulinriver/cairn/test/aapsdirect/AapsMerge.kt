package io.insulinriver.cairn.test.aapsdirect

import io.insulinriver.cairn.test.model.GlucosePoint
import io.insulinriver.cairn.test.model.Snapshot
import io.insulinriver.cairn.test.model.Stamped
import java.time.Instant
import java.util.Locale

/**
 * Nightscout stays the source when it is as fresh as the on-phone cache.
 * A newer AAPS broadcast supplies only the fields it actually carried.
 */
object AapsMerge {
    fun merge(nightscout: Snapshot, aaps: Snapshot): Snapshot {
        val mmol = nightscout.units?.lowercase(Locale.US)?.startsWith("mmol") == true
        val aapsGlucose = aaps.glucose?.let { Stamped(scale(it.value, mmol), it.at) }
        val takeAapsGlucose = newer(aapsGlucose?.at, nightscout.glucose?.at)
        val glucose = if (takeAapsGlucose) aapsGlucose else nightscout.glucose
        val history = LinkedHashMap<Long, GlucosePoint>()
        nightscout.history.forEach { history[it.at.toEpochMilli()] = it }
        aaps.history.forEach { point ->
            val at = point.at.toEpochMilli()
            if (!history.containsKey(at)) history[at] = GlucosePoint(point.at, scale(point.value, mmol))
        }
        val takeAapsIob = newer(aaps.iob?.at, nightscout.iob?.at)
        val takeAapsCob = newer(aaps.cob?.at, nightscout.cob?.at)
        return nightscout.copy(
            glucose = glucose ?: nightscout.glucose,
            trend = if (takeAapsGlucose) aaps.trend else nightscout.trend,
            reportedDelta = if (takeAapsGlucose) aaps.reportedDelta?.let { scale(it, mmol) } else nightscout.reportedDelta,
            history = history.values.sortedBy { it.at },
            iob = if (takeAapsIob) aaps.iob else nightscout.iob,
            cob = if (takeAapsCob) aaps.cob else nightscout.cob,
            deviceAt = later(nightscout.deviceAt, aaps.deviceAt),
            carbs = mergeMarks(nightscout.carbs.map { it.at.toEpochMilli() to it.grams }, aaps.carbs.map { it.at.toEpochMilli() to it.grams })
                .map { io.insulinriver.cairn.test.model.ChartCarb(Instant.ofEpochMilli(it.first), it.second) },
            boluses = mergeMarks(nightscout.boluses.map { it.at.toEpochMilli() to it.units }, aaps.boluses.map { it.at.toEpochMilli() to it.units })
                .map { io.insulinriver.cairn.test.model.ChartBolus(Instant.ofEpochMilli(it.first), it.second) },
            treatmentsRaw = if (takeAapsIob) aaps.treatmentsRaw ?: nightscout.treatmentsRaw else nightscout.treatmentsRaw,
            reservoirText = if (newer(aaps.reservoirAt, nightscout.reservoirAt) && !aaps.reservoirText.isNullOrBlank()) aaps.reservoirText else nightscout.reservoirText,
            reservoirAt = if (newer(aaps.reservoirAt, nightscout.reservoirAt) && !aaps.reservoirText.isNullOrBlank()) aaps.reservoirAt else nightscout.reservoirAt,
            profileName = if (newer(aaps.profileAt, nightscout.profileAt) && !aaps.profileName.isNullOrBlank()) aaps.profileName else nightscout.profileName,
            profileAt = if (newer(aaps.profileAt, nightscout.profileAt) && !aaps.profileName.isNullOrBlank()) aaps.profileAt else nightscout.profileAt,
        )
    }

    /** True when the AAPS stamp is strictly later than Nightscout. A tie stays with Nightscout. */
    private fun newer(aapsAt: Instant?, nightscoutAt: Instant?): Boolean {
        if (aapsAt == null) return false
        if (nightscoutAt == null) return true
        return aapsAt.isAfter(nightscoutAt)
    }

    private fun later(left: Instant?, right: Instant?): Instant? = when {
        left == null -> right
        right == null -> left
        right.isAfter(left) -> right
        else -> left
    }

    private fun scale(mgDl: Double, mmol: Boolean): Double = if (mmol) mgDl / 18.0 else mgDl

    private fun mergeMarks(nightscout: List<Pair<Long, Double>>, aaps: List<Pair<Long, Double>>): List<Pair<Long, Double>> =
        (nightscout + aaps).distinctBy { it.first to it.second }.sortedBy { it.first }
}
