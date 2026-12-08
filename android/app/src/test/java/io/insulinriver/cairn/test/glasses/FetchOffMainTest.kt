package io.insulinriver.cairn.test.glasses

import android.graphics.Bitmap
import android.os.Looper
import io.insulinriver.cairn.test.net.GetResult
import io.insulinriver.cairn.test.net.NightscoutTransport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class FetchOffMainTest {
    @Test fun sendPathFetchesOffTheMainLooper() {
        val now = Instant.parse("2026-11-24T18:00:00Z").toEpochMilli()
        val glucoseAt = now - 3 * 60_000
        val iobAt = now - 4 * 60_000
        val stamp = Instant.ofEpochMilli(iobAt).toString()
        val transport = NightscoutTransport { url, _ ->
            if (Looper.myLooper() == Looper.getMainLooper()) {
                throw IllegalStateException("NetworkOnMainThreadException")
            }
            when {
                url.contains("status.json") -> GetResult(200, """{"settings":{"units":"mg/dl"}}""")
                url.contains("entries") -> GetResult(200, """[{"type":"sgv","sgv":140,"date":$glucoseAt,"direction":"Flat"}]""")
                url.contains("devicestatus") -> GetResult(200, """[{"created_at":"$stamp","openaps":{"iob":{"iob":1.2,"time":"$stamp"}}}]""")
                else -> GetResult(200, "[]")
            }
        }
        var spoken = ""
        var bitmap: Bitmap? = null
        runBlocking {
            presentHud(transport, "https://ns.example", "example-0123456789abcdef", now, RuntimeEnvironment.getApplication(), { spoken = it }) {
                bitmap = it
            }
        }
        assertTrue(spoken.contains("140"))
        assertTrue(spoken.contains("mg/dL"))
        assertFalse(spoken.contains("Can't reach"))
        assertTrue(bitmap != null)
    }
}
