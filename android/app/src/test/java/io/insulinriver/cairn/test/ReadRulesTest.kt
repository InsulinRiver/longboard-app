package io.insulinriver.cairn.test

import io.insulinriver.cairn.test.read.CitedCarb
import io.insulinriver.cairn.test.read.CurveRequest
import io.insulinriver.cairn.test.read.ESTIMATE_LABEL
import io.insulinriver.cairn.test.read.SUBTOTAL_MISMATCH
import io.insulinriver.cairn.test.read.EstimateSession
import io.insulinriver.cairn.test.read.GlucoseLog
import io.insulinriver.cairn.test.read.LearnedBook
import io.insulinriver.cairn.test.read.LearnedMeal
import io.insulinriver.cairn.test.read.ReceiptKind
import io.insulinriver.cairn.test.read.anchorT0
import io.insulinriver.cairn.test.read.citationMatches
import io.insulinriver.cairn.test.read.confirmPrompt
import io.insulinriver.cairn.test.read.crossCheck
import io.insulinriver.cairn.test.read.fingerprintOf
import io.insulinriver.cairn.test.read.groupsOf
import io.insulinriver.cairn.test.read.judgeCurve
import io.insulinriver.cairn.test.read.lastTimeLine
import io.insulinriver.cairn.test.read.persistedReceipt
import io.insulinriver.cairn.test.read.readReceipt
import io.insulinriver.cairn.test.read.decodeEstimate
import io.insulinriver.cairn.test.read.encodeEstimate
import io.insulinriver.cairn.test.read.EstimateRecord
import io.insulinriver.cairn.test.read.officialCitations
import io.insulinriver.cairn.test.read.redact
import io.insulinriver.cairn.test.read.sha256Hex
import io.insulinriver.cairn.test.read.shownOfficial
import io.insulinriver.cairn.test.read.runCurveOffUi
import io.insulinriver.cairn.test.read.toggleGroup
import io.insulinriver.cairn.test.shadow.NO_OFFICIAL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class ReadRulesTest {
    private val zone = ZoneId.of("America/Boise")
    private val pan = "4111" + "1111" + "1111" + "1111"

    private fun cite(item: String, field: String, value: Double, unit: String, merchant: String = "Copper Spoon") = CitedCarb(
        merchant, item, field, value, unit, "Pine Kettle card", "https://pine-kettle.test/card", "2026-11-01", "a".repeat(64),
    )

    @Test fun sevenOatmealDoesNotBecome196() {
        val read = readReceipt("Pine Kettle\n7 Oatmeal 4.00\nSubtotal 4.00\n", ReceiptKind.EMAIL, listOf(cite("Oatmeal", "carbohydrate_g", 28.0, "g", "Pine Kettle")))
        assertTrue(read.questions.any { it.prompt.startsWith("How many") })
        assertNull(read.carbGrams)
        assertFalse(read.carbText.contains("196"))
        assertFalse(read.carbText.contains("28 g"))
    }

    @Test fun subtotalMismatchBlocksTheNumber() {
        val read = readReceipt("Moss Market\n1 Lentil bowl 5.00\n1 Roll 2.00\nSubtotal 9.00\n", ReceiptKind.EMAIL, listOf(cite("Lentil bowl", "carbohydrate_g", 40.0, "g", "Moss Market")))
        assertTrue(read.questions.any { it.kind == "subtotal" })
        assertNull(read.carbGrams)
    }

    @Test fun photoQtyOverOneAsksEvenWhenTheMathWorks() {
        val read = readReceipt("Blue Lantern\n2 Tea 3.00 6.00\nSubtotal 6.00\n", ReceiptKind.PHOTO)
        assertTrue(read.questions.any { it.prompt == "How many of the 2 Tea were yours?" })
        assertNull(read.carbGrams)
    }

    @Test fun noSourceUsesTheExactSentence() {
        val read = readReceipt("Copper Spoon\n1 Barley plate 8.00\nSubtotal 8.00\n", ReceiptKind.EMAIL)
        val claimed = groupsOf(read).map { it.id }.toSet()
        val picked = readReceipt("Copper Spoon\n1 Barley plate 8.00\nSubtotal 8.00\n", ReceiptKind.EMAIL, claimed = claimed)
        assertEquals(NO_OFFICIAL, picked.carbText)
        assertNull(picked.carbGrams)
        assertNull(read.carbGrams)
    }

    @Test fun citationMustBeCarbohydrateGramsForThatItem() {
        val good = cite("Barley plate", "carbohydrate_g", 22.5, "g")
        assertTrue(citationMatches(good, "Barley plate", "Copper Spoon"))
        val body = "Copper Spoon\n1 Barley plate 8.00\nSubtotal 8.00\n"
        val draft = readReceipt(body, ReceiptKind.EMAIL, listOf(good))
        val read = readReceipt(body, ReceiptKind.EMAIL, listOf(good), claimed = groupsOf(draft).map { it.id }.toSet())
        assertEquals(22.5, read.carbGrams)
        assertTrue(read.citationLine!!.contains("https://pine-kettle.test/card"))
        assertFalse(citationMatches(good.copy(field = "fiber_g"), "Barley plate", "Copper Spoon"))
        assertFalse(citationMatches(good.copy(field = "sugars_g"), "Barley plate", "Copper Spoon"))
        assertFalse(citationMatches(good.copy(field = "price"), "Barley plate", "Copper Spoon"))
        assertFalse(citationMatches(good.copy(unit = "12 oz"), "Barley plate", "Copper Spoon"))
        assertFalse(citationMatches(good.copy(field = "date", unit = "day"), "Barley plate", "Copper Spoon"))
        assertFalse(citationMatches(good.copy(item = "Other plate"), "Barley plate", "Copper Spoon"))
        assertFalse(citationMatches(good, "Barley plate", "Other Place"))
    }

    @Test fun claimedGroupUsesOnlyThatCitation() {
        val rows = listOf(
            cite("Oatmeal", "carbohydrate_g", 28.0, "g", "Pine Kettle"),
            cite("OJ", "carbohydrate_g", 12.0, "g", "Pine Kettle"),
        )
        val body = "Pine Kettle\n1 Oatmeal 4.00\n1 OJ 2.00\nSubtotal 6.00\n"
        val draft = readReceipt(body, ReceiptKind.EMAIL, rows)
        val oatmeal = groupsOf(draft).first { it.label == "Oatmeal" }.id
        val read = readReceipt(body, ReceiptKind.EMAIL, rows, claimed = setOf(oatmeal))
        assertEquals(28.0, read.carbGrams)
    }

    @Test fun unparsedPriceLineAsks() {
        val read = readReceipt("Pine Kettle\nl Soup 4.00\nSubtotal 4.00\n", ReceiptKind.EMAIL)
        assertTrue(read.questions.any { it.prompt.contains("an item? How many?") })
        assertNull(read.carbGrams)
    }

    @Test fun groupsAreMultiSelect() {
        val read = readReceipt("West Window\n1 Nettle soup 4.00\n1 Rye roll 2.00\nSubtotal 6.00\n", ReceiptKind.EMAIL)
        val groups = groupsOf(read)
        assertEquals(2, groups.size)
        val one = toggleGroup(emptySet(), groups[0].id, groups)
        val both = toggleGroup(one, "both-all", groups)
        assertEquals(groups.map { it.id }.toSet(), both)
    }

    @Test fun estimateStaysHiddenUntilTheDoseAndResets() {
        val hidden = EstimateSession()
        hidden.open("r1", setOf("soup"), 18, "table-1")
        assertFalse(hidden.visible())
        assertNull(hidden.record!!.shownAt)
        hidden.saveGrams(30, 50L, "table-1", 18)
        assertFalse(hidden.visible())
        assertEquals(30, hidden.record!!.userGrams)
        assertEquals("table-1", hidden.record!!.nutritionTableVersion)
        assertEquals("after_dose", hidden.record!!.mode)
        hidden.confirmDose(60L)
        assertTrue(hidden.visible())
        assertEquals("Longboard's estimate: 18 g. For comparison only. Don't add carbs because of this number.", hidden.visibleText())
        assertTrue(hidden.visibleText()!!.startsWith(ESTIMATE_LABEL))
        hidden.changeGroups(setOf("roll"), 18, "table-1")
        assertFalse(hidden.visible())
        hidden.open("r2", setOf("soup"), 18, "table-1")
        assertFalse(hidden.visible())
        val early = EstimateSession(showBeforeDose = true)
        early.open("r1", setOf("soup"), 18, "table-1")
        assertTrue(early.visible())
        assertEquals(ESTIMATE_LABEL, early.visibleText()!!.substringBefore(" 18"))
        assertEquals("before_dose", early.record!!.mode)
        assertNotNull(early.record!!.shownAt)
    }

    @Test fun lastTimeLineHasTheClockAndNoGlucose() {
        val at = ZonedDateTime.of(2026, 11, 14, 15, 4, 0, 0, zone)
        val line = lastTimeLine(40, at)
        assertEquals("Last time you entered 40 g (Sat Nov 14, 3:04 PM). Your own number, not a recommendation.", line)
        assertFalse(line.contains("mg"))
    }

    @Test fun duplicateFingerprintDoesNotSaveTwice() {
        val at = ZonedDateTime.of(2026, 11, 14, 15, 4, 0, 0, zone)
        val email = readReceipt("West Window\nOrder #K-18\nDate: 11/18/2026\nTime: 3:04 PM\n1 Nettle soup 4.00\nSubtotal 4.00\n", ReceiptKind.EMAIL)
        val photo = readReceipt("West Window\nOrder #K-18\nDate: 11/18/2026\nTime: 3:04 PM\n1 Nettle soup 4.00\nSubtotal 4.00\n", ReceiptKind.PHOTO)
        val book = LearnedBook()
        assertNull(book.save(LearnedMeal(fingerprintOf(email)!!.key(), 40, at, email.receiptId)))
        val again = book.save(LearnedMeal(fingerprintOf(photo)!!.key(), 55, at.plusHours(1), photo.receiptId))
        assertEquals("Already saved for this receipt: 40 g at Sat Nov 14, 3:04 PM. Check AAPS before entering anything again.", again)
        assertEquals(1, book.all().size)
    }

    @Test fun curveAnchorSkipsSaveTimeAndMarksExclusions() {
        val receipt = 1_700_000_000_000L
        val carb = receipt + 60_000L
        val bolus = receipt + 120_000L
        val request = CurveRequest(receipt, carb, bolus, listOf(carb to 120), false, false, false, false, expectedSamples = 1)
        assertEquals(carb, anchorT0(request))
        assertEquals(bolus, anchorT0(request.copy(carbTreatmentMs = null)))
        assertEquals(receipt, anchorT0(request.copy(carbTreatmentMs = null, bolusMs = null)))
        val low = judgeCurve(request.copy(readings = listOf(carb to 60), expectedSamples = 1))
        assertTrue(low.excluded.contains("low"))
        val gap = judgeCurve(request.copy(expectedSamples = 48))
        assertTrue(gap.excluded.contains("cgm-gap"))
        val highStart = judgeCurve(request.copy(readings = listOf(carb to 200), expectedSamples = 1))
        assertTrue(highStart.excluded.contains("start-range"))
        val log = GlucoseLog()
        val done = AtomicReference<io.insulinriver.cairn.test.read.CurveOutcome>()
        val latch = CountDownLatch(1)
        runCurveOffUi(request.copy(readings = emptyList()), log) {
            done.set(it)
            latch.countDown()
        }
        assertTrue(latch.await(3, TimeUnit.SECONDS))
        val boom = GlucoseLog()
        val failed = AtomicReference<io.insulinriver.cairn.test.read.CurveOutcome>()
        val latch2 = CountDownLatch(1)
        runCurveOffUi({ throw IllegalStateException("curve broke") }, boom) {
            failed.set(it)
            latch2.countDown()
        }
        assertTrue(latch2.await(3, TimeUnit.SECONDS))
        assertEquals(listOf("curve broke"), boom.entries())
        assertEquals("curve broke", failed.get().error)
    }

    @Test fun gramsAreReadBackAndChecked() {
        assertEquals("You entered 36 g. Save this?", confirmPrompt(36))
        assertEquals("Nightscout shows 40 g for this time. You typed 36 g.", crossCheck(36, 40))
        assertEquals("Nightscout also shows 36 g.", crossCheck(36, 36))
        assertNull(crossCheck(36, null))
    }

    @Test fun redactionCoversEachTrickAndKeepsTheLine() {
        val cases = listOf(
            "VISA  $pan",
            "acct 4242",
            "card  " + pan.chunked(4).joinToString("  "),
            "card  " + pan.chunked(4).joinToString("."),
            "V1SA $pan",
            "VI5A $pan",
            "VISA\n" + pan.chunked(4).joinToString("\n"),
            "MC •••• 4242",
            "credit #### 4242",
            "Server: Ada Stone",
            "Cashier: Ada Stone",
            "Cardholder: Ada Stone",
        )
        for (raw in cases) {
            val wrapped = "Little Orbit\n1 Soup 4.00\n$raw"
            val out = redact(wrapped)
            assertTrue(out.lines().count { it.isNotBlank() } >= wrapped.lines().count { it.isNotBlank() })
            assertFalse(out, out.contains("4242") || out.contains(pan) || out.contains("Ada"))
            assertFalse(out, Regex("""\d{4,}""").containsMatchIn(out.replace("4.00", "")))
            assertTrue(out.contains("Soup"))
        }
        assertEquals(redact("VISA $pan"), persistedReceipt("VISA $pan"))
    }

    @Test fun freshFixturesParse() {
        val dir = fixtureDir()
        val files = dir.listFiles { f -> f.extension == "txt" }!!.sortedBy { it.name }
        assertTrue(files.size >= 5)
        val expect = mapOf(
            "pine.email.txt" to "barley bowl",
            "lantern.email.txt" to "citrus cup",
            "copper.photo.txt" to "mint tea",
            "moss.email.txt" to "lentil bowl",
            "window.email.txt" to "nettle soup",
            "orbit.email.txt" to "comet tart",
        )
        for (file in files) {
            val kind = if (file.name.contains("photo")) ReceiptKind.PHOTO else ReceiptKind.EMAIL
            val read = readReceipt(file.readText(), kind)
            val wanted = expect.getValue(file.name)
            assertTrue(file.name, read.lines.any { it.name.lowercase().contains(wanted) } || read.questions.isNotEmpty())
            assertTrue(file.name, read.merchant?.isNotBlank() == true || read.questions.any { it.kind == "place" })
            assertFalse(file.name, read.redactedText.contains(pan))
        }
    }

    @Test fun luhnAndMasksRedactWithoutErasingPrices() {
        val prices = "1 Soup 4.00\nQty 2\n2 Tea 3.00\n"
        assertEquals(prices.trim(), redact(prices).trim())
        val amex = "3782" + "822463" + "10005"
        assertTrue(io.insulinriver.cairn.test.read.luhn(amex))
        assertFalse(redact("ticket $amex").contains(amex))
        assertFalse(redact("x4242").contains("4242"))
        assertFalse(redact("Paid x4242").contains("4242"))
        assertFalse(redact("...4242").contains("4242"))
        assertFalse(redact("Account #4242").contains("4242"))
        assertFalse(redact("APP CODE 012345").contains("012345"))
        assertTrue(redact("XXL Fries").contains("XXL Fries"))
        assertTrue(redact("**NEW** Burger").contains("**NEW** Burger"))
        assertTrue(redact("Tuxxedo").contains("Tuxxedo"))
        assertTrue(redact("EXXON").contains("EXXON"))
        assertTrue(redact("Server Special Burger").contains("Server Special Burger"))
        assertTrue(redact("x2000").contains("x2000"))
        assertTrue(redact("Name Brand Cola").contains("Name Brand Cola"))
        assertTrue(redact("Customer Favorite Burger").contains("Customer Favorite Burger"))
        assertTrue(redact("#1234 Combo").contains("#1234 Combo"))
        val priced = "Soup 4.00 " + pan
        assertFalse(redact(priced).contains(pan))
        assertTrue(redact(priced).contains("4.00"))
        assertFalse(redact("APPROVED 012345").contains("012345"))
        val below = redact("VISA\nstore\nline\nJane")
        assertFalse(below.contains("Jane"))
        assertFalse(redact("Cardmember: Jane Public").contains("Jane"))
        assertFalse(redact("Signature: Jane Public").contains("Jane"))
        val glued = pan + "99"
        assertFalse(redact(glued).contains(pan))
        val halfA2 = pan.take(8)
        val halfB2 = pan.drop(8)
        assertFalse(redact("$halfA2\n$halfB2").contains(halfA2))
        val amexMask = "XXXX XXXXXX X0005"
        assertFalse(redact(amexMask).contains("0005"))
        val ocrPan = pan.replace('0', 'O').replace('1', 'l')
        assertFalse(redact(ocrPan).contains(ocrPan.take(4)))
        assertFalse(redact("ending 4242").contains("4242"))
        assertFalse(redact("ending in 42 42").contains("42"))
        assertFalse(redact("CARD4242").contains("4242"))
        assertTrue(redact("CARD4242").contains("CARD"))
        assertFalse(redact("Paidx4242").contains("4242"))
        assertFalse(redact("APPR CODE 012345").contains("012345"))
        assertTrue(redact("APPR CODE 012345").contains("APPR"))
        assertFalse(redact("Approval #: A1B2C3").contains("A1B2C3"))
        assertTrue(redact("Approval #: A1B2C3").contains("Approval"))
        assertFalse(redact("Guest: Ada Stone").contains("Ada"))
        assertTrue(redact("Guest: Ada Stone").contains("Guest"))
        assertFalse(redact("Customer: Ada Stone").contains("Ada"))
        assertFalse(redact("Name: Ada Stone").contains("Ada"))
        assertFalse(redact("Card holder - Ada Stone").contains("Ada"))
        val above = redact("Jane Q. Public\nnote\nVISA")
        assertFalse(above.contains("Jane"))
        val cookie = "Chocolate Chip Cookie\n****\nNo Bun\nCombo Upgrade"
        val kept = redact(cookie)
        assertTrue(kept.contains("Chocolate Chip Cookie"))
        assertTrue(kept.contains("No Bun"))
        assertTrue(kept.contains("Combo Upgrade"))
        assertTrue(kept.contains("****"))
        assertFalse(redact("last 4 4242").contains("4242"))
        assertFalse(redact("MASTERCARO $pan").contains(pan))
        assertFalse(redact("AMFX $pan").contains(pan))
        val halfA = pan.take(8)
        val halfB = pan.drop(8)
        val split = redact("$halfA\nnote\n$halfB")
        assertFalse(split.contains(halfA))
        assertFalse(split.contains(halfB))
    }

    @Test fun quantityAnswerSetsTheLine() {
        val body = "From: Somewhere <a@example.test>\nl Soup 4.00\nSubtotal 4.00\n"
        val asked = readReceipt(body, ReceiptKind.EMAIL)
        val answered = readReceipt(body, ReceiptKind.EMAIL, answers = mapOf("qty-l Soup" to "1", "place" to "Pine Kettle"))
        assertEquals("Pine Kettle", answered.merchant)
        assertEquals(1, answered.lines.first { it.name == "l Soup" }.qty)
        assertTrue(answered.questions.none { it.id == "qty-l Soup" })
        assertTrue(asked.questions.any { it.prompt.contains("an item? How many?") })
    }

    @Test fun refreshStopsAfterUnauthorized() {
        io.insulinriver.cairn.test.net.NightscoutBackoff().let { }
        val backoff = io.insulinriver.cairn.test.net.NightscoutBackoff()
        var calls = 0
        val transport = io.insulinriver.cairn.test.net.NightscoutTransport { _, _ ->
            calls += 1
            io.insulinriver.cairn.test.net.GetResult(401, "")
        }
        val now = java.time.Instant.parse("2026-11-20T12:00:00Z")
        val reader = io.insulinriver.cairn.test.net.NightscoutReader(transport)
        reader.read("https://ns.example.test", "example-0123456789abcdef", now, backoff)
        assertEquals(1, calls)
        calls = 0
        reader.read("https://ns.example.test", "example-0123456789abcdef", now.plusSeconds(30), backoff)
        assertEquals(0, calls)
        assertNull(reader.readProfile("https://ns.example.test", "example-0123456789abcdef", backoff, now.plusSeconds(30).toEpochMilli()))
        assertEquals(0, calls)
        val fresh = io.insulinriver.cairn.test.net.NightscoutBackoff()
        assertNull(reader.readProfile("https://ns.example.test", "example-0123456789abcdef", fresh, now.toEpochMilli()))
        assertEquals(1, calls)
        assertNull(reader.readProfile("https://ns.example.test", "example-0123456789abcdef", fresh, now.plusSeconds(30).toEpochMilli()))
        assertEquals(1, calls)
        assertTrue(io.insulinriver.cairn.test.net.isAllowedNightscoutPath(io.insulinriver.cairn.test.net.writeCheckPath("api:treatments:create")))
        assertFalse(io.insulinriver.cairn.test.net.isAllowedNightscoutPath("/api/v2/authorization/debug/check/api:evil:create"))
    }

    @Test fun countQuestionMatchesTheButtons() {
        val whenAt = ZonedDateTime.of(2026, 11, 18, 18, 23, 0, 0, zone)
        val order = io.insulinriver.cairn.test.shadow.Order(
            "1", "other", "Pine Kettle", whenAt,
            timeSource = "receipt", orderNumber = "9",
            items = listOf(io.insulinriver.cairn.test.shadow.Item("Spicy Chicken Sandwich", 2, priceCents = 500)),
        )
        val text = io.insulinriver.cairn.test.shadow.questionBlock(order, "email", "Spicy Chicken Sandwich")
        assertTrue(text.contains("2 Spicy Chicken Sandwich"))
        assertTrue(text.contains("How many of the Spicy Chicken Sandwich were yours?"))
        val notice = io.insulinriver.cairn.test.shadow.mealNotice("Cairn", "q", "Lunch", order, "email", "Spicy Chicken Sandwich")
        assertTrue(notice.text.contains("How many of the Spicy Chicken Sandwich were yours?"))
        assertFalse(notice.text.contains("Was the Spicy Chicken Sandwich yours?"))
        assertTrue(notice.text.contains("Pine Kettle"))
        assertTrue(notice.text.contains("2 Spicy Chicken Sandwich"))
    }

    @Test fun subtotalTextDoesNotClearAndTaxIsNotAnItem() {
        val body = "Pine Kettle\n1 Soup 4.00\nTax 0.20\nSubtotal 9.00\n"
        val asked = readReceipt(body, ReceiptKind.EMAIL)
        assertTrue(asked.questions.any { it.kind == "subtotal" })
        assertTrue(asked.questions.none { it.prompt.contains("Tax") })
        val stuck = readReceipt(body, ReceiptKind.EMAIL, answers = mapOf("subtotal" to "?"))
        assertTrue(stuck.questions.any { it.kind == "subtotal" })
        assertTrue(asked.questions.first { it.kind == "subtotal" }.prompt.contains("the subtotal printed on your receipt"))
        val named = readReceipt(body, ReceiptKind.EMAIL, answers = mapOf("subtotal" to "the soup"))
        assertTrue(named.questions.any { it.kind == "subtotal" })
        val still = readReceipt(body, ReceiptKind.EMAIL, answers = mapOf("subtotal" to "4.00"))
        assertTrue(still.questions.any { it.kind == "subtotal" })
        assertEquals(SUBTOTAL_MISMATCH, still.carbText)
        val cleared = readReceipt(body, ReceiptKind.EMAIL, answers = mapOf("subtotal" to "9.00"))
        assertTrue(cleared.questions.any { it.kind == "subtotal" })
        assertTrue(cleared.carbText.contains("Couldn't read"))
        assertEquals(listOf("Soup"), cleared.lines.map { it.name })
        val matched = readReceipt("Pine Kettle\n1 Soup 4.00\nSubtotal 4.00\n", ReceiptKind.EMAIL)
        assertTrue(matched.questions.none { it.kind == "subtotal" })
        val foods = readReceipt(
            "Pine Kettle\n1 Cashew Chicken 5.00\n1 Balance Bowl 6.00\n1 Credit Crunch Muffin 3.00\nSales Tax 0.40\nTip 1.00\nChange 0.00\nCash 20.00\nCard 14.40\nBalance Due 0.00\nGrand Total 14.40\nSubtotal 14.00\n",
            ReceiptKind.EMAIL,
        )
        assertTrue(foods.lines.any { it.name == "Cashew Chicken" })
        assertTrue(foods.lines.any { it.name == "Balance Bowl" })
        assertTrue(foods.lines.any { it.name == "Credit Crunch Muffin" })
        assertTrue(foods.questions.none { it.prompt.contains("Tax") || it.prompt.contains("Total") || it.prompt.contains("Tip") || it.prompt.contains("Card") })
        val dateOnly = readReceipt("West Window\nDate: 11/18/2026\n1 Soup 4.00\nSubtotal 4.00\n", ReceiptKind.EMAIL)
        assertNull(fingerprintOf(dateOnly))
        val full = readReceipt("West Window\nOrder #K-18\nDate: 11/18/2026\nTime: 3:04 PM\n1 Soup 4.00\nSubtotal 4.00\n", ReceiptKind.EMAIL)
        val at = ZonedDateTime.of(2026, 11, 18, 15, 4, 0, 0, zone)
        val priorMeal = LearnedMeal(fingerprintOf(full)!!.key(), 40, at, "old", "soup", "West Window")
        val clash = io.insulinriver.cairn.test.read.saveLearned(full, listOf(priorMeal), 55, "soup", at.plusHours(1))
        assertFalse(clash.writeEstimate)
        assertEquals("Already saved for this receipt: 40 g at Wed Nov 18, 3:04 PM. Check AAPS before entering anything again.", clash.note)
        val open = io.insulinriver.cairn.test.read.saveLearned(dateOnly, emptyList(), 12, "soup", at)
        assertTrue(open.writeEstimate)
        assertEquals("Saved: 12 g at 3:04 PM", open.note)
        val item = readReceipt("Pine Kettle\nl Soup 4.00\nSubtotal 4.00\n", ReceiptKind.EMAIL, answers = mapOf("qty-l Soup" to "Not an item", "place" to "Pine Kettle"))
        assertTrue(item.lines.none { it.name == "l Soup" })
        assertTrue(item.questions.none { it.id == "qty-l Soup" })
        val timed = readReceipt("West Window\nPrinted: 3:04 PM\n1 Soup 4.00\nSubtotal 4.00\n", ReceiptKind.EMAIL)
        assertNull(fingerprintOf(timed))
        val dated = readReceipt("West Window\nDate: 11/18/2026\nTime: 3:04 PM\n1 Soup 4.00\nSubtotal 4.00\n", ReceiptKind.EMAIL)
        assertNotNull(fingerprintOf(dated))
        val prior = LearnedMeal("k", 40, ZonedDateTime.of(2026, 11, 14, 15, 4, 0, 0, zone), "old", "soup", "West Window")
        assertNull(io.insulinriver.cairn.test.read.earlierMeal(listOf(prior), "West Window", "", "new"))
        assertNull(io.insulinriver.cairn.test.read.earlierMeal(listOf(prior), "Other", "soup", "new"))
        assertEquals(prior, io.insulinriver.cairn.test.read.earlierMeal(listOf(prior), "West Window", "soup", "new"))
    }

    @Test fun officialGramsStaySeparateFromTheEstimate() {
        val cited = io.insulinriver.cairn.test.shadow.OfficialFood(
            "mcd.mcdouble", 32.0, "McDonald's display", "mcd_mcdouble",
            "https://www.mcdonalds.com/us/en-us/product/mcdouble.html", "2026-10-26",
        )
        val rows = officialCitations(
            mapOf("mcd.mcdouble" to cited),
            mapOf(("mcdonalds" to "McDouble") to io.insulinriver.cairn.test.shadow.ItemMapRow("mcd.mcdouble", "main")),
        )
        assertEquals(sha256Hex("https://www.mcdonalds.com/us/en-us/product/mcdouble.html|mcd.mcdouble"), rows.single().sha256)
        val open = readReceipt("McDonald's\n1 McDouble 4.00\nl Side 2.00\nSubtotal 6.00\n", ReceiptKind.EMAIL, rows)
        val pending = shownOfficial(open.lines, open.merchant, rows, unresolved = true)
        assertTrue(pending.lines.any { it.contains("not final") })
        assertNull(pending.totalText)
        val partial = shownOfficial(open.lines, open.merchant, rows, unresolved = false)
        assertTrue(partial.lines.any { it == "McDouble: 1 x 32 g" })
        assertTrue(partial.lines.any { it.contains("I don't know") })
        assertNull(partial.totalText)
        assertEquals("1 item(s) have no official number. Count those yourself.", partial.note)
        val upgraded = readReceipt("McDonald's\n1 McDouble 4.00\nCombo Upgrade\nSubtotal 4.00\n", ReceiptKind.EMAIL, rows)
        val mods = shownOfficial(upgraded.lines, upgraded.merchant, rows, unresolved = false)
        assertTrue(mods.lines.any { it.contains("Combo Upgrade: uncounted") })
        assertNull(mods.totalText)
        val email = io.insulinriver.cairn.test.shadow.lineText(
            io.insulinriver.cairn.test.shadow.FoodLine("McDouble", 2, "main", 64.0, "McDonald's", null),
            final = true,
        )
        assertEquals("McDouble: 2 x 32 g · McDonald's", email)
        assertTrue(redact("1 Burrito").contains("1 Burrito"))
        for (kept in listOf("Amex", "Total Due", "Approach Burger Co", "APPROVED THANK YOU", "Customer-Fav", "Whole Milk", "ADD BACON", "EXTRA CHEESE", "Grilled Cheese")) {
            assertTrue(kept, redact(kept).contains(kept))
        }
        val foods = readReceipt(
            "Pine Kettle\n1 Signature Hot Chocolate 3.00\n1 MC Chicken 4.00\n1 Wild Card Burger 5.00\n1 Prepaid Meal Deal 6.00\n1 Card Shark Sundae 2.00\nSubtotal 20.00\n",
            ReceiptKind.EMAIL,
        )
        assertTrue(foods.lines.any { it.name == "Signature Hot Chocolate" })
        assertTrue(foods.lines.any { it.name == "MC Chicken" })
        assertTrue(foods.lines.any { it.name == "Wild Card Burger" })
        assertTrue(foods.lines.any { it.name == "Prepaid Meal Deal" })
        assertTrue(foods.lines.any { it.name == "Card Shark Sundae" })
        val unknownPlace = readReceipt("[redacted]\n1 Soup 4.00\nSubtotal 4.00\n", ReceiptKind.EMAIL)
        assertTrue(unknownPlace.merchant == null || unknownPlace.merchant != "[redacted]")
        assertTrue(unknownPlace.questions.any { it.kind == "place" })
        val named = readReceipt("Pine Kettle\n[redacted] Burrito\nSubtotal 0.00\n", ReceiptKind.EMAIL)
        assertTrue(named.questions.any { it.prompt.contains("Burrito") })
        val blanked = readReceipt("Pine Kettle\n[redacted]\n1 Soup 4.00\nSubtotal 4.00\n", ReceiptKind.EMAIL)
        assertTrue(blanked.questions.none { it.prompt.contains("[redacted]") })
        val citedRead = readReceipt("McDonald's\n1 McDouble 4.00\nSubtotal 4.00\n", ReceiptKind.EMAIL, rows, claimed = groupsOf(readReceipt("McDonald's\n1 McDouble 4.00\nSubtotal 4.00\n", ReceiptKind.EMAIL, rows)).map { it.id }.toSet())
        val persisted = encodeEstimate(EstimateRecord("r", "mcdouble", citedRead.carbGrams?.let { kotlin.math.round(it).toInt() }, "bundled", null, 30, 5L, "after_dose", true))
        val back = decodeEstimate(persisted)
        assertEquals(32, back!!.estimate)
        assertEquals(true, back.shownPreDose)
        val bare = readReceipt("Shop\n1 Soup 4.00\nSubtotal 4.00\n", ReceiptKind.EMAIL)
        val emptyEstimate = encodeEstimate(EstimateRecord("r", "soup", bare.carbGrams?.let { kotlin.math.round(it).toInt() }, "bundled", null, 30, 5L, "after_dose", false))
        assertNull(decodeEstimate(emptyEstimate)!!.estimate)
    }

    @Test fun modifiersUnderASeparatorStayOnPhotoAndEmail() {
        val body = "Pine Kettle\n1 Burger 5.00\nNo Bun\nCombo Upgrade\n****\nChocolate Chip Cookie\nSubtotal 5.00\n"
        for (kind in listOf(ReceiptKind.EMAIL, ReceiptKind.PHOTO)) {
            val read = readReceipt(body, kind)
            val mods = read.lines.flatMap { it.modifiers }
            assertTrue(kind.name, mods.any { it.contains("No Bun") })
            assertTrue(kind.name, mods.any { it.contains("Combo Upgrade") })
        }
        val stored = io.insulinriver.cairn.test.store.ShadowBook.detailJson(
            io.insulinriver.cairn.test.shadow.Receipt("m1", "Cafe <a@example.test>", "2026-11-18T18:00:00Z", body),
            java.time.Instant.parse("2026-11-18T18:00:00Z"),
            null,
        )
        assertTrue(stored.contains("No Bun"))
        assertTrue(stored.contains("Combo Upgrade"))
        assertTrue(stored.contains("Chocolate Chip Cookie"))
    }

    @Test fun paymentLinesAreNotItemQuestions() {
        val body = "Pine Kettle\n1 Cashew Chicken 5.00\n1 Balance Bowl 6.00\n1 Credit Crunch Muffin 3.00\nVISA ****\nAmex\nSales Tax 8.25%\nTotal Due\nDelivery Fee 1.00\nService Fee 1.00\nVISA total 14.00\nSubtotal 14.00\n"
        val read = readReceipt(body, ReceiptKind.EMAIL)
        assertTrue(read.lines.any { it.name == "Cashew Chicken" })
        assertTrue(read.lines.any { it.name == "Balance Bowl" })
        assertTrue(read.lines.any { it.name == "Credit Crunch Muffin" })
        assertTrue(read.lines.none { it.name.contains("VISA") || it.name.contains("Fee") || it.name.contains("Amex") || it.name.contains("Tax") })
        assertTrue(read.questions.none { it.prompt.contains("VISA") || it.prompt.contains("Amex") || it.prompt.contains("Tax") || it.prompt.contains("Fee") || it.prompt.contains("Total") })
    }

    @Test fun aLongNumberDoesNotCrashAndAHiddenPriceIsAsked() {
        val read = readReceipt("Shop\n012345678905 Milk 1.00\n20855512121 Soup 4.00\nSubtotal 5.00\n", ReceiptKind.EMAIL)
        assertTrue(read.questions.isNotEmpty() || read.lines.isNotEmpty())
        val hidden = readReceipt("Shop\n[redacted] 4.00\nSubtotal 4.00\n", ReceiptKind.EMAIL)
        assertTrue(hidden.questions.any { it.prompt.contains("4.00") })
    }

    @Test fun aBadSavedMealIsSkipped() {
        val good = LearnedMeal("k", 10, ZonedDateTime.of(2026, 11, 18, 15, 4, 0, 0, zone), "id")
        val text = io.insulinriver.cairn.test.read.encodeMeals(listOf(good)) + "\nbad\tnope\tnot-a-date\tx\n"
        val decoded = io.insulinriver.cairn.test.read.decodeMeals(text)
        assertEquals(1, decoded.size)
        assertEquals(10, decoded[0].grams)
    }

    @Test fun theCitedNumberStaysHiddenUntilTheDose() {
        val session = EstimateSession()
        session.open("r", setOf("a"), 32, "bundled")
        assertNull(session.visibleText())
        session.saveGrams(30, 1L, "bundled", 32)
        assertNull(session.visibleText())
        session.confirmDose(2L)
        assertTrue(session.visibleText()!!.contains("32"))
    }

    @Test fun oldAskIsRebuiltOrUnreadable() {
        val row = io.insulinriver.cairn.test.shadow.DecisionRow(
            "old", "2026-11-18T18:00:00Z", "old", "ASK", "ASK", "error_fixed_ask", "Asked.",
            "Was all of this yours?", null, null, "", "open",
            """{"from":"Pine Kettle","dateUtc":"2026-11-18T18:00:00Z","body":"not a receipt","proposedAt":1,"usual":""}""",
        )
        val title = io.insulinriver.cairn.test.shadow.cardTitle(row)
        assertFalse(title.contains("all of this"))
        assertEquals(io.insulinriver.cairn.test.shadow.UNREADABLE, title)
    }

    private fun fixtureDir(): File {
        var dir: File? = File("").absoluteFile
        for (step in 0 until 8) {
            val here = dir ?: break
            val found = File(here, "tests/fixtures/stage0-receipts")
            if (found.isDirectory) return found
            dir = here.parentFile
        }
        error("fixtures missing")
    }
}
