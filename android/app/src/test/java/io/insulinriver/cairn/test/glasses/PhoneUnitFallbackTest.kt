package io.insulinriver.cairn.test.glasses

import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.model.parseBodies
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.ui.OverviewScreen
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneUnitFallbackTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rule: TestRule = RuleChain.outerRule(ClearComposeQueue()).around(compose)

    @Test fun missingUnitsStillDrawMgdlNextToTheNumber() {
        val now = Instant.parse("2026-11-24T18:00:00Z")
        val at = now.minusSeconds(120).toEpochMilli()
        val shown = present(
            parseBodies(
                """{"status":"ok"}""",
                """[{"type":"sgv","sgv":142,"date":$at,"direction":"Flat"}]""",
                "[]",
                "[]",
            ),
            now,
            false,
            null,
            ZoneId.of("UTC"),
        )
        compose.setContent {
            OverviewScreen(shown, {}, {}, {}, useSafeArea = false, onMenu = {})
        }
        compose.onNodeWithText("142").assertIsDisplayed()
        compose.onNodeWithText("mg/dL").assertIsDisplayed()
    }
}

private class ClearComposeQueue : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            Snapshot.sendApplyNotifications()
            base.evaluate()
        }
    }
}
