package io.insulinriver.cairn.test

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.insulinriver.cairn.test.model.parseBodies
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.ui.OverviewScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId

/**
 * Profile names stay on one line at a large font, on a phone-sized window.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp", fontScale = 1.3f)
class OverviewLayoutTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun thirtyCharacterProfileStaysOneLine() {
        val name = "ABCDEFGHIJKLMNOPQRSTUVWXYZ1234"
        check(name.length == 30)
        val now = Instant.parse("2026-11-14T18:30:00Z")
        val device = """[{
          "created_at":"2026-11-14T18:28:00Z",
          "pump":{"reservoir":75,"extended":{"ActiveProfile":"$name"}},
          "openaps":{"iob":{"iob":2.43,"time":"2026-11-14T18:28:00Z"},"suggested":{"timestamp":"2026-11-14T18:28:00Z","IOB":1.73,"target_bg":93,"sensitivityRatio":1.2}}
        }]"""
        val shown = present(parseBodies(null, "[]", device, "[]"), now, false, null, ZoneId.of("UTC"))
        rule.setContent {
            OverviewScreen(
                presented = shown,
                onOpenAaps = {},
                onSettings = {},
                onOtherTab = {},
                useSafeArea = false,
                onAbout = {},
            )
        }
        rule.onNodeWithText("Read only · Dosing stays in AAPS").assertIsDisplayed()
        // Round 9: the Loop menu is only Open AAPS. Treatments, Manage, and Log are no longer listed there.
        rule.onNodeWithText("AAPS").performClick()
        rule.onNodeWithText("Open AAPS").assertIsDisplayed()
        rule.onNodeWithText("2.43 U · 2 min").assertIsDisplayed()
        rule.onNodeWithText("50+ U").assertIsDisplayed()
        val node = rule.onNodeWithText(name, substring = true).assertIsDisplayed().fetchSemanticsNode()
        val target = rule.onNodeWithText("93").fetchSemanticsNode()
        assertTrue(
            "profile height ${node.size.height} vs target ${target.size.height}",
            node.size.height <= target.size.height * 1.6f,
        )
    }
}
