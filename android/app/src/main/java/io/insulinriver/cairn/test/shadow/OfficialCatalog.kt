package io.insulinriver.cairn.test.shadow

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.max

/**
 * Versioned official catalog. A row is usable only with a source URL, a retrieval
 * date, and a hash of the stored raw source. Country is part of the key.
 */
/**
 * A carb value loaded from the versioned catalog. The constructor is private.
 * Callers outside the loader read [value] off a row; they do not build this type.
 */
class OfficialGrams private constructor(val value: Double) {
    companion object {
        internal fun load(value: Double): OfficialGrams = OfficialGrams(value)
    }
}

data class CatalogRow(
    val catalogVersion: String,
    val chainId: String,
    val country: String,
    val itemId: String,
    val officialName: String,
    val size: String,
    val variant: String,
    val carbsG: Double,
    val fiberG: Double?,
    val caloriesKcal: Double?,
    val proteinG: Double?,
    val fatG: Double?,
    val servingNote: String,
    val sourceType: String,
    val sourceUrl: String,
    val retrievedAt: String,
    val rawSha256: String,
    val rawFile: String,
    val nameRawSha256: String,
    val nameRawFile: String,
    val extractorVersion: String,
    val calorieCheck: String,
    val evidenceLine: String,
    /** Set when the row is link-and-date provenance and has no stored raw hash. */
    val provenanceNote: String = "",
) {
    fun matchId(): String = listOf(chainId, country, itemId, officialName, size).joinToString("|")

    fun citation(): String {
        val label = chainLabel(chainId) ?: chainId
        return "$label · $sourceUrl · retrieved $retrievedAt"
    }
}

data class ChainRecord(
    val chainId: String,
    val country: String,
    val displayName: String,
    val domains: List<String>,
)

data class OfficialCatalog(
    val version: String,
    val extractorVersion: String,
    val chains: List<ChainRecord>,
    val rows: List<CatalogRow>,
) {
    fun rowsFor(chainId: String, country: String): List<CatalogRow> =
        rows.filter { it.chainId == chainId && it.country.equals(country, ignoreCase = true) }

    fun chainForSender(sender: String): String? {
        val host = sender.lowercase()
        val hit = chains.firstOrNull { chain -> chain.domains.any { domain -> host.contains(domain.lowercase()) } }
        return hit?.chainId
    }
}

object CatalogRules {
    private val DATE = Regex("""\d{4}-\d{2}-\d{2}""")
    private val HTTPS = Regex("""(?i)^https://([^/?#]+)""")
    const val ABS_TOLERANCE_KCAL = 20.0
    const val FRACTION_TOLERANCE = 0.15

    /** max(20 kcal, 15% of stated calories). Macros absent -> skip, do not invent them. */
    fun calorieCheck(calories: Double?, carbs: Double?, protein: Double?, fat: Double?): String {
        if (calories == null || carbs == null || protein == null || fat == null) return "skipped_macros_absent"
        val expected = 4.0 * carbs + 4.0 * protein + 9.0 * fat
        val limit = max(ABS_TOLERANCE_KCAL, FRACTION_TOLERANCE * calories)
        return if (abs(expected - calories) <= limit) "ok" else "quarantine"
    }

    /**
     * A row with an empty raw hash is accepted only when the source URL is https on an
     * official domain for that chain, the retrieval date parses, and the provenance note
     * is present. Anything short of that is still rejected.
     */
    fun linkAndDateAccepted(row: CatalogRow, officialDomains: List<String>): Boolean {
        if (row.provenanceNote.isBlank()) return false
        if (!validDate(row.retrievedAt)) return false
        return httpsOnOfficialDomain(row.sourceUrl, officialDomains)
    }

    fun sourced(row: CatalogRow, catalog: OfficialCatalog): Boolean {
        if (row.sourceUrl.isBlank() || row.retrievedAt.isBlank()) return false
        if (row.rawSha256.isNotBlank()) return true
        val domains = catalog.chains.filter { it.chainId == row.chainId }.flatMap { it.domains }
        return linkAndDateAccepted(row, domains)
    }

    fun validDate(text: String): Boolean {
        if (!DATE.matches(text.trim())) return false
        return try {
            LocalDate.parse(text.trim())
            true
        } catch (_: Exception) {
            false
        }
    }

    fun httpsOnOfficialDomain(url: String, officialDomains: List<String>): Boolean {
        val match = HTTPS.find(url.trim()) ?: return false
        if (match.range.first != 0) return false
        val host = match.groupValues[1].lowercase().substringBefore(':')
        if (host.isBlank() || host.contains("@")) return false
        return officialDomains.any { domain ->
            val clean = domain.trim().lowercase().trim('.')
            clean.isNotEmpty() && (host == clean || host.endsWith(".$clean"))
        }
    }

    fun rejection(row: CatalogRow, rawText: String?, officialDomains: List<String> = emptyList()): String? {
        val linkDate = row.rawSha256.isBlank() && linkAndDateAccepted(row, officialDomains)
        if (row.sourceUrl.isBlank() || row.retrievedAt.isBlank() || (row.rawSha256.isBlank() && !linkDate)) {
            return "missing source url, date, or hash"
        }
        if (row.country.isBlank() || row.chainId.isBlank() || row.officialName.isBlank()) return "missing key"
        if (row.carbsG < 0 || row.carbsG.isNaN()) return "carb number missing"
        if (linkDate) {
            val check = calorieCheck(row.caloriesKcal, row.carbsG, row.proteinG, row.fatG)
            if (check == "quarantine") return "calorie check quarantined this row"
            return null
        }
        if (rawText == null) return "raw source missing"
        if (!numberIn(rawText, row.carbsG)) return "carb number is not in the stored raw source"
        if (row.sourceType == "api") {
            if (row.itemId.isNotBlank() && !row.sourceUrl.contains(row.itemId)) return "item id is not in the source url"
        } else if (row.evidenceLine.isNotBlank()) {
            if (!rawText.contains(row.evidenceLine)) return "evidence line is not in the stored text"
            if (!row.evidenceLine.contains(row.officialName) || !numberIn(row.evidenceLine, row.carbsG)) {
                return "name and carb are not on the same stored line"
            }
        } else if (!rawText.contains(row.officialName)) {
            return "item name is not in the stored raw source"
        }
        val check = calorieCheck(row.caloriesKcal, row.carbsG, row.proteinG, row.fatG)
        if (check == "quarantine") return "calorie check quarantined this row"
        return null
    }

    fun numberIn(text: String, value: Double): Boolean {
        val body = if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
        val pattern = Regex("""(?<!\d)${Regex.escape(body)}(?:\.0+)?(?!\d)""")
        return pattern.containsMatchIn(text)
    }
}

fun parseOfficialCatalog(json: String): OfficialCatalog {
    val obj = JSONObject(json)
    val chains = ArrayList<ChainRecord>()
    val chainArr = obj.optJSONArray("chains") ?: JSONArray()
    for (i in 0 until chainArr.length()) {
        val row = chainArr.optJSONObject(i) ?: continue
        val domains = ArrayList<String>()
        val listed = row.optJSONArray("domains")
        if (listed != null) {
            for (d in 0 until listed.length()) domains += listed.optString(d)
        }
        chains += ChainRecord(
            row.optString("chain_id"),
            row.optString("country"),
            row.optString("display_name"),
            domains,
        )
    }
    val rows = ArrayList<CatalogRow>()
    val arr = obj.optJSONArray("rows") ?: JSONArray()
    for (i in 0 until arr.length()) {
        val row = arr.optJSONObject(i) ?: continue
        val parsed = catalogRow(row) ?: continue
        val domains = chains.filter { it.chainId == parsed.chainId }.flatMap { it.domains }
        val linkDate = parsed.rawSha256.isBlank() && CatalogRules.linkAndDateAccepted(parsed, domains)
        if (!linkDate && (parsed.sourceUrl.isBlank() || parsed.retrievedAt.isBlank() || parsed.rawSha256.isBlank())) continue
        if (parsed.carbsG.isNaN() || parsed.carbsG < 0) continue
        rows += parsed
    }
    return OfficialCatalog(
        obj.optString("catalog_version"),
        obj.optString("extractor_version"),
        chains,
        rows,
    )
}

private fun catalogRow(row: JSONObject): CatalogRow? {
    if (!row.has("carbs_g") || row.isNull("carbs_g")) return null
    val parsedCarbs = row.optDouble("carbs_g", Double.NaN)
    if (parsedCarbs.isNaN() || parsedCarbs < 0) return null
    val carbs = OfficialGrams.load(parsedCarbs).value
    return CatalogRow(
        catalogVersion = row.optString("catalog_version"),
        chainId = row.optString("chain_id"),
        country = row.optString("country"),
        itemId = row.optString("item_id"),
        officialName = row.optString("official_name"),
        size = row.optString("size"),
        variant = row.optString("variant"),
        carbsG = carbs,
        fiberG = optionalNumber(row, "fiber_g"),
        caloriesKcal = optionalNumber(row, "calories_kcal"),
        proteinG = optionalNumber(row, "protein_g"),
        fatG = optionalNumber(row, "fat_g"),
        servingNote = row.optString("serving_note"),
        sourceType = row.optString("source_type"),
        sourceUrl = row.optString("source_url"),
        retrievedAt = row.optString("retrieved_at"),
        rawSha256 = row.optString("raw_sha256"),
        rawFile = row.optString("raw_file"),
        nameRawSha256 = row.optString("name_raw_sha256"),
        nameRawFile = row.optString("name_raw_file"),
        extractorVersion = row.optString("extractor_version"),
        calorieCheck = row.optString("calorie_check"),
        evidenceLine = row.optString("evidence_line"),
        provenanceNote = row.optString("provenance_note"),
    )
}

private fun optionalNumber(row: JSONObject, name: String): Double? {
    if (!row.has(name) || row.isNull(name)) return null
    val value = row.optDouble(name, Double.NaN)
    return if (value.isNaN()) null else value
}

/** Phone callers pass an asset reader. [loadBundledCatalog] stays the file reader unit tests use. */
fun loadOfficialCatalog(read: (String) -> String): OfficialCatalog? = try {
    parseOfficialCatalog(read("nutrition/official/catalog.json"))
} catch (_: Exception) {
    null
}

fun loadBundledCatalog(): OfficialCatalog? {
    val file = catalogAssetFile() ?: return null
    return try {
        parseOfficialCatalog(file.readText())
    } catch (_: Exception) {
        null
    }
}

fun catalogAssetFile(): File? {
    val candidates = listOf(
        File("src/main/assets/nutrition/official/catalog.json"),
        File("android/app/src/main/assets/nutrition/official/catalog.json"),
    )
    return candidates.firstOrNull { it.isFile }
}

fun catalogRawRoot(): File? {
    val candidates = listOf(
        File("catalog/official/raw"),
        File("../../catalog/official/raw"),
        File("../../../catalog/official/raw"),
    )
    return candidates.firstOrNull { it.isDirectory }
}
