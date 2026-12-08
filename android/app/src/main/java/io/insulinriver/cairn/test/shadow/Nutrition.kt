package io.insulinriver.cairn.test.shadow

import org.json.JSONArray
import org.json.JSONObject

/**
 * Official carb rows. A number is kept only when it cites a manifest source, or an explicit
 * source string on a synthetic EXAMPLE row. The grams are copied as written. They are not rounded.
 */
const val NOT_YET_REVIEWED = "not yet reviewed by a person"

data class SourceDoc(val chain: String, val url: String, val retrieved: String)

data class OfficialFood(
    val key: String,
    val carbsG: Double,
    val source: String,
    val sourceId: String?,
    val url: String?,
    val retrieved: String?,
)

data class ItemMapRow(val nutritionKey: String, val role: String, val status: String = "")

data class ModifierMapRow(val cls: String, val nutritionKey: String?, val status: String = "")

private val CHAIN_LABEL = mapOf(
    "mcdonalds" to "McDonald's",
    "wendys" to "Wendy's",
    "chick_fil_a" to "Chick-fil-A",
    "burger_king" to "Burger King",
    "sonic" to "Sonic",
    "starbucks" to "Starbucks",
    "taco_bell" to "Taco Bell",
)

fun chainLabel(chain: String): String? = CHAIN_LABEL[chain]

fun reviewNote(status: String?): String? =
    if (status == "needs_review") NOT_YET_REVIEWED else null

fun cite(doc: SourceDoc): String {
    val chain = CHAIN_LABEL[doc.chain] ?: doc.chain
    return "$chain · ${doc.url} · retrieved ${doc.retrieved}"
}

fun loadManifest(json: String): Map<String, SourceDoc> {
    val obj = JSONObject(json)
    val out = linkedMapOf<String, SourceDoc>()
    val keys = obj.keys()
    while (keys.hasNext()) {
        val id = keys.next()
        val doc = obj.optJSONObject(id) ?: continue
        val chain = doc.string("chain") ?: continue
        val url = doc.string("url") ?: continue
        val retrieved = doc.string("retrieved") ?: continue
        out[id] = SourceDoc(chain, url, retrieved)
    }
    return out
}

fun loadNutrition(json: String, manifestJson: String? = null): Map<String, OfficialFood> {
    val manifest = if (manifestJson == null) emptyMap() else loadManifest(manifestJson)
    val out = linkedMapOf<String, OfficialFood>()
    val arr = JSONArray(json)
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val key = o.string("key") ?: continue
        val carbs = o.number("carbs_g") ?: continue
        if (carbs < 0 || carbs.isNaN() || carbs.isInfinite()) continue
        val sourceId = o.string("source_id")
        val explicit = o.string("source")
        val food = when {
            sourceId != null -> {
                val doc = manifest[sourceId] ?: continue
                OfficialFood(key, carbs, cite(doc), sourceId, doc.url, doc.retrieved)
            }
            explicit != null && explicit.isNotBlank() -> OfficialFood(key, carbs, explicit, null, null, null)
            else -> continue
        }
        out[key] = food
    }
    return out
}

fun loadItemMap(csv: String): Map<Pair<String, String>, ItemMapRow> {
    val rows = parseCsv(csv)
    val out = linkedMapOf<Pair<String, String>, ItemMapRow>()
    for (r in rows) {
        val chain = r["chain"] ?: continue
        val name = r["receipt_name"] ?: continue
        val key = r["nutrition_key"] ?: continue
        val role = r["role"] ?: ""
        out[chain to name] = ItemMapRow(key, role, r["status"].orEmpty())
    }
    return out
}

fun loadModifierMap(csv: String): Map<Pair<String, String>, ModifierMapRow> {
    val out = linkedMapOf<Pair<String, String>, ModifierMapRow>()
    for (r in parseCsv(csv)) {
        val chain = r["chain"] ?: continue
        val name = r["modifier"] ?: continue
        val cls = r["class"] ?: "unknown_could_matter"
        val key = r["nutrition_key"]?.takeIf { it.isNotBlank() }
        out[chain to name] = ModifierMapRow(cls, key, r["status"].orEmpty())
    }
    return out
}

private fun JSONObject.string(name: String): String? =
    if (!has(name) || isNull(name)) null else optString(name, "").takeIf { it.isNotEmpty() }

private fun JSONObject.number(name: String): Double? {
    if (!has(name) || isNull(name)) return null
    val raw = opt(name)
    return when (raw) {
        is Number -> if (raw is Double && raw.isNaN()) null else raw.toDouble()
        else -> null
    }
}

private fun parseCsv(csv: String): List<Map<String, String>> {
    val lines = csv.replace("\r\n", "\n").replace('\r', '\n').lineSequence().filter { it.isNotBlank() }.toList()
    if (lines.isEmpty()) return emptyList()
    val header = splitCsv(lines.first())
    return lines.drop(1).map { line ->
        val cells = splitCsv(line)
        header.mapIndexed { i, h -> h to (cells.getOrNull(i) ?: "") }.toMap()
    }
}

private fun splitCsv(line: String): List<String> {
    val out = mutableListOf<String>()
    val cur = StringBuilder()
    var quoted = false
    var i = 0
    while (i < line.length) {
        val c = line[i]
        if (quoted) {
            if (c == '"') {
                if (i + 1 < line.length && line[i + 1] == '"') {
                    cur.append('"')
                    i++
                } else {
                    quoted = false
                }
            } else cur.append(c)
        } else if (c == '"') {
            quoted = true
        } else if (c == ',') {
            out += cur.toString()
            cur.clear()
        } else cur.append(c)
        i++
    }
    out += cur.toString()
    return out
}
