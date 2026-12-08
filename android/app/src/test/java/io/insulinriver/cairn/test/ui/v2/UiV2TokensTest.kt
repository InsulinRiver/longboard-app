package io.insulinriver.cairn.test.ui.v2

import androidx.compose.ui.graphics.Color
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import io.insulinriver.cairn.test.ui.theme.v2Action
import io.insulinriver.cairn.test.ui.theme.v2Body
import io.insulinriver.cairn.test.ui.theme.v2Card
import io.insulinriver.cairn.test.ui.theme.v2CardEdge
import io.insulinriver.cairn.test.ui.theme.v2Intro
import io.insulinriver.cairn.test.ui.theme.v2Meta
import io.insulinriver.cairn.test.ui.theme.v2OpenEdge
import io.insulinriver.cairn.test.ui.theme.v2PrimaryFill
import io.insulinriver.cairn.test.ui.theme.v2PrimaryInk
import io.insulinriver.cairn.test.ui.theme.v2Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Card surface and card ink come from the same theme. CardWhite is not a card fill on these screens. */
class UiV2TokensTest {
    @Test fun plumStaysTheLockedValue() {
        assertEquals(Color(0xFF701B53), LongboardColors.Plum)
    }

    @Test fun lightTokensMatchTheV2Table() {
        assertEquals(LongboardColors.Mist, v2Screen(false))
        assertEquals(LongboardColors.Paper, v2Card(false))
        assertEquals(LongboardColors.MauveHaze, v2CardEdge(false))
        assertEquals(LongboardColors.NightIndigo, v2OpenEdge(false))
        assertEquals(LongboardColors.NightIndigo, v2Body(false))
        assertEquals(LongboardColors.Plum, v2Intro(false))
        assertEquals(LongboardColors.Plum, v2Action(false))
        assertEquals(LongboardColors.Plum, v2Meta(false))
        assertEquals(LongboardColors.NightIndigo, v2PrimaryFill(false))
        assertEquals(LongboardColors.Paper, v2PrimaryInk(false))
    }

    @Test fun darkTokensMatchTheV2Table() {
        assertEquals(LongboardColors.NightIndigo, v2Screen(true))
        assertEquals(LongboardColors.Dusk, v2Card(true))
        assertEquals(0.5f, v2CardEdge(true).alpha, 0.01f)
        assertEquals(LongboardColors.PaleSky.red, v2CardEdge(true).red, 0.01f)
        assertEquals(LongboardColors.PaleSky, v2OpenEdge(true))
        assertEquals(LongboardColors.Mist, v2Body(true))
        assertEquals(LongboardColors.PaleSky, v2Intro(true))
        assertEquals(LongboardColors.PaleSky, v2Action(true))
        assertEquals(LongboardColors.Paper, v2Meta(true))
        assertEquals(LongboardColors.Mint, v2PrimaryFill(true))
        assertEquals(LongboardColors.NightIndigo, v2PrimaryInk(true))
    }

    @Test fun todayWhyUsualAndMealDoNotPaintCardWhite() {
        val ui = mainFile("src/main/java/io/insulinriver/cairn/test/ui/ShadowUi.kt").readText()
        listOf("TodayScreen", "MealScreen", "UsualScreen", "WhyScreen", "ShadowScaffold").forEach { name ->
            val body = functionBody(ui, name)
            assertFalse("$name still paints CardWhite", body.contains("CardWhite"))
            assertFalse("$name still paints boardInk", body.contains("boardInk("))
            assertFalse("$name still paints boardAccent", body.contains("boardAccent("))
            assertFalse("$name still paints boardMuted", body.contains("boardMuted("))
        }
    }

    private fun functionBody(source: String, name: String): String {
        val start = source.indexOf("fun $name")
        assertTrue("missing $name", start >= 0)
        val next = source.indexOf("\nfun ", start + 1).let { if (it < 0) source.length else it }
        val privateNext = source.indexOf("\nprivate fun ", start + 1).let { if (it < 0) source.length else it }
        return source.substring(start, minOf(next, privateNext))
    }
}
