package io.insulinriver.cairn.test.watchcore

import java.io.File

/**
 * Static check that this run did not add a network write. Wear Data Layer
 * calls (putDataItem) are a phone-to-watch forward, not an HTTP write.
 */
object WriteScan {
    private val httpVerbs = listOf("POST", "PUT", "PATCH", "DELETE")
    private val bannedSnippets = listOf(
        "doOutput = true",
        "outputStream",
        "HttpURLConnection",
        "OkHttp",
        "okhttp",
        ".post(",
        "requestMethod",
        "api:treatments:create",
        "bolus",
        "syringe",
        "PendingIntent",
        "EXAMPLE DATA",
        "firebase",
        "crashlytics",
        "sentry",
    )

    data class Hit(val file: String, val line: Int, val text: String)

    fun scan(roots: List<File>): List<Hit> {
        val hits = ArrayList<Hit>()
        for (root in roots) {
            if (!root.exists()) continue
            root.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "kts", "xml", "java") }.forEach { file ->
                file.readLines().forEachIndexed { index, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) return@forEachIndexed
                    val verb = httpVerbs.any { Regex("""\b$it\b""").containsMatchIn(line) }
                    val banned = bannedSnippets.any { line.contains(it) }
                    if (verb || banned) hits += Hit(file.path, index + 1, trimmed)
                }
            }
        }
        return hits
    }
}
