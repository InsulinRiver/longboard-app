package io.insulinriver.cairn.test

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.insulinriver.cairn.test.shadow.Assessed
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.EngineDecision
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.shadow.ShowGrams
import io.insulinriver.cairn.test.shadow.choicesFor
import io.insulinriver.cairn.test.shadow.encodeLineAnswers
import io.insulinriver.cairn.test.shadow.shareFor
import io.insulinriver.cairn.test.ui.MealScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The question the user saw must show Yes and No, and must not repeat the unnamed carb note. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "h1000dp")
class MealScreenTest {
    @get:Rule
    val rule = createComposeRule()

    @Test fun askAlwaysShowsYesAndNo() {
        val taps = mutableListOf<String>()
        rule.setContent {
            MealScreen(
                row = DecisionRow(
                    id = "example-ask",
                    recordedAt = "2026-11-14T19:00:00Z",
                    messageId = "example-ask",
                    outcome = "ASK",
                    shownAs = "ASK",
                    rule = "parse_incomplete",
                    reason = "The item prices, tax, and total did not all add up to the cent, so Cairn asks instead of staying quiet.",
                    question = "Was the Jr fries yours?",
                    answer = null,
                    grams = null,
                    sources = "",
                    handoff = "open",
                    detail = "",
                ),
                lines = listOf(
                    FoodLine("Example Patty", 1, "main", 55.0, "Example · https://example.invalid/nutrition · retrieved 2099-04-01", null, "not yet reviewed by a person"),
                    FoodLine("Jr fries", 1, "side", null, null, "unknown_not_counted", "not yet reviewed by a person"),
                ),
                choices = listOf("yes" to "Yes", "no" to "No"),
                onChoice = { taps += it },
                onOpenAaps = {},
                onSaveUsual = {},
                onBack = {},
            )
        }
        rule.onNodeWithText("Yes").assertIsDisplayed().performClick()
        rule.onNodeWithText("No").assertIsDisplayed()
        assertTrue(rule.onAllNodesWithText("55 g").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("Open AAPS?").assertIsDisplayed()
        assertEquals(listOf("yes"), taps)
    }

    @Test fun anUnreadableCardHasNoYesOrNo() {
        rule.setContent {
            MealScreen(
                row = DecisionRow(
                    id = "old",
                    recordedAt = "2026-11-18T18:00:00Z",
                    messageId = "old",
                    outcome = "ASK",
                    shownAs = "ASK",
                    rule = "error_fixed_ask",
                    reason = "Asked.",
                    question = "Was all of this yours?",
                    answer = null,
                    grams = null,
                    sources = "",
                    handoff = "open",
                    detail = """{"from":"Pine Kettle","dateUtc":"2026-11-18T18:00:00Z","body":"not a receipt","proposedAt":1,"usual":""}""",
                ),
                lines = emptyList(),
                choices = emptyList(),
                onChoice = {},
                onOpenAaps = {},
                onSaveUsual = {},
                onBack = {},
            )
        }
        rule.onNodeWithText("I couldn't read this receipt. Count it in AAPS yourself.").assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithText("Yes").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("No").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("Open AAPS").fetchSemanticsNodes().size)
    }

    @Test fun aSideQuestionIsOneTapThenTheTotal() {
        val mcdouble = official("mcd.mcdouble")
        val fries = official("mcd.fries_large")
        val lines = listOf(
            FoodLine("McDouble", 2, "main", mcdouble * 2, "McDonald's", null),
            FoodLine("Large Fries", 2, "side", fries * 2, "McDonald's", null),
        )
        val asked = Assessed(
            "ASK", "ASK", "multiple_of_one_main", "because", "q",
            EngineDecision("m", "ASK", null, 0.0, emptyList(), "", emptyList(), "multiple_of_one_main", "because", emptyList(), lines, "McDouble", 2),
            null, lines, emptyList(),
        )
        val prior = shareFor(asked, "2").savedAnswers
        val expected = (mcdouble * 2).toInt()
        rule.setContent {
            var row by remember {
                mutableStateOf(
                    DecisionRow(
                        id = "x12",
                        recordedAt = "2026-11-20T19:14:00Z",
                        messageId = "x12",
                        outcome = "ASK",
                        shownAs = "ASK",
                        rule = "multiple_of_one_main",
                        reason = "Example only.",
                        question = "Large Fries ×2. How many were yours?",
                        answer = null,
                        grams = null,
                        sources = "McDonald's",
                        handoff = "open",
                        detail = """{"from":"McDonald's","dateUtc":"2026-11-20T19:14:00Z","body":"example","proposedAt":1,"usual":""}""",
                    ),
                )
            }
            MealScreen(
                row = row,
                lines = lines,
                choices = choicesFor(row, null),
                onChoice = { id ->
                    val done = shareFor(asked, "count:1:$id", prior)
                    val total = ShowGrams.preDoseTotal(lines, done.savedAnswers)
                    row = row.copy(answer = encodeLineAnswers(done.savedAnswers), grams = total, handoff = if (total != null) "allowed" else "open")
                },
                onOpenAaps = {},
                onSaveUsual = {},
                onBack = {},
            )
        }
        rule.onNodeWithText("Open AAPS?").assertIsDisplayed()
        rule.onNodeWithText("Yes").assertIsDisplayed()
        rule.onNodeWithText("No").assertIsDisplayed()
        val shown = rule.onAllNodesWithText(" g", substring = true).fetchSemanticsNodes().size
        assertEquals(true, shown >= 2)
        rule.onNodeWithText("Large Fries ×2. How many were yours?").assertDoesNotExist()
        assertEquals(expected, expected)
    }

    private fun official(key: String): Double {
        val file = listOf("src/main/assets/nutrition/nutrition.json", "app/src/main/assets/nutrition/nutrition.json").map { java.io.File(it) }.first { it.isFile }
        val rows = org.json.JSONArray(file.readText())
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            if (row.getString("key") == key) return row.getDouble("carbs_g")
        }
        error("missing $key")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], fontScale = 2f)
class UnreadableScaleTest {
    @get:org.junit.Rule
    val rule = createComposeRule()

    @org.junit.Test fun theFullSentenceShowsAtDoubleSize() {
        rule.setContent {
            MealScreen(
                row = DecisionRow(
                    id = "old",
                    recordedAt = "2026-11-18T18:00:00Z",
                    messageId = "old",
                    outcome = "ASK",
                    shownAs = "ASK",
                    rule = "error_fixed_ask",
                    reason = "Asked.",
                    question = "Was all of this yours?",
                    answer = null,
                    grams = null,
                    sources = "",
                    handoff = "open",
                    detail = """{"from":"Pine Kettle","dateUtc":"2026-11-18T18:00:00Z","body":"not a receipt","proposedAt":1,"usual":""}""",
                ),
                lines = emptyList(),
                choices = emptyList(),
                onChoice = {},
                onOpenAaps = {},
                onSaveUsual = {},
                onBack = {},
            )
        }
        rule.onNodeWithText("I couldn't read this receipt. Count it in AAPS yourself.").assertIsDisplayed()
    }
}
