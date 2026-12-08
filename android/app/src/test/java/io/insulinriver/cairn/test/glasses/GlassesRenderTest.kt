package io.insulinriver.cairn.test.glasses

import android.content.Context
import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GlassesRenderTest {
    private val t = Instant.parse("2026-11-24T18:00:00Z").toEpochMilli()

    @Test fun cardsAreSquare() {
        val context = RuntimeEnvironment.getApplication() as Context
        val dir = File("build/glasses-renders")
        dir.mkdirs()
        for ((name, card) in frames()) {
            val bitmap = CardPainter.draw(card, context)
            val file = File(dir, "$name.png")
            if (bitmap != null) {
                assertEquals(600, bitmap.width)
                assertEquals(600, bitmap.height)
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } else {
                file.writeBytes(CardPainter.png(card, context))
            }
        }
        File(dir, "cleared.png").writeBytes(ByteArray(0))
    }

    private fun frames(): List<Pair<String, GlassesCard>> {
        val device = device(1.2, t - 4 * 60_000)
        return listOf(
            "normal-mgdl" to card(traced("normal-mgdl", 3, 142, "Flat"), device, "[]"),
            "normal-mmol" to card(traced("normal-mmol", 2, 7.8 * 18.0, "FortyFiveUp"), device, "[]", false, 3.9, 10.0),
            "low-plain" to card(traced("low-plain", 2, 62, "FortyFiveDown"), device(0.4, t - 3 * 60_000), "[]"),
            "negative-iob" to card(traced("negative-iob", 3, 142, "Flat"), device(-0.3, t - 4 * 60_000), "[]"),
            "stale-22min" to card(entry(142, "Flat", t - 22 * 60_000), device, "[]"),
            "stale-over-hour" to card(entry(142, "Flat", t - 60 * 60_000), device(1.2, t - 60 * 60_000), "[]"),
            "iob-updating" to card(traced("iob-updating", 2, 118, "SingleUp"), device(1.2, t - 60_000), bolus("SMB", t + 5 * 60_000)),
            "cant-confirm-iob" to card(traced("cant-confirm-iob", 3, 142, "Flat"), device(1.2, t - 10 * 60_000), "[]"),
            "sensor-high" to card(tracedRaw("sensor-high", 3, "HIGH"), device, "[]"),
            "cant-read-glucose" to card(entryRaw("ERR", t - 3 * 60_000), device, "[]"),
            "no-network" to card(null, null, null),
            "range-in" to card(traced("range-in", 3, 142, "Flat"), device, "[]"),
            "range-above" to card(traced("range-above", 3, 214, "FortyFiveUp"), device, "[]"),
            "range-below" to card(traced("range-below", 2, 62, "FortyFiveDown"), device(0.4, t - 3 * 60_000), "[]"),
            "sensor-low" to card(tracedRaw("sensor-low", 3, "LOW"), device(0.4, t - 3 * 60_000), "[]"),
            "gap-mid-40min" to card(traced("gap-mid-40min", 3, 142, "Flat"), device, "[]"),
            "gap-end-12min" to card(traced("gap-end-12min", 12, 136, "Flat"), device(1.1, t - 4 * 60_000), "[]"),
            "pinned-high-low" to card(traced("pinned-high-low", 3, 104, "FortyFiveUp"), device(0.8, t - 4 * 60_000), "[]"),
            "one-minute" to card(traced("one-minute", 1, 142, "Flat"), device(1.2, t - 60_000), "[]"),
            "iob-two-decimals" to card(traced("iob-two-decimals", 3, 142, "Flat"), device(-0.04, t - 4 * 60_000), "[]"),
            "iob-rounds-zero" to card(traced("iob-rounds-zero", 3, 142, "Flat"), device(-0.004, t - 4 * 60_000), "[]"),
            "tiedye-92" to card(traced("tiedye-92", 3, 92, "Flat"), device, "[]"),
            "tiedye-75" to card(traced("tiedye-75", 2, 75, "FortyFiveUp"), device(0.6, t - 3 * 60_000), "[]"),
            "tiedye-105" to card(traced("tiedye-105", 3, 105, "FortyFiveDown"), device(0.9, t - 4 * 60_000), "[]"),
            "tiedye-mmol-5.1" to card(traced("tiedye-mmol-5.1", 2, 5.1 * 18.0, "Flat"), device, "[]", false, 3.9, 10.0),
            "tiedye-edge-74" to card(traced("tiedye-edge-74", 3, 74, "Flat"), device(0.6, t - 4 * 60_000), "[]"),
            "tiedye-edge-106" to card(traced("tiedye-edge-106", 3, 106, "Flat"), device(0.9, t - 4 * 60_000), "[]"),
            "tiedye-gate-falling-fast" to card(traced("tiedye-gate-falling-fast", 2, 78, "DoubleDown"), device(0.6, t - 3 * 60_000), "[]"),
            "tiedye-gate-falling-slowly" to card(traced("tiedye-gate-falling-slowly", 2, 78, "FortyFiveDown"), device(0.6, t - 3 * 60_000), "[]"),
            "tiedye-gate-no-trend" to card(traced("tiedye-gate-no-trend", 3, 92, null), device, "[]"),
        )
    }

    private fun traced(name: String, latestAgo: Int, latest: Number, direction: String?): String =
        series(name, latestAgo, latest.toString(), direction)

    private fun tracedRaw(name: String, latestAgo: Int, latest: String): String =
        series(name, latestAgo, "\"$latest\"", "Flat")

    private fun series(name: String, latestAgo: Int, latestJson: String, direction: String?): String {
        val older = (TRACE[name] ?: emptyList()).filter { it.first > latestAgo }
        val rows = ArrayList<String>()
        for ((ago, mg) in older) rows += point(t - ago * 60_000L, mg.toString(), null)
        rows += point(t - latestAgo * 60_000L, latestJson, direction)
        return rows.joinToString(prefix = "[", postfix = "]")
    }

    private fun point(at: Long, sgvJson: String, direction: String?): String {
        val dir = if (direction == null) "" else ",\"direction\":\"$direction\""
        return """{"type":"sgv","sgv":$sgvJson,"date":$at$dir}"""
    }

    private fun card(
        entries: String?,
        device: String?,
        treatments: String?,
        mgdl: Boolean = true,
        low: Double = if (mgdl) 70.0 else 3.9,
        high: Double = if (mgdl) 180.0 else 10.0,
    ) = GlassesEngine.card(entries, device, treatments, t, mgdl, low, high, true)

    private fun entry(sgv: Number, direction: String?, at: Long): String {
        val dir = if (direction == null) "" else ",\"direction\":\"$direction\""
        return """[{"type":"sgv","sgv":$sgv,"date":$at$dir}]"""
    }

    private fun entryRaw(sgv: String, at: Long) =
        """[{"type":"sgv","sgv":"$sgv","date":$at,"direction":"Flat"}]"""

    private fun device(iob: Double, at: Long): String {
        val stamp = Instant.ofEpochMilli(at).toString()
        return """[{"created_at":"$stamp","openaps":{"iob":{"iob":$iob,"time":"$stamp"}}}]"""
    }

    private fun bolus(event: String, at: Long): String {
        val stamp = Instant.ofEpochMilli(at).toString()
        return """[{"eventType":"$event","created_at":"$stamp","insulin":0.1}]"""
    }

    private companion object {
        val TRACE: Map<String, List<Pair<Int, Int>>> = mapOf(
            "cant-confirm-iob" to listOf(180 to 128, 171 to 131, 162 to 134, 153 to 135, 144 to 142, 135 to 141, 126 to 141, 118 to 138, 109 to 134, 100 to 128, 91 to 126, 82 to 122, 73 to 120, 64 to 122, 55 to 122, 46 to 128, 37 to 133, 28 to 138, 19 to 141, 10 to 141),
            "gap-end-12min" to listOf(171 to 131, 162 to 128, 153 to 130, 144 to 134, 135 to 138, 126 to 141, 118 to 144, 109 to 154, 100 to 154, 91 to 149, 82 to 147, 73 to 141, 64 to 138, 55 to 133, 46 to 131, 37 to 128, 28 to 128, 19 to 134),
            "gap-mid-40min" to listOf(180 to 125, 171 to 128, 162 to 131, 153 to 132, 144 to 142, 135 to 141, 126 to 141, 118 to 141, 64 to 122, 55 to 125, 46 to 127, 37 to 133, 28 to 134, 19 to 138, 10 to 141),
            "iob-rounds-zero" to listOf(180 to 128, 171 to 131, 162 to 134, 153 to 135, 144 to 142, 135 to 141, 126 to 141, 118 to 138, 109 to 134, 100 to 128, 91 to 126, 82 to 122, 73 to 120, 64 to 122, 55 to 122, 46 to 128, 37 to 133, 28 to 138, 19 to 141, 10 to 141),
            "iob-two-decimals" to listOf(180 to 128, 171 to 131, 162 to 134, 153 to 135, 144 to 142, 135 to 141, 126 to 141, 118 to 138, 109 to 134, 100 to 128, 91 to 126, 82 to 122, 73 to 120, 64 to 122, 55 to 122, 46 to 128, 37 to 133, 28 to 138, 19 to 141, 10 to 141),
            "iob-updating" to listOf(171 to 72, 162 to 72, 153 to 70, 144 to 65, 135 to 65, 126 to 68, 118 to 72, 109 to 80, 100 to 84, 91 to 93, 82 to 102, 73 to 108, 64 to 114, 55 to 116, 46 to 117, 37 to 119, 28 to 119, 19 to 117, 10 to 117),
            "low-plain" to listOf(171 to 105, 162 to 104, 153 to 98, 144 to 92, 135 to 86, 126 to 83, 118 to 81, 109 to 83, 100 to 83, 91 to 83, 82 to 86, 73 to 89, 64 to 89, 55 to 90, 46 to 89, 37 to 83, 28 to 78, 19 to 68, 10 to 62),
            "negative-iob" to listOf(180 to 128, 171 to 131, 162 to 134, 153 to 135, 144 to 142, 135 to 141, 126 to 141, 118 to 138, 109 to 134, 100 to 128, 91 to 126, 82 to 122, 73 to 120, 64 to 122, 55 to 122, 46 to 128, 37 to 133, 28 to 138, 19 to 141, 10 to 141),
            "normal-mgdl" to listOf(180 to 128, 171 to 131, 162 to 134, 153 to 135, 144 to 142, 135 to 141, 126 to 141, 118 to 138, 109 to 134, 100 to 128, 91 to 126, 82 to 122, 73 to 120, 64 to 122, 55 to 122, 46 to 128, 37 to 133, 28 to 138, 19 to 141, 10 to 141),
            "normal-mmol" to listOf(171 to 102, 162 to 103, 153 to 101, 144 to 105, 135 to 111, 126 to 120, 118 to 124, 109 to 131, 100 to 136, 91 to 136, 82 to 136, 73 to 136, 64 to 133, 55 to 131, 46 to 127, 37 to 127, 28 to 130, 19 to 133, 10 to 138),
            "one-minute" to listOf(171 to 130, 162 to 136, 153 to 138, 144 to 141, 135 to 141, 126 to 141, 118 to 137, 109 to 134, 100 to 128, 91 to 125, 82 to 122, 73 to 120, 64 to 120, 55 to 122, 46 to 128, 37 to 133, 28 to 138, 19 to 141, 10 to 142),
            "pinned-high-low" to listOf(175 to 39, 145 to 401, 118 to 76, 109 to 73, 100 to 66, 91 to 65, 82 to 61, 73 to 60, 55 to 59, 37 to 91, 28 to 94, 19 to 100, 10 to 103),
            "range-above" to listOf(180 to 161, 171 to 161, 162 to 164, 153 to 168, 144 to 180, 135 to 186, 126 to 193, 118 to 196, 109 to 196, 100 to 194, 91 to 194, 82 to 191, 73 to 188, 64 to 188, 55 to 191, 46 to 193, 37 to 197, 28 to 203, 19 to 209, 10 to 214),
            "range-below" to listOf(171 to 100, 162 to 92, 153 to 88, 144 to 83, 135 to 80, 126 to 83, 118 to 83, 109 to 88, 100 to 91, 91 to 90, 82 to 90, 73 to 89, 64 to 86, 55 to 82, 46 to 76, 37 to 65, 28 to 58, 19 to 55, 10 to 55),
            "range-in" to listOf(180 to 125, 171 to 123, 162 to 125, 153 to 126, 144 to 136, 135 to 138, 126 to 144, 118 to 144, 109 to 144, 100 to 142, 91 to 136, 82 to 131, 73 to 128, 64 to 125, 55 to 125, 46 to 127, 37 to 130, 28 to 134, 19 to 138, 10 to 141),
            "sensor-high" to listOf(180 to 298, 171 to 301, 162 to 307, 153 to 313, 144 to 322, 135 to 331, 126 to 337, 118 to 340, 109 to 343, 100 to 343, 91 to 344, 82 to 340, 73 to 340, 64 to 340, 55 to 347, 46 to 351, 37 to 355, 28 to 359, 10 to 360),
            "sensor-low" to listOf(180 to 117, 171 to 113, 162 to 108, 153 to 105, 144 to 102, 135 to 102, 126 to 102, 118 to 102, 109 to 105, 100 to 100, 91 to 95, 82 to 92, 73 to 86, 64 to 79, 55 to 65, 46 to 59, 37 to 55, 28 to 50, 19 to 50, 10 to 70),
            "tiedye-105" to listOf(180 to 161, 171 to 156, 162 to 150, 153 to 144, 144 to 138, 135 to 134, 126 to 131, 118 to 131, 109 to 131, 100 to 134, 91 to 136, 82 to 138, 73 to 138, 64 to 134, 55 to 131, 46 to 125, 37 to 120, 28 to 112, 19 to 109, 10 to 103),
            "tiedye-75" to listOf(171 to 43, 162 to 47, 153 to 52, 144 to 50, 135 to 51, 126 to 51, 118 to 45, 109 to 42, 100 to 40, 91 to 41, 82 to 45, 73 to 50, 64 to 56, 55 to 60, 46 to 69, 37 to 78, 28 to 81, 19 to 81, 10 to 78),
            "tiedye-92" to listOf(180 to 105, 171 to 106, 162 to 108, 153 to 105, 144 to 99, 135 to 97, 126 to 94, 118 to 90, 109 to 91, 100 to 92, 91 to 93, 82 to 100, 73 to 103, 64 to 109, 55 to 109, 46 to 113, 37 to 108, 28 to 103, 19 to 99, 10 to 94),
            "tiedye-edge-106" to listOf(180 to 86, 171 to 88, 162 to 89, 153 to 88, 144 to 98, 135 to 98, 126 to 103, 118 to 106, 109 to 103, 100 to 104, 91 to 96, 82 to 90, 73 to 89, 64 to 86, 55 to 86, 46 to 89, 37 to 92, 28 to 94, 19 to 100, 10 to 103),
            "tiedye-edge-74" to listOf(180 to 91, 171 to 92, 162 to 89, 153 to 83, 144 to 78, 135 to 72, 126 to 72, 118 to 72, 109 to 81, 100 to 84, 91 to 90, 82 to 95, 73 to 96, 64 to 96, 55 to 96, 46 to 93, 37 to 90, 28 to 86, 19 to 81, 10 to 78),
            "tiedye-gate-falling-fast" to listOf(180 to 157, 171 to 153, 162 to 142, 153 to 138, 144 to 128, 135 to 123, 126 to 123, 118 to 123, 109 to 123, 100 to 124, 91 to 125, 82 to 123, 73 to 120, 64 to 114, 55 to 105, 46 to 99, 37 to 93, 28 to 86, 19 to 83, 10 to 81),
            "tiedye-gate-falling-slowly" to listOf(180 to 130, 171 to 127, 162 to 123, 153 to 117, 144 to 115, 135 to 108, 126 to 102, 118 to 96, 109 to 94, 100 to 96, 91 to 97, 82 to 99, 73 to 102, 64 to 105, 55 to 105, 46 to 106, 37 to 101, 28 to 93, 19 to 89, 10 to 83),
            "tiedye-gate-no-trend" to listOf(180 to 97, 171 to 94, 162 to 89, 153 to 88, 144 to 88, 135 to 89, 126 to 94, 118 to 97, 109 to 100, 100 to 105, 91 to 106, 82 to 106, 73 to 103, 64 to 97, 55 to 94, 46 to 91, 37 to 88, 28 to 86, 19 to 86, 10 to 91),
            "tiedye-mmol-5.1" to listOf(171 to 101, 162 to 102, 153 to 101, 144 to 96, 135 to 90, 126 to 87, 118 to 86, 109 to 84, 100 to 84, 91 to 86, 82 to 90, 73 to 95, 64 to 99, 55 to 101, 46 to 101, 37 to 102, 28 to 101, 19 to 96, 10 to 93),
        )
    }
}
