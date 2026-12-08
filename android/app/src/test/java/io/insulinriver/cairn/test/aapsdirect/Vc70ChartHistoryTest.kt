package io.insulinriver.cairn.test.aapsdirect

import io.insulinriver.cairn.test.model.present
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneOffset

/** A six-hour xDrip trace at five minutes, plus the IOB stamps those broadcasts carry. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class Vc70ChartHistoryTest {
    @Test fun aFutureStampDoesNotBecomeTheNewestReading() {
        val context = RuntimeEnvironment.getApplication()
        val now = 1_700_000_000_000L
        val store = AapsDirectStore(context)
        store.ingest(
            AapsBroadcastParser.ACTION_SGV,
            """[{"device":"G6","mills":$now,"isValid":true,"mgdl":110,"direction":"Flat"}]""",
            now,
        )
        val future = now + 6 * 60 * 1000L
        store.ingest(
            AapsBroadcastParser.ACTION_SGV,
            """[{"device":"G6","mills":$future,"isValid":true,"mgdl":400,"direction":"DoubleUp"}]""",
            now,
        )
        val glucose = store.snapshot()!!.glucose!!
        assertEquals(110.0, glucose.value, 0.001)
        assertEquals(now, glucose.at!!.toEpochMilli())
    }

    @Test fun sixHoursAtFiveMinutesStaysOneTrace() {
        val context = RuntimeEnvironment.getApplication()
        val end = Instant.parse("2026-12-07T18:00:00Z")
        val count = 6 * 60 / 5
        val store = AapsDirectStore(context)
        repeat(count) { index ->
            val at = end.minusSeconds((count - 1 - index) * 5L * 60L).toEpochMilli()
            val mg = 90.0 + (index % 12) * 4.0
            val json = """[{"device":"G6","mills":$at,"isValid":true,"mgdl":$mg,"direction":"Flat"}]"""
            store.ingest(AapsBroadcastParser.ACTION_SGV, json, at)
            store.ingestCompanion(
                AapsBroadcastParser.companionFromNumbers(iob = 0.4 + index * 0.01, cob = 10.0),
                at,
            )
        }
        val snap = store.snapshot()!!
        assertEquals(count, snap.history.size)
        assertEquals(count, snap.iobHistory.size)
        val presented = present(snap, end, example = false, banner = null, zone = ZoneOffset.UTC)
        assertEquals(count, presented.chart.points.size)
        assertTrue(presented.chart.points.zipWithNext().all { (a, b) -> b.at.toEpochMilli() - a.at.toEpochMilli() == 5L * 60L * 1000L })
        assertEquals(count, presented.chart.iob.size)
    }
}
