package io.insulinriver.cairn.test.ui.m1

import io.insulinriver.cairn.test.shadow.CATALOG_SCORE_MARGIN
import io.insulinriver.cairn.test.shadow.CATALOG_TOP_N
import io.insulinriver.cairn.test.shadow.KEY1_PROMPT_TEXT
import io.insulinriver.cairn.test.shadow.CatalogKey1
import io.insulinriver.cairn.test.shadow.CatalogRow
import io.insulinriver.cairn.test.shadow.CatalogRules
import io.insulinriver.cairn.test.shadow.Item
import io.insulinriver.cairn.test.shadow.ItemMapRow
import io.insulinriver.cairn.test.shadow.Key1Answer
import io.insulinriver.cairn.test.shadow.Key1Status
import io.insulinriver.cairn.test.shadow.OfficialCatalog
import io.insulinriver.cairn.test.shadow.Order
import io.insulinriver.cairn.test.shadow.ParsedReceiptItem
import io.insulinriver.cairn.test.shadow.ShowGrams
import io.insulinriver.cairn.test.shadow.UnavailableKey1
import io.insulinriver.cairn.test.shadow.alignToCatalog
import io.insulinriver.cairn.test.shadow.decideWithOfficialCatalog
import io.insulinriver.cairn.test.shadow.loadBundledCatalog
import io.insulinriver.cairn.test.shadow.loadItemMap
import io.insulinriver.cairn.test.shadow.loadNutrition
import io.insulinriver.cairn.test.shadow.mainClaim
import io.insulinriver.cairn.test.shadow.retrieveCandidates
import io.insulinriver.cairn.test.shadow.MatchCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneOffset
import java.time.ZonedDateTime

class M1OfficialCatalogTest {
    @Test fun eightPieceDoesNotSnapToTwenty() {
        val both = mapOf(
            pair("bk", "8 Pc. Chicken Nuggets"),
            pair("bk", "20 Pc. Chicken Nuggets"),
        )
        val onlyTwenty = mapOf(pair("bk", "20 Pc. Chicken Nuggets"))
        val eight = item("8 Pc. Chicken Nuggets")
        assertEquals("8 Pc. Chicken Nuggets", alignToCatalog("bk", eight, both))
        assertEquals("8 Pc. Chicken Nuggets", alignToCatalog("bk", eight, onlyTwenty))
        assertFalse(alignToCatalog("bk", eight, onlyTwenty) == "20 Pc. Chicken Nuggets")
    }

    @Test fun doubleQuarterPounderDoesNotSnapToSingle() {
        val both = mapOf(
            pair("mcdonalds", "Double Quarter Pounder with Cheese"),
            pair("mcdonalds", "Quarter Pounder with Cheese"),
        )
        val onlySingle = mapOf(pair("mcdonalds", "Quarter Pounder with Cheese"))
        val doubled = item("Double Quarter Pounder® with Cheese")
        assertEquals("Double Quarter Pounder with Cheese", alignToCatalog("mcdonalds", doubled, both))
        assertEquals("Double Quarter Pounder® with Cheese", alignToCatalog("mcdonalds", doubled, onlySingle))
        assertFalse(alignToCatalog("mcdonalds", doubled, onlySingle).contains("Quarter Pounder with Cheese") &&
            !alignToCatalog("mcdonalds", doubled, onlySingle).contains("Double"))
    }

    @Test fun smallDoesNotSnapWhenOnlyLargeExists() {
        val onlyLarge = mapOf(pair("wendys", "Large Fries"))
        val small = item("Small Fries")
        assertEquals("Small Fries", alignToCatalog("wendys", small, onlyLarge))
        val ten = item("10 Pc. Nuggets")
        val onlyTwenty = mapOf(pair("bk", "20 Pc. Nuggets"))
        assertEquals("10 Pc. Nuggets", alignToCatalog("bk", ten, onlyTwenty))
    }

    @Test fun tiedNamesFailClosed() {
        val hit = retrieveCandidates(
            "Noodle",
            listOf(MatchCandidate("bowl", "Noodle Bowl"), MatchCandidate("plate", "Noodle Plate")),
        )
        assertNull(hit.chosen)
        assertEquals("within the margin", hit.reason)
        assertTrue(hit.top.size <= CATALOG_TOP_N)
        assertTrue(CATALOG_SCORE_MARGIN > 0)
    }

    @Test fun ukFrostyKeysAreGoneAndUsSmallIs49() {
        val nutrition = loadNutrition(asset("nutrition/nutrition.json"), asset("nutrition/manifest.json"))
        val items = loadItemMap(asset("nutrition/item_map.csv"))
        listOf(
            "wendys.uk_jr_chocolate_frosty",
            "wendys.uk_regular_chocolate_frosty",
            "wendys.uk_large_chocolate_frosty",
        ).forEach { key ->
            assertFalse(nutrition.containsKey(key))
            assertFalse(items.values.any { it.nutritionKey == key })
        }
        assertFalse(nutrition.containsKey("wendys.us_small_chocolate_frosty"))
        val catalog = loadBundledCatalog()
        assertNotNull(catalog)
        assertTrue(catalog!!.rows.none { it.chainId == "wendys" })
    }

    @Test fun validatorRejectsAMissingSourceAndAPlantedCarb() {
        val raw = """{"name":"Oat Bar","carbohydrates":10,"calories":40,"protein":0,"totalFat":0}"""
        val good = sample("Oat Bar", 10.0, calories = 40.0, protein = 0.0, fat = 0.0)
        assertNull(CatalogRules.rejection(good, raw))
        assertEquals("missing source url, date, or hash", CatalogRules.rejection(good.copy(sourceUrl = ""), raw))
        assertEquals("missing source url, date, or hash", CatalogRules.rejection(good.copy(rawSha256 = ""), raw))
        assertEquals("missing source url, date, or hash", CatalogRules.rejection(good.copy(retrievedAt = ""), raw))
        assertEquals(
            "carb number is not in the stored raw source",
            CatalogRules.rejection(good.copy(carbsG = 99.0), raw),
        )
        assertEquals("quarantine", CatalogRules.calorieCheck(100.0, 0.0, 0.0, 0.0))
        assertEquals("ok", CatalogRules.calorieCheck(40.0, 10.0, 0.0, 0.0))
        assertEquals("skipped_macros_absent", CatalogRules.calorieCheck(null, 10.0, null, null))
        val bad = good.copy(caloriesKcal = 400.0, proteinG = 0.0, fatG = 0.0)
        assertEquals("calorie check quarantined this row", CatalogRules.rejection(bad, raw.replace("40", "400")))
    }

    @Test fun committedCatalogValidatesWithoutANetworkFetch() {
        val root = repoRoot()
        val process = ProcessBuilder("python3", "scripts/catalog/generate_catalog.py")
            .directory(root)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText()
        assertEquals(output, 0, process.waitFor())
        assertTrue(output, output.contains("catalog ok"))
    }

    @Test fun key2ShowsANumberOnlyWhenItIsUnambiguous() {
        val catalog = OfficialCatalog("test", "test", emptyList(), listOf(sample("Oat Bar", 12.0)))
        val order = order(Item("Oat Bar", 1))
        val shown = decideWithOfficialCatalog(order, catalog, key1 = UnavailableKey1)
        assertNull(shown.estCarbsG)
        assertNull(ShowGrams.preDoseTotal(shown.lines, mainClaim(shown.lines)))
        val agree = CatalogKey1 { _, candidates -> Key1Answer(Key1Status.CANDIDATE, candidates.first().id) }
        val agreed = decideWithOfficialCatalog(order, catalog, key1 = agree)
        assertEquals(12.0, agreed.estCarbsG!!, 0.0)
        assertEquals("all_official", agreed.rule)
        assertEquals(12, ShowGrams.preDoseTotal(agreed.lines, mainClaim(agreed.lines)))
    }

    @Test fun key1MustAgreeAndADisagreementShowsNothing() {
        val catalog = OfficialCatalog("test", "test", emptyList(), listOf(sample("Oat Bar", 12.0)))
        val order = order(Item("Oat Bar", 1))
        val agree = CatalogKey1 { _, candidates -> Key1Answer(Key1Status.CANDIDATE, candidates.first().id) }
        val agreed = decideWithOfficialCatalog(order, catalog, key1 = agree)
        assertEquals(12.0, agreed.estCarbsG!!, 0.0)
        val disagree = CatalogKey1 { _, _ -> Key1Answer(Key1Status.CANDIDATE, "someone-else") }
        val blocked = decideWithOfficialCatalog(order, catalog, key1 = disagree)
        assertNull(blocked.estCarbsG)
        assertNull(ShowGrams.preDoseTotal(blocked.lines, mainClaim(blocked.lines)))
        val none = CatalogKey1 { _, _ -> Key1Answer(Key1Status.NONE, null) }
        assertNull(decideWithOfficialCatalog(order, catalog, key1 = none).estCarbsG)
    }

    @Test fun aSizeConflictAndAnUnexplainedLineAndABadTotalShowNothing() {
        val catalog = OfficialCatalog(
            "test", "test", emptyList(),
            listOf(sample("Large Fries", 40.0, size = "large"), sample("Oat Bar", 12.0)),
        )
        val sized = decideWithOfficialCatalog(order(Item("Small Fries", 1)), catalog)
        assertNull(sized.estCarbsG)
        val mystery = decideWithOfficialCatalog(order(Item("Oat Bar", 1), Item("Mystery Soup", 1)), catalog)
        assertNull(mystery.estCarbsG)
        assertTrue(mystery.lines.any { it.name == "Mystery Soup" && it.rule == "unknown_not_counted" })
        assertNull(ShowGrams.preDoseTotal(mystery.lines, mainClaim(mystery.lines)))
        val priced = order(Item("Oat Bar", 1, priceCents = 500)).copy(subtotalCents = 100, taxCents = 0, totalCents = 100)
        val badPrices = decideWithOfficialCatalog(priced, catalog)
        assertNull(badPrices.estCarbsG)
        assertNull(ShowGrams.preDoseTotal(badPrices.lines, mainClaim(badPrices.lines)))
    }

    @Test fun mainCodeDoesNotHardCodeItemAliases() {
        val banned = listOf("chocfrsty", "chocfrosty", "Mpbcnchkcrs", "seaspot", "Spcy")
        val root = repoRoot().resolve("android/app/src/main/java")
        val hits = ArrayList<String>()
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            val text = file.readText()
            banned.filter { text.contains(it) }.forEach { word ->
                hits += "${file.relativeTo(repoRoot())}: $word"
            }
        }
        banned.filter { KEY1_PROMPT_TEXT.contains(it) }.forEach { word -> hits += "key1 prompt: $word" }
        assertTrue(hits.joinToString(), hits.isEmpty())
    }

    private fun sample(
        name: String,
        carbs: Double,
        size: String = "",
        calories: Double? = 48.0,
        protein: Double? = 0.0,
        fat: Double? = 0.0,
    ) = CatalogRow(
        catalogVersion = "test",
        chainId = "example",
        country = "US",
        itemId = name,
        officialName = name,
        size = size,
        variant = "",
        carbsG = carbs,
        fiberG = null,
        caloriesKcal = calories,
        proteinG = protein,
        fatG = fat,
        servingNote = "",
        sourceType = "api",
        sourceUrl = "https://example.official/nutrition?id=$name",
        retrievedAt = "2026-12-02",
        rawSha256 = "a".repeat(64),
        rawFile = "example.json",
        nameRawSha256 = "",
        nameRawFile = "",
        extractorVersion = "test",
        calorieCheck = "ok",
        evidenceLine = "",
    )

    private fun order(vararg items: Item) = Order(
        messageId = "example",
        chain = "example",
        store = "Example",
        localTime = ZonedDateTime.of(2026, 12, 2, 12, 0, 0, 0, ZoneOffset.UTC),
        timeSource = "example",
        orderNumber = "1",
        items = items.toList(),
    )

    private fun item(name: String) = ParsedReceiptItem(name, name, null, 1, null, 0.9)

    private fun pair(chain: String, name: String) = (chain to name) to ItemMapRow("example.item", "main")

    private fun asset(name: String): String {
        val candidates = listOf(File("src/main/assets/$name"), File("android/app/src/main/assets/$name"))
        return candidates.first { it.isFile }.readText()
    }

    private fun repoRoot(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null && !File(dir, "android/app/build.gradle.kts").isFile) dir = dir.parentFile
        return dir ?: error("repo root not found")
    }
}
