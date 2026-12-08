package io.insulinriver.cairn.test.glasses

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class GlassesGuardTest {
    @Test fun noWriteVerbsInGlasses() {
        val verbs = listOf("POST", "PUT", "PATCH", "DELETE")
        for (file in glassesSources()) {
            val text = file.readText()
            for (verb in verbs) {
                assertFalse("${file.name} $verb", Regex("""\b$verb\b""").containsMatchIn(text))
            }
        }
    }

    @Test fun noAiInUserVisibleStrings() {
        val strings = glassesSources().filter { it.name == "GlassesStrings.kt" }
        for (file in strings) {
            assertFalse(file.name, Regex("""\bAI\b""").containsMatchIn(file.readText()))
        }
    }

    @Test fun stringLiteralsLiveOnlyInGlassesStrings() {
        for (file in glassesSources()) {
            if (file.name == "GlassesStrings.kt") continue
            val stripped = stripComments(file.readText())
            assertFalse(file.name, stripped.contains('"'))
        }
    }

    @Test fun transportAndOpenerMatchTheTag() {
        val transport = source("net/HttpsGetTransport.kt")
        val opener = source("aaps/AapsOpener.kt")
        assertEquals("ad811836732cc6b2b6873674cee2a8e07ee5a3ce53de089d8a8a455e2a0c8065", sha256(transport))
        assertEquals("b0d79fb64258d7012ee67eacb110a47a51f21a64985c00ca8e255c80757ca908", sha256(opener))
    }

    private fun glassesSources(): List<File> {
        val dir = sourceDir("glasses")
        if (!dir.isDirectory) return emptyList()
        return dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    private fun source(rel: String): File = sourceDir(rel.substringBeforeLast('/')).resolve(rel.substringAfterLast('/'))

    private fun sourceDir(child: String): File {
        val direct = File("src/main/java/io/insulinriver/cairn/test/$child")
        if (direct.exists()) return direct
        return File("app/src/main/java/io/insulinriver/cairn/test/$child")
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun stripComments(text: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < text.length) {
            if (i + 1 < text.length && text[i] == '/' && text[i + 1] == '/') {
                i = text.indexOf('\n', i).let { if (it < 0) text.length else it }
                continue
            }
            if (i + 1 < text.length && text[i] == '/' && text[i + 1] == '*') {
                val end = text.indexOf("*/", i + 2)
                i = if (end < 0) text.length else end + 2
                continue
            }
            out.append(text[i])
            i += 1
        }
        return out.toString()
    }
}
