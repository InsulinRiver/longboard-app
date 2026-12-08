package io.insulinriver.cairn.test

import io.insulinriver.cairn.test.model.DEVICE_STALE_AFTER
import io.insulinriver.cairn.test.model.STALE_AFTER
import io.insulinriver.cairn.test.model.ageView
import io.insulinriver.cairn.test.model.formatGlucose
import io.insulinriver.cairn.test.read.EstimateMode
import io.insulinriver.cairn.test.read.ReceiptKind
import io.insulinriver.cairn.test.read.fingerprintOf
import io.insulinriver.cairn.test.read.readReceipt
import io.insulinriver.cairn.test.read.redact
import io.insulinriver.cairn.test.shadow.Assessed
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.EngineDecision
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.shadow.ShowGrams
import io.insulinriver.cairn.test.shadow.afterNotificationTap
import io.insulinriver.cairn.test.shadow.gramBreakdown
import io.insulinriver.cairn.test.shadow.shareFor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.util.TimeZone
import kotlin.random.Random

/**
 * Official rows: mcd.mcdouble 32 g, mcd.fries_large 65 g, mcd.qpc 42 g, mcd.tangy_bbq 11 g.
 */
class Round10SpecTest {
    private var previousZone: TimeZone? = null

    @Before fun pinUtc() {
        previousZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After fun restoreZone() {
        previousZone?.let { TimeZone.setDefault(it) }
    }

    private fun main(name: String, qty: Int, each: Double) = FoodLine(name, qty, "main", each * qty, "McDonald's", null)
    private fun side(name: String, qty: Int, each: Double, parent: Int? = null) = FoodLine(name, qty, "side", each * qty, "McDonald's", null, parent = parent)
    private fun ask(lines: List<FoodLine>, rule: String, main: String?, qty: Int) = Assessed(
        "ASK", "ASK", rule, "because", "q",
        EngineDecision("m", "ASK", null, 0.0, emptyList(), "", emptyList(), rule, "because", emptyList(), lines, main, qty),
        null, lines, emptyList(),
    )

    @Test fun b1SeparateFriesLines() {
        val lines = listOf(main("McDouble", 1, 32.0), side("Large Fries", 1, 65.0), side("Large Fries", 1, 65.0))
        assertNull(ShowGrams.preDoseTotal(lines, mapOf("0" to 1, "1" to 1)))
        // mcd.mcdouble 32 + mcd.fries_large 65 + the second fries answered 0.
        assertEquals(97, ShowGrams.preDoseTotal(lines, mapOf("0" to 1, "1" to 1, "2" to 0)))
    }

    @Test fun b1OnlyOneOfTwoMcDoubles() {
        val lines = listOf(main("McDouble", 1, 32.0), main("McDouble", 1, 32.0), main("QPC", 1, 42.0))
        val assessed = ask(lines, "mixed_mains", null, 0)
        val follow = shareFor(assessed, "only:McDouble")
        assertEquals("McDouble", follow.followUpName)
        val done = shareFor(assessed, "count:McDouble:1")
        // One of the two mcd.mcdouble lines, 32 g. QPC is not claimed.
        assertEquals(32, done.grams)
        assertTrue(done.lines.any { it.startsWith("McDouble 1 × 32 g") })
    }

    @Test fun b2AddonStaysOnItsParent() {
        val lines = listOf(
            main("McDouble", 1, 32.0),
            main("QPC", 1, 42.0),
            FoodLine("Tangy BBQ", 1, "addon", 11.0, "McDonald's", null, parent = 1),
        )
        val done = shareFor(ask(lines, "mixed_mains", null, 0), "only:McDouble")
        // mcd.mcdouble 32. The BBQ is parented to the QPC, which was not claimed.
        assertEquals(32, done.grams)
        assertTrue(done.lines.none { it.startsWith("Tangy BBQ") && it.contains("11") })
    }

    @Test fun b4TypedPrintedSubtotalThatIsNotTheLineSumWithholds() {
        val read = readReceipt("Pine Kettle\n1 Soup 4.00\nSubtotal 9.00\n", ReceiptKind.EMAIL, answers = mapOf("subtotal" to "9.00"))
        assertTrue(read.questions.any { it.kind == "subtotal" })
        assertNull(read.carbGrams)
        assertTrue(read.carbText.contains("Couldn't read 5.00"))
        assertEquals("Soup", read.lines.single().name)
    }

    @Test fun d4CardAndNoticeMatchAndAFailedGateIsNull() {
        val lines = listOf(main("McDouble", 1, 32.0), side("Large Fries", 1, 65.0))
        val open = ShowGrams.view(lines, mapOf("0" to 1))
        assertNull(open.total)
        val done = ShowGrams.view(lines, mapOf("0" to 1, "1" to 0))
        val card = done.lines.joinToString("\n") { gramBreakdown(it) } + "\n" + done.total
        val notice = io.insulinriver.cairn.test.shadow.openAapsNotice(done.total!!, "McDonald's", true, done.lines.joinToString("\n") { gramBreakdown(it) })
        assertTrue(notice.text.contains("McDouble 1 × 32 g"))
        assertTrue(notice.text.contains("32 g"))
        assertEquals(card.substringBefore("\n32"), notice.text.substringBefore(". 32 g").replace(", ", "\n"))
    }

    @Test fun t1TotalMeansEveryLineIsSettled() {
        val menu = listOf("McDouble" to 32.0, "Large Fries" to 65.0, "QPC" to 42.0)
        val random = Random(10)
        repeat(40) {
            val lines = List(random.nextInt(1, 4)) {
                val pick = menu[random.nextInt(menu.size)]
                val role = if (random.nextBoolean()) "main" else "side"
                FoodLine(pick.first, 1, role, pick.second, "McDonald's", null)
            }
            val answers = lines.indices.filter { random.nextBoolean() }.associate { it.toString() to random.nextInt(0, 2) }
            val total = ShowGrams.preDoseTotal(lines, answers)
            if (total != null) assertTrue(ShowGrams.settled(lines, answers))
        }
        val fixture = readReceipt("Pine Kettle\n1 Soup 4.00\nSubtotal 4.00\n", ReceiptKind.EMAIL)
        assertTrue(fixture.questions.none { it.kind == "subtotal" })
    }

    @Test fun c6FingerprintUsesTheItemsNotTheDateAlone() {
        val dated = readReceipt("West Window\nDate: 11/18/2026\n1 Soup 4.00\nSubtotal 4.00\n", ReceiptKind.EMAIL)
        assertNull(fingerprintOf(dated))
        val soup = readReceipt("West Window\nDate: 11/18/2026\nTime: 3:04 PM\n1 Soup 4.00\nSubtotal 4.00\n", ReceiptKind.EMAIL)
        val roll = readReceipt("West Window\nDate: 11/18/2026\nTime: 3:04 PM\n1 Rye roll 4.00\nSubtotal 4.00\n", ReceiptKind.EMAIL)
        assertNotEquals(fingerprintOf(soup)!!.key(), fingerprintOf(roll)!!.key())
    }

    @Test fun c9MmolGuardAndStaleWindows() {
        assertTrue(EstimateMode.SHOW_BEFORE_DOSE)
        assertEquals("6.0", formatGlucose(108.0, "mmol"))
        assertEquals("3.2", formatGlucose(3.2, "mmol"))
        assertEquals("108", formatGlucose(108.0, "mg/dl"))
        val now = Instant.parse("2026-11-21T12:00:00Z")
        assertFalse(ageView(now.minus(Duration.ofMinutes(14)), now, STALE_AFTER).stale)
        assertTrue(ageView(now.minus(Duration.ofMinutes(15)), now, STALE_AFTER).stale)
        assertFalse(ageView(now.minus(Duration.ofMinutes(9)), now, DEVICE_STALE_AFTER).stale)
        assertTrue(ageView(now.minus(Duration.ofMinutes(10)), now, DEVICE_STALE_AFTER).stale)
    }

    @Test fun redactsTheNewCardAndAuthPhrases() {
        assertFalse(redact("Card ending with 4242").contains("4242"))
        assertFalse(redact("Card ends in 1881").contains("1881"))
        assertFalse(redact("Auth Code - 123456").contains("123456"))
    }

    @Test fun namesLiveInTheStringResource() {
        val xml = listOf("src/main/res/values/strings.xml", "app/src/main/res/values/strings.xml").map { java.io.File(it) }.first { it.isFile }.readText()
        assertTrue(xml.contains("Longboard by Insulin River"))
        assertTrue(xml.contains("Longboard rides the wave."))
        assertTrue(xml.contains("Research software. Not FDA-cleared."))
        assertTrue(xml.contains("your loop does. Check every number."))
    }

    @Test fun orderClockUsesTheReceiptNotRecordedAt() {
        val receipt = io.insulinriver.cairn.test.shadow.ExampleData.receipt()
        val row = DecisionRow(
            "id", "2026-01-01T00:00:00Z", receipt.messageId, "ASK", "ASK", "multiple_of_one_main", "because",
            "Large Fries ×1. How many were yours?", null, null, "", "open",
            """{"from":"${receipt.from}","dateUtc":"${receipt.dateUtc}","body":${org.json.JSONObject.quote(receipt.body)},"proposedAt":1,"usual":""}""",
        )
        val clock = io.insulinriver.cairn.test.shadow.orderClock(row)
        assertTrue(clock!!.contains("6:23"))
        assertFalse(clock.contains("Jan"))
    }
}
