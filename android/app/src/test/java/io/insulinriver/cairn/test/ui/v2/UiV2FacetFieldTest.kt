package io.insulinriver.cairn.test.ui.v2

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.UsualRow
import io.insulinriver.cairn.test.ui.TodayScreen
import io.insulinriver.cairn.test.ui.UsualScreen
import io.insulinriver.cairn.test.ui.WhyScreen
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp", fontScale = 1f)
class UiV2FacetFieldTest {
    @get:Rule
    val rule = idleComposeRule()

    @Test fun emptyTodayShowsTheField() {
        rule.setContent { TodayScreen(emptyList(), null, {}, {}, {}, {}, onWeekly = {}) }
        assertField(present = true)
    }

    @Test fun emptyUsualShowsTheField() {
        rule.setContent { UsualScreen(emptyList()) {} }
        assertField(present = true)
    }

    @Test fun aDecidedWhyListShowsTheField() {
        rule.setContent {
            WhyScreen(
                listOf(
                    DecisionRow(
                        "done",
                        "2026-11-20T19:14:00Z",
                        "done",
                        "INFORM",
                        "INFORM",
                        "all_official",
                        "Example only.",
                        "",
                        "yes",
                        10,
                        "EXAMPLE",
                        "allowed",
                        """{"from":"Example Cafe","dateUtc":"2026-11-20T19:14:00Z","body":"EXAMPLE","proposedAt":1}""",
                    ),
                ),
            )
        }
        assertField(present = true)
    }

    @Test fun aPendingTodayHidesTheField() {
        rule.setContent { TodayScreen(listOf(openAsk()), null, {}, {}, {}, {}, onWeekly = {}) }
        rule.onNodeWithTag("facet-field").assertDoesNotExist()
    }

    @Test fun aPendingWhyHidesTheField() {
        rule.setContent { WhyScreen(listOf(openAsk())) }
        rule.onNodeWithTag("facet-field").assertDoesNotExist()
    }

    @Test fun aShortGapHidesTheField() {
        rule.setContent {
            Box(Modifier.fillMaxWidth().height(80.dp)) {
                UsualScreen(listOf(UsualRow("1", "Example meal", "example", "sig", "2026-11-20T19:14:00Z"))) {}
            }
        }
        rule.onNodeWithTag("facet-field").assertDoesNotExist()
    }

    private fun openAsk() = DecisionRow(
        "ask",
        "2026-11-20T19:14:00Z",
        "ask",
        "ASK",
        "ASK",
        "multiple_of_one_main",
        "Example only.",
        "How many were yours?",
        null,
        null,
        "",
        "open",
        """{"from":"Example Cafe","dateUtc":"2026-11-20T19:14:00Z","body":"EXAMPLE","proposedAt":1}""",
    )

    private fun assertField(present: Boolean) {
        val node = rule.onNodeWithTag("facet-field")
        if (!present) {
            node.assertDoesNotExist()
            return
        }
        node.assertExists()
        val semantics = node.fetchSemanticsNode()
        val description = semantics.config.getOrNull(SemanticsProperties.ContentDescription)
        assertTrue(description == null || description.isEmpty())
        assertFalse(semantics.config.contains(SemanticsActions.OnClick))
    }
}
