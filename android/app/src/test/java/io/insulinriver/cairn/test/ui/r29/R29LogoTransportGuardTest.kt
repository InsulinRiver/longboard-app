package io.insulinriver.cairn.test.ui.r29

import io.insulinriver.cairn.test.gmail.LogoGetTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The logo transport is GET-only and refuses anything that is not a safe https image. */
class R29LogoTransportGuardTest {
    @Test fun transportRefusesUnsafeUrls() {
        val transport = LogoGetTransport()
        assertEquals("refused", transport.get("http://www.mcdonalds.example/logo.png").problem)
        assertEquals("refused", transport.get("https://pixel.doubleclick.net/logo.png").problem)
        assertEquals("refused", transport.get("https://www.mcdonalds.example/logo.png?token=abc").problem)
        assertEquals("refused", transport.get("ftp://www.mcdonalds.example/logo.png").problem)
    }

    @Test fun sourceIsGetOnly() {
        val file = File(repoRoot(), "android/app/src/main/java/io/insulinriver/cairn/test/gmail/LogoGetTransport.kt")
        assertTrue(file.path, file.isFile)
        val text = file.readText()
        assertTrue(text.contains("requestMethod = \"GET\""))
        assertTrue(text.contains("doOutput = false"))
        assertTrue(text.contains("instanceFollowRedirects = false"))
        listOf("POST", "PUT", "PATCH", "DELETE", "firebase", "okhttp").forEach { banned ->
            assertFalse(banned, text.contains(banned))
        }
    }
}
