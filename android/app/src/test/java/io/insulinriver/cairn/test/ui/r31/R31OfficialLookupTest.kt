package io.insulinriver.cairn.test.ui.r31

import io.insulinriver.cairn.test.net.OfficialPageClient
import io.insulinriver.cairn.test.net.officialUrlAllowed
import io.insulinriver.cairn.test.shadow.MemoryOfficialCache
import io.insulinriver.cairn.test.shadow.OfficialLookup
import io.insulinriver.cairn.test.shadow.pageMatchesName
import io.insulinriver.cairn.test.shadow.parseOfficialCarbs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Canned official HTML only. The client never opens a socket. */
class R31OfficialLookupTest {
    @Test fun cannedLargeFrappePageIsAnOfficialCarb() {
        val html = """
            <html><head><title>McCafé Caramel Frappé with Caramel Drizzle (Large) | McDonald's</title></head>
            <body>94grams Total Carbs (34 % Daily Value) Dietary Fiber: 1g</body></html>
        """.trimIndent()
        val parsed = parseOfficialCarbs(html)
        assertEquals(94.0, parsed?.first)
        assertEquals(1.0, parsed?.second)
        val client = Canned(mapOf(LARGE to html))
        val hit = OfficialLookup(client, MemoryOfficialCache(), today = { "2026-11-28" })
            .lookup("mcdonalds", "Large Caramel Frappé")
        assertEquals(94.0, hit?.carbsG)
        assertEquals(LARGE, hit?.url)
        assertTrue(hit?.source.orEmpty().contains("https://www.mcdonalds.com/"))
        assertTrue(hit?.source.orEmpty().contains("retrieved 2026-11-28"))
        assertEquals(listOf(LARGE), client.requested)
    }

    @Test fun aPageWithoutTotalCarbsCountsNothing() {
        val html = "<html><head><title>Espresso Shot | McDonald's</title></head><body>Website Maintenance</body></html>"
        assertNull(parseOfficialCarbs(html))
        val client = Canned(mapOf("https://www.mcdonalds.com/us/en-us/product/add-2-espresso-shot.html" to html))
        val hit = OfficialLookup(client, MemoryOfficialCache(), today = { "2026-11-28" })
            .lookup("mcdonalds", "ADD (2) Espresso Shot")
        assertNull(hit)
    }

    @Test fun allowlistRefusesNonOfficialHostsAndTokens() {
        assertTrue(officialUrlAllowed(LARGE))
        assertTrue(officialUrlAllowed("https://www.mcdonalds.com/dnaapp/itemDetails?country=US&language=en-us&showLiveData=true&item=1"))
        assertTrue(officialUrlAllowed("https://www.wendys.com/nutrition"))
        assertFalse(officialUrlAllowed("https://order.example.test/menu"))
        assertTrue(officialUrlAllowed("https://www.chick-fil-a.com/nutrition-allergens"))
        assertTrue(officialUrlAllowed("https://www.starbucks.com/menu/product/407/iced/nutrition"))
        assertFalse(officialUrlAllowed("https://www.nutritionix.com/mcdonalds/vanilla-cone"))
        assertFalse(officialUrlAllowed("https://www.fatsecret.com/calories-nutrition/mcdonalds"))
        assertFalse(officialUrlAllowed("https://fdc.nal.usda.gov/fdc-app.html"))
        assertFalse(officialUrlAllowed("https://epidm.epsilon.com/CMS/Coding/McDonalds/logo.png"))
        assertFalse(officialUrlAllowed("https://pgnl66cc.r.us-east-1.awstrack.me/I0/example"))
        assertFalse(officialUrlAllowed("https://www.mcdonalds.com/us/en-us/product/vanilla-cone.html?token=secret"))
        assertFalse(officialUrlAllowed("http://www.mcdonalds.com/us/en-us/product/vanilla-cone.html"))
        assertFalse(pageMatchesName("<title>Small</title> 60grams Total Carbs", LARGE.replace("large", "small"), "Large Caramel Frappé"))
    }

    private class Canned(private val pages: Map<String, String>) : OfficialPageClient {
        val requested = mutableListOf<String>()
        override fun get(url: String): String? {
            requested += url
            return pages[url]
        }
    }

    private companion object {
        const val LARGE = "https://www.mcdonalds.com/us/en-us/product/frappe-caramel-large.html"
    }
}
