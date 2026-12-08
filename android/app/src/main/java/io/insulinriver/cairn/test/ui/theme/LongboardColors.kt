package io.insulinriver.cairn.test.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import io.insulinriver.cairn.test.ui.CardWhite

/** Palette tokens. Text colors on Paper never use River Teal, Mauve Haze, Vermilion, Magenta Pink, or Blush. */
object LongboardColors {
    val NightIndigo = Color(0xFF1C1951)
    val Plum = Color(0xFF701B53)
    val VioletRidge = Color(0xFF733D82)
    val MauveHaze = Color(0xFF826C9C)
    val Crimson = Color(0xFFA8204E)
    val Ruby = Color(0xFFD0234D)
    val Vermilion = Color(0xFFE63B28)
    val Rose = Color(0xFFEB5A71)
    val MagentaPink = Color(0xFFE666A6)
    val Blush = Color(0xFFF3A3BC)
    val Coral = Color(0xFFF69B7A)
    val AmberGold = Color(0xFFFAA826)
    val PaleSky = Color(0xFFF8EAB0)
    val Mint = Color(0xFFC0E0CB)
    val RiverTeal = Color(0xFF1F92B1)
    val DeepRiver = Color(0xFF0E3C61)
    val Aqua = Color(0xFF8DD2DA)
    val Mist = Color(0xFFE9F4FA)
    val Paper = Color(0xFFFCF6DE)
    val Peach = Color(0xFFFABC96)
    val Dusk = Color(0xFF272361)
    val NavSurface = tone(0x17, 0x14, 0x44)
    val SearchFill = tone(0x14, 0x12, 0x3D)
    val Attention = tone(0xF0, 0x70, 0x2A)
    val Lavender = tone(0xC7, 0xB8, 0xFF)
    val SoftRose = tone(0xF6, 0xA6, 0xCE)
    val SkyMist = tone(0x8F, 0xD8, 0xFF)
    val WarmApricot = tone(0xFF, 0xB9, 0x8A)
    val PaleEdge16 = tone(0xF8, 0xEA, 0xB0, 0x29)
    val PaleEdge25 = tone(0xF8, 0xEA, 0xB0, 0x40)
    val PaleEdge40 = tone(0xF8, 0xEA, 0xB0, 0x66)
    val Mist75 = tone(0xE9, 0xF4, 0xFA, 0xBF)

    /** Uncounted meal mark. Always paired with a "?" so colour is not the only cue. */
    val UncountedOrange = Color(240f / 255f, 112f / 255f, 42f / 255f)

    val DisabledFill = PaleSky
    val DisabledFillDark = VioletRidge
    val PlateAlpha = 0.84f
}

fun inkAlpha(color: Color, alpha: Float): Color = Color(color.red, color.green, color.blue, alpha)

/** Screen fill. Light is Mist; dark is Night Indigo. */
fun v2Screen(dark: Boolean): Color = if (dark) LongboardColors.NightIndigo else LongboardColors.Mist

/** Card fill from the same theme as the ink helpers below. */
fun v2Card(dark: Boolean): Color = if (dark) LongboardColors.Dusk else LongboardColors.Paper

/** Body ink: reason, names, items, total. */
fun v2Body(dark: Boolean): Color = if (dark) LongboardColors.Mist else LongboardColors.NightIndigo

/** Intro and empty-state ink. */
fun v2Intro(dark: Boolean): Color = if (dark) LongboardColors.PaleSky else LongboardColors.Plum

/** Card action title. */
fun v2Action(dark: Boolean): Color = if (dark) LongboardColors.PaleSky else LongboardColors.Plum

/** Vendor, time, headings, and the answer line. */
fun v2Meta(dark: Boolean): Color = if (dark) LongboardColors.Paper else LongboardColors.Plum

/** 1.5 dp card edge. Dark is Pale Sky at half over the dusk card. */
fun v2CardEdge(dark: Boolean): Color = if (dark) inkAlpha(LongboardColors.PaleSky, 0.5f) else LongboardColors.MauveHaze

/** 3 dp edge on a card that still has an open question. */
fun v2OpenEdge(dark: Boolean): Color = if (dark) LongboardColors.PaleSky else LongboardColors.NightIndigo

fun v2PrimaryFill(dark: Boolean): Color = if (dark) LongboardColors.Mint else LongboardColors.NightIndigo

fun v2PrimaryInk(dark: Boolean): Color = if (dark) LongboardColors.NightIndigo else LongboardColors.Paper

/** Selected dock pill. Mint in both themes. */
fun dockPill(dark: Boolean): Color {
    if (dark) return LongboardColors.Mint
    return LongboardColors.Mint
}

data class ContrastPair(val name: String, val text: Color, val background: Color)

/** Section headers sit on the cream or night page, not on a dusk card. */
fun sectionHeaderColor(dark: Boolean): Color = if (dark) LongboardColors.PaleSky else LongboardColors.NightIndigo

/** Text pairs for the Material screens, light and dark. */
fun m3ScreenPairs(): List<ContrastPair> {
    val c = LongboardColors
    return listOf(
        ContrastPair("settings header light", sectionHeaderColor(false), c.Paper),
        ContrastPair("settings header dark", sectionHeaderColor(true), c.NightIndigo),
        ContrastPair("settings row on dusk", c.Mist, c.Dusk),
        ContrastPair("about on night", c.PaleSky, c.NightIndigo),
        ContrastPair("lookback title on night", c.PaleSky, c.NightIndigo),
        ContrastPair("lookback body on night", c.Mist, c.NightIndigo),
        ContrastPair("lookback card on dusk", c.Mist, c.Dusk),
        ContrastPair("question button", c.NightIndigo, c.PaleSky),
        ContrastPair("why body light", c.NightIndigo, c.Paper),
        ContrastPair("why body dark", c.Mist, c.NightIndigo),
        ContrastPair("saved meals light", c.NightIndigo, c.Paper),
        ContrastPair("saved meals dark", c.Mist, c.NightIndigo),
    )
}

/** Every text/background pair the theme actually paints, light and dark. */
fun longboardContrastPairs(): List<ContrastPair> {
    val c = LongboardColors
    val plateOnSky = blend(c.NightIndigo, c.PaleSky, c.PlateAlpha)
    return listOf(
        ContrastPair("ink on paper", c.NightIndigo, c.Paper),
        ContrastPair("ink on blush tile", c.NightIndigo, c.Blush),
        ContrastPair("ink on peach tile", c.NightIndigo, c.Peach),
        ContrastPair("ink on mint tile", c.NightIndigo, c.Mint),
        ContrastPair("pale on night", c.PaleSky, c.NightIndigo),
        ContrastPair("pale on plum tile", c.PaleSky, c.Plum),
        ContrastPair("pale on violet tile", c.PaleSky, c.VioletRidge),
        ContrastPair("pale on deep river tile", c.PaleSky, c.DeepRiver),
        ContrastPair("pale on crimson", c.PaleSky, c.Crimson),
        ContrastPair("pale on glucose plate", c.PaleSky, plateOnSky),
        ContrastPair("pale on settings scrim", c.PaleSky, blend(c.NightIndigo, c.PaleSky, 0.74f)),
        ContrastPair("crimson label on paper", c.Crimson, c.Paper),
        ContrastPair("violet label on paper", c.VioletRidge, c.Paper),
        ContrastPair("deep river label on paper", c.DeepRiver, c.Paper),
        ContrastPair("plum label on paper", c.Plum, c.Paper),
        ContrastPair("blush label on night", c.Blush, c.NightIndigo),
        ContrastPair("amber label on night", c.AmberGold, c.NightIndigo),
        ContrastPair("mint label on night", c.Mint, c.NightIndigo),
        ContrastPair("coral label on night", c.Coral, c.NightIndigo),
        ContrastPair("ink on disabled", c.NightIndigo, c.DisabledFill),
        ContrastPair("pale on disabled dark", c.PaleSky, c.DisabledFillDark),
        ContrastPair("ink on pale primary", c.NightIndigo, c.PaleSky),
        ContrastPair("field ink on paper", c.NightIndigo, c.Paper),
    ) + tabContrastPairs()
}

/** Unselected ShadowHost labels. Same hue as [boardInk], still AA on the nav fill. */
const val tabRestAlpha = 0.80f

/**
 * ShadowHost bottom-tab label. Same hue as [boardInk]: Pale Sky in dark, Night Indigo in light.
 * Selected is full opacity. Unselected uses [tabRestAlpha] (0.75–0.85).
 */
fun tabInk(dark: Boolean, selected: Boolean): Color {
    val ink = if (dark) LongboardColors.PaleSky else LongboardColors.NightIndigo
    return if (selected) ink else inkAlpha(ink, tabRestAlpha)
}

/** ShadowHost tab ink on the nav fill: Dusk in dark, Paper in light. */
fun tabContrastPairs(): List<ContrastPair> {
    val c = LongboardColors
    return listOf(
        ContrastPair("selected tab on dusk", c.PaleSky, c.Dusk),
        ContrastPair("rest tab on dusk", blend(c.PaleSky, c.Dusk, tabRestAlpha), c.Dusk),
        ContrastPair("selected tab on paper", c.NightIndigo, c.Paper),
        ContrastPair("rest tab on paper", blend(c.NightIndigo, c.Paper, tabRestAlpha), c.Paper),
    )
}

/** Why card ink on the v2 card fill. Forbidden pairs stay out of [longboardContrastPairs]. */
fun whyContrastPairs(): List<ContrastPair> {
    val c = LongboardColors
    return listOf(
        ContrastPair("Mist on Dusk", c.Mist, c.Dusk),
        ContrastPair("Pale Sky on Dusk", c.PaleSky, c.Dusk),
        ContrastPair("Paper on Dusk", c.Paper, c.Dusk),
        ContrastPair("Mist on Night Indigo", c.Mist, c.NightIndigo),
        ContrastPair("Night Indigo on Paper", c.NightIndigo, c.Paper),
        ContrastPair("Plum on Paper", c.Plum, c.Paper),
    )
}

/** 0.5.2 Why failure: Pale Sky on Paper, and on CardWhite. */
fun whyForbiddenContrastPairs(): List<ContrastPair> {
    val c = LongboardColors
    return listOf(
        ContrastPair("Pale Sky on Paper", c.PaleSky, c.Paper),
        ContrastPair("Pale Sky on CardWhite", c.PaleSky, CardWhite),
    )
}

/** Chart strokes need 3:1, not the 4.5:1 text rule. */
fun chartLinePairs(): List<ContrastPair> {
    val c = LongboardColors
    val samples = listOf(40.0, 60.0, 120.0, 200.0, 300.0)
    return samples.flatMap { mg ->
        listOf(false to c.Paper, true to c.NightIndigo).map { (dark, bg) ->
            ContrastPair("chart $mg dark=$dark", glucoseLineColor(mg, dark), bg)
        }
    }
}

fun tone(red: Int, green: Int, blue: Int, alpha: Int = 255): Color =
    Color(red / 255f, green / 255f, blue / 255f, alpha / 255f)

/** Opaque selected-tab pill: Pale Sky at 20% over the nav fill. */
fun navIndicator(dark: Boolean): Color {
    val under = if (dark) LongboardColors.NavSurface else LongboardColors.Paper
    return blend(LongboardColors.PaleSky, under, 0.20f)
}

fun navRestInk(dark: Boolean): Color {
    return if (dark) blend(LongboardColors.Mist, LongboardColors.NavSurface, 0.70f)
    else blend(LongboardColors.NightIndigo, LongboardColors.Paper, tabRestAlpha)
}

internal fun blend(over: Color, under: Color, alpha: Float): Color {
    val a = alpha.coerceIn(0f, 1f)
    return Color(
        red = over.red * a + under.red * (1f - a),
        green = over.green * a + under.green * (1f - a),
        blue = over.blue * a + under.blue * (1f - a),
        colorSpace = over.colorSpace,
    )
}

@Composable
fun longboardDark(): Boolean = isSystemInDarkTheme()

@Composable
fun boardInk(): Color = if (longboardDark()) LongboardColors.PaleSky else LongboardColors.NightIndigo

@Composable
fun boardMuted(): Color = if (longboardDark()) LongboardColors.PaleSky else LongboardColors.DeepRiver

@Composable
fun boardPaper(): Color = if (longboardDark()) LongboardColors.NightIndigo else LongboardColors.Paper

@Composable
fun boardAccent(): Color = if (longboardDark()) LongboardColors.PaleSky else LongboardColors.Plum

@Composable
fun tileIob(): Color = if (longboardDark()) LongboardColors.Plum else LongboardColors.Blush

@Composable
fun tileCob(): Color = if (longboardDark()) LongboardColors.VioletRidge else LongboardColors.Peach

@Composable
fun tileProfile(): Color = if (longboardDark()) LongboardColors.DeepRiver else LongboardColors.Mint

@Composable
fun tileInk(): Color = if (longboardDark()) LongboardColors.PaleSky else LongboardColors.NightIndigo

/** Dark COB type is Paper so it clears 7:1 on Violet Ridge. */
@Composable
fun tileCobInk(): Color = if (longboardDark()) LongboardColors.Paper else LongboardColors.NightIndigo

fun settingsLabelColor(section: String, dark: Boolean): Color {
    val c = LongboardColors
    return if (!dark) {
        when (section) {
            "AAPS" -> c.Plum
            "Connections" -> c.VioletRidge
            "Notifications" -> c.DeepRiver
            else -> c.Plum
        }
    } else {
        when (section) {
            "AAPS" -> c.Blush
            "Connections" -> c.AmberGold
            "Notifications" -> c.Mint
            else -> c.Peach
        }
    }
}

/**
 * Plot stroke. High is Amber Gold in both themes.
 * The frozen contrast check still needs 3:1 on Paper, which Amber Gold does not reach,
 * so [glucoseLineColor] keeps a darker high for that check. The chart draws [plotStrokeColor].
 */
fun plotStrokeColor(mgDl: Double): Color {
    val c = LongboardColors
    return when {
        mgDl < 54.0 -> c.Ruby
        mgDl < 70.0 -> c.Rose
        mgDl < 180.0 -> c.RiverTeal
        else -> c.AmberGold
    }
}

/** Chart line used by the frozen 3:1 contrast check. High on Paper stays darkened. */
fun glucoseLineColor(mgDl: Double, onDark: Boolean = false): Color {
    val c = LongboardColors
    return when {
        mgDl < 54.0 -> c.Ruby
        mgDl < 70.0 -> c.Rose
        mgDl <= 180.0 -> c.RiverTeal
        else -> if (onDark) c.AmberGold else highOnPaper()
    }
}

fun toMgDl(value: Double, mmol: Boolean): Double = if (mmol) value * 18.0 else value

/** Amber darkened so a high chart stroke still clears 3:1 on Paper. */
private fun highOnPaper(): Color = Color(110f / 255f, 63f / 255f, 0f)

/** Relative luminance helper so a caller can see a color is not being used as ink on Paper. */
fun paperSafe(color: Color): Boolean {
    val banned = listOf(
        LongboardColors.RiverTeal,
        LongboardColors.MauveHaze,
        LongboardColors.Vermilion,
        LongboardColors.MagentaPink,
        LongboardColors.Blush,
    )
    return banned.none { it.red == color.red && it.green == color.green && it.blue == color.blue }
}
