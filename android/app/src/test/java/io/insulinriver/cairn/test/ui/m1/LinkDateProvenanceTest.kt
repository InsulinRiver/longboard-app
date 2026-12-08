package io.insulinriver.cairn.test.ui.m1

import io.insulinriver.cairn.test.shadow.CatalogRow
import io.insulinriver.cairn.test.shadow.CatalogRules
import io.insulinriver.cairn.test.shadow.loadBundledCatalog
import io.insulinriver.cairn.test.shadow.parseOfficialCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkDateProvenanceTest {
    private val domains = listOf("mcdonalds.com")

    @Test fun acceptLinkAndDateWithoutARawHash() {
        val row = sample()
        assertNull(CatalogRules.rejection(row, null, domains))
        assertTrue(CatalogRules.linkAndDateAccepted(row, domains))
        val parsed = parseOfficialCatalog(catalogJson(rowJson()))
        assertEquals(1, parsed.rows.size)
        assertEquals(45.0, parsed.rows.single().carbsG, 0.0)
        assertEquals("Big Mac", parsed.rows.single().officialName)
        assertTrue(parsed.rows.single().rawSha256.isBlank())
    }

    @Test fun rejectNoUrl() {
        val row = sample(sourceUrl = "")
        assertEquals("missing source url, date, or hash", CatalogRules.rejection(row, null, domains))
        assertEquals(0, parseOfficialCatalog(catalogJson(rowJson(sourceUrl = ""))).rows.size)
    }

    @Test fun rejectNoDate() {
        val row = sample(retrievedAt = "")
        assertEquals("missing source url, date, or hash", CatalogRules.rejection(row, null, domains))
        assertEquals(0, parseOfficialCatalog(catalogJson(rowJson(retrievedAt = ""))).rows.size)
    }

    @Test fun rejectANonOfficialDomain() {
        val url = "https://example.com/big-mac.html"
        val row = sample(sourceUrl = url)
        assertEquals("missing source url, date, or hash", CatalogRules.rejection(row, null, domains))
        assertEquals(0, parseOfficialCatalog(catalogJson(rowJson(sourceUrl = url))).rows.size)
    }

    @Test fun bundledCatalogLoads33McdonaldsRows() {
        val catalog = loadBundledCatalog()
        val rows = catalog!!.rowsFor("mcdonalds", "US")
        assertEquals(33, rows.size)
        val bigMac = rows.single { it.officialName == "Big Mac" }
        assertEquals(45.0, bigMac.carbsG, 0.0)
        assertTrue(bigMac.sourceUrl.startsWith("https://www.mcdonalds.com/"))
        assertEquals("2026-12-02", bigMac.retrievedAt)
        assertTrue(bigMac.provenanceNote.contains("retrieved 2026-12-02"))
        assertTrue(catalog.rowsFor("starbucks", "US").isEmpty())
    }

    private fun sample(
        sourceUrl: String = "https://www.mcdonalds.com/us/en-us/product/big-mac.html",
        retrievedAt: String = "2026-12-02",
    ) = CatalogRow(
        catalogVersion = "2026-12-02",
        chainId = "mcdonalds",
        country = "US",
        itemId = "",
        officialName = "Big Mac",
        size = "",
        variant = "",
        carbsG = 45.0,
        fiberG = null,
        caloriesKcal = 580.0,
        proteinG = null,
        fatG = null,
        servingNote = "",
        sourceType = "browser_read",
        sourceUrl = sourceUrl,
        retrievedAt = retrievedAt,
        rawSha256 = "",
        rawFile = "",
        nameRawSha256 = "",
        nameRawFile = "",
        extractorVersion = "longboard-catalogs-1",
        calorieCheck = "skipped_macros_absent",
        evidenceLine = "",
        provenanceNote = "link+date only; retrieved 2026-12-02",
    )

    private fun rowJson(
        sourceUrl: String = "https://www.mcdonalds.com/us/en-us/product/big-mac.html",
        retrievedAt: String = "2026-12-02",
    ) = """
        {
          "catalog_version": "2026-12-02",
          "chain_id": "mcdonalds",
          "country": "US",
          "item_id": "",
          "official_name": "Big Mac",
          "size": "",
          "variant": "",
          "carbs_g": 45.0,
          "calories_kcal": 580.0,
          "source_type": "browser_read",
          "source_url": ${org.json.JSONObject.quote(sourceUrl)},
          "retrieved_at": ${org.json.JSONObject.quote(retrievedAt)},
          "raw_sha256": "",
          "extractor_version": "longboard-catalogs-1",
          "calorie_check": "skipped_macros_absent",
          "provenance_note": "link+date only; retrieved 2026-12-02"
        }
    """.trimIndent()

    private fun catalogJson(row: String) = """
        {
          "catalog_version": "2026-12-02",
          "extractor_version": "longboard-catalogs-1",
          "chains": [{
            "chain_id": "mcdonalds",
            "country": "US",
            "display_name": "McDonald's",
            "domains": ["mcdonalds.com"]
          }],
          "rows": [$row]
        }
    """.trimIndent()
}
