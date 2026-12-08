package io.insulinriver.cairn.test.ui.v2

import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.io.File

/**
 * Compose rule that turns the test clock back on before the body runs.
 * A previous class can leave auto-advance off; these screens then never idle.
 */
class IdleComposeRule(
    private val inner: ComposeContentTestRule = createComposeRule(),
) : ComposeContentTestRule by inner {
    override fun apply(base: Statement, description: Description): Statement =
        inner.apply(object : Statement() {
            override fun evaluate() {
                inner.mainClock.autoAdvance = true
                base.evaluate()
            }
        }, description)
}

fun idleComposeRule(): IdleComposeRule = IdleComposeRule()

internal fun moduleDir(): File {
    var dir = File(".").absoluteFile
    while (true) {
        if (File(dir, "src/main/AndroidManifest.xml").isFile && File(dir, "build.gradle.kts").isFile) return dir
        if (File(dir, "android/app/src/main/AndroidManifest.xml").isFile) return File(dir, "android/app")
        dir = dir.parentFile ?: error("android module not found from ${File(".").absolutePath}")
    }
}

internal fun mainFile(relative: String): File = File(moduleDir(), relative)
