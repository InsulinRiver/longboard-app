package io.insulinriver.cairn.test.shadow

import java.io.File

data class WipeReport(val removed: List<String>, val left: List<String>)

/**
 * Erases every file under the app data directory and any extra cache directories.
 * Logs, the database, preferences, cache, and the decision log live in those trees.
 */
fun eraseTree(roots: List<File>): WipeReport {
    val removed = mutableListOf<String>()
    val left = mutableListOf<String>()
    for (root in roots) {
        if (!root.exists()) continue
        val children = root.listFiles()?.toList().orEmpty()
        if (children.isEmpty() && root.isFile) {
            if (root.delete()) removed += root.absolutePath else left += root.absolutePath
            continue
        }
        for (child in children) {
            if (child.deleteRecursively()) removed += child.name else left += child.absolutePath
        }
        val remain = root.listFiles()?.map { it.absolutePath }.orEmpty()
        left += remain
    }
    return WipeReport(removed, left)
}

fun cairnDataGone(root: File): Boolean {
    if (!root.exists()) return true
    val names = root.walkTopDown().filter { it.isFile }.map { it.relativeTo(root).path.replace('\\', '/') }.toList()
    return names.none { path ->
        path.endsWith(".db") || path.endsWith(".db-journal") || path.endsWith(".db-wal") || path.endsWith(".db-shm") ||
            path.endsWith(".xml") || path.endsWith(".json") || path.endsWith(".jsonl") || path.endsWith(".log") ||
            path.contains("cache/") || path.contains("shared_prefs/") || path.contains("files/") || path.contains("databases/")
    }
}
