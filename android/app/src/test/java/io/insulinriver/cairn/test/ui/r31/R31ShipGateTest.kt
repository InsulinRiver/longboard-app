package io.insulinriver.cairn.test.ui.r31

import io.insulinriver.cairn.test.gmail.pickReceiptLogo
import io.insulinriver.cairn.test.shadow.TestEmail
import io.insulinriver.cairn.test.shadow.addsUp
import io.insulinriver.cairn.test.shadow.loadItemMap
import io.insulinriver.cairn.test.shadow.loadModifierMap
import io.insulinriver.cairn.test.shadow.loadNutrition
import io.insulinriver.cairn.test.shadow.onTap
import io.insulinriver.cairn.test.shadow.parse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant

/** Hermetic ship gate for the bundled redacted TEST mail. No network, no git, no clock. */
class R31ShipGateTest {
    @Test fun logoIsTheGoldenArchesNotTheBannerOrTracker() {
        val html = fixture()
        val logo = pickReceiptLogo(TestEmail.FROM, html)
        assertNotNull(logo)
        assertEquals("https://example.invalid/example-mark.png", logo!!.src)
        assertEquals("McDonald's", logo.alt)
        assertFalse(logo.src.contains("awstrack.me"))
    }

    @Test fun mobileOrderAddsUpAndFoldsThePricedAdd() {
        val order = parse(TestEmail.receipt(fixture()))
        assertTrue(addsUp(order))
        assertEquals(317, order.subtotalCents)
        assertEquals(19, order.taxCents)
        assertEquals(336, order.totalCents)
        assertEquals(listOf("Large Caramel Frappé", "Vanilla Cone"), order.items.map { it.name })
        val frappe = order.items[0]
        val cone = order.items[1]
        assertEquals(118, frappe.priceCents)
        assertEquals(199, cone.priceCents)
        assertEquals(listOf("ADD (2) Espresso Shot"), frappe.modifiers.map { it.text })
        assertFalse(order.items.any { it.name == "Large Frappé" })
        assertFalse(frappe.name.endsWith("1P"))
    }

    @Test fun frappeAndConeUseOfficialMcdonaldsCarbs() {
        val assessed = TestEmail.run(fixture(), nutrition(), items(), mods()).assessed
        assertNotEqualsParseIncomplete(assessed.rule)
        val frappe = assessed.lines.single { it.name == "Large Caramel Frappé" }
        val cone = assessed.lines.single { it.name == "Vanilla Cone" }
        val shot = assessed.lines.single { it.name == "ADD (2) Espresso Shot" }
        assertEquals(94.0, frappe.carbsG)
        assertEquals(33.0, cone.carbsG)
        assertTrue(frappe.source.orEmpty(), frappe.source.orEmpty().contains("https://www.mcdonalds.com/us/en-us/product/frappe-caramel-large.html"))
        assertTrue(cone.source.orEmpty(), cone.source.orEmpty().contains("https://www.mcdonalds.com/us/en-us/product/vanilla-cone.html"))
        assertTrue(frappe.source.orEmpty().contains("retrieved 2026-11-28"))
        assertTrue(cone.source.orEmpty().contains("retrieved 2026-11-28"))
        assertEquals("unknown_not_counted", shot.rule)
        assertEquals(null, shot.carbsG)
        val whenAt = Instant.parse("2026-11-28T20:00:00Z")
        val tap = onTap(
            assessed,
            "yes",
            "test-email",
            whenAt,
            whenAt,
            "tap-1",
            "this-phone",
            "this-phone",
            emptySet(),
            emptySet(),
        )
        assertFalse(tap.allOfficial)
        assertEquals(null, tap.grams)
        assertTrue(tap.openAaps)
        assertEquals(
            "Official so far: 127 g (Large Caramel Frappé and Vanilla Cone). Count ADD (2) Espresso Shot yourself in AAPS.",
            tap.text,
        )
    }

    @Test fun oneLineLayoutStripsPointsAndFoldsAdd() {
        val body = """
            Order# EX99
            11/28/2026
            12:49:47 PM
            Example Store
            100 EXAMPLE RD
            Large Caramel Frappé 1P Qty 1 ${'$'}0.00
            ADD (2) Espresso Shot ${'$'}1.18
            Vanilla Cone Qty 1 ${'$'}1.99
            Subtotal
            ${'$'} 3.17
            Tax Rate
            Base for Tax
            Tax Amount
            6.0
            3.17
            ${'$'} 0.19
            Total
            ${'$'} 3.36
        """.trimIndent()
        val order = parse(io.insulinriver.cairn.test.shadow.Receipt("one-line", TestEmail.FROM, TestEmail.DATE_UTC, body))
        assertEquals(listOf("Large Caramel Frappé", "Vanilla Cone"), order.items.map { it.name })
        assertEquals(118, order.items[0].priceCents)
        assertEquals("ADD (2) Espresso Shot", order.items[0].modifiers.single().text)
        assertTrue(addsUp(order))
    }

    private fun assertNotEqualsParseIncomplete(rule: String) {
        assertTrue(rule, rule != "parse_incomplete")
    }

    private fun nutrition() = loadNutrition(asset("nutrition/nutrition.json"), asset("nutrition/manifest.json"))
    private fun items() = loadItemMap(asset("nutrition/item_map.csv"))
    private fun mods() = loadModifierMap(asset("nutrition/modifier_map.csv"))
    private fun fixture() = asset(TestEmail.ASSET)
    private fun asset(path: String) = File("src/main/assets").resolve(path).readText()
}
