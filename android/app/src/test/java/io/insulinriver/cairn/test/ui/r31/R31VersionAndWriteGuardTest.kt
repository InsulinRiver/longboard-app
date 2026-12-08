package io.insulinriver.cairn.test.ui.r31

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** versionCode 41 / 0.6.9-shadow. Reads the working tree. No git show. */
class R31VersionAndWriteGuardTest {
    @Test fun versionIs067Shadow() {
        val gradle = repoFile("android/app/build.gradle.kts").readText()
        assertTrue(gradle.contains("versionCode = 70"))
        assertTrue(gradle.contains("versionName = \"0.7.0-shadow\""))
        assertFalse(gradle.contains("versionCode = 39"))
        assertFalse(gradle.contains("versionCode = 61"))
        assertFalse(gradle.contains("0.6.6-shadow"))
    }

    @Test fun newSourcesDoNotWrite() {
        val roots = listOf(
            "android/app/src/main/java/io/insulinriver/cairn/test/net/OfficialGetTransport.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/shadow/OfficialLookup.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/shadow/TestEmail.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/shadow/MealFlow.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/ui/TestEmailScreen.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/MainActivity.kt",
        )
        val write = Regex("""requestMethod\s*=\s*"(POST|PUT|PATCH|DELETE)"""")
        roots.forEach { path ->
            val text = repoFile(path).readText()
            assertFalse(path, text.contains("api/v1/treatments"))
            assertFalse(path, text.contains("sendBolus"))
            assertFalse(path, text.contains("users/me/watch"))
            assertFalse(path, text.contains("users/me/stop"))
            assertFalse(path, text.contains("gmail.modify"))
            assertFalse(path, text.contains("firebase"))
            assertFalse(path, text.contains("okhttp"))
            assertFalse(path, text.contains("setDoOutput = true"))
            assertFalse(path, write.containsMatchIn(text))
        }
        val transport = repoFile("android/app/src/main/java/io/insulinriver/cairn/test/net/OfficialGetTransport.kt").readText()
        assertTrue(transport.contains("requestMethod = \"GET\""))
        assertTrue(transport.contains("instanceFollowRedirects = false"))
        assertTrue(transport.contains("doOutput = false"))
    }

    private fun repoFile(path: String): File {
        var dir = File(".").absoluteFile
        while (dir.parentFile != null && !File(dir, "android/app/build.gradle.kts").isFile) dir = dir.parentFile
        return File(dir, path)
    }
}
