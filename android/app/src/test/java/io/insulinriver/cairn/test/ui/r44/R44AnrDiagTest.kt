package io.insulinriver.cairn.test.ui.r44

import io.insulinriver.cairn.test.gmail.CairnCrashHandler
import io.insulinriver.cairn.test.gmail.DiagLog
import io.insulinriver.cairn.test.gmail.NanoReceiptBackend
import io.insulinriver.cairn.test.gmail.scrubDiag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class R44AnrDiagTest {
    @Test fun diagLogKeepsFiftyLinesAndStripsSecrets() {
        val dir = File.createTempFile("diag", "dir")
        dir.delete()
        dir.mkdirs()
        installDir(dir)
        repeat(60) { DiagLog.record("line-$it") }
        val text = DiagLog.text()
        assertFalse(text.contains("line-0"))
        assertTrue(text.contains("line-59"))
        assertEquals(50, text.lines().size)
        DiagLog.record("saw user@gmail.com ya29.SECRETTOKEN")
        val scrubbed = DiagLog.text()
        assertFalse(scrubbed.contains("user@gmail.com"))
        assertFalse(scrubbed.contains("ya29.SECRETTOKEN"))
        assertTrue(scrubbed.contains("[redacted-email]"))
        assertTrue(scrubbed.contains("[redacted-token]"))
        assertEquals("[redacted-email]", scrubDiag("user@gmail.com"))
    }

    @Test fun crashFileDropsAddressesAndChainsToThePreviousHandler() {
        val dir = File.createTempFile("crash", "dir")
        dir.delete()
        dir.mkdirs()
        installDir(dir)
        var chained = false
        val handler = CairnCrashHandler { _, _ -> chained = true }
        handler.uncaughtException(Thread.currentThread(), RuntimeException("boom user@gmail.com ya29.SECRETTOKEN"))
        val saved = File(dir, "last_crash.txt").readText()
        assertTrue(saved.contains("RuntimeException"))
        assertFalse(saved.contains("user@gmail.com"))
        assertFalse(saved.contains("ya29.SECRETTOKEN"))
        assertTrue(chained)
        assertTrue(DiagLog.copyText().contains("last crash:"))
        assertTrue(DiagLog.copyText().contains("RuntimeException"))
    }

    @Test fun nanoParseOnTheMainThreadReturnsWithoutBlocking() {
        val dir = File.createTempFile("nano", "dir")
        dir.delete()
        dir.mkdirs()
        installDir(dir)
        val started = System.nanoTime()
        val result = NanoReceiptBackend().parse("1 Sm chocfrsty user@gmail.com ya29.SECRETTOKEN")
        val elapsedMs = (System.nanoTime() - started) / 1_000_000L
        assertTrue(elapsedMs < 2_000L)
        assertEquals("nano", result.path)
        val log = DiagLog.text()
        assertTrue(log.contains("MainThread"))
        assertFalse(log.contains("user@gmail.com"))
        assertFalse(log.contains("ya29.SECRETTOKEN"))
        assertFalse(log.contains("chocfrsty"))
    }

    private fun installDir(dir: File) {
        val field = DiagLog::class.java.getDeclaredField("directory")
        field.isAccessible = true
        field.set(DiagLog, dir)
    }
}
