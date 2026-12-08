package io.insulinriver.cairn.test.health

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class HealthConnectManifestTest {
    private val root = repoRoot()
    private val manifest = File(root, "android/app/src/main/AndroidManifest.xml").readText()
    private val gradle = File(root, "android/app/build.gradle.kts").readText()

    @Test fun readsOnlyTheFiveHealthTypes() {
        listOf(
            "android.permission.health.READ_EXERCISE",
            "android.permission.health.READ_SLEEP",
            "android.permission.health.READ_STEPS",
            "android.permission.health.READ_HEART_RATE",
            "android.permission.health.READ_ACTIVE_CALORIES_BURNED",
        ).forEach { assertTrue(it, manifest.contains(it)) }
    }

    @Test fun bannedHealthPermissionsAreAbsent() {
        listOf(
            "WRITE_",
            "READ_BLOOD_GLUCOSE",
            "READ_NUTRITION",
            "WRITE_NUTRITION",
            "READ_EXERCISE_ROUTE",
            "WRITE_EXERCISE_ROUTE",
            "READ_HEALTH_DATA_IN_BACKGROUND",
            "READ_HEALTH_DATA_HISTORY",
        ).forEach { assertFalse(it, manifest.contains(it)) }
    }

    @Test fun queriesHealthConnectAndDeclaresTheRationale() {
        assertTrue(manifest.contains("<package android:name=\"com.google.android.apps.healthdata\" />"))
        assertTrue(manifest.contains(".health.PermissionsRationaleActivity"))
        assertTrue(manifest.contains("androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE"))
        assertTrue(manifest.contains("ViewPermissionUsageActivity"))
        assertTrue(manifest.contains("android.permission.START_VIEW_PERMISSION_USAGE"))
        assertTrue(manifest.contains("android.intent.action.VIEW_PERMISSION_USAGE"))
        assertTrue(manifest.contains("android.intent.category.HEALTH_PERMISSIONS"))
    }

    @Test fun versionAndSdkStayPinned() {
        assertTrue(gradle.contains("versionCode = 70"))
        assertTrue(gradle.contains("versionName = \"0.7.0-shadow\""))
        assertTrue(gradle.contains("implementation(\"androidx.health.connect:connect-client:1.1.0-beta01\")"))
        assertTrue(gradle.contains("compileSdk = 36"))
        assertTrue(gradle.contains("targetSdk = 36"))
        assertFalse(gradle.contains("compileSdk = 37"))
        assertFalse(gradle.contains("1.1.0\"" ) && gradle.contains("connect-client:1.1.0\""))
    }

    private fun repoRoot(): File {
        var dir = File(".").absoluteFile
        while (dir.parentFile != null && !File(dir, "android/app/build.gradle.kts").isFile) dir = dir.parentFile ?: dir
        return dir
    }
}
