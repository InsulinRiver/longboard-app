package io.insulinriver.cairn.test.gmail

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/** Short redacted diagnostic lines in app-private storage. No receipt text and no keys. */
object DiagLog {
    private const val FILE_NAME = "diag_log.txt"
    private const val CRASH_NAME = "last_crash.txt"
    private const val MAX_LINES = 50
    private val lock = Any()
    @Volatile private var directory: File? = null

    fun attach(context: Context) {
        directory = context.applicationContext.filesDir
    }

    fun record(line: String) {
        val safe = scrubDiag(line).take(180)
        synchronized(lock) {
            val next = (readLines() + safe).takeLast(MAX_LINES)
            writeLines(next)
        }
    }

    fun text(): String = synchronized(lock) {
        val lines = readLines()
        if (lines.isEmpty()) "No diagnostic log yet." else lines.joinToString("\n")
    }

    fun recent(limit: Int = 6): String {
        val lines = synchronized(lock) { readLines() }
        if (lines.isEmpty()) return "No diagnostic log yet."
        return lines.takeLast(limit).joinToString("\n")
    }

    fun crashText(): String {
        val file = directory?.let { File(it, CRASH_NAME) } ?: return "No crash log yet."
        if (!file.isFile) return "No crash log yet."
        return scrubDiag(file.readText()).take(4000)
    }

    fun copyText(): String = buildString {
        append("last crash:\n")
        append(crashText())
        append("\n\ndiag:\n")
        append(text())
    }

    fun saveCrash(error: Throwable) {
        val dir = directory ?: return
        val writer = StringWriter()
        error.printStackTrace(PrintWriter(writer))
        File(dir, CRASH_NAME).writeText(scrubDiag(writer.toString()).take(4000))
    }

    private fun readLines(): List<String> {
        val file = directory?.let { File(it, FILE_NAME) } ?: return emptyList()
        if (!file.isFile) return emptyList()
        return file.readLines().filter { it.isNotBlank() }
    }

    private fun writeLines(lines: List<String>) {
        val dir = directory ?: return
        File(dir, FILE_NAME).writeText(lines.joinToString("\n"))
    }
}

fun scrubDiag(raw: String): String = raw
    .replace(Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"), "[redacted-email]")
    .replace(Regex("ya29\\.[A-Za-z0-9._\\-]+"), "[redacted-token]")
    .replace(Regex("(?i)bearer\\s+\\S+"), "Bearer [redacted-token]")

class CairnCrashHandler(
    private val previous: Thread.UncaughtExceptionHandler?,
) : Thread.UncaughtExceptionHandler {
    override fun uncaughtException(thread: Thread, error: Throwable) {
        try {
            DiagLog.saveCrash(error)
            DiagLog.record("crash class=${error.javaClass.name}")
        } catch (_: Exception) {
            // The previous handler still runs.
        }
        previous?.uncaughtException(thread, error)
    }
}

fun installCrashLog(context: Context) {
    DiagLog.attach(context)
    val current = Thread.getDefaultUncaughtExceptionHandler()
    if (current is CairnCrashHandler) return
    Thread.setDefaultUncaughtExceptionHandler(CairnCrashHandler(current))
}
