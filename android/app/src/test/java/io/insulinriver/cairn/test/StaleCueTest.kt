package io.insulinriver.cairn.test

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import io.insulinriver.cairn.test.model.parseFixture
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.ui.OverviewScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp")
class StaleCueTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun aStaleReadingIsMarkedOnThePlateAndTheTiles() {
        val json = rule.activity.assets.open("example/preview.json").bufferedReader().use { it.readText() }
        val fixture = parseFixture(json)
        val shown = present(fixture.snapshot, fixture.now.plus(Duration.ofHours(3)), example = true, banner = null, zone = ZoneId.of("America/Boise"))
        rule.setContent {
            OverviewScreen(shown, {}, {}, {}, useSafeArea = false)
        }
        rule.onNodeWithContentDescription("glucose stale").assertIsDisplayed()
        rule.onNodeWithContentDescription("age warning").assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithContentDescription("delta", substring = true).fetchSemanticsNodes().size)
        rule.onNodeWithContentDescription("IOB", substring = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("COB", substring = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("Autosens", substring = true).assertIsDisplayed()
    }
}
