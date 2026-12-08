package io.insulinriver.cairn.test.ui.r27

import io.insulinriver.cairn.test.ui.r25.mainFile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** versionCode 41 / 0.6.9-shadow. Sources this round may touch stay read-only. */
class R27VersionAndWriteGuardTest {
    @Test fun versionIs063Shadow() {
        val gradle = mainFile("build.gradle.kts").readText()
        val rootGradle = repoFile("android/build.gradle.kts").readText()
        val wrapper = repoFile("android/gradle/wrapper/gradle-wrapper.properties").readText()
        assertTrue("versionCode = 70 missing", gradle.contains("versionCode = 70"))
        assertTrue("versionName 0.7.0-shadow missing", gradle.contains("versionName = \"0.7.0-shadow\""))
        assertFalse(gradle.contains("versionCode = 35"))
        assertFalse(gradle.contains("versionCode = 61"))
        assertFalse(gradle.contains("0.6.2-shadow"))
        assertTrue(gradle.contains("compileSdk = 36"))
        assertTrue(gradle.contains("targetSdk = 36"))
        assertFalse(gradle.contains("compileSdk = 37"))
        assertTrue(rootGradle.contains("8.7.3"))
        assertTrue(wrapper.contains("gradle-8.9-"))
    }

    @Test fun touchedSourcesDoNotWriteNightscoutOrSendABolus() {
        listOf(
            "src/main/java/io/insulinriver/cairn/test/ui/ShadowUi.kt",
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

    private fun repoFile(relative: String): File = File(repoRoot(), relative)

    private fun repoRoot(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null && !File(dir, ".git").isDirectory && !File(dir, "android/app/build.gradle.kts").isFile) {
            dir = dir.parentFile
        }
        return dir ?: error("repo root not found")
    }
}
