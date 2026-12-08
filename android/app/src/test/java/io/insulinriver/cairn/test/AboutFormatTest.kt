package io.insulinriver.cairn.test

import io.insulinriver.cairn.test.ui.AboutFormat
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class AboutFormatTest {
    @Test fun versionIncludesNameAndCode() {
        assertEquals("0.4.5-shadow (11)", AboutFormat.version("0.4.5-shadow", 11))
    }

    @Test fun buildDateConvertsUtcToMountainTime() {
        val zone = ZoneId.of("America/Boise")
        // 2026-11-16 is standard time, UTC-7.
        val winter = Instant.parse("2026-11-16T07:30:00Z").toEpochMilli()
        assertEquals("Nov 16, 2026, 12:30 AM MT", AboutFormat.buildDate(winter, zone))
        // 2026-07-16 is daylight time, UTC-6. The label stays MT.
        val summer = Instant.parse("2026-07-16T07:30:00Z").toEpochMilli()
        assertEquals("Jul 16, 2026, 1:30 AM MT", AboutFormat.buildDate(summer, zone))
    }

    @Test fun sha1FormatsColonSeparatedHex() {
        val digestOfEmpty = AboutFormat.sha1(ByteArray(0))
        assertEquals("DA:39:A3:EE:5E:6B:4B:0D:32:55:BF:EF:95:60:18:90:AF:D8:07:09", digestOfEmpty)
    }
}
