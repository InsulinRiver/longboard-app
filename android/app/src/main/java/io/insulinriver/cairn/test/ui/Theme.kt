@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package io.insulinriver.cairn.test.ui

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.R

private fun argb(packed: Long): Color {
    val v = packed.toInt()
    return Color(
        ((v shr 16) and 0xFF) / 255f,
        ((v shr 8) and 0xFF) / 255f,
        (v and 0xFF) / 255f,
        ((v ushr 24) and 0xFF) / 255f,
    )
}

val Night = argb(0xFF12113A)
val Navy = argb(0xFF1C1A51)
val Plum = argb(0xFF74235F)
val Cream = argb(0xFFF8D9AE)
val Ink = argb(0xFFFFF8F0)
val Mute = argb(0xFFE6E0F0)
val Faint = argb(0x38FFF8F0)
val Amber = argb(0xFFFAA826)
val Gold = argb(0xFFFFB83A)
val Pink = argb(0xFFE5749D)
val Teal = argb(0xFF3EE8C8)
val Cyan = argb(0xFF2ED4E8)
val Violet = argb(0xFFC084FC)
val ChartBg = argb(0xFF0A0928)
val CalPink = argb(0xFFF07AA4)
val ExampleInk = argb(0xFFC8C2D6)
val Paper = argb(0xFFFCF6DE)
val CardWhite = argb(0xFFFFFCF8)
val InkDark = argb(0xFF1C1738)
val PlumSoft = argb(0xFFF3E4EE)

/** Layout tokens from the AAPS-order Overview. The names are not AAPS colors. */
val AapsBg = Night
val AapsCard = argb(0xFF221C4E)
val AapsCardHigh = argb(0xFF2C255C)

/** Safety colors. Low red, in-range teal, and high yellow stay distinct from the brand hues. */
val AapsGreen = Teal
val AapsYellow = Cream
val AapsHighDot = argb(0xFFFFE566)
val AapsLow = argb(0xFFFF6B6B)
val AapsIobChip = argb(0xFF163A48)
val AapsCobChip = argb(0xFF4A2436)
val AapsBasal = Cyan
val AapsIobFill = argb(0x993EE8C8)
val AapsCobFill = argb(0xB8FAA826)
val AapsGrid = Color(Cream.red, Cream.green, Cream.blue, 0.22f)
val AapsMute = argb(0xFFD4B98A)
val AapsText = Ink
val AapsReservoirWarn = Cream

/** Navy-to-plum wash used behind the Overview. */
fun riverOverviewBrush() = androidx.compose.ui.graphics.Brush.verticalGradient(
    0.00f to Navy,
    0.40f to Night,
    0.75f to argb(0xFF2A1854),
    1.00f to argb(0xFF4A1F58),
)

fun contrastRatio(a: Color, b: Color): Double {
    fun lin(c: Float): Double {
        val x = c.toDouble()
        return if (x <= 0.04045) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4)
    }
    fun lum(c: Color): Double = 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    val l1 = lum(a)
    val l2 = lum(b)
    val hi = maxOf(l1, l2)
    val lo = minOf(l1, l2)
    return (hi + 0.05) / (lo + 0.05)
}

val CairnSerif = FontFamily(
    Font(R.font.inter, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(560), FontVariation.Setting("opsz", 24f))),
)

val CairnSans = FontFamily(
    Font(R.font.inter, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(430), FontVariation.Setting("opsz", 24f))),
    Font(R.font.inter, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(560), FontVariation.Setting("opsz", 24f))),
    Font(R.font.inter, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(650), FontVariation.Setting("opsz", 24f))),
    Font(R.font.inter, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(740), FontVariation.Setting("opsz", 24f))),
)

val BrandStyle = TextStyle(fontFamily = CairnSerif, fontSize = 28.sp, color = Cream)
val HeroStyle = TextStyle(fontFamily = CairnSerif, fontSize = 72.sp, color = Gold, letterSpacing = (-1).sp)
val MetricStyle = TextStyle(fontFamily = CairnSerif, fontSize = 26.sp, color = Ink)
val AgeStyle = TextStyle(fontFamily = CairnSerif, fontSize = 18.sp, color = Ink)
val LabelStyle = TextStyle(
    fontFamily = CairnSans,
    fontWeight = FontWeight.Bold,
    fontSize = 10.sp,
    letterSpacing = 1.1.sp,
    color = Mute,
)


/**
 * Edge-to-edge stays on. Light icons on a dark backdrop, dark icons on a light one,
 * so the clock and notification icons stay visible.
 */
@Composable
fun ApplyCairnSystemBars(darkStatusBackdrop: Boolean, darkNavBackdrop: Boolean = darkStatusBackdrop) {
    val context = LocalContext.current
    SideEffect {
        val activity = context as? ComponentActivity ?: return@SideEffect
        fun style(dark: Boolean) = if (dark) {
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        }
        activity.enableEdgeToEdge(
            statusBarStyle = style(darkStatusBackdrop),
            navigationBarStyle = style(darkNavBackdrop),
        )
    }
}
