package io.insulinriver.cairn.test

import io.insulinriver.cairn.test.read.ReceiptKind
import io.insulinriver.cairn.test.read.readReceipt
import io.insulinriver.cairn.test.read.redact
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.shadow.ShowGrams
import io.insulinriver.cairn.test.shadow.openAapsNotice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exact grams from the bundled McDonald's table. McDouble 32, Large Fries 65, Tangy BBQ 11. */
class ReceiptRoundTest {
    private val source = "McDonald's"

    private fun main(name: String, qty: Int, each: Double) =
        FoodLine(name, qty, "main", each * qty, source, null)

    private fun side(name: String, qty: Int, each: Double) =
        FoodLine(name, qty, "side", each * qty, source, null)

    private fun addon(name: String, qty: Int, each: Double) =
        FoodLine(name, qty, "addon", each * qty, source, null)

    @Test fun x1OneMcDoubleLeavesFriesUnconfirmed() {
        val lines = listOf(main("McDouble", 2, 32.0), side("Large French Fries", 2, 65.0))
        val view = ShowGrams.view(lines, mapOf("0" to 1))
        assertEquals(32, view.lines.first { it.name == "McDouble" }.grams)
        assertNull(view.total)
        assertNull(ShowGrams.preDoseTotal(lines, mapOf("0" to 1)))
    }

    @Test fun x12TwoMcDoublesAre64UntilFriesAreAnswered() {
        val lines = listOf(main("McDouble", 2, 32.0), side("Large French Fries", 2, 65.0))
        assertEquals(64, ShowGrams.view(lines, mapOf("0" to 2)).lines.first().grams)
        assertNull(ShowGrams.preDoseTotal(lines, mapOf("0" to 2)))
        assertEquals(64, ShowGrams.preDoseTotal(lines, mapOf("0" to 2, "1" to 0)))
    }

    @Test fun x3KeepsTheAddonOnTheClaimedMain() {
        val lines = listOf(main("McDouble", 1, 32.0), addon("Tangy BBQ Dipping Sauce", 1, 11.0).copy(parent = 0))
        assertEquals(43, ShowGrams.preDoseTotal(lines, mapOf("0" to 1)))
    }

    @Test fun x4OnlyMcDoubleDoesNotClaimFries() {
        val lines = listOf(main("McDouble", 1, 32.0), side("Large French Fries", 1, 65.0))
        val only = ShowGrams.view(lines, mapOf("0" to 1))
        assertEquals(32, only.lines.first { it.name == "McDouble" }.grams)
        assertTrue(only.lines.none { it.name == "Large French Fries" })
        assertNull(only.total)
    }

    @Test fun p5CapsFiveOfTwo() {
        val lines = listOf(main("McDouble", 2, 32.0))
        assertEquals(64, ShowGrams.preDoseTotal(lines, mapOf("0" to 5)))
    }

    @Test fun f6PrintedSubtotalDoesNotClearOnTheItemSum() {
        val body = "Pine Kettle\n1 Soup 4.00\nSubtotal 9.00\n"
        val asked = readReceipt(body, ReceiptKind.EMAIL)
        assertTrue(asked.questions.first { it.kind == "subtotal" }.prompt.contains("the subtotal printed on your receipt"))
        val typed = readReceipt(body, ReceiptKind.EMAIL, answers = mapOf("subtotal" to "4.00"))
        assertTrue(typed.questions.any { it.kind == "subtotal" })
        val printed = readReceipt(body, ReceiptKind.EMAIL, answers = mapOf("subtotal" to "9.00"))
        assertTrue(printed.questions.any { it.kind == "subtotal" })
        assertNull(printed.carbGrams)
        assertTrue(printed.carbText.contains("Couldn't read"))
        assertEquals(listOf("Soup"), printed.lines.map { it.name })
    }

    @Test fun cardTailsAndAuthCodesAreRedactedAndNotItems() {
        val card = redact("Card ends with 4242")
        assertFalse(card.contains("4242"))
        val auth = redact("AUTH CODE A1B2C3")
        assertFalse(auth.contains("A1B2C3"))
        val hash = redact("Auth#AB12CD")
        assertFalse(hash.contains("AB12CD"))
        val read = readReceipt("Pine Kettle\n1 Soup 4.00\nAmex\nTotal Due\nVISA ****\nSubtotal 4.00\n", ReceiptKind.EMAIL)
        assertEquals("Pine Kettle", read.merchant)
        assertTrue(read.lines.none { it.name.equals("Amex", true) || it.name.contains("Total Due", true) || it.name.contains("VISA", true) })
    }

    @Test fun noEstimateReachesTheCardOrNoticeBeforeTheDose() {
        val notice = openAapsNotice(32, "McDonald's", showTotal = true)
        assertFalse(notice.text.contains("Longboard's estimate"))
        assertFalse(notice.text.contains("Tap to confirm"))
        val hidden = ShowGrams.preDoseTotal(listOf(main("McDouble", 1, 32.0), side("Large French Fries", 1, 65.0)), mapOf("0" to 1))
        assertNull(hidden)
    }
}
