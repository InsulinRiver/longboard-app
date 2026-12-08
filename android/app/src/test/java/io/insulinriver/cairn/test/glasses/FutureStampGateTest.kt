package io.insulinriver.cairn.test.glasses

import io.insulinriver.cairn.test.model.FUTURE_SKEW
import io.insulinriver.cairn.test.model.parseBodies
import io.insulinriver.cairn.test.model.present
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/** A stamp more than [FUTURE_SKEW] ahead of device now is not a fresh reading. */
class FutureStampGateTest {
    private val zone = ZoneId.of("UTC")
    private val now = Instant.parse("2026-11-24T18:00:00Z")
    private val nowMs = now.toEpochMilli()

    @Test fun iobStampTwoMinutesAheadAccepted() {
        val at = now.plus(FUTURE_SKEW)
        val glasses = glassesCard(at.toEpochMilli(), 100, "Flat")
        assertFalse(glasses.iobLine.contains("Can't confirm"))
        assertTrue(glasses.iobLine.contains("1.2"))
        val phone = phone(at, 100, "Flat")
        assertEquals("1.20", phone.iob.value)
        assertFalse(phone.iob.value.contains("Can't confirm"))
    }

    @Test fun iobStampBeyondSkewRejectedOnGlasses() {
        val at = now.plus(FUTURE_SKEW).plusMillis(1).toEpochMilli()
        val card = glassesCard(at, 100, "Flat")
        assertEquals(GlassesStrings.CANT_CONFIRM, card.iobLine)
        assertFalse(card.iobLine.contains("1.2"))
    }

    @Test fun iobStampBeyondSkewRejectedOnPhone() {
        val at = now.plus(FUTURE_SKEW).plusMillis(1)
        val phone = phone(at, 100, "Flat")
        assertEquals(GlassesStrings.CANT_CONFIRM, phone.iob.value)
        assertFalse(phone.iob.value.contains("1.2"))
    }

    @Test fun glucoseStampBeyondSkewNeutralOnGlasses() {
        val at = now.plus(FUTURE_SKEW).plusMillis(1).toEpochMilli()
        val card = glassesCard(now.minusSeconds(180).toEpochMilli(), 100, "Flat", glucoseAt = at)
        assertEquals(RangeColor.NEUTRAL, card.colorToken)
        assertFalse(card.glucoseLine.contains("100"))
    }

    @Test fun glucoseStampBeyondSkewNeutralOnPhone() {
        val at = now.plus(FUTURE_SKEW).plusMillis(1)
        val phone = phone(now.minusSeconds(180), 100, "Flat", glucoseAt = at)
        assertTrue(phone.glucose.stale)
        val colored = io.insulinriver.cairn.test.ui.glucoseNumberDecision("100", false, io.insulinriver.cairn.test.model.Trend.Flat)
        assertEquals(RangeColor.TIE_DYE, colored)
        assertTrue("a future stamp must not keep the tie-dye", phone.glucose.stale)
    }

    private fun glassesCard(iobAt: Long, sgv: Int, direction: String, glucoseAt: Long = now.minusSeconds(120).toEpochMilli()): GlassesCard {
        val entries = """[{"type":"sgv","sgv":$sgv,"date":$glucoseAt,"direction":"$direction"}]"""
        val stamp = java.time.Instant.ofEpochMilli(iobAt).toString()
        val device = """[{"created_at":"$stamp","openaps":{"iob":{"iob":1.2,"time":"$stamp"}}}]"""
        return GlassesEngine.card(entries, device, "[]", nowMs, true, 70.0, 180.0, true)
    }

    private fun phone(
        iobAt: Instant,
        sgv: Int,
        direction: String,
        glucoseAt: Instant = now.minusSeconds(120),
    ) = present(
        parseBodies(
            """{"settings":{"units":"mg/dl"}}""",
            """[{"type":"sgv","sgv":$sgv,"date":${glucoseAt.toEpochMilli()},"direction":"$direction"}]""",
            """[{"created_at":"$iobAt","openaps":{"iob":{"iob":1.2,"time":"$iobAt"}}}]""",
            "[]",
        ),
        now,
        false,
        null,
        zone,
    )
}
