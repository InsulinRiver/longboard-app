package io.insulinriver.cairn.test.glasses

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GlassesHudShareTest {
    @Test fun phoneViewAndDatWearablesCallHudPicture() {
        val dat = source("glasses/DatWearables.kt").readText()
        val phone = source("ui/GlassesViewScreen.kt").readText()
        assertTrue(dat.contains("fun hudPicture("))
        assertTrue(dat.contains("hudPicture("))
        assertTrue(phone.contains("hudPicture("))
        assertTrue(dat.contains("presentHud(HttpsGetTransport()"))
        assertFalseSpeech(phone)
    }

    private fun assertFalseSpeech(phone: String) {
        org.junit.Assert.assertFalse(phone.contains("GlassesTts"))
        org.junit.Assert.assertFalse(phone.contains("TextToSpeech"))
        org.junit.Assert.assertFalse(phone.contains(".speak("))
    }

    private fun source(rel: String): File {
        val direct = File("src/main/java/io/insulinriver/cairn/test/$rel")
        if (direct.isFile) return direct
        return File("app/src/main/java/io/insulinriver/cairn/test/$rel")
    }
}
