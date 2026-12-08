package io.insulinriver.cairn.test.ui.v2

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.shadow.SHADOW_LABEL
import io.insulinriver.cairn.test.ui.MealScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp", fontScale = 1f)
class UiV2ShadowLabelTest {
    @get:Rule
    val rule = idleComposeRule()

    @Test fun shadowLabelDropsTheShadowModePrefix() {
        assertEquals("Log this in AAPS the way you normally do.", SHADOW_LABEL)
        assertFalse(SHADOW_LABEL.startsWith("Shadow mode:"))
    }

    @Test fun gramsScreenKeepsTheEmptyFieldLineAndDoesNotOfferADose() {
        rule.setContent {
            MealScreen(
                row = DecisionRow(
                    id = "grams",
                    recordedAt = "2026-11-20T19:14:00Z",
                    messageId = "grams",
                    outcome = "ASK",
                    shownAs = "ASK",
                    rule = "all_official",
                    reason = "Example only.",
                    question = "Was this yours?",
                    answer = "yes",
                    grams = 20,
                    sources = "EXAMPLE fixture, not an official chain value",
                    handoff = "allowed",
                    detail = """{"from":"Example Cafe","dateUtc":"2026-11-20T19:14:00Z","body":"EXAMPLE","proposedAt":1,"usual":""}""",
                ),
                lines = listOf(FoodLine("Example Sandwich", 1, "main", 20.0, "EXAMPLE fixture, not an official chain value", null)),
                choices = emptyList(),
                onChoice = {},
                onOpenAaps = {},
                onSaveUsual = {},
                onBack = {},
            )
        }
        assertTrue(rule.onAllNodesWithText("20 g").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("Open AAPS?").assertExists()
        rule.onNodeWithText(SHADOW_LABEL).assertDoesNotExist()
        rule.onNodeWithText("Bolus").assertDoesNotExist()
        rule.onNodeWithText("Dose").assertDoesNotExist()
        rule.onNodeWithText("Send").assertDoesNotExist()
        rule.onNodeWithText("units of insulin", substring = true).assertDoesNotExist()
    }
}
