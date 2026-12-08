package io.insulinriver.cairn.test.health

import io.insulinriver.cairn.test.shadow.Item
import io.insulinriver.cairn.test.shadow.Order
import io.insulinriver.cairn.test.shadow.engineDecide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneOffset
import java.time.ZonedDateTime

class HealthConnectWriteGuardTest {
    @Test fun healthCodeDoesNotWrite() {
        val dir = File(repo(), "android/app/src/main/java/io/insulinriver/cairn/test/health")
        assertTrue("health package is missing", dir.isDirectory)
        val text = dir.walkTopDown().filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        listOf("insertRecords", "updateRecords", "deleteRecords", "getWritePermission", "WRITE_").forEach {
            assertFalse(it, text.contains(it))
        }
    }

    @Test fun engineAndMealFlowDoNotImportHealth() {
        val root = repo()
        val engine = File(root, "android/app/src/main/java/io/insulinriver/cairn/test/shadow/Engine.kt").readText()
        val meals = File(root, "android/app/src/main/java/io/insulinriver/cairn/test/shadow/MealFlow.kt").readText()
        assertFalse(engine.contains("androidx.health"))
        assertFalse(meals.contains("androidx.health"))
        assertFalse(engine.contains("HealthConnect"))
        assertFalse(meals.contains("HealthConnect"))
    }

    @Test fun emptyOrderStillSkipsUnderTheFloor() {
        val decision = engineDecide(
            Order(
                messageId = "m",
                chain = "mcdonalds",
                store = "store",
                localTime = ZonedDateTime.of(2026, 11, 24, 18, 0, 0, 0, ZoneOffset.UTC),
                timeSource = "test",
                orderNumber = null,
                items = emptyList<Item>(),
            ),
            emptyMap(),
            emptyMap(),
            emptyMap(),
        )
        assertEquals("SKIP", decision.decision)
        assertEquals("under_skip_floor", decision.rule)
        assertEquals(0.0, decision.knownCarbsG, 0.0)
    }

    private fun repo(): File {
        var dir = File(".").absoluteFile
        while (dir.parentFile != null && !File(dir, "android/app/build.gradle.kts").isFile) dir = dir.parentFile ?: dir
        return dir
    }
}
