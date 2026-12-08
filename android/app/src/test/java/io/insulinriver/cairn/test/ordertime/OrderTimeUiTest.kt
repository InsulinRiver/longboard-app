package io.insulinriver.cairn.test.ordertime

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp")
class OrderTimeUiTest {
    @get:Rule
    val rule = createComposeRule()

    @Test fun disclosureTurnOnAndNotNowAreEqualTargets() {
        rule.setContent { OrderTimeDisclosure(onTurnOn = {}, onNotNow = {}) }
        rule.onNodeWithText("Read food orders").assertIsDisplayed()
        rule.onNodeWithText("Longboard never doses.").assertIsDisplayed()
        rule.onNodeWithText("Never taps or types for you.").assertIsDisplayed()
        val turnOn = rule.onNodeWithTag("turn_on").assertIsDisplayed().fetchSemanticsNode().size.height
        val notNow = rule.onNodeWithTag("not_now").assertIsDisplayed().fetchSemanticsNode().size.height
        assertEquals(turnOn, notNow)
        assertTrue(turnOn > 0)
        rule.onAllNodes(hasSetTextAction()).assertCountEquals(0)
    }

    @Test fun offScreenTurnOnReturnsWithoutOpeningSettings() {
        var turned = false
        rule.setContent { OrderTimeOff(onTurnOn = { turned = true }) }
        rule.onNodeWithText("It's off.").assertIsDisplayed()
        rule.onNodeWithText("Longboard cannot read food orders.").assertIsDisplayed()
        rule.onNodeWithTag("off_turn_on").performClick()
        assertTrue(turned)
    }

    @Test fun foodAppSwitchesStartOff() {
        val enabled = OrderTimeAllowList.apps.associate { it.packageName to false }
        rule.setContent { OrderTimeFoodApps(enabled, onToggle = { _, _ -> }, onDone = {}) }
        rule.onNodeWithText("Food apps").assertIsDisplayed()
        rule.onNodeWithText("Only the apps you turn on are read.").assertIsDisplayed()
        OrderTimeAllowList.apps.forEach { app ->
            rule.onNodeWithText(app.displayName).assertIsDisplayed()
            rule.onNodeWithTag("app_${app.packageName}").assertIsOff()
        }
    }

    @Test fun eatingNowDoesNotShowGrams() {
        rule.setContent { OrderTimePendingMeal(sampleMeal()) {} }
        rule.onNodeWithText("Eating now").assertIsDisplayed()
        rule.onNodeWithText("We'll ask the grams when you eat.").assertIsDisplayed()
        rule.onAllNodesWithText("45").assertCountEquals(0)
        rule.onAllNodesWithText("carbs").assertCountEquals(0)
    }

    @Test fun howManyIncludesNone() {
        var picked = -1
        rule.setContent { OrderTimeHowMany(2) { picked = it } }
        rule.onNodeWithText("How many were yours?").assertIsDisplayed()
        rule.onNodeWithText("None").performClick()
        assertEquals(0, picked)
        rule.onNodeWithTag("count_1").assertIsDisplayed()
        rule.onNodeWithTag("count_2").assertIsDisplayed()
    }

    @Test fun gramsScreenShowsOfficialNumberAndBothActions() {
        rule.setContent {
            OrderTimeGrams(2, 45, "From McDonald's nutrition info", onLooks = {}, onFix = {})
        }
        rule.onNodeWithText("2 were yours.").assertIsDisplayed()
        rule.onNodeWithText("About").assertIsDisplayed()
        rule.onNodeWithTag("carb_number").assertIsDisplayed()
        rule.onNodeWithText("45").assertIsDisplayed()
        rule.onNodeWithText("From McDonald's nutrition info").assertIsDisplayed()
        rule.onNodeWithText("Longboard will not send this for you.").assertIsDisplayed()
        rule.onNodeWithTag("looks_right").assertIsDisplayed()
        rule.onNodeWithTag("fix_it").assertIsDisplayed()
    }

    @Test fun noOfficialNumberHasNoGramsField() {
        rule.setContent { OrderTimeNoOfficial(2) }
        rule.onNodeWithText("No official number").assertIsDisplayed()
        rule.onNodeWithText("No number from the official catalog.").assertIsDisplayed()
        rule.onNodeWithText("Longboard will not send this for you.").assertIsDisplayed()
        rule.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        rule.onAllNodesWithText("Looks right").assertCountEquals(0)
    }

    @Test fun fixItSwapsOfficialNamesAndDoesNotTypeGrams() {
        rule.setContent {
            OrderTimeFix(
                name = "Big Mac",
                count = 1,
                max = 2,
                menu = listOf("Big Mac", "Quarter Pounder with Cheese"),
                menuLabel = "From McDonald's menu",
                onCount = {},
                onNotMine = {},
                onSwap = {},
            )
        }
        rule.onNodeWithText("Not mine").assertIsDisplayed()
        rule.onNodeWithText("Quarter Pounder with Cheese").assertIsDisplayed()
        rule.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        rule.onAllNodesWithText("Use this").assertCountEquals(0)
    }

    private fun sampleMeal() = OrderMeal(
        id = "sample",
        chainId = "wendys",
        displayName = "Wendy's",
        packageName = "com.wendys.nutritiontool",
        orderId = "SYN-W-1",
        fingerprint = "wendys|sample",
        orderTime = Instant.parse("2026-12-03T18:23:00Z"),
        phase = OrderPhase.PENDING,
        items = listOf(OrderItem("Spicy Chicken Sandwich", 2)),
        claimed = listOf(-1),
        passedOrdered = true,
    )
}
