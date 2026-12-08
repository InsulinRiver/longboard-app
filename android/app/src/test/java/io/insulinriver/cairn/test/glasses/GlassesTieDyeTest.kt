package io.insulinriver.cairn.test.glasses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant

/**
 * Tie-dye band. Locked before the renderer exists. The stop list is the recipe.
 */
class GlassesTieDyeTest {
    private val t = Instant.parse("2026-11-24T18:00:00Z").toEpochMilli()

    @Test fun bandEdgesAndUnchangedRangeEdges() {
        assertEquals("GREEN", mg(74, "Flat").color)
        assertEquals("TIE_DYE", mg(75, "FortyFiveUp").color)
        assertEquals("TIE_DYE", mg(105, "FortyFiveDown").color)
        assertEquals("GREEN", mg(106, "Flat").color)
        assertEquals("GREEN", mmol(4.1, "Flat").color)
        assertEquals("TIE_DYE", mmol(4.2, "Flat").color)
        assertEquals("TIE_DYE", mmol(5.8, "SingleUp").color)
        assertEquals("GREEN", mmol(5.9, "Flat").color)
        assertEquals("ROSE", mg(69, "Flat").color)
        assertEquals("GREEN", mg(70, "Flat").color)
        assertEquals("GREEN", mg(180, "Flat").color)
        assertEquals("AMBER", mg(181, "Flat").color)
    }

    @Test fun limitsSensorAndMissingBodiesNeverTieDye() {
        assertEquals("AMBER", sensor("HIGH").color)
        assertEquals("ROSE", sensor("LOW").color)
        assertEquals("NEUTRAL", mg(92, "Flat", ageSeconds = 22 * 60).color)
        assertEquals("NEUTRAL", sensor("ERR").color)
        val offline = GlassesHarness.card(null, null, null, t, true, 70.0, 180.0, true)
        assertEquals("NEUTRAL", offline.color)
        assertEquals("GREEN", mg(92, "Flat", enabled = false).color)
    }

    @Test fun trendGateMgdlAndMmol() {
        assertEquals("GREEN", mg(78, "DoubleDown").color)
        assertEquals("GREEN", mg(78, "SingleDown").color)
        assertEquals("TIE_DYE", mg(78, "FortyFiveDown").color)
        assertEquals("GREEN", mg(78, null).color)
        assertEquals("TIE_DYE", mg(78, "DoubleUp").color)
        assertEquals("TIE_DYE", mg(78, "SingleUp").color)
        assertEquals("TIE_DYE", mg(78, "FortyFiveUp").color)
        assertEquals("TIE_DYE", mg(78, "Flat").color)
        assertEquals("GREEN", mmol(4.3, "DoubleDown").color)
        assertEquals("GREEN", mmol(4.3, "SingleDown").color)
        assertEquals("TIE_DYE", mmol(4.3, "FortyFiveDown").color)
        assertEquals("GREEN", mmol(4.3, null).color)
    }

    @Test fun addendumFramesKeepTheSpokenSentence() {
        val steady = mg(92, "Flat")
        assertEquals("Glucose 92, steady, 3 minutes ago. IOB 1.2 units, 4 minutes ago.", steady.spoken)
        assertEquals("92 mg/dL, steady, 3 min ago", steady.glucoseLine)
        assertEquals("TIE_DYE", steady.color)
        val edge = mg(75, "FortyFiveUp", ageSeconds = 2 * 60, iob = 0.6, iobAge = 3 * 60)
        assertEquals("Glucose 75, rising slowly, 2 minutes ago. IOB 0.6 units, 3 minutes ago.", edge.spoken)
        val highEdge = mg(105, "FortyFiveDown", iob = 0.9)
        assertEquals("Glucose 105, falling slowly, 3 minutes ago. IOB 0.9 units, 4 minutes ago.", highEdge.spoken)
        val mmolCard = mmol(5.1, "Flat", ageSeconds = 2 * 60)
        assertEquals("Glucose 5.1, steady, 2 minutes ago. IOB 1.2 units, 4 minutes ago.", mmolCard.spoken)
        assertEquals("5.1 mmol/L, steady, 2 min ago", mmolCard.glucoseLine)
        val plain = mg(74, "Flat", iob = 0.6)
        assertEquals("Glucose 74, steady, 3 minutes ago. IOB 0.6 units, 4 minutes ago.", plain.spoken)
        assertEquals("GREEN", plain.color)
        val above = mg(106, "Flat", iob = 0.9)
        assertEquals("106 mg/dL, steady, 3 min ago", above.glucoseLine)
        val fast = mg(78, "DoubleDown", ageSeconds = 2 * 60, iob = 0.6, iobAge = 3 * 60)
        assertEquals("Glucose 78, falling fast, 2 minutes ago. IOB 0.6 units, 3 minutes ago.", fast.spoken)
        assertEquals("GREEN", fast.color)
        val slow = mg(78, "FortyFiveDown", ageSeconds = 2 * 60, iob = 0.6, iobAge = 3 * 60)
        assertEquals("Glucose 78, falling slowly, 2 minutes ago. IOB 0.6 units, 3 minutes ago.", slow.spoken)
        assertEquals("TIE_DYE", slow.color)
        val bare = mg(92, null)
        assertEquals("Glucose 92, 3 minutes ago. IOB 1.2 units, 4 minutes ago.", bare.spoken)
        assertEquals("92 mg/dL, 3 min ago", bare.glucoseLine)
        assertEquals("GREEN", bare.color)
    }

    @Test fun recipeIsTheFiveStopsAt110Degrees() {
        assertEquals(
            listOf(0x8DD2DA to 10.0, 0xC0E0CB to 30.0, 0xF8EAB0 to 50.0, 0xFAA826 to 70.0, 0xF3A3BC to 90.0),
            GlassesHarness.tieStops(),
        )
        assertEquals(110.0, GlassesHarness.tieAngle()!!, 0.0)
        assertEquals(true, GlassesHarness.tieEnabled())
        assertEquals(75, GlassesHarness.tieBand()!![0])
        assertEquals(105, GlassesHarness.tieBand()!![1])
        assertEquals(4.2, GlassesHarness.tieMmolBand()!![0], 0.0)
        assertEquals(5.8, GlassesHarness.tieMmolBand()!![1], 0.0)
        assertEquals(
            setOf("DOUBLE_UP", "SINGLE_UP", "FORTY_FIVE_UP", "FLAT", "FORTY_FIVE_DOWN"),
            GlassesHarness.tieTrends(),
        )
        assertEquals(0x8DD2DA, GlassesHarness.colorAt(0.0)!! and 0xFFFFFF)
        assertEquals(0x8DD2DA, GlassesHarness.colorAt(0.05)!! and 0xFFFFFF)
        assertEquals(0x8DD2DA, GlassesHarness.colorAt(0.10)!! and 0xFFFFFF)
        assertEquals(0xA9D9D3, GlassesHarness.colorAt(0.20)!! and 0xFFFFFF)
        assertEquals(0xC0E0CB, GlassesHarness.colorAt(0.30)!! and 0xFFFFFF)
        assertEquals(0xF8EAB0, GlassesHarness.colorAt(0.50)!! and 0xFFFFFF)
        assertEquals(0xFAA826, GlassesHarness.colorAt(0.70)!! and 0xFFFFFF)
        assertEquals(0xF3A3BC, GlassesHarness.colorAt(0.90)!! and 0xFFFFFF)
        assertEquals(0xF3A3BC, GlassesHarness.colorAt(1.0)!! and 0xFFFFFF)
    }

    @Test fun pngIsDeterministic() {
        val first = GlassesHarness.png("78")
        val second = GlassesHarness.png("78")
        assertNotNull(first)
        assertNotNull(second)
        assertTrue(first!!.size > 8)
        assertEquals(0x89.toByte(), first[0])
        assertEquals(0x50.toByte(), first[1])
        assertEquals(0x4E.toByte(), first[2])
        assertEquals(0x47.toByte(), first[3])
        assertTrue(first.contentEquals(second))
    }

    @Test fun noMotionApiAndNoPraiseWords() {
        val bannedApi = listOf(
            "android.animation",
            "ValueAnimator",
            "ObjectAnimator",
            "AnimatorSet",
            "ViewPropertyAnimator",
            "AnimationUtils",
            "androidx.compose.animation",
        )
        val praise = Regex("""(?i)\b(ideal|perfect|target|goal)\b""")
        for (file in sources()) {
            val text = file.readText()
            for (api in bannedApi) assertFalse("${file.name} $api", text.contains(api))
            assertFalse(file.name, praise.containsMatchIn(text))
        }
    }

    private fun mg(
        sgv: Int,
        direction: String?,
        ageSeconds: Long = 3 * 60,
        iob: Double = 1.2,
        iobAge: Long = 4 * 60,
        enabled: Boolean = true,
    ): CardView = show(sgv.toDouble(), direction, ageSeconds, iob, iobAge, true, 70.0, 180.0, enabled)

    private fun mmol(value: Double, direction: String?, ageSeconds: Long = 3 * 60, iob: Double = 1.2): CardView =
        show(value * 18.0, direction, ageSeconds, iob, 4 * 60, false, 3.9, 10.0, true)

    private fun show(
        sgv: Double,
        direction: String?,
        ageSeconds: Long,
        iob: Double,
        iobAge: Long,
        mgdl: Boolean,
        low: Double,
        high: Double,
        enabled: Boolean,
    ): CardView {
        val glucoseAt = t - ageSeconds * 1000
        val iobAt = t - iobAge * 1000
        val dir = if (direction == null) "" else ",\"direction\":\"$direction\""
        val entries = """[{"type":"sgv","sgv":$sgv,"date":$glucoseAt$dir}]"""
        val stamp = Instant.ofEpochMilli(iobAt).toString()
        val device = """[{"created_at":"$stamp","openaps":{"iob":{"iob":$iob,"time":"$stamp"}}}]"""
        return GlassesHarness.card(entries, device, "[]", t, mgdl, low, high, enabled)
    }

    private fun sensor(sgv: Any): CardView {
        val value = if (sgv is String) "\"$sgv\"" else sgv.toString()
        val entries = """[{"type":"sgv","sgv":$value,"date":${t - 180_000},"direction":"Flat"}]"""
        val stamp = Instant.ofEpochMilli(t - 240_000).toString()
        val device = """[{"created_at":"$stamp","openaps":{"iob":{"iob":1.2,"time":"$stamp"}}}]"""
        return GlassesHarness.card(entries, device, "[]", t, true, 70.0, 180.0, true)
    }

    private fun sources(): List<File> {
        val direct = File("src/main/java/io/insulinriver/cairn/test/glasses")
        val nested = File("app/src/main/java/io/insulinriver/cairn/test/glasses")
        val dir = if (direct.isDirectory) direct else nested
        if (!dir.isDirectory) return emptyList()
        return dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }
}
