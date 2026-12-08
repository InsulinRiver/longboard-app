package io.insulinriver.cairn.test.aapsdirect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ReceiverHardeningTest {
    private val now = Instant.parse("2026-12-03T19:00:00Z")

    @Test fun dropsInvalidBoundsFutureRowsAndOver500Rows() {
        // Same keys as AAPS GlucoseValueExtension.toXdripJson: mgdl, mills, isValid, direction.
        val nanSgv = """[{"mgdl":"NaN","mills":${now.toEpochMilli()},"isValid":true}]"""
        assertTrue(AapsBroadcastParser.parseSgv(nanSgv, now).isEmpty())

        val tooHighSgv = """[{"mgdl":1200,"mills":${now.toEpochMilli()},"isValid":true}]"""
        assertTrue(AapsBroadcastParser.parseSgv(tooHighSgv, now).isEmpty())

        val futureSgv = """[{"mgdl":120,"mills":${now.plusSeconds(180).toEpochMilli()},"isValid":true}]"""
        assertTrue(AapsBroadcastParser.parseSgv(futureSgv, now).isEmpty())

        val okSgv = """[{"mgdl":120,"mills":${now.plusSeconds(60).toEpochMilli()},"isValid":true,"direction":"SingleUp"}]"""
        assertEquals(1, AapsBroadcastParser.parseSgv(okSgv, now).size)

        val over500 = "[" + (1..501).joinToString(",") { """{"mgdl":110,"mills":${now.minusSeconds(it.toLong()).toEpochMilli()},"isValid":true}""" } + "]"
        assertTrue(AapsBroadcastParser.parseSgv(over500, now).isEmpty())

        val invalidFood = """[{"carbs":45,"date":${now.toEpochMilli()},"isValid":false}]"""
        assertTrue(AapsBroadcastParser.parseFood(invalidFood, now).carbs.isEmpty())
    }

    @Test fun rateLimiterDrops121stBroadcastIn60Seconds() {
        AapsBroadcastReceiver.resetRateLimitForTest()
        val base = 10_000_000L
        repeat(120) { i ->
            assertTrue("expected allow at $i", AapsBroadcastReceiver.allowBroadcast(base + i))
        }
        assertFalse(AapsBroadcastReceiver.allowBroadcast(base + 120))
        AapsBroadcastReceiver.resetRateLimitForTest()
    }
}
