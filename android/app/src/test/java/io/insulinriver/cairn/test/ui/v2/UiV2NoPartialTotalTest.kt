package io.insulinriver.cairn.test.ui.v2

import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.ui.MealScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp", fontScale = 1f)
class UiV2NoPartialTotalTest {
    @get:Rule
    val rule = idleComposeRule()

    @Test fun mixedOfficialAndUncountedShowsEachLineAndNoMealTotal() {
        rule.setContent {
            MealScreen(
                row = DecisionRow(
                    id = "mix",
                    recordedAt = "2026-11-20T19:14:00Z",
                    messageId = "mix",
                    outcome = "INFORM",
                    shownAs = "INFORM",
                    rule = "inform_with_unknown",
                    reason = "Example only.",
                    question = "",
                    answer = null,
                    grams = null,
                    sources = "EXAMPLE fixture, not an official chain value",
                    handoff = "inform",
                    detail = """{"from":"Example Cafe","dateUtc":"2026-11-20T19:14:00Z","body":"EXAMPLE","proposedAt":1,"usual":""}""",
                ),
                lines = listOf(
                    FoodLine("Example Sandwich", 2, "main", 20.0, "EXAMPLE fixture, not an official chain value", null),
                    FoodLine("Example Side", 1, "side", null, null, "unknown_not_counted"),
                ),
                choices = emptyList(),
                onChoice = {},
                onOpenAaps = {},
                onSaveUsual = {},
                onBack = {},
            )
        }
        assertTrue(rule.onAllNodesWithText("20 g", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText("?", substring = false).fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("Total").assertDoesNotExist()
        rule.onNodeWithText("known carbs", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Count 🍽️ yourself", substring = true).assertExists()
    }

    @Test fun anAllOfficialAnswerMayShowTheOfficialTotal() {
        rule.setContent {
            MealScreen(
                row = DecisionRow(
                    id = "all",
                    recordedAt = "2026-11-20T19:14:00Z",
                    messageId = "all",
                    outcome = "ASK",
                    shownAs = "ASK",
                    rule = "all_official",
                    reason = "Example only.",
                    question = "Was this yours?",
                    answer = "yes",
                    grams = 45,
                    sources = "EXAMPLE fixture, not an official chain value",
                    handoff = "allowed",
                    detail = """{"from":"Example Cafe","dateUtc":"2026-11-20T19:14:00Z","body":"EXAMPLE","proposedAt":1,"usual":""}""",
                ),
                lines = listOf(FoodLine("Lunch", 1, "main", 45.0, "EXAMPLE fixture, not an official chain value", null)),
                choices = emptyList(),
                onChoice = {},
                onOpenAaps = {},
                onSaveUsual = {},
                onBack = {},
            )
        }
        assertTrue(rule.onAllNodesWithText("45 g").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("Open AAPS?").assertExists()
        rule.onNodeWithText("Count", substring = true).assertDoesNotExist()
    }
}
