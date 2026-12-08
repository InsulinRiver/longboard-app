package io.insulinriver.cairn.test.health

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PermissionsRationaleTest {
    @Test fun rationaleStaysOnThisPhoneAndDoesNotChangeMeals() {
        val file = File(repo(), "android/app/src/main/java/io/insulinriver/cairn/test/health/PermissionsRationaleActivity.kt")
        assertTrue("rationale activity is missing", file.isFile)
        val text = file.readText()
        listOf(
            "this phone",
            "24 hours",
            "Health Connect",
            "Nightscout",
            "AAPS",
            "writes nothing",
            "off the phone",
            "meal",
            "dose",
        ).forEach { assertTrue(it, text.contains(it)) }
        assertTrue(text.contains("revoke"))
    }

    private fun repo(): File {
        var dir = File(".").absoluteFile
        while (dir.parentFile != null && !File(dir, "android/app/build.gradle.kts").isFile) dir = dir.parentFile ?: dir
        return dir
    }
}
