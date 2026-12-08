package io.insulinriver.cairn.test.ui.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

class UiV2WriteGuardTest {
    @Test fun manifestPermissionsMatchTheBaseAndBanWrites() {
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

    @Test fun touchedSourcesDoNotPostNightscoutOrSendABolus() {
        val paths = listOf(
            "src/main/java/io/insulinriver/cairn/test/ui/ShadowUi.kt",
            "src/main/java/io/insulinriver/cairn/test/shadow/NotifyCopy.kt",
            "src/main/java/io/insulinriver/cairn/test/shadow/Engine.kt",
            "src/main/java/io/insulinriver/cairn/test/shadow/Stage.kt",
            "src/main/java/io/insulinriver/cairn/test/shadow/DecisionSql.kt",
            "src/main/java/io/insulinriver/cairn/test/store/ShadowBook.kt",
        )
        paths.forEach { path ->
            val text = mainFile(path).readText()
            assertFalse(path, text.contains("api/v1/treatments"))
            assertFalse(path, text.contains("sendBolus"))
            assertFalse(path, text.contains("HttpURLConnection"))
        }
    }

    @Test fun notificationIconIsTheApprovedMonochromeFile() {
        val file = mainFile("src/main/res/drawable-nodpi/lb_notify.png")
        val hex = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
        assertEquals("edaed8644effa27ad341c71cfa380ee6eb206b5713831d2557af9ae88bd7c7a9", hex)
        assertTrue(mainFile("src/main/res/drawable-mdpi/facet_field_96.png").isFile)
    }
}
