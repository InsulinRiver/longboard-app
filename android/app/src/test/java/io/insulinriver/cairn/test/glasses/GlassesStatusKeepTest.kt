package io.insulinriver.cairn.test.glasses

import io.insulinriver.cairn.test.net.GetResult
import io.insulinriver.cairn.test.net.NightscoutTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class GlassesStatusKeepTest {
    private val now = Instant.parse("2026-11-24T18:00:00Z").toEpochMilli()

    @Test fun statusWithoutUnitsKeepsLiveCard() {
        val card = liveCard(GetResult(200, "{}"))
        assertTrue(card.glucoseLine.contains("140"))
        assertTrue(card.glucoseLine.contains("mg/dL"))
        assertTrue(card.spoken.contains("mg/dL"))
        assertFalse(card.spoken.contains("Can't reach"))
    }

    @Test fun statusMissingKeepsLiveCard() {
        val card = liveCard(GetResult(404, ""))
        assertTrue(card.glucoseLine.contains("mg/dL"))
        assertTrue(card.spoken.contains("mg/dL"))
        assertFalse(card.spoken.contains("Can't reach"))
    }

    @Test fun staleIobOnAUnitlessStatusStillCannotBeConfirmed() {
        val card = liveCard(GetResult(200, "{}"), iobAgeMs = 11 * 60_000)
        assertEquals(GlassesStrings.CANT_CONFIRM, card.iobLine)
        assertTrue(card.glucoseLine.contains("mg/dL"))
    }

    @Test fun emptyOriginStaysAllNull() {
        val pull = GlassesFetch.pullWithStatus(quiet(), "", "example-0123456789abcdef", now)
        assertNull(pull.entries)
        assertNull(pull.device)
        assertNull(pull.treatments)
    }

    private fun liveCard(status: GetResult, iobAgeMs: Long = 4 * 60_000): GlassesCard {
        val glucoseAt = now - 3 * 60_000
        val iobAt = now - iobAgeMs
        val stamp = Instant.ofEpochMilli(iobAt).toString()
        val transport = object : NightscoutTransport {
            override fun get(url: String, token: String): GetResult {
                if (url.contains("/api/v1/status.json")) return status
                val body = when {
                    url.contains("entries") -> """[{"type":"sgv","sgv":140,"date":$glucoseAt,"direction":"Flat"}]"""
                    url.contains("devicestatus") -> """[{"created_at":"$stamp","openaps":{"iob":{"iob":1.2,"time":"$stamp"}}}]"""
                    url.contains("treatments") -> "[]"
                    else -> ""
                }
                return GetResult(200, body)
            }
        }
        val pull = GlassesFetch.pullWithStatus(transport, "https://ns.example", "example-0123456789abcdef", now)
        assertTrue(pull.statusOk)
        assertTrue(pull.unitIsMgdl)
        val card = GlassesEngine.card(pull.entries, pull.device, pull.treatments, now, pull.unitIsMgdl, 70.0, 180.0, true)
        return card.copy(spoken = spokenWithUnit(card.spoken, true))
    }

    private fun quiet() = NightscoutTransport { _, _ -> GetResult(200, "[]") }
}
