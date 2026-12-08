package io.insulinriver.cairn.test.ui.r29

import java.io.File

internal fun repoRoot(): File {
    var dir: File? = File(".").absoluteFile
    while (dir != null && !File(dir, ".git").isDirectory && !File(dir, "android/app/build.gradle.kts").isFile) {
        dir = dir.parentFile
    }
    return dir ?: error("repo root not found")
}

internal fun fileAtHead(path: String): String = File(repoRoot(), path).readText().replace("\r\n", "\n")
