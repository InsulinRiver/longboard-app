package io.insulinriver.cairn.test

import io.insulinriver.cairn.test.shadow.AfterTap
import io.insulinriver.cairn.test.shadow.Assessed
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.EngineDecision
import io.insulinriver.cairn.test.shadow.ExampleData
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.shadow.ShowGrams
import io.insulinriver.cairn.test.shadow.afterNotificationTap
import io.insulinriver.cairn.test.shadow.choicesFor
import io.insulinriver.cairn.test.shadow.mealAnswers
import io.insulinriver.cairn.test.shadow.onTap
import io.insulinriver.cairn.test.shadow.shareFor
import io.insulinriver.cairn.test.ui.theme.glucoseLineColor
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Grams below are read from nutrition.json. McDouble is 32, Large Fries is 65. */
class SideConfirmTest {
    private val mcdouble = official("mcd.mcdouble")
    private val largeFries = official("mcd.fries_large")
    private val source = "McDonald's"

    @Test fun x12AnswersZeroFriesThroughTheQuestion() {
        val lines = listOf(main("McDouble", 2, mcdouble), side("Large Fries", 2, largeFries))
        val first = shareFor(ask(lines, "multiple_of_one_main", "McDouble", 2), "2")
        assertEquals("Large Fries ×2. How many were yours?", first.askText)
        val row = DecisionRow("id", "2026-11-20T19:14:00Z", "id", "ASK", "ASK", "multiple_of_one_main", "because", first.askText!!, null, null, "", "open", "")
        assertEquals(listOf("0", "1", "2"), choicesFor(row, null).map { it.first })
        val done = shareFor(ask(lines, "multiple_of_one_main", "McDouble", 2), "count:1:0", first.savedAnswers)
        val total = ShowGrams.preDoseTotal(lines, done.savedAnswers)
        assertEquals((mcdouble * 2).toInt(), total)
    }

    @Test fun friesOneAndTwoAddTheOfficialLargeFries() {
        val lines = listOf(main("McDouble", 2, mcdouble), side("Large Fries", 2, largeFries))
        val one = mapOf("0" to 2, "1" to 1)
        val two = mapOf("0" to 2, "1" to 2)
        assertEquals((mcdouble * 2 + largeFries).toInt(), ShowGrams.preDoseTotal(lines, one))
        assertEquals((mcdouble * 2 + largeFries * 2).toInt(), ShowGrams.preDoseTotal(lines, two))
    }

    @Test fun unansweredFriesWithholdTheTotal() {
        val lines = listOf(main("McDouble", 2, mcdouble), side("Large Fries", 2, largeFries))
        assertNull(ShowGrams.preDoseTotal(lines, mapOf("0" to 1)))
    }

    @Test fun aPriceOnlyLineOrAnUnreadLineWithholdsTheTotal() {
        val priced = listOf(main("McDouble", 1, mcdouble), FoodLine("4.00", 1, "", null, null, null))
        assertNull(ShowGrams.preDoseTotal(priced, mapOf("0" to 1, "1" to 1)))
        val unread = listOf(main("McDouble", 1, mcdouble), FoodLine("Example Side", 1, "", null, null, "unknown_not_counted"))
        assertNull(ShowGrams.preDoseTotal(unread, mapOf("0" to 1)))
    }

    @Test fun anAmbiguousDrinkWithholdsTheTotal() {
        val drink = FoodLine("Coke", 1, "drink", null, null, null)
        val lines = listOf(main("McDouble", 1, mcdouble), drink)
        val asked = shareFor(ask(lines, "multiple_of_one_main", "McDouble", 1), "1")
        assertTrue(asked.askText!!.contains("No official carbs for this drink"))
        assertNull(ShowGrams.preDoseTotal(lines, mapOf("0" to 1, "1" to 1)))
    }

    @Test fun allMineAgreesOnTheCardAndTheNotice() {
        val lines = listOf(main("McDouble", 2, mcdouble), side("Large Fries", 2, largeFries))
        val assessed = ExampleData.assessed().copy(
            rule = "multiple_of_one_main",
            lines = lines,
            engine = ExampleData.assessed().engine?.copy(mainName = "McDouble", mainQty = 2, lines = lines),
        )
        val yes = shareFor(assessed, "yes")
        val all = shareFor(assessed, "all")
        assertEquals(mealAnswers(row("yes"), lines), mealAnswers(row("all"), lines))
        assertEquals(yes.savedAnswers.filterKeys { it.toIntOrNull() != null }, all.savedAnswers.filterKeys { it.toIntOrNull() != null })
        assertNull(ShowGrams.preDoseTotal(lines, mealAnswers(row("all"), lines)))
        val done = onTap(assessed, "count:1:0", "example-1", ExampleData.proposedAt, ExampleData.proposedAt, "tap-side", ExampleData.DEVICE, ExampleData.DEVICE, emptySet(), emptySet(), all.savedAnswers)
        val stored = row(done.lineAnswers)
        val card = ShowGrams.preDoseTotal(lines, mealAnswers(stored, lines))
        val ask = afterNotificationTap(done, true) as AfterTap.Ask
        val shown = Regex("""(\d+) g ·""").find(ask.notice.text)?.groupValues?.get(1)?.toInt()
        assertEquals((mcdouble * 2).toInt(), card)
        assertEquals(card, shown)
    }

    private fun row(answer: String) = DecisionRow("id", "2026-11-20T19:14:00Z", "id", "ASK", "ASK", "multiple_of_one_main", "because", "Which of these were yours?", answer, null, source, "allowed", "")

    @Test fun darkHighsAndLowsUseDifferentColors() {
        assertFalse(glucoseLineColor(60.0, onDark = true) == glucoseLineColor(300.0, onDark = true))
    }

    private fun main(name: String, qty: Int, each: Double) = FoodLine(name, qty, "main", each * qty, source, null)
    private fun side(name: String, qty: Int, each: Double) = FoodLine(name, qty, "side", each * qty, source, null)

    private fun ask(lines: List<FoodLine>, rule: String, main: String, qty: Int) = Assessed(
        "ASK", "ASK", rule, "because", "q",
        EngineDecision("m", "ASK", null, 0.0, emptyList(), "", emptyList(), rule, "because", emptyList(), lines, main, qty),
        null, lines, emptyList(),
    )

    private fun official(key: String): Double {
        val file = listOf("src/main/assets/nutrition/nutrition.json", "app/src/main/assets/nutrition/nutrition.json")
            .map { File(it) }.first { it.isFile }
        val rows = JSONArray(file.readText())
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            if (row.getString("key") == key) return row.getDouble("carbs_g")
        }
        error("missing $key")
    }
}
