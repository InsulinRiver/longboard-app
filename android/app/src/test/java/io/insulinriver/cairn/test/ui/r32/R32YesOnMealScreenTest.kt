package io.insulinriver.cairn.test.ui.r32

import io.insulinriver.cairn.test.gmail.LogoCache
import io.insulinriver.cairn.test.gmail.cacheLogoBytes
import io.insulinriver.cairn.test.shadow.TestEmail
import io.insulinriver.cairn.test.shadow.cardSubtitle
import io.insulinriver.cairn.test.shadow.loadItemMap
import io.insulinriver.cairn.test.shadow.loadModifierMap
import io.insulinriver.cairn.test.shadow.loadNutrition
import io.insulinriver.cairn.test.shadow.mealScreenResult
import io.insulinriver.cairn.test.shadow.onTap
import io.insulinriver.cairn.test.shadow.rowAfterYes
import io.insulinriver.cairn.test.shadow.testEmailRow
import io.insulinriver.cairn.test.shadow.yesDisplay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.Instant

/** The Yes result is meal-screen state, not only a Today banner. No network and no git. */
class R32YesOnMealScreenTest {
    @Test fun partialOfficialResultIsOnTheMealScreenAndSubtitle() {
        val ran = TestEmail.run(fixture(), nutrition(), items(), mods())
        val before = testEmailRow(ran)
        assertEquals("Needs a decision", cardSubtitle(before))
        assertNull(mealScreenResult(before, null))
        val whenAt = Instant.parse("2026-11-28T20:00:00Z")
        val tap = onTap(
            ran.assessed,
            "yes",
            TestEmail.MESSAGE_ID,
            whenAt,
            whenAt,
            "tap-yes",
            "this-phone",
            "this-phone",
            emptySet(),
            emptySet(),
        )
        val row = rowAfterYes(before, tap)
        val shown = mealScreenResult(row, null)
        assertEquals(
            "Official so far: 127 g (Large Caramel Frappé and Vanilla Cone). Count ADD (2) Espresso Shot yourself in AAPS.",
            shown,
        )
        assertEquals(shown, cardSubtitle(row))
        assertEquals(shown, yesDisplay(tap))
    }

    @Test fun aCompleteOfficialTotalKeepsItsGramCountOnTheCard() {
        val tap = io.insulinriver.cairn.test.shadow.TapOutcome(
            allowed = true,
            text = io.insulinriver.cairn.test.shadow.SHADOW_LABEL,
            grams = 42,
            source = "McDonald's · https://www.mcdonalds.com/us/en-us/product/example.html · retrieved 2026-11-28",
            openAaps = true,
            offerSaveUsual = true,
            shadow = io.insulinriver.cairn.test.shadow.SHADOW_LABEL,
            copyLabel = null,
            copyEnabled = false,
            reason = "ok",
            allOfficial = true,
        )
        assertEquals("42 g. Log this in AAPS the way you normally do.", yesDisplay(tap))
    }

    @Test fun testEmailLogoUsesTheSameCacheRealMailReads() {
        val dir = Files.createTempDirectory("r32-logos").toFile()
        val cache = LogoCache(dir)
        val bytes = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 1, 2, 3)
        val src = "https://epidm.epsilon.com/CMS/Coding/McDonalds/2021/04_April/CS0086305/20210412_MonthlyNewsletter_AprilNewsletter_GMA_01.png"
        cacheLogoBytes(cache, TestEmail.MESSAGE_ID, src, bytes)
        assertTrue(cache.read(TestEmail.MESSAGE_ID)!!.contentEquals(bytes))
    }

    private fun nutrition() = loadNutrition(asset("nutrition/nutrition.json"), asset("nutrition/manifest.json"))
    private fun items() = loadItemMap(asset("nutrition/item_map.csv"))
    private fun mods() = loadModifierMap(asset("nutrition/modifier_map.csv"))
    private fun fixture() = asset(TestEmail.ASSET)
    private fun asset(path: String) = File("src/main/assets").resolve(path).readText()
}
