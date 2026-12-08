package io.insulinriver.cairn.test.gmail

import java.io.File

fun scopeNote(scopes: List<String>): String = when {
    scopes.isEmpty() -> "unlisted"
    scopes.any { isReadonlyScope(it) } && scopes.any { !isReadonlyScope(it) } -> "readonly-plus"
    scopes.any { isReadonlyScope(it) } -> "readonly"
    else -> "missing-readonly"
}

/**
 * One diagnostic line. Fields that look like an address, a bearer token, or free text are dropped.
 * The line never includes a mail body.
 */
fun mailLogLine(
    at: String,
    auth: String,
    http: Int?,
    problem: String?,
    exceptionClass: String?,
    remoteStatus: String?,
    remoteReason: String?,
    code: String,
    remoteLegacyReason: String? = null,
    kind: Gmail403Kind? = null,
    projectNumber: String? = null,
): String {
    return listOf(
        clean(at),
        "auth=${clean(auth)}",
        "http=${http?.takeIf { it in 0..599 }?.toString() ?: "-"}",
        "problem=${clean(problem)}",
        "ex=${clean(exceptionClass)}",
        "gmail=${clean(remoteStatus)}",
        "reason=${clean(remoteReason)}",
        "code=${clean(code)}",
        "legacy=${clean(remoteLegacyReason)}",
        "kind=${kind?.name ?: "-"}",
        "project=${clean(projectNumber)}",
    ).joinToString(" ")
}

fun clean(value: String?): String {
    val raw = value?.trim().orEmpty()
    if (raw.isEmpty()) return "-"
    if (raw.contains('@') || raw.contains("bearer", ignoreCase = true) || raw.contains("ya29", ignoreCase = true)) return "redacted"
    if (raw.length > 60) return "redacted"
    if (!raw.matches(SAFE_FIELD)) return "redacted"
    return raw
}

class MailLogStore(private val file: File, private val maxLines: Int = 40) {
    fun append(line: String) = synchronized(this) {
        val safe = cleanLine(line)
        val prior = if (file.isFile) file.readLines().filter { it.isNotBlank() } else emptyList()
        val next = (prior + safe).takeLast(maxLines)
        file.parentFile?.mkdirs()
        file.writeText(next.joinToString("\n"))
    }

    fun read(): String = synchronized(this) { if (file.isFile) file.readText() else "" }

    private fun cleanLine(line: String): String {
        return line.replace("\n", " ").replace("\r", " ").split(' ').joinToString(" ") { word ->
            when {
                word.isBlank() -> word
                word.contains('@') || word.contains("bearer", ignoreCase = true) || word.contains("ya29", ignoreCase = true) -> "redacted"
                word.length > 80 -> "redacted"
                else -> word
            }
        }.take(400)
    }
}

private val SAFE_FIELD = Regex("[A-Za-z0-9_.:-]{1,60}")
