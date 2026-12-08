package io.insulinriver.cairn.test.glasses

import android.content.Context
import android.graphics.Bitmap
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GlassesPinMarkerTest {
    @Test fun pinnedHighAndLowUseOpenTriangles() {
        val context = RuntimeEnvironment.getApplication() as Context
        val now = 1_700_000_000_000L
        val lowAt = now - 90 * 60_000L
        val highAt = now - 50 * 60_000L
        val midAt = now - 5 * 60_000L
        val entries = """[
            {"type":"sgv","sgv":"LOW","date":$lowAt},
            {"type":"sgv","sgv":"HIGH","date":$highAt},
            {"type":"sgv","sgv":120,"date":$midAt,"direction":"Flat"}
        ]"""
        val stamp = java.time.Instant.ofEpochMilli(now - 4 * 60_000L).toString()
        val device = """[{"created_at":"$stamp","openaps":{"iob":{"iob":1.2,"time":"$stamp"}}}]"""
        val card = GlassesEngine.card(entries, device, "[]", now, true, 70.0, 180.0, true)
        val graph = checkNotNull(card.graph)
        val bitmap = checkNotNull(CardPainter.draw(card, context))
        val high = graph.points.first { it.pin == 1 }
        val low = graph.points.first { it.pin == 2 }
        val mid = graph.points.first { it.pin == 0 }
        val highX = CardPainter.timeAxisX(graph.xStart, graph.xEnd, high.at)
        val highY = CardPainter.valueY(graph.yMin, graph.yMax, high.y)
        val lowX = CardPainter.timeAxisX(graph.xStart, graph.xEnd, low.at)
        val lowY = CardPainter.valueY(graph.yMin, graph.yMax, low.y)
        val midX = CardPainter.timeAxisX(graph.xStart, graph.xEnd, mid.at)
        val midY = CardPainter.valueY(graph.yMin, graph.yMax, mid.y)
        assertTrue(filledDot(bitmap, midX, midY))
        assertFalse(filledDot(bitmap, highX, highY))
        assertFalse(filledDot(bitmap, lowX, lowY))
        assertTrue(outline(bitmap, highX, highY, 1))
        assertTrue(outline(bitmap, lowX, lowY, -1))
        assertEqualsPin(high.y, graph.yMax)
        assertEqualsPin(low.y, graph.yMin)
    }

    @Test fun sensorHighStringUsesOpenTriangle() {
        assertSensorWord(GlassesStrings.SENSOR_HIGH, 1, 1, GlassesStrings.READS_HIGH)
    }

    @Test fun sensorLowStringUsesOpenTriangle() {
        assertSensorWord(GlassesStrings.SENSOR_LOW, 2, -1, GlassesStrings.READS_LOW)
    }

    private fun assertSensorWord(word: String, pin: Int, dir: Int, hud: String) {
        val context = RuntimeEnvironment.getApplication() as Context
        val now = 1_700_000_000_000L
        val olderAt = now - 40 * 60_000L
        val latestAt = now - 3 * 60_000L
        val entries = """[
            {"type":"sgv","sgv":120,"date":$olderAt,"direction":"Flat"},
            {"type":"sgv","sgv":"$word","date":$latestAt,"direction":"Flat"}
        ]"""
        val stamp = java.time.Instant.ofEpochMilli(now - 4 * 60_000L).toString()
        val device = """[{"created_at":"$stamp","openaps":{"iob":{"iob":1.2,"time":"$stamp"}}}]"""
        val card = GlassesEngine.card(entries, device, "[]", now, true, 70.0, 180.0, true)
        val graph = checkNotNull(card.graph)
        val bitmap = checkNotNull(CardPainter.draw(card, context))
        assertTrue(card.glucoseLine.startsWith(hud))
        val pinned = graph.points.first { it.pin == pin }
        val ordinary = graph.points.first { it.pin == 0 }
        val x = CardPainter.timeAxisX(graph.xStart, graph.xEnd, pinned.at)
        val y = CardPainter.valueY(graph.yMin, graph.yMax, pinned.y)
        assertFalse(filledDot(bitmap, x, y))
        assertTrue(outline(bitmap, x, y, dir))
        assertEqualsPin(pinned.y, if (pin == 1) graph.yMax else graph.yMin)
        val midX = CardPainter.timeAxisX(graph.xStart, graph.xEnd, ordinary.at)
        val midY = CardPainter.valueY(graph.yMin, graph.yMax, ordinary.y)
        assertTrue(filledDot(bitmap, midX, midY))
    }

    private fun assertEqualsPin(actual: Double, edge: Double) {
        assertTrue("$actual vs $edge", kotlin.math.abs(actual - edge) < 0.001)
    }

    private fun filledDot(bitmap: Bitmap, x: Int, y: Int): Boolean {
        for (dy in -1..1) {
            for (dx in -1..1) {
                if (!marker(bitmap, x + dx, y + dy)) return false
            }
        }
        return true
    }

    private fun outline(bitmap: Bitmap, x: Int, y: Int, dir: Int): Boolean {
        if (!marker(bitmap, x, y)) return false
        if (marker(bitmap, x - 1, y) || marker(bitmap, x + 1, y)) return false
        return marker(bitmap, x, y + dir * 11)
    }

    private fun marker(bitmap: Bitmap, x: Int, y: Int): Boolean {
        if (x !in 0 until bitmap.width || y !in 0 until bitmap.height) return false
        return bitmap.getPixel(x, y) == 0xFFF8FFFF.toInt()
    }
}
