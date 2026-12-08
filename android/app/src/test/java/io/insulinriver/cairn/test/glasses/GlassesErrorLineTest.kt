package io.insulinriver.cairn.test.glasses

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassesErrorLineTest {
    @Test fun errorLineNeverContainsTheTokenOrGlucose() {
        val token = "glasses-0123456789abcdef"
        DatWearables.remember(IllegalStateException("site rejected $token glucose 163"))
        val line = checkNotNull(DatWearables.lastError)
        val shown = "Last glasses error: $line"
        assertTrue(line.startsWith("IllegalStateException"))
        assertFalse(line.contains(token))
        assertFalse(line.contains("163"))
        assertFalse(shown.contains(token))
        assertFalse(shown.contains("163"))
    }
}
