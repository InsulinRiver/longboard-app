import org.gradle.api.tasks.testing.Test
import org.gradle.api.tasks.testing.TestDescriptor
import org.gradle.api.tasks.testing.TestListener
import org.gradle.api.tasks.testing.TestResult

plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.2.21" apply false
    id("org.jetbrains.kotlin.jvm") version "2.2.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21" apply false
}

subprojects {
    tasks.withType<Test>().configureEach {
        // Robolectric native graphics is process-wide. A class that opts in
        // leaves later Compose screens measuring forever, so they never go
        // idle. One class per JVM, and no parallel forks, keeps ui.v2 on the
        // default graphics mode.
        forkEvery = 1
        maxParallelForks = 1
        addTestListener(object : TestListener {
            override fun beforeSuite(suite: TestDescriptor) = Unit
            override fun afterSuite(suite: TestDescriptor, result: TestResult) {
                if (suite.parent == null) {
                    logger.lifecycle(
                        "${result.testCount} tests completed, ${result.failedTestCount} failed, ${result.skippedTestCount} skipped",
                    )
                }
            }
            override fun beforeTest(testDescriptor: TestDescriptor) = Unit
            override fun afterTest(testDescriptor: TestDescriptor, result: TestResult) = Unit
        })
    }
}
