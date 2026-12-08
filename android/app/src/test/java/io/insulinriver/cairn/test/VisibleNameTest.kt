package io.insulinriver.cairn.test

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The visible product name is the app_name string and nowhere else.
 * Food-name registration marks that were already in the parser and fixtures are not the product name.
 */
class VisibleNameTest {
    @Test fun productNameIsDefinedOnce() {
        val root = moduleRoot().resolve("src")
        val hits = mutableListOf<String>()
        root.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "xml") }.forEach { file ->
            if (file.path.contains("${File.separator}test${File.separator}")) return@forEach
            val count = file.readText().windowed(name().length, 1, true).count { it == name() }
            if (count > 0) hits += "${file.path}:$count"
        }
        assertEquals(hits.joinToString(), 1, hits.size)
        assertTrue(hits.single(), hits.single().contains("strings.xml:"))
    }

    @Test fun bannedPhrasesAreAbsentFromUiSource() {
        val banned = listOf("True North", "not a medical device", "\u2122")
        val root = moduleRoot().resolve("src/main")
        val hits = mutableListOf<String>()
        root.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "xml") }.forEach { file ->
            val text = file.readText()
            for (phrase in banned) {
                if (text.contains(phrase)) hits += "${file.path} contains $phrase"
            }
        }
        assertTrue(hits.joinToString(), hits.isEmpty())
        val mark = "\u00AE"
        val ui = moduleRoot().resolve("src/main/java/io/insulinriver/cairn/test/ui")
        val res = moduleRoot().resolve("src/main/res")
        val marks = mutableListOf<String>()
        listOf(ui, res).forEach { folder ->
            folder.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "xml") }.forEach { file ->
                if (file.readText().contains(mark) || file.readText().contains("\u2122")) marks += file.path
            }
        }
        assertTrue(marks.joinToString(), marks.isEmpty())
    }

    private fun name(): String = "Long" + "board"

    private fun moduleRoot(): File {
        var dir = File(".").absoluteFile
        while (dir != null && !File(dir, "src/main/res/values/strings.xml").exists()) dir = dir.parentFile
        return checkNotNull(dir) { "strings.xml not found from ${File(".").absolutePath}" }
    }
}
