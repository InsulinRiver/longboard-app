package io.insulinriver.cairn.test.glasses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.fail
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class GlassesDevModeAndSendTest {
    @Test fun noEligibleDeviceDoesNotMeanDeveloperModeOff() {
        val line = devModeNotice("DatException No eligible device available")
        assertFalse(line.contains("Developer Mode off"))
    }

    @Test fun aTypedDeveloperModeErrorShowsTheWords() {
        val line = devModeNotice("DEVELOPER_MODE_DISABLED")
        assertEquals("Developer Mode off", line)
    }

    @Test fun lastSentKeepsTheLocalClock() {
        val at = Instant.parse("2026-11-24T18:05:00Z").toEpochMilli()
        assertEquals("Last sent to glasses 6:05", lastSentLine(at, ZoneId.of("UTC")))
    }

    private fun devModeNotice(error: String): String {
        val method = Class.forName("io.insulinriver.cairn.test.ui.GlassesViewScreenKt")
            .methods.firstOrNull { it.name == "devModeNotice" }
        if (method == null) fail("devModeNotice is missing")
        return method!!.invoke(null, error) as String? ?: ""
    }

    private fun lastSentLine(millis: Long, zone: ZoneId): String {
        val method = Class.forName("io.insulinriver.cairn.test.ui.GlassesViewScreenKt")
            .methods.firstOrNull { it.name == "lastSentLine" }
        assertNotNull(method)
        return method!!.invoke(null, millis, zone) as String
    }
}
