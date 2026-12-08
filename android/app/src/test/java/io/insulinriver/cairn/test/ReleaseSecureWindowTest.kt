package io.insulinriver.cairn.test

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Play internal testing keeps screenshots on. Neither build adds FLAG_SECURE.
 * src/main stays free of the flag.
 */
class ReleaseSecureWindowTest {
    @Test fun neitherBuildAddsFlagSecureDuringInternalTesting() {
        val release = source("src/release/java/io/insulinriver/cairn/test/SecureWindow.kt")
        val debug = source("src/debug/java/io/insulinriver/cairn/test/SecureWindow.kt")
        assertFalse(release.contains("FLAG_SECURE"))
        assertFalse(release.contains("addFlags"))
        assertTrue(release.contains("Play internal testing"))
        assertFalse(debug.contains("FLAG_SECURE"))
        assertFalse(debug.contains("addFlags"))
    }

    private fun source(path: String): String {
        val file = listOf(File(path), File("app/$path")).first { it.isFile }
        return file.readText()
    }
}
