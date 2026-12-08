package io.insulinriver.cairn.test.ui.r32

import io.insulinriver.cairn.test.net.OfficialPageClient
import io.insulinriver.cairn.test.shadow.MemoryOfficialCache
import io.insulinriver.cairn.test.shadow.OfficialLookup
import io.insulinriver.cairn.test.shadow.TestEmail
import io.insulinriver.cairn.test.store.ShadowBook
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * McDonald's now has official catalog rows, so this read does not show a
 * fetched or leftover number without Key 1.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class R32MailLookupTest {
    @Test fun mcdonaldsCatalogReadDoesNotFetchOrInventTheUnknownModifier() {
        val client = Recording(
            """
            <html><head><title>Espresso Shot | McDonald's</title></head>
            <body>5grams Total Carbs Dietary Fiber: 0g</body></html>
            """.trimIndent(),
        )
        val book = ShadowBook(
            RuntimeEnvironment.getApplication(),
            OfficialLookup(client, MemoryOfficialCache(), today = { "2026-11-28" }),
        )
        val assessed = book.look(TestEmail.receipt(fixture()))
        val shot = assessed.lines.single { it.name == "ADD (2) Espresso Shot" }
        assertNull(shot.carbsG)
        val frappe = assessed.lines.single { it.name == "Large Caramel Frappé" }
        assertNull(frappe.carbsG)
    }

    private fun fixture() = File("src/main/assets/testmail/mcdonalds-mobile-order-test.redacted.html").readText()

    private class Recording(private val body: String) : OfficialPageClient {
        val urls = mutableListOf<String>()
        override fun get(url: String): String? {
            urls += url
            return if ("espresso" in url) body else null
        }
    }
}
