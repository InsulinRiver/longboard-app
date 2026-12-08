package io.insulinriver.cairn.test.glasses

import android.content.Context
import android.graphics.Bitmap
import io.insulinriver.cairn.test.net.GetResult
import io.insulinriver.cairn.test.net.NightscoutTransport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.lang.reflect.Modifier
import java.net.URI
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GlassesNoCloudContentTest {
    private val now = Instant.parse("2026-11-24T18:00:00Z").toEpochMilli()
    private val origin = "https://ns.example"
    private val token = "glasses-0123456789abcdef"
    private val glucose = 163
    private val iob = 2.7

    @Test fun glassesCodeUsesNoHttpClient() {
        val banned = listOf(
            "HttpURLConnection",
            "OkHttp",
            "OkHttpClient",
            "openConnection",
            "WebView",
            "Socket",
            "Retrofit",
            "HttpClient",
            "java.net.URL",
        )
        val files = glassesSources() + listOf(mainActivity())
        assertTrue(files.size > 1)
        for (file in files) {
            val text = stripComments(file.readText())
            for (token in banned) {
                assertFalse("${file.name} uses $token", text.contains(token))
            }
        }
        for (file in glassesSources()) {
            val text = stripComments(file.readText())
            assertFalse(file.name, text.contains(".post(") || text.contains(".put(") || text.contains(".patch("))
            if (text.contains("NightscoutTransport") || text.contains("HttpsGetTransport") || text.contains("transport.get")) {
                assertTrue(file.name, file.name == "DatWearables.kt" || file.name == "GlassesFetch.kt" || file.name == "GlassesSession.kt")
            }
        }
        val fetch = stripComments(source("glasses/GlassesFetch.kt").readText())
        assertTrue(fetch.contains("transport.get("))
        assertFalse(fetch.contains("HttpURLConnection"))
        val transport = stripComments(source("net/HttpsGetTransport.kt").readText())
        assertTrue(transport.contains("requestMethod = \"GET\""))
        assertTrue(transport.contains("doOutput = false"))
        assertFalse(transport.contains("outputStream"))
        assertFalse(transport.contains("doOutput = true"))
        val activity = stripComments(mainActivity().readText())
        assertTrue(activity.contains("DatWearables.onVoice"))
        assertFalse(activity.contains("HttpsGetTransport"))
        assertFalse(activity.contains("GlassesFetch"))
    }

    @Test fun hudFrameReachesOnlyDisplayAndTts() {
        val context = RuntimeEnvironment.getApplication() as Context
        val transport = RecordingGet(now, glucose, iob)
        val spoken = ArrayList<String>()
        val shown = ArrayList<Bitmap>()
        runBlocking {
            presentHud(transport, origin, token, now, context, { text -> spoken += text }) { bitmap ->
                shown += bitmap
            }
        }
        assertEquals(1, spoken.size)
        assertEquals(1, shown.size)
        assertTrue(spoken.single().contains(glucose.toString()))
        assertTrue(spoken.single().contains(iob.toString()))
        assertEquals(CardPainter.SIZE, shown.single().width)
        assertEquals(CardPainter.SIZE, shown.single().height)
        assertTrue(shown.single().height * shown.single().width > 0)
        val abstracts = NightscoutTransport::class.java.methods.filter { Modifier.isAbstract(it.modifiers) }
        assertEquals(listOf("get"), abstracts.map { it.name })
        assertEquals(2, abstracts.single().parameterCount)
        assertEquals(4, transport.gets.size)
        val paths = listOf(
            "/api/v1/status.json",
            "/api/v1/entries.json",
            "/api/v1/devicestatus.json",
            "/api/v1/treatments.json",
        )
        assertEquals(paths, transport.gets.map { URI(it.url).path })
        for (call in transport.gets) {
            val uri = URI(call.url)
            assertEquals("https", uri.scheme)
            assertEquals("ns.example", uri.host)
            assertEquals("GET", call.method)
            assertEquals(token, call.token)
            assertEquals(null, call.body)
            assertFalse(call.url.contains(glucose.toString()))
            assertFalse(call.url.contains(iob.toString()))
            assertFalse(call.url.contains(spoken.single()))
            assertFalse(call.url.contains("token="))
        }
    }

    @Test fun glucoseLeavesOnlyThroughDisplayAndTts() {
        val dat = stripComments(source("glasses/DatWearables.kt").readText())
        val tts = stripComments(source("glasses/GlassesTts.kt").readText())
        val session = stripComments(source("glasses/GlassesSession.kt").readText())
        assertTrue(dat.contains("shown.sendContent"))
        assertTrue(dat.contains("speaker.speak"))
        assertTrue(dat.contains("speaker.shutdown()"))
        assertTrue(dat.contains("presentHud(HttpsGetTransport()"))
        assertTrue(tts.contains("TextToSpeech"))
        assertTrue(tts.contains("engine.speak"))
        assertTrue(session.contains("ports.speak"))
        assertTrue(session.contains("ports.sendCard"))
        for (file in glassesSources()) {
            val text = stripComments(file.readText())
            if (file.name != "DatWearables.kt") {
                assertFalse(file.name, text.contains("sendContent"))
            }
            if (file.name != "GlassesTts.kt") {
                assertFalse(file.name, text.contains("TextToSpeech"))
            }
            if (file.name != "GlassesSession.kt" && file.name != "SessionPorts.kt") {
                assertFalse(file.name, text.contains("sendCard"))
            }
        }
        val activity = stripComments(mainActivity().readText())
        assertFalse(activity.contains("sendContent"))
        assertFalse(activity.contains("TextToSpeech"))
        assertFalse(activity.contains(".speak("))
    }

    private fun glassesSources(): List<File> {
        val dir = sourceDir("glasses")
        return dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    private fun mainActivity(): File = sourceDir("").resolve("MainActivity.kt")

    private fun source(rel: String): File = sourceDir(rel.substringBeforeLast('/')).resolve(rel.substringAfterLast('/'))

    private fun sourceDir(child: String): File {
        val direct = File("src/main/java/io/insulinriver/cairn/test/$child")
        if (direct.exists()) return direct
        return File("app/src/main/java/io/insulinriver/cairn/test/$child")
    }

    private fun stripComments(text: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < text.length) {
            if (i + 1 < text.length && text[i] == '/' && text[i + 1] == '/') {
                i = text.indexOf('\n', i).let { if (it < 0) text.length else it }
                continue
            }
            if (i + 1 < text.length && text[i] == '/' && text[i + 1] == '*') {
                val end = text.indexOf("*/", i + 2)
                i = if (end < 0) text.length else end + 2
                continue
            }
            out.append(text[i])
            i += 1
        }
        return out.toString()
    }
}

private class RecordingGet(
    private val now: Long,
    private val glucose: Int,
    private val iob: Double,
) : NightscoutTransport {
    data class Call(val method: String, val url: String, val token: String, val body: String?)

    val gets = ArrayList<Call>()

    override fun get(url: String, token: String): GetResult {
        gets += Call("GET", url, token, null)
        val path = URI(url).path
        val body = when (path) {
            "/api/v1/status.json" -> """{"settings":{"units":"mg/dl"}}"""
            "/api/v1/entries.json" -> {
                val at = now - 3 * 60_000L
                """[{"type":"sgv","sgv":$glucose,"date":$at,"direction":"Flat"}]"""
            }
            "/api/v1/devicestatus.json" -> {
                val at = now - 4 * 60_000L
                val stamp = Instant.ofEpochMilli(at).toString()
                """[{"created_at":"$stamp","openaps":{"iob":{"iob":$iob,"time":"$stamp"}}}]"""
            }
            "/api/v1/treatments.json" -> "[]"
            else -> return GetResult(404, "")
        }
        return GetResult(200, body)
    }
}
