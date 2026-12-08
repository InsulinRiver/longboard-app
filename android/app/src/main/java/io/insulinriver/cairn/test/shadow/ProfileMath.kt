package io.insulinriver.cairn.test.shadow

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.round

/**
 * Nightscout's profile document holds basal, ISF (sens), and carb ratio.
 * It does not hold AAPS Autotune's Profile / Tuned / % table. That table stays in AAPS
 * until someone activates a profile. A stored profile is the profile, not a suggestion.
 * This type has no field for a suggested new setting.
 */
data class Segment(val time: String, val value: Double)

data class Baseline(val isf: List<Segment>, val carbRatio: List<Segment>, val basal: List<Segment>) {
    fun complete(): Boolean = isf.isNotEmpty() && carbRatio.isNotEmpty() && basal.isNotEmpty()

    fun toJson(): String = org.json.JSONObject()
        .put("isf", segJson(isf))
        .put("carbRatio", segJson(carbRatio))
        .put("basal", segJson(basal))
        .toString()
}

fun baselineFrom(json: String?): Baseline? {
    if (json.isNullOrBlank()) return null
    val o = try {
        org.json.JSONObject(json)
    } catch (_: Exception) {
        return null
    }
    val isf = segsFrom(o.optJSONArray("isf")) ?: return null
    val cr = segsFrom(o.optJSONArray("carbRatio")) ?: return null
    val basal = segsFrom(o.optJSONArray("basal")) ?: return null
    return Baseline(isf, cr, basal)
}

private fun segJson(segs: List<Segment>): org.json.JSONArray {
    val arr = org.json.JSONArray()
    for (s in segs) arr.put(org.json.JSONObject().put("time", s.time).put("value", s.value))
    return arr
}

private fun segsFrom(arr: org.json.JSONArray?): List<Segment>? {
    if (arr == null || arr.length() == 0) return null
    return segments(arr).takeIf { it.size == arr.length() }
}

data class StoredProfile(val name: String, val isf: List<Segment>, val carbRatio: List<Segment>, val basal: List<Segment>)

data class DriftRow(
    val kind: String,
    val time: String,
    val baseline: Double,
    val current: Double?,
    val percent: Double?,
    val atCap: Boolean,
)

data class WeekMark(val atMs: Long, val capped: Boolean)

data class WeeklyPicture(
    val profileName: String?,
    val rows: List<DriftRow>,
    val note: String,
    val endoPrompt: Boolean,
    val docsUrl: String = AUTOTUNE_DOCS,
)

fun parseProfiles(json: String): List<StoredProfile> {
    val text = json.trim()
    if (text.isEmpty()) return emptyList()
    val records = when {
        text.startsWith("[") -> {
            val arr = JSONArray(text)
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        }
        text.startsWith("{") -> listOfNotNull(JSONObject(text))
        else -> return emptyList()
    }
    val out = mutableListOf<StoredProfile>()
    for (record in records) {
        val store = record.optJSONObject("store") ?: continue
        val preferred = record.optString("defaultProfile", "")
        val names = store.keys().asSequence().toList()
        val ordered = if (preferred.isNotBlank() && store.has(preferred)) listOf(preferred) + names.filter { it != preferred } else names
        for (name in ordered) {
            val profile = store.optJSONObject(name) ?: continue
            out += StoredProfile(
                name = name,
                isf = segments(profile.optJSONArray("sens")),
                carbRatio = segments(profile.optJSONArray("carbratio")),
                basal = segments(profile.optJSONArray("basal")),
            )
        }
    }
    return out
}

private fun segments(arr: JSONArray?): List<Segment> {
    if (arr == null) return emptyList()
    val out = mutableListOf<Segment>()
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val time = o.optString("time", "").trim()
        if (!Regex("""\d{2}:\d{2}""").matches(time)) continue
        val raw = o.opt("value")
        val value = raw as? Number ?: continue
        val n = value.toDouble()
        if (n.isNaN() || n.isInfinite() || n < 0) continue
        out += Segment(time, n)
    }
    return out
}

fun percentDrift(baseline: Double, current: Double): Double? {
    if (baseline == 0.0 || baseline.isNaN() || current.isNaN()) return null
    return (current - baseline) / baseline * 100.0
}

fun driftRows(baseline: Baseline, profile: StoredProfile): List<DriftRow> {
    val rows = mutableListOf<DriftRow>()
    fun add(kind: String, base: List<Segment>, current: List<Segment>) {
        val byTime = current.associateBy { it.time }
        for (seg in base) {
            val now = byTime[seg.time]
            val pct = if (now == null) null else percentDrift(seg.value, now.value)
            val atCap = pct != null && abs(pct) >= 20.0 - 1e-9
            rows += DriftRow(kind, seg.time, seg.value, now?.value, pct, atCap)
        }
    }
    add("ISF", baseline.isf, profile.isf)
    add("Carb ratio", baseline.carbRatio, profile.carbRatio)
    add("Basal", baseline.basal, profile.basal)
    return rows
}

fun recordWeek(previous: List<WeekMark>, nowMs: Long, capped: Boolean): List<WeekMark> {
    val last = previous.maxByOrNull { it.atMs }
    if (last != null && nowMs - last.atMs < WEEK_MS) return previous
    return previous + WeekMark(nowMs, capped)
}

fun endoAfterTwo(marks: List<WeekMark>): Boolean {
    val ordered = marks.sortedBy { it.atMs }
    if (ordered.size < 2) return false
    val a = ordered[ordered.lastIndex - 1]
    val b = ordered.last()
    return a.capped && b.capped && b.atMs - a.atMs >= WEEK_MS
}

fun nextMarks(baseline: Baseline?, profiles: List<StoredProfile>, previous: List<WeekMark>, nowMs: Long): List<WeekMark> {
    if (baseline == null || !baseline.complete()) return previous
    val profile = profiles.firstOrNull() ?: return previous
    val rows = driftRows(baseline, profile)
    if (rows.none { it.percent != null }) return previous
    return recordWeek(previous, nowMs, rows.any { it.atCap })
}

fun weeklyPicture(baseline: Baseline?, profiles: List<StoredProfile>, marks: List<WeekMark>): WeeklyPicture {
    if (baseline == null || !baseline.complete()) {
        return WeeklyPicture(null, emptyList(), "Weekly check stays off until you type the ISF, carb ratio, and each basal segment you and your endo agreed.", false)
    }
    val profile = profiles.firstOrNull()
    if (profile == null) {
        return WeeklyPicture(null, emptyList(), "Longboard could not read a Nightscout profile. Autotune's suggestion is not in Nightscout, and no change is suggested.", false)
    }
    val rows = driftRows(baseline, profile)
    val compared = rows.filter { it.percent != null }
    val note = if (compared.isEmpty()) {
        "The Nightscout profile \"$profile.name\" has no segment at the same time as the baseline you typed. Nothing was filled in, and no change is suggested."
    } else {
        "Showing the Nightscout profile \"${profile.name}\" against the baseline you typed. Autotune's own suggestion table is not in Nightscout, so Longboard is not suggesting a new setting."
    }
    return WeeklyPicture(profile.name, rows, note, endoAfterTwo(marks))
}

fun parseSegments(text: String): List<Segment>? {
    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.isEmpty()) return null
    val out = mutableListOf<Segment>()
    for (line in lines) {
        val parts = line.split(Regex("\\s+"))
        if (parts.size != 2) return null
        if (!Regex("""\d{2}:\d{2}""").matches(parts[0])) return null
        val n = parts[1].toDoubleOrNull() ?: return null
        if (n < 0 || n.isNaN() || n.isInfinite()) return null
        out += Segment(parts[0], n)
    }
    return out
}

fun formatPercent(p: Double?): String {
    if (p == null) return "not compared"
    val rounded = round(p * 10.0) / 10.0
    val body = if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
    val sign = if (rounded > 0) "+" else ""
    return "$sign$body%"
}
