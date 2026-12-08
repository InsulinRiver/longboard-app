package io.insulinriver.cairn.test.health

import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.ui.AboutInfo
import io.insulinriver.cairn.test.ui.SettingsScreen
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ActivityContextCardTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rule: TestRule = RuleChain.outerRule(ClearHealthQueue()).around(compose)

    @Test fun settingsWithoutTheNewParameterShowsNoActivityCard() {
        compose.setContent {
            SettingsScreen(
                "https://ns.example.test",
                true,
                false,
                null,
                "Loop",
                { _, _ -> },
                {},
                {},
                {},
                {},
                {},
                about = AboutInfo("0.5.1-shadow", 31, "example", 0L, "debug", "00"),
                showExampleLabel = false,
            )
        }
        compose.onNodeWithText("Activity context (read-only)").assertDoesNotExist()
        compose.onNodeWithText("Health Connect:", substring = true).assertDoesNotExist()
    }

    @Test fun populatedAndUnavailableCardsUseThePlainLines() {
        val cls = runCatching { Class.forName("io.insulinriver.cairn.test.health.ActivityContextKt") }.getOrNull()
        val texts = cls?.methods?.firstOrNull { it.name == "activityContextTexts" }
        if (texts == null) fail("activity card is missing")
        val populated = texts!!.invoke(null, sample("available")) as List<*>
        assertTrue(populated.contains("Activity context (read-only)"))
        assertTrue(populated.contains("Walk, 35 min, started 5:25 PM"))
        assertTrue(populated.contains("Health Connect: available, read 24h ok"))
        val unavailable = texts.invoke(null, sample("not_available")) as List<*>
        assertTrue(unavailable.contains("Activity context (read-only)"))
        assertTrue(unavailable.contains("Health Connect is not available on this phone."))
        assertTrue(unavailable.contains("Health Connect: not available"))
    }

    private fun sample(availability: String): Any {
        val method = Class.forName("io.insulinriver.cairn.test.health.ActivityContextKt").methods.first { it.name == "mapActivity" }
        val now = java.time.Instant.parse("2026-11-24T18:00:00Z").toEpochMilli()
        return if (availability == "available") {
            method.invoke(
                null,
                "available",
                arrayOf("exercise", "sleep", "steps", "calories", "heart_rate"),
                "Walk",
                java.time.Instant.parse("2026-11-24T17:25:00Z").toEpochMilli(),
                now,
                null,
                null,
                null,
                null,
                null,
                now,
                "UTC",
            )
        } else {
            method.invoke(null, availability, emptyArray<String>(), null, null, null, null, null, null, null, null, now, "UTC")
        }
    }
}

private class ClearHealthQueue : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            Snapshot.sendApplyNotifications()
            base.evaluate()
        }
    }
}
