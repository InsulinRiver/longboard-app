package io.insulinriver.cairn.test.ui.r30

import io.insulinriver.cairn.test.shadow.chainOf
import io.insulinriver.cairn.test.ui.r25.mainFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/** versionCode 41 / 0.6.9-shadow. MealFlow, ShadowModel, and chainOf stay at r29. */
class R30VersionAndWriteGuardTest {
    @Test fun versionIs066Shadow() {
        val gradle = mainFile("build.gradle.kts").readText()
        val rootGradle = fileAtHead("android/build.gradle.kts")
        val wrapper = fileAtHead("android/gradle/wrapper/gradle-wrapper.properties")
        assertTrue("versionCode = 70 missing", gradle.contains("versionCode = 70"))
        assertTrue("versionName 0.7.0-shadow missing", gradle.contains("versionName = \"0.7.0-shadow\""))
        assertFalse(gradle.contains("versionCode = 38"))
        assertFalse(gradle.contains("versionCode = 61"))
        assertFalse(gradle.contains("0.6.5-shadow"))
        assertTrue(gradle.contains("compileSdk = 36"))
        assertTrue(gradle.contains("targetSdk = 36"))
        assertFalse(gradle.contains("compileSdk = 37"))
        assertTrue(rootGradle.contains("8.7.3"))
        assertTrue(wrapper.contains("gradle-8.9-"))
    }

    @Test fun chainOfKeysStayTheSixRestaurants() {
        val keys = mapOf(
            "orders@mcdonalds.example" to "mcdonalds",
            "receipts@wendys.example" to "wendys",
            "orders@chick-fil-a.example" to "chick_fil_a",
            "orders@chickfila.example" to "chick_fil_a",
            "orders@burgerking.example" to "burger_king",
            "orders@bk.com" to "burger_king",
            "orders@sonicdrivein.example" to "sonic",
            "orders@starbucks.example" to "starbucks",
        )
        assertEquals(SIX_RESTAURANTS, keys.values.toSet())
        keys.forEach { (from, chain) -> assertEquals(from, chain, chainOf(from)) }
        listOf(
            "receipts@doordash.example",
            "orders@ubereats.example",
            "Uber Eats <receipts@uber.example>",
            "orders@grubhub.example",
            "orders@amazon.example",
        ).forEach { assertNull(it, chainOf(it)) }
    }

    @Test fun mealFlowAndShadowModelMatchBase() {
        assertEquals(MEAL_FLOW_SHA256, sha256("android/app/src/main/java/io/insulinriver/cairn/test/shadow/MealFlow.kt"))
        assertEquals(SHADOW_MODEL_SHA256, sha256("android/app/src/main/java/io/insulinriver/cairn/test/ShadowModel.kt"))
    }

    @Test fun touchedSourcesStayReadOnly() {
        val roots = listOf(
            "android/app/src/main/java/io/insulinriver/cairn/test/shadow/FoodGate.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/gmail/MailPull.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/shadow/Parsers.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/mail/MailLogFile.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/store/ShadowBook.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/MainActivity.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/ui/MailLogUi.kt",
            "android/app/src/main/java/io/insulinriver/cairn/test/gmail/GmailScope.kt",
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
        assertTrue(fileAtHead("android/app/src/main/java/io/insulinriver/cairn/test/gmail/GmailScope.kt").contains("https://www.googleapis.com/auth/gmail.readonly"))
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

    private fun sha256(path: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(File(repoRoot(), path).readBytes())
        return digest.joinToString("") { "%02x".format(it) }
    }

    private companion object {
        val SIX_RESTAURANTS = setOf(
            "mcdonalds",
            "wendys",
            "chick_fil_a",
            "burger_king",
            "sonic",
            "starbucks",
        )
        /** SHA-256 after M4 passed Key 1 through the meal flow and drained reads from the mail check. */
        const val MEAL_FLOW_SHA256 = "c2c44b7ded7adf10eb4fa4937cbf327e86451a6c5e00dfd768b12b58c026b1d1"
        /** SHA-256 after mail checks ignore a busy gate and follow the mail log banner. */
        const val SHADOW_MODEL_SHA256 = "f76e823cf399d81c18103261ee8f7023a17b264a6db622535fb0315cd8e6a3d9"
    }
}
