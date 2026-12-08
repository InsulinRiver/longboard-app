package io.insulinriver.cairn.test.health

import androidx.health.connect.client.HealthConnectClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class HealthConnectSetupTest {
    @Test fun installUsesThePlayListingThenTheWebFallback() {
        val market = uri(true)
        val web = uri(false)
        assertEquals(
            "market://details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding",
            market,
        )
        assertEquals(
            "https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding",
            web,
        )
        assertFalse(market.contains("bolus", ignoreCase = true))
        assertFalse(web.contains("bolus", ignoreCase = true))
        assertFalse(market.contains("dose", ignoreCase = true))
        assertFalse(web.contains("dose", ignoreCase = true))
        assertFalse(market.contains("carb", ignoreCase = true))
        assertFalse(web.contains("carb", ignoreCase = true))
    }

    @Test fun noSourceOpensGoogleHealthOrHealthConnectSettings() {
        val fitbit = target(true)
        assertEquals("android.intent.action.MAIN", fitbit.substringBefore(" "))
        assertTrue(fitbit.contains("com.fitbit.FitbitMobile"))
        assertTrue(fitbit.contains("android.intent.category.LAUNCHER"))
        assertFalse(fitbit.contains("healthdata"))
        assertEquals(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS, target(false))
        plain(fitbit)
    }

    @Test fun sourceLineUsesTheAppLabelAndGoogleHealthForFitbit() {
        assertEquals("From Google Health", line("com.fitbit.FitbitMobile", "Fitbit"))
        assertEquals("From Samsung Health", line("com.samsung.health", "Samsung Health"))
        plain("From Google Health")
        plain("From Samsung Health")
    }

    @Test fun actionLabelFollowsInstallAllowSourceThenRefresh() {
        assertEquals("Install Health Connect", label("not_available", 0, false, 0, false))
        assertEquals("Install Health Connect", label("needs_update", 0, false, 0, false))
        assertEquals("Allow Health Connect", label("access_off", 0, false, 0, false))
        assertEquals("Allow Health Connect", label("available", 4, true, 1, false))
        assertEquals("Connect a source", label("available", 5, false, 0, false))
        assertEquals("Refresh", label("available", 5, true, 1, false))
        assertEquals("Refresh", label("available", 5, false, 2, false))
        assertEquals("Refresh", label("read_failed", 5, false, 0, true))
        listOf("Install Health Connect", "Allow Health Connect", "Connect a source", "Refresh").forEach { plain(it) }
    }

    @Test fun manifestQueriesFitbitAndAddsNoWritePermission() {
        val manifest = manifest()
        assertTrue(manifest.contains("<package android:name=\"com.fitbit.FitbitMobile\" />"))
        assertFalse(manifest.contains("WRITE_"))
        assertEquals(5, HealthConnectReader.permissions.size)
        assertTrue(HealthConnectReader.permissions.none { it.contains("WRITE") })
    }

    private fun plain(text: String) {
        assertFalse(text.contains("bolus", ignoreCase = true))
        assertFalse(text.contains("dose", ignoreCase = true))
        assertFalse(text.contains("carb", ignoreCase = true))
        assertFalse(text.any { it.isDigit() })
    }

    private fun uri(market: Boolean): String = call("installHealthConnectUri", market) as String

    private fun target(fitbit: Boolean): String = call("googleHealthTarget", fitbit) as String

    private fun line(packageName: String, label: String): String = call("sourceLine", packageName, label) as String

    private fun label(availability: String, granted: Int, hasData: Boolean, origins: Int, originFailed: Boolean): String =
        call("healthActionLabel", availability, granted, hasData, origins, originFailed) as String

    private fun call(name: String, vararg args: Any?): Any? {
        val method = Class.forName("io.insulinriver.cairn.test.health.ActivityContextKt").methods.firstOrNull { it.name == name }
        if (method == null) fail("$name is missing")
        return method!!.invoke(null, *args)
    }

    private fun manifest(): String {
        val direct = File("src/main/AndroidManifest.xml")
        val nested = File("android/app/src/main/AndroidManifest.xml")
        val file = if (direct.isFile) direct else nested
        return file.readText()
    }
}
