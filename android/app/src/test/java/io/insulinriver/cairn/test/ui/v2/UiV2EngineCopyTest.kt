package io.insulinriver.cairn.test.ui.v2

import io.insulinriver.cairn.test.shadow.Item
import io.insulinriver.cairn.test.shadow.Order
import io.insulinriver.cairn.test.shadow.RULES
import io.insulinriver.cairn.test.shadow.engineDecide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

class UiV2EngineCopyTest {
    @Test fun informWithUnknownUsesTheNewSentenceAndAllOfficialDoesNot() {
        assertEquals(
            "Longboard counted nothing it could not back with an official number, so it shows no total and names what it could not count.",
            RULES.getValue("inform_with_unknown"),
        )
        assertEquals(
            "Longboard shows a total only when every item is answered and has an official number.",
            RULES.getValue("all_official"),
        )
    }

    @Test fun anUncountedItemOrderIsStillInformNotAsk() {
        val decision = engineDecide(
            Order(
                messageId = "example-unknown",
                chain = "mcdonalds",
                store = "Example",
                localTime = ZonedDateTime.of(2026, 11, 20, 12, 0, 0, 0, ZoneOffset.UTC),
                timeSource = "example",
                orderNumber = "1",
                items = listOf(Item("Soup", 1)),
            ),
            emptyMap(),
            emptyMap(),
            emptyMap(),
        )
        assertEquals("INFORM", decision.decision)
        assertNotEquals("ASK", decision.decision)
        assertEquals("inform_with_unknown", decision.rule)
        assertEquals(RULES.getValue("inform_with_unknown"), decision.reason)
    }

    @Test fun skipFloorIsUnchanged() {
        val decision = engineDecide(
            Order(
                messageId = "example-empty",
                chain = "mcdonalds",
                store = "Example",
                localTime = ZonedDateTime.of(2026, 11, 20, 12, 0, 0, 0, ZoneOffset.UTC),
                timeSource = "example",
                orderNumber = "1",
                items = emptyList(),
            ),
            emptyMap(),
            emptyMap(),
            emptyMap(),
        )
        assertEquals("SKIP", decision.decision)
        assertEquals("under_skip_floor", decision.rule)
    }

    @Test fun engineAndMealFlowDoNotWriteNightscoutOrAaps() {
        val engine = mainFile("src/main/java/io/insulinriver/cairn/test/shadow/Engine.kt").readText()
        val meals = mainFile("src/main/java/io/insulinriver/cairn/test/shadow/MealFlow.kt").readText()
        listOf(engine, meals).forEach { text ->
            assertFalse(text.contains("api/v1/treatments"))
            assertFalse(text.contains("HttpURLConnection"))
            assertFalse(text.contains("sendBolus"))
            assertFalse(text.contains("Nightscout"))
        }
    }
}
