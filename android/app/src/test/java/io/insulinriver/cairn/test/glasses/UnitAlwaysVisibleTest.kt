package io.insulinriver.cairn.test.glasses

import io.insulinriver.cairn.test.model.parseBodies
import io.insulinriver.cairn.test.model.present
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class UnitAlwaysVisibleTest {
    private val zone = ZoneId.of("UTC")
    private val now = Instant.parse("2026-11-24T18:00:00Z")

    @Test fun unitStaysOnEveryMgdlAndMmolFrame() {
        for (mg in listOf(69, 100, 142, 200)) {
            val card = card(mg.toDouble(), mgdl = true)
            assertTrue("$mg glasses line ${card.glucoseLine}", card.glucoseLine.contains("mg/dL"))
            assertEquals("mg/dL", phone(mg.toDouble(), "mg/dl").unitsLabel)
        }
        for (mmol in listOf(3.8, 5.5, 7.9, 11.1)) {
            val card = card(mmol * 18.0, mgdl = false)
            assertTrue("$mmol glasses line ${card.glucoseLine}", card.glucoseLine.contains("mmol/L"))
            assertEquals("mmol/L", phone(mmol * 18.0, "mmol").unitsLabel)
        }
    }

    private fun card(mgdlValue: Double, mgdl: Boolean): GlassesCard {
        val at = now.minusSeconds(120).toEpochMilli()
        val entries = """[{"type":"sgv","sgv":$mgdlValue,"date":$at,"direction":"Flat"}]"""
        val stamp = now.minusSeconds(180).toString()
        val device = """[{"created_at":"$stamp","openaps":{"iob":{"iob":1.2,"time":"$stamp"}}}]"""
        return GlassesEngine.card(entries, device, "[]", now.toEpochMilli(), mgdl, if (mgdl) 70.0 else 3.9, if (mgdl) 180.0 else 10.0, true)
    }

    private fun phone(mgdlValue: Double, units: String) = present(
        parseBodies(
            """{"settings":{"units":"$units"}}""",
            """[{"type":"sgv","sgv":$mgdlValue,"date":${now.minusSeconds(120).toEpochMilli()},"direction":"Flat"}]""",
            "[]",
            "[]",
        ),
        now,
        false,
        null,
        zone,
    )
}
