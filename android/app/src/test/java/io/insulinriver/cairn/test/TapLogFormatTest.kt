package io.insulinriver.cairn.test

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TapLogFormatTest {
    @Test fun roundTrip() {
        val line = TapLogFormat.encode(123L, "tap", "a|b\nc")
        assertEquals(Triple(123L, "tap", "a/b c"), TapLogFormat.decode(line))
    }
    @Test fun badLineIsIgnored() { assertNull(TapLogFormat.decode("garbage")) }
    @Test fun appendCaps() {
        var s = ""
        repeat(5) { s = TapLogFormat.append(s, "l$it", max = 3) }
        assertEquals("l2\nl3\nl4", s)
    }
    @Test fun samplesAreLabeledTest() {
        Samples.all.forEach { assert(it.title.startsWith("TEST:")) }
    }
}
