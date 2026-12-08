package io.insulinriver.cairn.test.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min

/** Longboard fallback plus Material You. Attention orange and error red stay the palette colors. */
fun longboardFallbackScheme(): ColorScheme = darkColorScheme(
    background = LongboardColors.NightIndigo,
    surface = LongboardColors.NightIndigo,
    surfaceContainer = LongboardColors.Dusk,
    surfaceContainerHigh = LongboardColors.Dusk,
    onSurface = LongboardColors.Mist,
    onSurfaceVariant = LongboardColors.Mist,
    primary = LongboardColors.PaleSky,
    onPrimary = LongboardColors.NightIndigo,
    secondaryContainer = LongboardColors.PaleSky,
    onSecondaryContainer = LongboardColors.NightIndigo,
    outline = LongboardColors.MauveHaze,
    outlineVariant = LongboardColors.PaleEdge25,
    error = LongboardColors.Crimson,
    onError = LongboardColors.PaleSky,
)

fun longboardScheme(context: Context): ColorScheme {
    val dynamic = if (Build.VERSION.SDK_INT >= 31) {
        runCatching { dynamicDarkColorScheme(context) }.getOrNull()
    } else {
        null
    }
    return if (dynamic != null && schemeContrastOk(dynamic)) dynamic else longboardFallbackScheme()
}

/** Text on the dynamic surface must stay at least 4.5:1, or the whole app uses Longboard. */
fun schemeContrastOk(scheme: ColorScheme): Boolean {
    val surface = scheme.surfaceContainer
    return contrastRatio(scheme.onSurface, surface) >= 4.5 &&
        contrastRatio(scheme.onSurfaceVariant, surface) >= 4.5 &&
        contrastRatio(scheme.primary, surface) >= 4.5 &&
        contrastRatio(LongboardColors.WarmApricot, surface) >= 4.5 &&
        contrastRatio(LongboardColors.Crimson, surface) >= 4.5
}

fun contrastRatio(foreground: androidx.compose.ui.graphics.Color, background: androidx.compose.ui.graphics.Color): Double {
    val lighter = max(foreground.luminance().toDouble(), background.luminance().toDouble())
    val darker = min(foreground.luminance().toDouble(), background.luminance().toDouble())
    return (lighter + 0.05) / (darker + 0.05)
}
