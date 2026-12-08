package io.insulinriver.cairn.test.glasses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class GlassesStateTest {
    private val t = Instant.parse("2026-11-24T18:00:00Z").toEpochMilli()

    @Test fun normalMgdl() {
        val card = reading(142, "Flat", minutes(3), 1.2, minutes(4))
        assertEquals("Glucose 142, steady, 3 minutes ago. IOB 1.2 units, 4 minutes ago.", card.spoken)
        assertEquals("142 mg/dL, steady, 3 min ago", card.glucoseLine)
        assertEquals("IOB 1.2 U, 4 min ago", card.iobLine)
        assertEquals("GREEN", card.color)
        assertEquals("NEUTRAL", card.iobColor)
        assertFalse(card.graphNull)
    }

    @Test fun normalMmol() {
        val card = reading(7.8 * 18.0, "FortyFiveUp", minutes(2), 1.2, minutes(4), mgdl = false)
        assertEquals("Glucose 7.8, rising slowly, 2 minutes ago. IOB 1.2 units, 4 minutes ago.", card.spoken)
        assertEquals("7.8 mmol/L, rising slowly, 2 min ago", card.glucoseLine)
        assertEquals("IOB 1.2 U, 4 min ago", card.iobLine)
        assertEquals("GREEN", card.color)
    }

    @Test fun lowPlain() {
        val card = reading(62, "FortyFiveDown", minutes(2), 0.4, minutes(3))
        assertEquals("Glucose 62, falling slowly, 2 minutes ago. IOB 0.4 units, 3 minutes ago.", card.spoken)
        assertEquals("62 mg/dL, falling slowly, 2 min ago", card.glucoseLine)
        assertEquals("IOB 0.4 U, 3 min ago", card.iobLine)
        assertEquals("ROSE", card.color)
    }

    @Test fun negativeIob() {
        val card = reading(142, "Flat", minutes(3), -0.3, minutes(4))
        assertEquals("Glucose 142, steady, 3 minutes ago. IOB minus 0.3 units, 4 minutes ago.", card.spoken)
        assertEquals("IOB \u22120.3 U, 4 min ago", card.iobLine)
        assertFalse(card.iobLine.contains('-'))
    }

    @Test fun iobTwoDecimalsAndZero() {
        val minusFour = reading(142, "Flat", minutes(3), -0.04, minutes(4))
        assertEquals("IOB minus 0.04 units, 4 minutes ago.", minusFour.spoken.substringAfter(". "))
        assertEquals("IOB \u22120.04 U, 4 min ago", minusFour.iobLine)
        val plusFour = reading(142, "Flat", minutes(3), 0.04, minutes(4))
        assertEquals("IOB 0.04 units, 4 minutes ago.", plusFour.spoken.substringAfter(". "))
        assertEquals("IOB 0.04 U, 4 min ago", plusFour.iobLine)
        assertFalse(plusFour.spoken.contains("minus"))
        val tiny = reading(142, "Flat", minutes(3), -0.004, minutes(4))
        assertEquals("IOB 0.0 units, 4 minutes ago.", tiny.spoken.substringAfter(". "))
        assertEquals("IOB 0.0 U, 4 min ago", tiny.iobLine)
        assertFalse(tiny.spoken.contains("minus"))
        val zero = reading(142, "Flat", minutes(3), 0.0, minutes(4))
        assertEquals("IOB 0.0 units, 4 minutes ago.", zero.spoken.substringAfter(". "))
        assertEquals("IOB 0.0 U, 4 min ago", zero.iobLine)
    }

    @Test fun glucoseAgeBoundaries() {
        val fresh = reading(142, "Flat", 14 * 60 + 59, 1.2, minutes(4))
        assertEquals("Glucose 142, steady, 14 minutes ago. IOB 1.2 units, 4 minutes ago.", fresh.spoken)
        assertFalse(fresh.graphNull)
        val stale = reading(142, "Flat", 15 * 60, 1.2, minutes(4))
        assertEquals("No recent glucose. Last reading 15 minutes ago. IOB 1.2 units, 4 minutes ago.", stale.spoken)
        assertEquals("No recent glucose. Last reading 15 minutes ago.", stale.glucoseLine)
        assertEquals("NEUTRAL", stale.color)
        assertTrue(stale.graphNull)
        val almostHour = reading(142, "Flat", 59 * 60 + 59, 1.2, minutes(4))
        assertEquals("No recent glucose. Last reading 59 minutes ago.", almostHour.glucoseLine)
        val hour = reading(142, "Flat", 60 * 60, 1.2, 60 * 60)
        assertEquals("No recent glucose. Last reading over an hour ago. Can't confirm IOB. Check AAPS.", hour.spoken)
        assertEquals("No recent glucose. Last reading over an hour ago.", hour.glucoseLine)
        assertEquals("Can't confirm IOB. Check AAPS.", hour.iobLine)
        assertTrue(hour.graphNull)
    }

    @Test fun iobAgeBoundaries() {
        val shown = reading(142, "Flat", minutes(3), 1.2, 9 * 60 + 59)
        assertEquals("IOB 1.2 units, 9 minutes ago.", shown.spoken.substringAfter(". "))
        assertEquals("IOB 1.2 U, 9 min ago", shown.iobLine)
        val hidden = reading(142, "Flat", minutes(3), 1.2, 10 * 60)
        assertEquals("Glucose 142, steady, 3 minutes ago. Can't confirm IOB. Check AAPS.", hidden.spoken)
        assertEquals("Can't confirm IOB. Check AAPS.", hidden.iobLine)
        assertEquals("GREEN", hidden.color)
    }

    @Test fun futureGlucose() {
        val ok = at(142, "Flat", t + 2 * 60_000, 1.2, t - minutes(4) * 1000)
        assertTrue(ok.spoken.startsWith("Glucose 142, steady,"))
        assertFalse(ok.spoken.contains("Can't read"))
        val late = at(142, "Flat", t + 2 * 60_000 + 1_000, 1.2, t - minutes(4) * 1000)
        assertEquals("Can't read glucose. Check your CGM app. IOB 1.2 units, 4 minutes ago.", late.spoken)
        assertEquals("NEUTRAL", late.color)
        assertTrue(late.graphNull)
    }

    @Test fun sensorLimitsAndUnknown() {
        val high = sensor("HIGH", minutes(3), 1.2, minutes(4))
        assertEquals("Glucose reads HIGH, 3 minutes ago. IOB 1.2 units, 4 minutes ago.", high.spoken)
        assertEquals("Glucose reads HIGH, 3 minutes ago", high.glucoseLine)
        assertEquals("AMBER", high.color)
        assertFalse(high.graphNull)
        val low = sensor("LOW", minutes(3), 0.4, minutes(3))
        assertEquals("Glucose reads LOW, 3 minutes ago. IOB 0.4 units, 3 minutes ago.", low.spoken)
        assertEquals("Glucose reads LOW, 3 minutes ago", low.glucoseLine)
        assertEquals("ROSE", low.color)
        assertFalse(low.graphNull)
        val highCode = sensor(401, minutes(3), 1.2, minutes(4))
        assertEquals("AMBER", highCode.color)
        assertTrue(highCode.spoken.startsWith("Glucose reads HIGH,"))
        val lowCode = sensor(39, minutes(3), 0.4, minutes(3))
        assertEquals("ROSE", lowCode.color)
        assertTrue(lowCode.spoken.startsWith("Glucose reads LOW,"))
        val unknown = sensor("ERR", minutes(3), 1.2, minutes(4))
        assertEquals("Can't read glucose. Check your CGM app. IOB 1.2 units, 4 minutes ago.", unknown.spoken)
        assertEquals("NEUTRAL", unknown.color)
        assertTrue(unknown.graphNull)
    }

    @Test fun sevenTrendsAndAMissingWord() {
        val words = mapOf(
            "DoubleUp" to "rising fast",
            "SingleUp" to "rising",
            "FortyFiveUp" to "rising slowly",
            "Flat" to "steady",
            "FortyFiveDown" to "falling slowly",
            "SingleDown" to "falling",
            "DoubleDown" to "falling fast",
        )
        for ((direction, word) in words) {
            val card = reading(142, direction, minutes(3), 1.2, minutes(4))
            assertEquals("Glucose 142, $word, 3 minutes ago. IOB 1.2 units, 4 minutes ago.", card.spoken)
            assertEquals("142 mg/dL, $word, 3 min ago", card.glucoseLine)
        }
        val missing = reading(142, null, minutes(3), 1.2, minutes(4))
        assertEquals("Glucose 142, 3 minutes ago. IOB 1.2 units, 4 minutes ago.", missing.spoken)
        assertEquals("142 mg/dL, 3 min ago", missing.glucoseLine)
        val unknown = reading(142, "NOT COMPUTABLE", minutes(3), 1.2, minutes(4))
        assertEquals("Glucose 142, 3 minutes ago. IOB 1.2 units, 4 minutes ago.", unknown.spoken)
    }

    @Test fun shortAges() {
        assertEquals("under a minute ago", ageWord(reading(142, "Flat", 59, 1.2, minutes(4))))
        assertEquals("1 minute ago", ageWord(reading(142, "Flat", 60, 1.2, minutes(4))))
        assertEquals("1 min ago", ageHud(reading(142, "Flat", 60, 1.2, minutes(4))))
        assertEquals("1 minute ago", ageWord(reading(142, "Flat", 119, 1.2, minutes(4))))
        assertEquals("2 minutes ago", ageWord(reading(142, "Flat", 120, 1.2, minutes(4))))
        assertEquals("2 min ago", ageHud(reading(142, "Flat", 120, 1.2, minutes(4))))
    }

    @Test fun noNetworkOnEachMissingBody() {
        val device = device(1.2, t - minutes(4) * 1000)
        val entries = entries(142, "Flat", t - minutes(3) * 1000)
        val treatments = "[]"
        for ((e, d, tr) in listOf(
            Triple(null, device, treatments),
            Triple(entries, null, treatments),
            Triple(entries, device, null),
        )) {
            val card = GlassesHarness.card(e, d, tr, t, true, 70.0, 180.0, true)
            assertEquals("Can't reach Nightscout. Check AAPS.", card.spoken)
            assertEquals("Can't reach Nightscout. Check AAPS.", card.glucoseLine)
            assertEquals("", card.iobLine)
            assertEquals("NEUTRAL", card.color)
            assertEquals("NEUTRAL", card.iobColor)
            assertTrue(card.graphNull)
        }
    }

    @Test fun newerBolusWhilePhoneClockIsBehind() {
        val bolusAt = t + 5 * 60_000
        val card = at(118, "SingleUp", t - minutes(2) * 1000, 1.2, t - 60_000, treatments(bolus("SMB", bolusAt)))
        assertEquals("Glucose 118, rising, 2 minutes ago. IOB updating. Check AAPS.", card.spoken)
        assertEquals("118 mg/dL, rising, 2 min ago", card.glucoseLine)
        assertEquals("IOB updating. Check AAPS.", card.iobLine)
        assertEquals("GREEN", card.color)
    }

    @Test fun fullTreatmentsPageWithoutProofCannotConfirm() {
        val iobAt = t - 60_000
        val oldest = iobAt - 4 * 60_000
        val card = at(142, "Flat", t - minutes(3) * 1000, 1.2, iobAt, page(oldest, 200, bolus("Bolus", iobAt + 30_000)))
        assertEquals("Can't confirm IOB. Check AAPS.", card.iobLine)
        assertTrue(card.spoken.endsWith("Can't confirm IOB. Check AAPS."))
    }

    @Test fun emptyTreatmentsPageIsProof() {
        val card = reading(142, "Flat", minutes(3), 1.2, minutes(4))
        assertEquals("IOB 1.2 U, 4 min ago", card.iobLine)
    }

    @Test fun colorsFollowTheDisplayedNumberAndTheSetting() {
        assertEquals("ROSE", reading(69, "Flat", minutes(3), 1.2, minutes(4)).color)
        assertEquals("GREEN", reading(70, "Flat", minutes(3), 1.2, minutes(4)).color)
        assertEquals("GREEN", reading(180, "Flat", minutes(3), 1.2, minutes(4)).color)
        assertEquals("AMBER", reading(181, "Flat", minutes(3), 1.2, minutes(4)).color)
        assertEquals("ROSE", reading(3.8 * 18.0, "Flat", minutes(3), 1.2, minutes(4), mgdl = false).color)
        assertEquals("GREEN", reading(3.9 * 18.0, "Flat", minutes(3), 1.2, minutes(4), mgdl = false).color)
        assertEquals("GREEN", reading(10.0 * 18.0, "Flat", minutes(3), 1.2, minutes(4), mgdl = false).color)
        assertEquals("AMBER", reading(10.1 * 18.0, "Flat", minutes(3), 1.2, minutes(4), mgdl = false).color)
        assertEquals("ROSE", reading(89, "DoubleDown", minutes(3), 1.2, minutes(4), low = 90.0, high = 140.0).color)
        assertEquals("GREEN", reading(90, "DoubleDown", minutes(3), 1.2, minutes(4), low = 90.0, high = 140.0).color)
        assertEquals("GREEN", reading(140, "DoubleDown", minutes(3), 1.2, minutes(4), low = 90.0, high = 140.0).color)
        assertEquals("AMBER", reading(141, "DoubleDown", minutes(3), 1.2, minutes(4), low = 90.0, high = 140.0).color)
        assertEquals("NEUTRAL", reading(142, "Flat", 22 * 60, 1.2, minutes(4)).iobColor)
        assertEquals("NEUTRAL", sensor("HIGH", minutes(3), 1.2, minutes(4)).iobColor)
    }

    private fun minutes(n: Int) = n * 60L

    private fun ageWord(card: CardView) = card.spoken.substringAfter("steady, ").substringBefore('.')
    private fun ageHud(card: CardView) = card.glucoseLine.substringAfter("steady, ")
    private fun reading(
        sgv: Number,
        direction: String?,
        ageSeconds: Number,
        iob: Double,
        iobAgeSeconds: Number,
        mgdl: Boolean = true,
        low: Double = if (mgdl) 70.0 else 3.9,
        high: Double = if (mgdl) 180.0 else 10.0,
    ): CardView = at(sgv, direction, t - ageSeconds.toLong() * 1000, iob, t - iobAgeSeconds.toLong() * 1000, "[]", mgdl, low, high)

    private fun at(
        sgv: Number,
        direction: String?,
        glucoseAt: Long,
        iob: Double,
        iobAt: Long,
        treatments: String = "[]",
        mgdl: Boolean = true,
        low: Double = if (mgdl) 70.0 else 3.9,
        high: Double = if (mgdl) 180.0 else 10.0,
    ): CardView = GlassesHarness.card(
        entries(sgv.toDouble(), direction, glucoseAt),
        device(iob, iobAt),
        treatments,
        t,
        mgdl,
        low,
        high,
        true,
    )

    private fun sensor(sgv: Any, ageSeconds: Number, iob: Double, iobAgeSeconds: Number): CardView {
        val at = t - ageSeconds.toLong() * 1000
        return GlassesHarness.card(
            entriesRaw(sgv, "Flat", at),
            device(iob, t - iobAgeSeconds.toLong() * 1000),
            "[]",
            t,
            true,
            70.0,
            180.0,
            true,
        )
    }

    private fun entries(sgv: Number, direction: String?, at: Long): String = entriesRaw(sgv.toDouble(), direction, at)

    private fun entriesRaw(sgv: Any, direction: String?, at: Long): String {
        val value = if (sgv is String) "\"$sgv\"" else sgv.toString()
        val dir = if (direction == null) "" else ",\"direction\":\"$direction\""
        return """[{"type":"sgv","sgv":$value,"date":$at$dir}]"""
    }

    private fun device(iob: Double, at: Long): String {
        val stamp = Instant.ofEpochMilli(at).toString()
        return """[{"created_at":"$stamp","openaps":{"iob":{"iob":$iob,"time":"$stamp"}}}]"""
    }

    private fun bolus(event: String, at: Long): String {
        val stamp = Instant.ofEpochMilli(at).toString()
        return """{"eventType":"$event","created_at":"$stamp","insulin":0.1}"""
    }

    private fun treatments(row: String) = "[$row]"

    private fun page(oldest: Long, count: Int, extra: String): String {
        val rows = ArrayList<String>()
        rows += extra
        for (i in 0 until count - 1) {
            val at = oldest + i * 1000L
            val stamp = Instant.ofEpochMilli(at).toString()
            rows += """{"eventType":"Note","created_at":"$stamp"}"""
        }
        return rows.joinToString(prefix = "[", postfix = "]", separator = ",")
    }
}
