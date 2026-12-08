package io.insulinriver.cairn.test.glasses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class GlassesReadSessionTest {
    private val t = Instant.parse("2026-11-24T18:00:00Z").toEpochMilli()
    private val origin = "https://example.invalid"
    private val token = "example-0123456789abcdef"

    @Test fun pullAsksForTheThreeGets() {
        val iobAt = t - 4 * 60_000
        val transport = script(iobAt)
        val pull = GlassesHarness.pull(transport, origin, token, t)
        assertEquals(3, pull.urls.size)
        assertTrue(pull.urls[0].contains("/api/v1/entries.json"))
        assertTrue(pull.urls[0].contains("count=100"))
        assertTrue(pull.urls[0].contains((t - 3 * 60 * 60_000).toString()))
        assertTrue(pull.urls[1].contains("/api/v1/devicestatus.json"))
        assertTrue(pull.urls[1].contains("count=1"))
        assertTrue(pull.urls[2].contains("/api/v1/treatments.json"))
        assertTrue(pull.urls[2].contains("count=200"))
        val window = Instant.ofEpochMilli(iobAt - 5 * 60_000).toString().substringBefore(':')
        assertTrue(pull.urls[2].contains(window.substringBefore('T')) || pull.urls[2].contains(window))
        assertEquals(3, transport.urls.size)
        assertTrue(pull.entries?.contains("142") == true)
    }

    @Test fun eachFailedGetIsNoNetwork() {
        for (which in listOf("entries", "device", "treatments")) {
            val transport = script(t - 4 * 60_000)
            transport.fail = which
            val pull = GlassesHarness.pull(transport, origin, token, t)
            val body = when (which) {
                "entries" -> pull.entries
                "device" -> pull.device
                else -> pull.treatments
            }
            assertEquals(null, body)
            val card = GlassesHarness.card(
                if (which == "entries") null else pull.entries,
                if (which == "device") null else pull.device,
                if (which == "treatments") null else pull.treatments,
                t, true, 70.0, 180.0, true,
            )
            assertEquals("Can't reach Nightscout. Check AAPS.", card.spoken)
        }
    }

    @Test fun oneInvocationSucceedsOnceAndClearsAtTwentySeconds() {
        val transport = script(t - 4 * 60_000)
        val ports = ports()
        assertTrue(GlassesHarness.play(transport, ports))
        assertEquals(1, ports.successes)
        assertEquals(0, ports.failures)
        assertEquals(listOf("Glucose 142, steady, 3 minutes ago. IOB 1.2 units, 4 minutes ago."), ports.spoken)
        assertEquals(1, ports.cards.size)
        assertTrue(ports.cards[0].isNotEmpty())
        assertEquals(listOf(20_000L), ports.scheduled.map { it.first })
        assertEquals(3, transport.urls.size)
        ports.scheduled.single().second.run()
        assertEquals(1, ports.clears)
        assertEquals(1, ports.removes)
        assertEquals(1, ports.stops)
        assertEquals(1, ports.cards.size)
        assertEquals(3, transport.urls.size)
    }

    @Test fun aSecondInvocationPullsAgain() {
        val transport = script(t - 4 * 60_000)
        val ports = ports()
        GlassesHarness.play(transport, ports)
        transport.entries = entry(150, "Flat", t - 3 * 60_000)
        GlassesHarness.play(transport, ports)
        assertEquals(2, ports.successes)
        assertEquals(6, transport.urls.size)
        assertEquals("Glucose 150, steady, 3 minutes ago. IOB 1.2 units, 4 minutes ago.", ports.spoken[1])
        assertEquals(2, ports.cards.size)
    }

    @Test fun theTransportStaysGetOnly() {
        val transport = script(t - 4 * 60_000)
        val ports = ports()
        GlassesHarness.play(transport, ports)
        assertTrue(transport.urls.isNotEmpty())
        for (url in transport.urls) {
            assertFalse(url.contains("authorization"))
            assertTrue(url.startsWith("https://"))
        }
    }

    private fun ports(): RecordingPorts = RecordingPorts().also { it.now = t }

    private fun script(iobAt: Long): ScriptTransport = ScriptTransport().also {
        it.entries = entry(142, "Flat", t - 3 * 60_000)
        it.device = device(1.2, iobAt)
        it.treatments = "[]"
    }

    private fun entry(sgv: Int, direction: String, at: Long) =
        """[{"type":"sgv","sgv":$sgv,"date":$at,"direction":"$direction"}]"""

    private fun device(iob: Double, at: Long): String {
        val stamp = Instant.ofEpochMilli(at).toString()
        return """[{"created_at":"$stamp","openaps":{"iob":{"iob":$iob,"time":"$stamp"}}}]"""
    }
}
