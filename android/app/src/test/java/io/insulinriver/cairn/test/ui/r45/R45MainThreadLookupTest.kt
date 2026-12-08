package io.insulinriver.cairn.test.ui.r45

import android.os.Looper
import io.insulinriver.cairn.test.gmail.DiagLog
import io.insulinriver.cairn.test.gmail.NanoReceiptBackend
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.ReceiptLlmBackend
import io.insulinriver.cairn.test.shadow.ReceiptLlmParser
import io.insulinriver.cairn.test.shadow.emptyReceipt
import io.insulinriver.cairn.test.store.ShadowBook
import io.insulinriver.cairn.test.ui.lookupMeal
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class R45MainThreadLookupTest {
    @After fun resetParser() {
        ReceiptLlmParser.resetDefaults()
    }

    @Test fun mealLookupDoesNotParseOnTheMainThread() {
        var called = false
        var onMain = false
        var where = ""
        ReceiptLlmParser.primary = ReceiptLlmBackend {
            called = true
            onMain = Looper.myLooper() == Looper.getMainLooper()
            where = "thread=${Thread.currentThread().name} same=$onMain"
            emptyReceipt("nano")
        }
        ReceiptLlmParser.cloud = ReceiptLlmBackend { emptyReceipt("cloud_unconfigured") }
        val book = ShadowBook(RuntimeEnvironment.getApplication())
        val row = DecisionRow(
            "meal-1",
            "2026-11-20T19:14:00Z",
            "meal-1",
            "INFORM",
            "INFORM",
            "inform_with_unknown",
            "Example only.",
            "",
            null,
            null,
            "",
            "open",
            """{"from":"Example Cafe","dateUtc":"2026-11-20T19:14:00Z","body":"1 soup 4.00","proposedAt":1}""",
        )
        runBlocking { lookupMeal(book, row) }
        assertFalse(called)
        assertFalse(where, onMain)
        val host = readSource("src/main/java/io/insulinriver/cairn/test/ui/ShadowUi.kt")
        assertFalse(host.contains("receiptOf(selected)"))
        assertTrue(host.contains("lookupMeal(book, row)"))
        assertTrue(host.contains("withContext(Dispatchers.IO)"))
    }

    @Test fun nanoParseOffTheMainThreadDoesNotSkip() {
        val dir = File.createTempFile("nano45", "dir")
        dir.delete()
        dir.mkdirs()
        val field = DiagLog::class.java.getDeclaredField("directory")
        field.isAccessible = true
        field.set(DiagLog, dir)
        val result = Executors.newSingleThreadExecutor().submit<String> {
            NanoReceiptBackend().parse("1 soup").path
        }.get(20, TimeUnit.SECONDS)
        assertTrue(result == "nano" || result == "nano_downloading")
        assertFalse(DiagLog.text().contains("MainThread"))
    }

    @Test fun parserCallSitesStayOffTheUiThread() {
        val panel = readSource("src/main/java/io/insulinriver/cairn/test/ui/ReceiptPanel.kt")
        val past = readSource("src/main/java/io/insulinriver/cairn/test/ui/PastReceiptsPage.kt")
        val mail = readSource("src/main/java/io/insulinriver/cairn/test/ShadowModel.kt")
        val worker = readSource("src/main/java/io/insulinriver/cairn/test/mail/MailCheckWorker.kt")
        assertTrue(panel.contains("withContext(Dispatchers.IO)"))
        assertTrue(panel.indexOf("withContext(Dispatchers.IO)") < panel.indexOf("readReceipt("))
        assertTrue(past.contains("withContext(Dispatchers.IO) { inspectPastReceipt"))
        assertTrue(mail.substringAfter("fun checkMail").substringBefore("fun checkMailOnOpen").contains("withContext(Dispatchers.IO)"))
        assertTrue(worker.contains("withContext(Dispatchers.IO)"))
        assertTrue(worker.contains("announcePull"))
    }

    private fun readSource(path: String): String {
        val candidates = listOf(File(path), File("android/$path"), File("../$path"))
        return candidates.firstOrNull { it.isFile }?.readText() ?: error("missing $path")
    }
}
