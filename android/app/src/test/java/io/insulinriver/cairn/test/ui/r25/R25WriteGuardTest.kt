package io.insulinriver.cairn.test.ui.r25

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Sources this round may touch stay read-only. The permission set is the f408f5c set. */
class R25WriteGuardTest {
    @Test fun manifestPermissionsMatchF408f5c() {
        val manifest = mainFile("src/main/AndroidManifest.xml").readText()
        val names = Regex("""uses-permission android:name="([^"]+)"""").findAll(manifest).map { it.groupValues[1] }.toSet()
        assertEquals(
            setOf(
                "android.permission.INTERNET",
                "android.permission.CAMERA",
                "android.permission.BLUETOOTH",
                "android.permission.BLUETOOTH_CONNECT",
                "android.permission.health.READ_EXERCISE",
                "android.permission.health.READ_SLEEP",
                "android.permission.health.READ_STEPS",
                "android.permission.health.READ_HEART_RATE",
                "android.permission.health.READ_ACTIVE_CALORIES_BURNED",
                "android.permission.POST_NOTIFICATIONS",
                "android.permission.SCHEDULE_EXACT_ALARM",
            ),
            names,
        )
        assertFalse(manifest.contains("WRITE_"))
        assertFalse(manifest.contains("health.WRITE"))
    }

    @Test fun touchedSourcesDoNotWriteNightscoutOrSendABolus() {
        val paths = listOf(
            "src/main/java/io/insulinriver/cairn/test/ui/ShadowUi.kt",
            "src/main/java/io/insulinriver/cairn/test/ui/OverviewScreen.kt",
            "src/main/java/io/insulinriver/cairn/test/ui/theme/LongboardDock.kt",
            "src/main/java/io/insulinriver/cairn/test/ExampleShadowActivity.kt",
            "src/main/java/io/insulinriver/cairn/test/ui/Theme.kt",
            "src/main/java/io/insulinriver/cairn/test/ui/theme/LongboardGallery.kt",
        )
        paths.forEach { path ->
            val text = mainFile(path).readText()
            assertFalse(path, text.contains("api/v1/treatments"))
            assertFalse(path, text.contains("sendBolus"))
            assertFalse(path, text.contains("HttpURLConnection"))
            assertFalse(path, text.contains("setDoOutput"))
            assertFalse(path, Regex("""requestMethod\s*=\s*"(POST|PUT|PATCH|DELETE)""" ).containsMatchIn(text))
        }
    }
}
