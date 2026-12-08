package io.insulinriver.cairn.test.ordertime

import io.insulinriver.cairn.test.shadow.CatalogRow
import io.insulinriver.cairn.test.shadow.CatalogRules
import io.insulinriver.cairn.test.shadow.OfficialCatalog
import io.insulinriver.cairn.test.shadow.candidateOf
import io.insulinriver.cairn.test.shadow.chainLabel
import io.insulinriver.cairn.test.shadow.retrieveCandidates
import java.util.Locale

data class QuotedLine(
    val name: String,
    val count: Int,
    val carbsEach: Double,
    val sourceUrl: String,
    val retrievedAt: String,
)

data class GramQuote(
    val complete: Boolean,
    val grams: Double?,
    val provenance: String?,
    val lines: List<QuotedLine>,
)

/**
 * Official grams only. An exact unique catalog name wins. Otherwise the existing
 * matcher may name one row, and a miss stays "No official number". Leftover tables
 * are not consulted. A partial sum is never returned as a total.
 */
object OrderTimeGrams {
    fun quote(
        catalog: OfficialCatalog,
        chainId: String,
        displayName: String,
        items: List<OrderItem>,
        claimed: List<Int>,
    ): GramQuote {
        val lines = ArrayList<QuotedLine>()
        for (index in items.indices) {
            val count = claimed.getOrElse(index) { -1 }
            if (count <= 0) continue
            val row = findRow(catalog, chainId, items[index].name) ?: return GramQuote(false, null, null, emptyList())
            lines += QuotedLine(items[index].name, count, row.carbsG, row.sourceUrl, row.retrievedAt)
        }
        if (lines.isEmpty()) return GramQuote(true, null, null, emptyList())
        val total = lines.sumOf { it.carbsEach * it.count }
        val name = displayName.ifBlank { chainLabel(chainId) ?: chainId }
        return GramQuote(true, total, OrderTimeCopy.provenance(name), lines)
    }

    fun menuNames(catalog: OfficialCatalog, chainId: String): List<String> =
        catalog.rowsFor(chainId, "US")
            .filter { CatalogRules.sourced(it, catalog) }
            .map { it.officialName }
            .distinct()
            .sorted()

    fun findRow(catalog: OfficialCatalog, chainId: String, rawName: String): CatalogRow? {
        val pool = catalog.rowsFor(chainId, "US").filter { CatalogRules.sourced(it, catalog) }
        if (pool.isEmpty() || rawName.isBlank()) return null
        val key = matchKey(rawName, "")
        val exact = pool.filter { matchKey(it.officialName, it.size) == key }
        if (exact.size == 1) return exact.first()
        val sameName = pool.filter { normalize(it.officialName) == normalize(rawName) }
        if (exact.size > 1 || sameName.size > 1) return null
        if (sameName.size == 1 && sameName.first().size.isNotBlank()) return null
        val hit = retrieveCandidates(rawName, pool.map { candidateOf(it) })
        val chosen = hit.chosen ?: return null
        val row = pool.firstOrNull { it.matchId() == chosen.id } ?: return null
        return if (matchKey(row.officialName, row.size) == key) row else null
    }

    fun normalize(raw: String): String =
        raw.lowercase(Locale.US)
            .replace("\u00AE", " ")
            .replace("\u2122", " ")
            .replace("\u00A9", " ")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
            .replace(Regex(" +"), " ")

    fun matchKey(name: String, size: String): String =
        normalize("$name $size").split(" ").filter { it.isNotBlank() }.sorted().joinToString(" ")
}
