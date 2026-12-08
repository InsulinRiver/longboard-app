package io.insulinriver.cairn.test.ui.r28

import io.insulinriver.cairn.test.ui.r25.mainFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * versionCode 41 / 0.6.9-shadow. Sources this round may touch stay read-only.
 * MailInbox.kt is the Part C quiet-row filter, so it is write-guarded and not byte-locked.
 * MailDiag and MailCheckWorker stay byte-identical to BASE 1516cb6.
 * MailPull.kt is the r30 food gate, so this test no longer byte-locks it.
 */
class R28VersionAndWriteGuardTest {
    @Test fun versionIs064Shadow() {
        val gradle = mainFile("build.gradle.kts").readText()
        val rootGradle = fileAtHead("android/build.gradle.kts")
        val wrapper = fileAtHead("android/gradle/wrapper/gradle-wrapper.properties")
        assertTrue("versionCode = 70 missing", gradle.contains("versionCode = 70"))
        assertTrue("versionName 0.7.0-shadow missing", gradle.contains("versionName = \"0.7.0-shadow\""))
        assertFalse(gradle.contains("versionCode = 36"))
        assertFalse(gradle.contains("versionCode = 61"))
        assertFalse(gradle.contains("0.6.3-shadow"))
        assertTrue(gradle.contains("compileSdk = 36"))
        assertTrue(gradle.contains("targetSdk = 36"))
        assertFalse(gradle.contains("compileSdk = 37"))
        assertTrue(rootGradle.contains("8.7.3"))
        assertTrue(wrapper.contains("gradle-8.9-"))
    }

    @Test fun touchedSourcesDoNotWriteNightscoutOrSendABolusOrGmail() {
        listOf(
            "android/app/src/main/java/io/insulinriver/cairn/test/shadow/Parsers.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/ui/MailLogUi.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/store/ShadowBook.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/store/MailInbox.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/shadow/OldReceipt.kt",
        ).forEach { path ->
            val text = fileAtHead(path)
            assertFalse(path, text.contains("api/v1/treatments"))
            assertFalse(path, text.contains("sendBolus"))
            assertFalse(path, text.contains("HttpURLConnection"))
            assertFalse(path, text.contains("setDoOutput"))
            assertFalse(path, Regex("""requestMethod\s*=\s*"(POST|PUT|PATCH|DELETE)"""").containsMatchIn(text))
            assertFalse(path, GMAIL_WRITE.containsMatchIn(text))
        }
    }

    @Test fun mailTransportFilesMatchBase() {
        // MailDiag.kt gained legacy= and kind= on the reviewed mail log line.
        assertEquals(MAIL_DIAG_SHA256, sha256("android/app/src/main/java/io/insulinriver/cairn/test/gmail/MailDiag.kt"))
        // MailCheckWorker.kt is the reviewed 403 session plus the 15-minute rate-limit backoff.
        assertEquals(MAIL_WORKER_SHA256, sha256("android/app/src/main/java/io/insulinriver/cairn/test/mail/MailCheckWorker.kt"))
    }

    private fun sha256(path: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(java.io.File(repoRoot(), path).readBytes())
        return digest.joinToString("") { "%02x".format(it) }
    }

    private companion object {
        /** SHA-256 of MailDiag.kt after the reviewed legacy= and kind= fields. */
        const val MAIL_DIAG_SHA256 = "7a13e6ba443bb4201d3d5e8d5413c40a04bf709278f19c12cdf95cd9bbc4dacf"
        /** SHA-256 of MailCheckWorker.kt after Gmail403Session routing and the rate-limit backoff. */
        const val MAIL_WORKER_SHA256 = "448082eb320dc29f8a36b6ee8c83c970073c4a6f3ef71ebb5dd87c63a913c71d"
        val GMAIL_WRITE = Regex(
            """(?i)(messages\.send|messages/send|users\.messages\.modify|messages\.insert|messages\.modify|batchModify|drafts\.create|gmail\.send|gmail\.modify|gmail\.insert)""",
        )
    }
}
