package io.insulinriver.cairn.test.health

import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.insulinriver.cairn.test.ui.AboutInfo
import io.insulinriver.cairn.test.ui.SettingsScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
class HealthConnectRowTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rule: TestRule = RuleChain.outerRule(ClearRowQueue()).around(compose)

    private var requested = false

    @Test fun missingProviderOffersInstall() {
        show(map("not_available"))
        val label = compose.onNodeWithText("Install Health Connect")
        label.performScrollTo().assertIsDisplayed()
        plain("Install Health Connect")
    }

    @Test fun updateRequiredOffersInstall() {
        show(map("needs_update"))
        compose.onNodeWithText("Install Health Connect").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Update").assertDoesNotExist()
        compose.onNodeWithText("Not available").assertDoesNotExist()
    }

    @Test fun missingPermissionsOfferAllowAndTheSameFiveReads() {
        show(map("access_off"))
        compose.onNodeWithText("Allow Health Connect").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Allow Health Connect").performClick()
        assertTrue(requested)
        assertEquals(
            setOf(
                "android.permission.health.READ_EXERCISE",
                "android.permission.health.READ_SLEEP",
                "android.permission.health.READ_STEPS",
                "android.permission.health.READ_HEART_RATE",
                "android.permission.health.READ_ACTIVE_CALORIES_BURNED",
            ),
            HealthConnectReader.permissions,
        )
        assertTrue(HealthConnectReader.permissions.none { it.contains("WRITE") })
        plain("Allow Health Connect")
    }

    @Test fun partialGrantStaysOnAllowNotOn() {
        val now = java.time.Instant.parse("2026-11-24T18:00:00Z").toEpochMilli()
        show(
            mapActivity(
                "available",
                arrayOf("exercise"),
                "Walk",
                java.time.Instant.parse("2026-11-24T17:00:00Z").toEpochMilli(),
                java.time.Instant.parse("2026-11-24T17:20:00Z").toEpochMilli(),
                null,
                null,
                null,
                null,
                null,
                now,
                "UTC",
            ),
        )
        compose.onAllNodesWithText("On").assertCountEquals(2)
        compose.onNodeWithText("Allow Health Connect").performScrollTo().performClick()
        assertTrue(requested)
        compose.onNodeWithText("Health Connect").performScrollTo().performClick()
        compose.onNodeWithText("Steps access is off.").performScrollTo().assertIsDisplayed()
    }

    @Test fun noSourceNamesTheEmptyState() {
        show(emptyGranted())
        val sentence = "No app is sending activity to Health Connect yet. Open Google Health and turn on Health Connect sync."
        compose.onNodeWithText("Connect a source").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(sentence).performScrollTo().assertIsDisplayed()
        plain("Connect a source")
        plain(sentence)
        compose.onAllNodesWithText("On").assertCountEquals(2)
    }

    @Test fun dataPresentIsOnAndRefreshes() {
        val now = java.time.Instant.parse("2026-11-24T18:00:00Z").toEpochMilli()
        show(
            mapActivity(
                "available",
                arrayOf("exercise", "sleep", "steps", "calories", "heart_rate"),
                "Walk",
                java.time.Instant.parse("2026-11-24T17:25:00Z").toEpochMilli(),
                now,
                null,
                null,
                8420L,
                null,
                null,
                now,
                "UTC",
            ),
        )
        compose.onAllNodesWithText("On").assertCountEquals(3)
        compose.onNodeWithText("Health Connect").performScrollTo().performClick()
        compose.onNodeWithText("Refresh").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Walk, 35 min, started 5:25 PM").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Allow Health Connect").assertDoesNotExist()
        compose.onNodeWithText("Activity context (read-only)").performScrollTo().assertIsDisplayed()
        plain("Refresh")
    }

    private fun plain(text: String) {
        assertFalse(text.contains("bolus", ignoreCase = true))
        assertFalse(text.contains("dose", ignoreCase = true))
        assertFalse(text.contains("carb", ignoreCase = true))
        assertFalse(text.any { it.isDigit() })
    }

    private fun show(view: ActivityContext?) {
        requested = false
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
                about = AboutInfo("0.5.2-shadow", 32, "example", 0L, "debug", "00"),
                showExampleLabel = false,
                activityContext = view,
                onRequestHealth = { requested = true },
            )
        }
    }

    private fun map(kind: String): ActivityContext = mapActivity(
        kind,
        emptyArray(),
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        java.time.Instant.parse("2026-11-24T18:00:00Z").toEpochMilli(),
        "UTC",
    )

    private fun emptyGranted(): ActivityContext = mapActivity(
        "available",
        arrayOf("exercise", "sleep", "steps", "calories", "heart_rate"),
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        java.time.Instant.parse("2026-11-24T18:00:00Z").toEpochMilli(),
        "UTC",
    )
}

private class ClearRowQueue : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            Snapshot.sendApplyNotifications()
            base.evaluate()
        }
    }
}
