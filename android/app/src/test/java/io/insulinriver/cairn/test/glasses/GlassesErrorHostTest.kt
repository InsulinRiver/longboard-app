package io.insulinriver.cairn.test.glasses

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassesErrorHostTest {
    @Test fun errorLineDropsTheUrlAndTheHost() {
        val token = "glasses-0123456789abcdef"
        DatWearables.remember(
            IllegalStateException("failed https://ns.example.com/api/v1/entries.json host api2.ar.meta.com $token glucose 163"),
        )
        val line = checkNotNull(DatWearables.lastError)
        assertTrue(line.startsWith("IllegalStateException"))
        assertFalse(line.contains("http"))
        assertFalse(line.contains("ns.example"))
        assertFalse(line.contains("meta.com"))
        assertFalse(line.contains("entries.json"))
        assertFalse(line.contains(token))
        assertFalse(line.contains("163"))
    }

    @Test fun errorLineDropsLocalhostQueryAndBareHex() {
        DatWearables.remember(
            IllegalStateException("bad localhost:8080/nightscout ns.example/entries?token=secret&user=ada deadbeefdeadbeef0123"),
        )
        val line = checkNotNull(DatWearables.lastError)
        assertTrue(line.startsWith("IllegalStateException"))
        assertFalse(line.contains("localhost"))
        assertFalse(line.contains("ns.example"))
        assertFalse(line.contains("entries"))
        assertFalse(line.contains("token"))
        assertFalse(line.contains("secret"))
        assertFalse(line.contains("user"))
        assertFalse(line.contains("ada"))
        assertFalse(line.contains("deadbeef"))
    }
}
