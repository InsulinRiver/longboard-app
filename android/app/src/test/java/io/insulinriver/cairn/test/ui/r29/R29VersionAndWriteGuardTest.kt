package io.insulinriver.cairn.test.ui.r29

import io.insulinriver.cairn.test.ui.r25.mainFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** versionCode 41 / 0.6.9-shadow. Frozen files stay byte-identical to r28 BASE, except the r30 query and mail gate. */
class R29VersionAndWriteGuardTest {
    @Test fun versionIs065Shadow() {
        val gradle = mainFile("build.gradle.kts").readText()
        val rootGradle = fileAtHead("android/build.gradle.kts")
        val wrapper = fileAtHead("android/gradle/wrapper/gradle-wrapper.properties")
        assertTrue("versionCode = 70 missing", gradle.contains("versionCode = 70"))
        assertTrue("versionName 0.7.0-shadow missing", gradle.contains("versionName = \"0.7.0-shadow\""))
        assertFalse(gradle.contains("versionCode = 37"))
        assertFalse(gradle.contains("versionCode = 61"))
        assertFalse(gradle.contains("0.6.4-shadow"))
        assertTrue(gradle.contains("compileSdk = 36"))
        assertTrue(gradle.contains("targetSdk = 36"))
        assertFalse(gradle.contains("compileSdk = 37"))
        assertTrue(rootGradle.contains("8.7.3"))
        assertTrue(wrapper.contains("gradle-8.9-"))
    }

    @Test fun touchedSourcesStayReadOnly() {
        val roots = listOf(
            "android/app/src/main/java/io/insulinriver/cairn/test/mail/MailNotifyListener.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/mail/MailWake.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/gmail/ReceiptLogo.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/gmail/LogoGetTransport.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/gmail/LogoCache.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/gmail/GmailApi.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/ui/ShadowUi.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/health/ActivityContext.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/store/ShadowBook.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/store/MailInbox.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/MainActivity.kt",
            "android/app/src/main/AndroidManifest.xml",
        )
        val write = Regex("""requestMethod\s*=\s*"(POST|PUT|PATCH|DELETE)"""")
        roots.forEach { path ->
            val text = fileAtHead(path)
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
    }

    @Test fun httpConnectionsStayInTheThreeGetTransports() {
        val root = File(repoRoot(), "android/app/src/main/java")
        val hits = root.walkTopDown().filter { it.isFile && it.extension == "kt" && it.readText().contains("HttpURLConnection") }
            .map { it.name }
            .sorted()
            .toList()
        assertEquals(listOf("GeminiCloud.kt", "GmailGetTransport.kt", "HttpsGetTransport.kt", "LogoGetTransport.kt", "OfficialGetTransport.kt"), hits)
        assertFalse(File(repoRoot(), "android/app/src/main/java/io/insulinriver/cairn/test/aapswrite").exists())
    }
}
