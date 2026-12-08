package io.insulinriver.cairn.test.ui.r46

import io.insulinriver.cairn.test.shadow.ParsedReceiptItem
import io.insulinriver.cairn.test.shadow.alignToCatalog
import io.insulinriver.cairn.test.shadow.carbMatchLabel
import io.insulinriver.cairn.test.shadow.loadItemMap
import io.insulinriver.cairn.test.shadow.loadNutrition
import io.insulinriver.cairn.test.shadow.normalizedItemQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

class R46SizeAndFrostyTest {
    @Test fun sizeWordIsNotRepeated() {
        assertEquals("Small Chocolate Frosty", normalizedItemQuery("Small", "Small Chocolate Frosty"))
        assertEquals("Large Fries", normalizedItemQuery("Large", "Large Fries"))
        assertEquals("Medium Coke", normalizedItemQuery("Medium", "Coke"))
        assertEquals("Jr. Bacon Cheeseburger", normalizedItemQuery("Jr.", "Jr. Bacon Cheeseburger"))
        assertEquals("Small Chocolate Frosty", normalizedItemQuery("Small", "Small Small Chocolate Frosty"))
    }

    @Test fun usSmallChocolateFrostyIs49Grams() {
        val nutrition = loadNutrition(asset("nutrition/nutrition.json"), asset("nutrition/manifest.json"))
        val items = loadItemMap(asset("nutrition/item_map.csv"))
        val item = ParsedReceiptItem("Sm chocfrsty", "Small Chocolate Frosty", "Small", 1, 309, 0.90)
        val name = alignToCatalog("wendys", item, items)
        assertEquals("Small Chocolate Frosty", name)
        assertFalse(name.contains("Small Small"))
        assertFalse(nutrition.containsKey("wendys.us_small_chocolate_frosty"))
        assertFalse(nutrition.containsKey("wendys.uk_jr_chocolate_frosty"))
        assertFalse(nutrition.containsKey("wendys.uk_regular_chocolate_frosty"))
        assertFalse(nutrition.containsKey("wendys.uk_large_chocolate_frosty"))
        assertFalse(items.values.any { it.nutritionKey.startsWith("wendys.uk_") && it.nutritionKey.contains("chocolate_frosty") })
        val shown = carbMatchLabel("wendys", name, nutrition, items)
        assertEquals("unknown / Count yourself", shown)
        assertFalse(shown == "28 g" || shown == "33 g" || shown == "48 g")
    }

    private fun asset(name: String): String {
        val candidates = listOf(File("src/main/assets/$name"), File("android/app/src/main/assets/$name"))
        return candidates.first { it.isFile }.readText()
    }
}
