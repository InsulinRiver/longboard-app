package io.insulinriver.cairn.test

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import io.insulinriver.cairn.test.ShadowModel
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.visibleOnToday
import io.insulinriver.cairn.test.ui.TodayScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TodayScreenTest {
    @get:Rule
    val rule = createComposeRule()

    @Test fun todayShowsPlainLanguageAndDismiss() {
        val dismissed = mutableListOf<String>()
        val row = DecisionRow(
            id = "example-1",
            recordedAt = "2026-11-18T17:07:00Z",
            messageId = "example-1",
            outcome = "INFORM",
            shownAs = "INFORM",
            rule = "inform_with_unknown",
            reason = "Cairn states the total for the items with official numbers and names the items it could not count, without asking for grams.",
            question = "",
            answer = null,
            grams = null,
            sources = "",
            handoff = "inform",
            detail = """{"from":"River Cafe <receipts@merchant.example>","dateUtc":"2026-11-18T17:07:00Z","body":"EXAMPLE","proposedAt":1,"usual":""}""",
        )
        rule.setContent {
            TodayScreen(
                rows = listOf(row),
                message = "Found 1 email but couldn't read it.",
                onOpen = {},
                onDismiss = { dismissed += it },
                onClearAll = {},
                onCheckMail = {},
                onWeekly = {},
            )
        }
        rule.onNodeWithText("Longboard could not count the items on this River Cafe receipt.").assertIsDisplayed()
        rule.onNodeWithText("For your information").assertIsDisplayed()
        rule.onNodeWithText("inform_with_unknown").assertDoesNotExist()
        rule.onNodeWithText("INFORM · inform_with_unknown").assertDoesNotExist()
        rule.onNodeWithText("Dismiss").assertIsDisplayed().performClick()
        assertEquals(listOf("example-1"), dismissed)
        rule.onNodeWithText("Clear all").assertIsDisplayed()
    }

    @Test fun swipeDismissesOneCardAndItStaysGoneAfterReload() {
        val now = Instant.parse("2026-11-18T18:00:00Z")
        val alpha = card("alpha", "Was the alpha order yours?", now)
        val beta = card("beta", "Was the beta order yours?", now)
        val stored = mutableListOf(alpha, beta)
        var generation by mutableStateOf(0)
        fun shown() = stored.filter { visibleOnToday(it, now) }
        rule.setContent {
            generation.let { }
            TodayScreen(
                rows = shown(),
                message = null,
                onOpen = {},
                onDismiss = { id ->
                    val index = stored.indexOfFirst { it.id == id }
                    if (index >= 0) stored[index] = stored[index].copy(dismissedAt = now.toString())
                    generation += 1
                },
                onClearAll = {},
                onCheckMail = {},
                onWeekly = {},
            )
        }
        rule.onNodeWithText("Was the alpha order yours?").assertIsDisplayed()
        rule.onNodeWithText("Was the beta order yours?").assertIsDisplayed()
        rule.onNodeWithTag("receipt-alpha").performTouchInput { swipeRight() }
        rule.waitForIdle()
        rule.onNodeWithText("Was the alpha order yours?").assertDoesNotExist()
        rule.onNodeWithText("Was the beta order yours?").assertIsDisplayed()
        generation += 1
        rule.waitForIdle()
        rule.onNodeWithText("Was the alpha order yours?").assertDoesNotExist()
        rule.onNodeWithText("Was the beta order yours?").assertIsDisplayed()
        assertEquals(listOf("beta"), shown().map { it.id })
    }

    @Test fun oneCardSwipedRightStaysGoneAfterTheModelReloadsSqlite() {
        swipeOneCardThroughTheStore { swipeRight() }
    }

    @Test fun oneCardSwipedLeftStaysGoneAfterTheModelReloadsSqlite() {
        swipeOneCardThroughTheStore { swipeLeft() }
    }

    private fun swipeOneCardThroughTheStore(swipe: androidx.compose.ui.test.TouchInjectionScope.() -> Unit) {
        val context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("cairn.db")
        val now = Instant.now()
        val row = card("only-card", "Was this the only order?", now)
        io.insulinriver.cairn.test.store.DecisionDatabase(context).upsert(row)
        val model = ShadowModel()
        model.reload(context)
        rule.setContent {
            TodayScreen(
                rows = model.todayRows(now),
                message = model.message,
                onOpen = {},
                onDismiss = { model.dismiss(context, it) },
                onClearAll = {},
                onCheckMail = {},
                onWeekly = {},
            )
        }
        rule.onNodeWithText("Was this the only order?").assertIsDisplayed()
        rule.onNodeWithTag("receipt-only-card").performTouchInput(swipe)
        rule.waitForIdle()
        rule.onNodeWithText("Was this the only order?").assertDoesNotExist()
        val again = ShadowModel()
        again.reload(context)
        org.junit.Assert.assertTrue(again.todayRows(now).none { it.id == "only-card" })
        val saved = again.rows.single { it.id == "only-card" }
        org.junit.Assert.assertFalse(saved.dismissedAt.isNullOrBlank())
    }

    private fun card(id: String, question: String, now: Instant) = DecisionRow(
        id = id,
        recordedAt = now.toString(),
        messageId = id,
        outcome = "ASK",
        shownAs = "ASK",
        rule = "error_fixed_ask",
        reason = "Asked.",
        question = question,
        answer = null,
        grams = null,
        sources = "",
        handoff = "open",
        detail = "{}",
    )
}
