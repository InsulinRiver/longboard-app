package io.insulinriver.cairn.test.glasses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassesGraphTest {
    private val now = 10_000_000_000L
    private val minute = 60_000L

    @Test fun fortyMinuteGapIsOpenAndShortGapsConnect() {
        val mid = graph(
            longArrayOf(now - 100 * minute, now - 90 * minute, now - 50 * minute, now - 40 * minute),
            doubleArrayOf(120.0, 130.0, 140.0, 150.0),
        )
        assertEquals(listOf(0 to 1, 2 to 3), mid.segments)
        val fourteen = graph(longArrayOf(now - 20 * minute, now - 6 * minute), doubleArrayOf(100.0, 110.0))
        assertEquals(listOf(0 to 1), fourteen.segments)
        val sixteen = graph(longArrayOf(now - 22 * minute, now - 6 * minute), doubleArrayOf(100.0, 110.0))
        assertTrue(sixteen.segments.isEmpty())
        val exact = graph(longArrayOf(now - 15 * minute, now), doubleArrayOf(100.0, 110.0))
        assertEquals(listOf(0 to 1), exact.segments)
    }

    @Test fun endGapLeavesEmptySpaceToNow() {
        val view = graph(longArrayOf(now - 30 * minute, now - 12 * minute), doubleArrayOf(136.0, 136.0))
        assertEquals(now, view.xEnd)
        assertEquals(now - 3 * 60 * minute, view.xStart)
        assertEquals(now - 12 * minute, view.points.last().at)
        assertTrue(view.points.none { it.at == now })
    }

    @Test fun pinsDuplicatesFutureAndFixedAxis() {
        val pinned = graph(
            longArrayOf(now - 20 * minute, now - 10 * minute),
            doubleArrayOf(401.0, 39.0),
            intArrayOf(1, 2),
        )
        assertEquals(400.0, pinned.yMax, 0.0)
        assertEquals(40.0, pinned.yMin, 0.0)
        assertEquals(400.0, pinned.points[0].y, 0.0)
        assertEquals(1, pinned.points[0].pin)
        assertEquals(40.0, pinned.points[1].y, 0.0)
        assertEquals(2, pinned.points[1].pin)
        val dup = graph(
            longArrayOf(now - 10 * minute, now - 10 * minute),
            doubleArrayOf(100.0, 180.0),
        )
        assertEquals(1, dup.points.size)
        assertEquals(100.0, dup.points[0].y, 0.0)
        val future = graph(
            longArrayOf(now - 5 * minute, now + minute),
            doubleArrayOf(120.0, 400.0),
        )
        assertEquals(listOf(now - 5 * minute), future.points.map { it.at })
        val wide = graph(longArrayOf(now - 10 * minute, now - 5 * minute), doubleArrayOf(10.0, 500.0))
        assertEquals(40.0, wide.yMin, 0.0)
        assertEquals(400.0, wide.yMax, 0.0)
        assertEquals(listOf(10.0, 500.0), wide.points.map { it.y })
    }

    @Test fun mmolAxisIsFixed() {
        val view = graph(longArrayOf(now - 10 * minute), doubleArrayOf(180.0), mmol = true)
        assertEquals(2.2, view.yMin, 0.0001)
        assertEquals(22.2, view.yMax, 0.0001)
        assertEquals(10.0, view.points.single().y, 0.0001)
        val pinned = graph(
            longArrayOf(now - 8 * minute, now - 4 * minute),
            doubleArrayOf(401.0, 39.0),
            intArrayOf(1, 2),
            mmol = true,
        )
        assertEquals(22.2, pinned.points[0].y, 0.0001)
        assertEquals(2.2, pinned.points[1].y, 0.0001)
    }

    @Test fun hiddenNumbersHaveNoGraph() {
        val t = 1_700_000_000_000L
        val device = """[{"created_at":"${java.time.Instant.ofEpochMilli(t - 240_000)}","openaps":{"iob":{"iob":1.2,"time":"${java.time.Instant.ofEpochMilli(t - 240_000)}"}}}]"""
        val stale = GlassesHarness.card(entry(142, t - 22 * 60_000), device, "[]", t, true, 70.0, 180.0, true)
        val unread = GlassesHarness.card(entry("ERR", t - 180_000), device, "[]", t, true, 70.0, 180.0, true)
        val offline = GlassesHarness.card(null, device, "[]", t, true, 70.0, 180.0, true)
        assertEquals("No recent glucose. Last reading 22 minutes ago.", stale.glucoseLine)
        assertEquals("Can't read glucose. Check your CGM app.", unread.glucoseLine)
        assertEquals("Can't reach Nightscout. Check AAPS.", offline.glucoseLine)
        assertTrue(stale.graphNull)
        assertTrue(unread.graphNull)
        assertTrue(offline.graphNull)
    }

    private fun entry(sgv: Any, at: Long): String {
        val value = if (sgv is String) "\"$sgv\"" else sgv.toString()
        return """[{"type":"sgv","sgv":$value,"date":$at,"direction":"Flat"}]"""
    }

    private fun graph(times: LongArray, mgdl: DoubleArray, pins: IntArray = IntArray(times.size), mmol: Boolean = false): GraphView {
        return GlassesHarness.graph(times, mgdl, pins, now, mmol)!!
    }
}
