package io.insulinriver.cairn.test.glasses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class GlassesTreatmentsParseTest {
    private val t = Instant.parse("2026-11-24T18:00:00Z").toEpochMilli()

    @Test fun malformedJsonShowsNoIobNumber() {
        assertUnconfirmed("{")
    }

    @Test fun nonArrayBodyShowsNoIobNumber() {
        assertUnconfirmed("""{"status":"ok"}""")
    }

    @Test fun truncatedJsonShowsNoIobNumber() {
        assertUnconfirmed("""[{"eventType":"Note","created_at":"2026-11-24T17:00:00Z""")
    }

    @Test fun htmlErrorPageShowsNoIobNumber() {
        assertUnconfirmed("<html><body>502 Bad Gateway</body></html>")
    }

    @Test fun emptyBodyIsAParseFailureNotZeroRows() {
        assertUnconfirmed("")
    }

    @Test fun parsedEmptyArrayStillShowsTheIobNumber() {
        val card = card("[]")
        assertEquals("IOB 1.2 U, 4 min ago", card.iobLine)
        assertTrue(card.spoken.contains("1.2"))
    }

    private fun assertUnconfirmed(treatments: String) {
        val card = card(treatments)
        assertEquals(GlassesStrings.CANT_CONFIRM, card.iobLine)
        assertTrue(card.spoken.endsWith(GlassesStrings.CANT_CONFIRM))
        assertFalse(card.spoken.contains("1.2"))
        assertFalse(card.spoken.contains(GlassesStrings.UNITS.trim()))
        assertTrue(card.glucoseLine.startsWith("142"))
    }

    private fun card(treatments: String): GlassesCard {
        val glucoseAt = t - 3 * 60_000L
        val iobAt = t - 4 * 60_000L
        val stamp = Instant.ofEpochMilli(iobAt).toString()
        return GlassesEngine.card(
            """[{"type":"sgv","sgv":142,"date":$glucoseAt,"direction":"Flat"}]""",
            """[{"created_at":"$stamp","openaps":{"iob":{"iob":1.2,"time":"$stamp"}}}]""",
            treatments,
            t,
            true,
            70.0,
            180.0,
            true,
        )
    }
}
