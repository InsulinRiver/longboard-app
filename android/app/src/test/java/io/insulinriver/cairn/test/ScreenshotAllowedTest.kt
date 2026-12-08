package io.insulinriver.cairn.test

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Screenshots and screen recording stay available. The app does not mark its windows secure. */
class ScreenshotAllowedTest {
    @Test fun theAppDoesNotSetFlagSecure() {
        val root = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
        val blocked = listOf("FLAG_SECURE", "setRecentsScreenshotEnabled(false)")
        val hits = root.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }
            .flatMap { file ->
                val text = file.readText()
                blocked.filter { text.contains(it) }.map { "${file.path}: $it" }
            }
            .toList()
        assertEquals(emptyList<String>(), hits)
    }
}
