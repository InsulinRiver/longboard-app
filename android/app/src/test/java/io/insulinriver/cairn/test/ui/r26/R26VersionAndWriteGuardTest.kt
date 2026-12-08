package io.insulinriver.cairn.test.ui.r26

import io.insulinriver.cairn.test.ui.r25.mainFile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** versionCode 41 / 0.6.9-shadow. Sources this round may touch stay read-only. */
class R26VersionAndWriteGuardTest {
    @Test fun versionIs062Shadow() {
        val gradle = mainFile("build.gradle.kts").readText()
        assertTrue("versionCode = 70 missing", gradle.contains("versionCode = 70"))
        assertTrue("versionName 0.7.0-shadow missing", gradle.contains("versionName = \"0.7.0-shadow\""))
        assertTrue(gradle.contains("compileSdk = 36"))
        assertTrue(gradle.contains("targetSdk = 36"))
        assertFalse(gradle.contains("versionCode = 61"))
        assertFalse(gradle.contains("compileSdk = 37"))
    }

    @Test fun touchedSourcesDoNotWriteNightscoutOrSendABolus() {
        listOf(
            "src/main/java/io/insulinriver/cairn/test/ui/ShadowUi.kt",
            "src/main/java/io/insulinriver/cairn/test/ui/V2Chrome.kt",
            "src/main/java/io/insulinriver/cairn/test/ui/theme/LongboardColors.kt",
        ).forEach { path ->
            val text = mainFile(path).readText()
            assertFalse(path, text.contains("api/v1/treatments"))
            assertFalse(path, text.contains("sendBolus"))
            assertFalse(path, text.contains("HttpURLConnection"))
            assertFalse(path, text.contains("setDoOutput"))
            assertFalse(path, Regex("""requestMethod\s*=\s*"(POST|PUT|PATCH|DELETE)"""").containsMatchIn(text))
        }
    }

}
