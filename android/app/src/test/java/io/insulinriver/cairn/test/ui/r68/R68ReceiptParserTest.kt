package io.insulinriver.cairn.test.ui.r68

import io.insulinriver.cairn.test.shadow.CatalogKey1
import io.insulinriver.cairn.test.shadow.ChildVerb
import io.insulinriver.cairn.test.shadow.Key1Answer
import io.insulinriver.cairn.test.shadow.Key1Status
import io.insulinriver.cairn.test.shadow.MatchCandidate
import io.insulinriver.cairn.test.shadow.NormalizedLine
import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.shadow.UnavailableKey1
import io.insulinriver.cairn.test.shadow.addsUp
import io.insulinriver.cairn.test.shadow.cardNotice
import io.insulinriver.cairn.test.shadow.cardTitle
import io.insulinriver.cairn.test.shadow.childVerb
import io.insulinriver.cairn.test.shadow.htmlItemRows
import io.insulinriver.cairn.test.shadow.installAbbrevCsv
import io.insulinriver.cairn.test.shadow.interpretReceipt
import io.insulinriver.cairn.test.shadow.isChildLine
import io.insulinriver.cairn.test.shadow.loadBundledCatalog
import io.insulinriver.cairn.test.shadow.parse
import io.insulinriver.cairn.test.shadow.retrieveCandidates
import io.insulinriver.cairn.test.store.ShadowBook
import io.insulinriver.cairn.test.ui.r28.BK_TOTAL_TRAILING
import io.insulinriver.cairn.test.ui.r28.CFA_MEAL_CHILDREN
import io.insulinriver.cairn.test.ui.r28.CFA_MEAL_DISCOUNT
import io.insulinriver.cairn.test.ui.r28.FROM_BURGER_KING
import io.insulinriver.cairn.test.ui.r28.FROM_CHICK_FIL_A
import io.insulinriver.cairn.test.ui.r28.FROM_MCDONALDS
import io.insulinriver.cairn.test.ui.r28.FROM_OTHER
import io.insulinriver.cairn.test.ui.r28.FROM_SONIC
import io.insulinriver.cairn.test.ui.r28.FROM_STARBUCKS
import io.insulinriver.cairn.test.ui.r28.GENERIC_INLINE
import io.insulinriver.cairn.test.ui.r28.MCD_TAXBLOCK
import io.insulinriver.cairn.test.ui.r28.SONIC_DISCOUNT
import io.insulinriver.cairn.test.ui.r28.STARBUCKS_EMPTY_DISCOUNTS
import io.insulinriver.cairn.test.ui.r28.r28Receipt
import io.insulinriver.cairn.test.ui.theme.LongboardNotificationLook
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Build 68. Carb numbers are read from catalog.json. None are written in this file.
 */
class R68ReceiptParserTest {
    @Test fun syntheticExampleReceiptParsesChildrenAndDoesNotInventWendyCarbs() {
        installAbbrev()
        val catalog = loadBundledCatalog()
        assertNotNull(catalog)
        val body = fixture("scrubbed.txt")
        val html = fixture("synthetic-html.html")
        val expected = JSONObject(fixture("expected.json")).getJSONObject("parse")
        val receipt = Receipt(
            "example-2099-04-01",
            "\"Example Cafe\" <orders@wendys.example>",
            "2099-04-01T19:00:00Z",
            body,
            html,
        )
        val order = parse(receipt)
        assertEquals(expected.getInt("itemCount"), order.items.size)
        assertEquals(expected.getInt("discountCents"), order.discountCents)
        assertEquals(expected.getInt("subtotalCents"), order.subtotalCents)
        assertEquals(expected.getInt("taxCents"), order.taxCents)
        assertEquals(expected.getInt("totalCents"), order.totalCents)
        assertTrue(addsUp(order))
        val wanted = expected.getJSONArray("items")
        assertEquals(wanted.length(), order.items.size)
        for (index in 0 until wanted.length()) {
            val row = wanted.getJSONObject(index)
            val item = order.items[index]
            assertEquals(row.getString("name"), item.name)
            assertEquals(row.getInt("qty"), item.qty)
            assertEquals(row.getInt("priceCents"), item.priceCents)
            val mods = row.getJSONArray("modifiers")
            assertEquals(mods.length(), item.modifiers.size)
            for (mod in 0 until mods.length()) {
                assertEquals(mods.getString(mod), item.modifiers[mod].text)
                assertFalse(order.items.any { it.name == mods.getString(mod) })
            }
        }
        assertTrue(catalog!!.rows.none { it.chainId == "wendys" })
        val closed = interpretReceipt(receipt, emptyMap(), emptyMap(), emptyMap(), catalog = catalog, key1 = UnavailableKey1)
        assertEquals(2, closed.order?.items?.size)
        assertEquals(1, closed.order?.items?.get(0)?.modifiers?.size)
        assertTrue(closed.lines.filter { it.parent == null }.all { it.carbsG == null })
        val notice = cardNotice(cardTitle(ShadowBook.decisionRow(receipt, closed, java.time.Instant.parse(receipt.dateUtc), null)), null, closed)
        val posted = LongboardNotificationLook.text(notice.text)
        assertTrue(posted.contains("1 Example Patty"))
        assertTrue(posted.contains("1 Sample Side"))
        assertFalse(posted.contains("No sauce"))
        val notifier = repoFile("src/main/java/io/insulinriver/cairn/test/notify/MealNotifier.kt").readText()
        val page = repoFile("src/main/java/io/insulinriver/cairn/test/ui/PastReceiptsPage.kt").readText()
        assertTrue(notifier.contains("LongboardNotificationLook.text(notice.text)"))
        assertTrue(page.contains("LongboardNotificationLook.text(notice.text)"))
    }

    @Test fun syntheticHtmlMarksLaterRowsAsChildren() {
        val rows = htmlItemRows(fixture("synthetic-html.html"))
        val patty = rows.filter { it.text.startsWith("Example") || it.text.startsWith("No ") }.take(2)
        assertEquals(1, patty[0].rowInGroup)
        assertEquals(20, patty[0].fontPx)
        assertTrue(patty.drop(1).all { it.rowInGroup >= 2 && it.fontPx == 16 && it.priceCents == 0 })
        assertTrue(isChildLine("No sauce", 0, 0, patty[1].rowInGroup))
        assertFalse(isChildLine("Example Patty", patty[0].priceCents, 0, patty[0].rowInGroup))
    }

    @Test fun childLineTable() {
        val verbs = listOf(
            "no mayo", "without onion", "hold the pickles", "remove cheese",
            "add bacon", "extra sauce", "sub cheddar", "substitute cheddar",
            "light ranch", "lite ranch", "plain", "only ketchup",
            "side of ranch", "on the side", "w/ cheese",
        )
        verbs.forEach { assertTrue(it, isChildLine(it, 199, 0, 1)) }
        assertEquals(ChildVerb.REMOVE, childVerb("No tomato"))
        assertEquals(ChildVerb.ADD, childVerb("Add bcn 3pc"))
        assertTrue(isChildLine("Cookie", 0, 0, 1))
        assertTrue(isChildLine("Ranch", 50, 4, 1))
        assertTrue(isChildLine("Ranch", 50, 0, 2))
        assertFalse(isChildLine("Notable chicken sandwich", 599, 0, 1))
        assertFalse(isChildLine("Chicken with no pickle", 599, 0, 1))
        assertFalse(isChildLine("Spcy chk", 629, 0, 1))
    }

    @Test fun abbreviationsResolveFromTheCatalogOrStayUnresolved() {
        installAbbrev()
        val catalog = loadBundledCatalog()!!
        val pool = catalog.rowsFor("wendys", "US").map {
            io.insulinriver.cairn.test.shadow.candidateOf(it)
        }
        assertTrue(pool.isEmpty())
        assertNull(retrieveCandidates("Md fries", pool).chosen)
        assertNull(retrieveCandidates("Sm chocfrsty", pool).chosen)
        assertNull(retrieveCandidates("Dbl bcntr", pool).chosen)
        assertNull(retrieveCandidates("Smoreofschoc", pool).chosen)
        assertNull(retrieveCandidates("Mpbcnchkcrs", pool).chosen)
        assertNull(retrieveCandidates("Spcy chk", pool).chosen)
        assertNull(retrieveCandidates("Classic chk", pool).chosen)
    }

    @Test fun existingFixturesDoNotPromoteChildLinesToItems() {
        val samples = listOf(
            r28Receipt("mcd", FROM_MCDONALDS, MCD_TAXBLOCK),
            r28Receipt("sonic", FROM_SONIC, SONIC_DISCOUNT),
            r28Receipt("cfa", FROM_CHICK_FIL_A, CFA_MEAL_DISCOUNT),
            r28Receipt("cfa-kids", FROM_CHICK_FIL_A, CFA_MEAL_CHILDREN),
            r28Receipt("bk", FROM_BURGER_KING, BK_TOTAL_TRAILING),
            r28Receipt("sbux", FROM_STARBUCKS, STARBUCKS_EMPTY_DISCOUNTS),
            r28Receipt("generic", FROM_OTHER, GENERIC_INLINE),
            r28Receipt("wendys", "receipts@wendys.example", repoFile("src/test/resources/synthetic-wendys-receipt.txt").readText()),
            r28Receipt("breakfast", FROM_OTHER, repoFile("src/test/resources/synthetic-breakfast-receipt.txt").readText()),
        )
        samples.forEach { receipt ->
            val order = parse(receipt)
            val names = order.items.map { it.name }
            order.items.forEach { item ->
                item.modifiers.forEach { mod ->
                    assertFalse("${receipt.messageId} ${mod.text}", names.contains(mod.text))
                }
            }
        }
    }

    private fun installAbbrev() {
        val file = repoFile("src/main/assets/nutrition/abbrev_tokens.csv")
        installAbbrevCsv(file.readText())
    }

    private fun fixture(name: String): String =
        repoFile("src/test/resources/receipts/example-2099-04-01/$name").readText()

    private fun repoFile(path: String): File {
        var dir = File(".").absoluteFile
        val module = File(dir, "src/main/assets/nutrition/official/catalog.json")
        if (module.isFile) return File(dir, path)
        while (dir.parentFile != null && !File(dir, "android/app/build.gradle.kts").isFile) {
            dir = dir.parentFile ?: break
        }
        return File(dir, "android/app/$path")
    }
}
