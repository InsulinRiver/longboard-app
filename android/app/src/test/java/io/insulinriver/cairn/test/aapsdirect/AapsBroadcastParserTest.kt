package io.insulinriver.cairn.test.aapsdirect

import io.insulinriver.cairn.test.model.Snapshot
import io.insulinriver.cairn.test.model.Stamped
import io.insulinriver.cairn.test.model.Trend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant

class AapsBroadcastParserTest {
    private val at = 1_700_000_000_000L

    @Test fun aStampMoreThanFiveMinutesAheadIsDropped() {
        val now = 1_700_000_000_000L
        val ahead = AapsBroadcastParser.companionFromNumbers(
            glucoseMgDl = 120.0,
            glucoseAtMillis = now + 6 * 60 * 1000L,
            receivedAtMillis = now,
        )
        assertNull(ahead.glucose)
        val kept = AapsBroadcastParser.companionFromNumbers(
            glucoseMgDl = 120.0,
            glucoseAtMillis = now + 4 * 60 * 1000L,
            receivedAtMillis = now,
        )
        assertEquals(now + 4 * 60 * 1000L, kept.glucose!!.at.toEpochMilli())
    }

    @Test fun sgvReadsGlucoseDirectionAndDelta() {
        // AAPS GV.toXdripJson() in plugins/sync/.../xdrip/extensions/GlucoseValueExtension.kt
        val rows = AapsBroadcastParser.parseSgv(
            """[{"device":"G6","mills":$at,"isValid":true,"mgdl":142,"direction":"Flat"}]""",
        )
        assertEquals(1, rows.size)
        assertEquals(142.0, rows[0].mgDl, 0.001)
        assertEquals(Instant.ofEpochMilli(at), rows[0].at)
        assertEquals("Flat", rows[0].direction)
        assertNull(rows[0].delta)
        val legacy = AapsBroadcastParser.parseSgv("""[{"sgv":142,"date":$at,"direction":"Flat","delta":-2}]""")
        assertEquals(142.0, legacy[0].mgDl, 0.001)
        assertEquals(-2.0, legacy[0].delta!!, 0.001)
    }

    @Test fun foodSplitsCarbsAndBoluses() {
        val food = AapsBroadcastParser.parseFood(
            """[
              {"carbs":45,"date":$at,"created_at":"2023-11-14T22:13:20.000Z","notes":"meal","isValid":true,"duration":0},
              {"insulin":2.5,"date":${at + 1000},"type":"Bolus","isSMB":false,"isValid":true,"notes":""}
            ]""",
        )
        assertEquals(1, food.carbs.size)
        assertEquals(45.0, food.carbs[0].grams, 0.001)
        assertEquals(1, food.boluses.size)
        assertEquals(2.5, food.boluses[0].units, 0.001)
        assertTrue(food.keptJson.contains("45"))
        assertFalse(food.keptJson.contains("isValid\":false"))
    }

    @Test fun invalidRowsAreDropped() {
        val food = AapsBroadcastParser.parseFood(
            """[
              {"carbs":12,"date":$at,"isValid":false},
              {"insulin":1,"date":$at,"isValid":false},
              {"carbs":8,"date":${at + 1},"isValid":true}
            ]""",
        )
        assertEquals(listOf(8.0), food.carbs.map { it.grams })
        assertTrue(food.boluses.isEmpty())
        val sgv = AapsBroadcastParser.parseSgv("""[{"mgdl":100,"mills":$at,"isValid":false}]""")
        assertTrue(sgv.isEmpty())
    }

    @Test fun malformedJsonIsEmpty() {
        assertTrue(AapsBroadcastParser.parseSgv("{").isEmpty())
        assertTrue(AapsBroadcastParser.parseSgv("not json").isEmpty())
        assertTrue(AapsBroadcastParser.parseSgv("").isEmpty())
        assertTrue(AapsBroadcastParser.parseSgv(null).isEmpty())
        val food = AapsBroadcastParser.parseFood("[")
        assertTrue(food.carbs.isEmpty())
        assertTrue(food.boluses.isEmpty())
        assertNull(AapsBroadcastParser.parseDevice("{{"))
        assertNull(AapsBroadcastParser.parseDevice(null))
    }

    @Test fun deviceStatusReadsIobAndCob() {
        val device = AapsBroadcastParser.parseDevice(
            """[{
              "created_at":"2023-11-14T22:13:20.000Z",
              "openaps":{"iob":{"iob":1.25},"suggested":{"COB":22}}
            }]""",
        )
        assertEquals(1.25, device!!.iob!!, 0.001)
        assertEquals(22.0, device.cob!!, 0.001)
        assertEquals(Instant.parse("2023-11-14T22:13:20.000Z"), device.at)
    }

    @Test fun cacheKeepsReadingsAndStatusLine() {
        val now = Instant.ofEpochMilli(at + 5 * 60_000)
        val empty = AapsDirectStore.EMPTY
        assertEquals(AapsDirectStore.LISTENING, AapsDirectStore.statusLine(empty.receivedAt, now))
        val withSgv = empty.withSgv(AapsBroadcastParser.parseSgv("""[{"sgv":110,"date":$at,"direction":"SingleUp"}]"""), at)
        val withFood = withSgv.withFood(
            AapsBroadcastParser.parseFood("""[{"carbs":15,"date":$at,"isValid":true},{"insulin":0.4,"date":$at,"isValid":false}]"""),
            at,
        )
        val stored = AapsDirectStore.Cache.fromJson(withFood.toJson())
        val shot = stored.toSnapshot()!!
        assertEquals(110.0, shot.glucose!!.value, 0.001)
        assertEquals(Trend.SingleUp, shot.trend)
        assertEquals(1, shot.carbs.size)
        assertTrue(shot.boluses.isEmpty())
        assertEquals("Connected · last update 5m ago", AapsDirectStore.statusLine(stored.receivedAt, now))
    }

    @Test fun fresherReadingWinsAndTieStaysWithNightscout() {
        val older = Instant.ofEpochMilli(at)
        val newer = Instant.ofEpochMilli(at + 60_000)
        val nightscout = Snapshot(
            units = "mg/dl",
            glucose = Stamped(100.0, older),
            trend = Trend.Flat,
            iob = Stamped(0.4, newer),
            treatmentsRaw = """[{"eventType":"Correction Bolus"}]""",
        )
        val aaps = Snapshot(
            units = "mg/dl",
            glucose = Stamped(130.0, newer),
            trend = Trend.SingleUp,
            history = listOf(io.insulinriver.cairn.test.model.GlucosePoint(newer, 130.0)),
            iob = Stamped(0.9, older),
            carbs = listOf(io.insulinriver.cairn.test.model.ChartCarb(newer, 20.0)),
            treatmentsRaw = "[]",
        )
        val merged = AapsMerge.merge(nightscout, aaps)
        assertEquals(130.0, merged.glucose!!.value, 0.001)
        assertEquals(Trend.SingleUp, merged.trend)
        assertEquals(0.4, merged.iob!!.value, 0.001)
        assertEquals(nightscout.treatmentsRaw, merged.treatmentsRaw)
        assertEquals(20.0, merged.carbs.single().grams, 0.001)
        val tie = AapsMerge.merge(nightscout, aaps.copy(glucose = Stamped(130.0, older)))
        assertEquals(100.0, tie.glucose!!.value, 0.001)
    }

    @Test fun sourcesStayReadOnly() {
        val root = repoRoot()
        val dir = File(root, "android/app/src/main/java/io/insulinriver/cairn/test/aapsdirect")
        val banned = listOf(
            "sendBroadcast",
            "startActivity",
            "HttpURLConnection",
            "OkHttp",
            "putExtra",
            "requestMethod",
            "doOutput",
            "SmsManager",
        )
        val files = dir.walkTopDown().filter { it.extension == "kt" }.toList()
        assertEquals(5, files.size)
        files.forEach { file ->
            val text = file.readText()
            banned.forEach { word -> assertFalse("${file.name} $word", text.contains(word)) }
        }
        val manifest = File(root, "android/app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("info.nightscout.client.NEW_FOOD"))
        assertTrue(manifest.contains("info.nightscout.client.NEW_SGV"))
        assertTrue(manifest.contains("info.nightscout.client.NEW_DEVICESTATUS"))
        assertTrue(manifest.contains("""android:name=".aapsdirect.AapsBroadcastReceiver" android:exported="true""""))
        assertTrue(manifest.contains("""android:name=".aapsdirect.AapsStatusReceiver" android:exported="true""""))
        assertTrue(manifest.contains("info.nightscout.androidaps.status"))
        assertFalse(manifest.contains("USE_EXACT_ALARM"))
    }

    private fun repoRoot(): File {
        var dir = File(".").absoluteFile
        while (dir.parentFile != null && !File(dir, "android/app/build.gradle.kts").isFile) dir = dir.parentFile ?: dir
        return dir
    }
}
