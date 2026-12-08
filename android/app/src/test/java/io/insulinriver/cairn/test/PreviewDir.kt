package io.insulinriver.cairn.test

import java.io.File

/**
 * Where preview PNGs are written.
 * A set `cairn.previewDir` property wins, then the `CAIRN_PREVIEW_DIR` environment variable.
 * Otherwise the file goes in the app module's `build/previews` directory, which Gradle creates
 * as `app/build/previews` when the working directory is `android/`.
 */
fun previewFile(name: String): File {
    val configured = System.getProperty("cairn.previewDir")?.trim()?.takeIf { it.isNotEmpty() }
        ?: System.getenv("CAIRN_PREVIEW_DIR")?.trim()?.takeIf { it.isNotEmpty() }
    val dir = if (configured != null) {
        File(configured)
    } else if (File("app").isDirectory) {
        File("app/build/previews")
    } else {
        File("build/previews")
    }
    dir.mkdirs()
    return File(dir, name)
}
