package io.insulinriver.cairn.test.ui.r26

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import io.insulinriver.cairn.test.ui.contrastRatio
import kotlin.math.abs

internal fun visibleTexts(rule: AndroidComposeTestRule<*, *>): List<String> {
    val nodes = rule.onAllNodes(
        SemanticsMatcher("text or description") { node ->
            node.config.contains(SemanticsProperties.Text) ||
                node.config.contains(SemanticsProperties.ContentDescription)
        },
        useUnmergedTree = true,
    ).fetchSemanticsNodes()
    return nodes.flatMap { node ->
        val text = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
        val described = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        text + described
    }
}

internal fun assertNoRawWhyIds(texts: List<String>) {
    val joined = texts.joinToString("\n")
    val banned = listOf(
        "error_fixed_ask",
        "inform_with_unknown",
        "all_official",
        "multiple_of_one_main",
        "Answer: —",
        "Answer:",
        " · inform",
        " · open",
    )
    banned.forEach { token ->
        org.junit.Assert.assertFalse("visible Why text contains $token\n$joined", joined.contains(token))
    }
    texts.forEach { line ->
        org.junit.Assert.assertFalse(line, line.equals("inform", ignoreCase = true))
        org.junit.Assert.assertFalse(line, line.equals("open", ignoreCase = true))
        org.junit.Assert.assertFalse(line, line.equals("INFORM", ignoreCase = false))
        org.junit.Assert.assertFalse(line, line.equals("ASK", ignoreCase = false))
    }
}

internal data class GlyphSample(
    val glyph: Int,
    val card: Int,
    val ratio: Double,
    val foundGlyph: Boolean,
)

/**
 * Picks a pixel on the glyph (closer to the ink token than to the card) and a card pixel
 * in the same text bounds. Contrast is between those two pixels, not a swatch left of the text.
 */
internal fun sampleGlyphOnCard(bitmap: Bitmap, bounds: androidx.compose.ui.geometry.Rect, ink: Color, card: Color): GlyphSample {
    val left = bounds.left.toInt().coerceIn(0, bitmap.width - 1)
    val top = bounds.top.toInt().coerceIn(0, bitmap.height - 1)
    val right = bounds.right.toInt().coerceIn(left + 1, bitmap.width)
    val bottom = bounds.bottom.toInt().coerceIn(top + 1, bitmap.height)
    var glyph = 0
    var glyphDistance = Int.MAX_VALUE
    var foundGlyph = false
    var cardPixel = 0
    var cardDistance = Int.MAX_VALUE
    var y = top
    while (y < bottom) {
        var x = left
        while (x < right) {
            val pixel = bitmap.getPixel(x, y)
            val toInk = channelDistance(pixel, ink)
            val toCard = channelDistance(pixel, card)
            if (toCard < cardDistance) {
                cardDistance = toCard
                cardPixel = pixel
            }
            if (toInk + 24 < toCard && toInk < glyphDistance) {
                glyphDistance = toInk
                glyph = pixel
                foundGlyph = true
            }
            x += 1
        }
        y += 1
    }
    val fallbackCardX = (bounds.left - 6f).toInt().coerceIn(0, bitmap.width - 1)
    val fallbackCardY = bounds.center.y.toInt().coerceIn(0, bitmap.height - 1)
    if (cardDistance > 40) {
        cardPixel = bitmap.getPixel(fallbackCardX, fallbackCardY)
    }
    val ratio = if (foundGlyph) contrastRatio(pixelColor(glyph), pixelColor(cardPixel)) else 1.0
    return GlyphSample(glyph, cardPixel, ratio, foundGlyph)
}

internal fun channelDistance(pixel: Int, color: Color): Int {
    val red = android.graphics.Color.red(pixel)
    val green = android.graphics.Color.green(pixel)
    val blue = android.graphics.Color.blue(pixel)
    return abs(red - (color.red * 255f).toInt()) +
        abs(green - (color.green * 255f).toInt()) +
        abs(blue - (color.blue * 255f).toInt())
}

internal fun pixelColor(pixel: Int): Color = Color(
    android.graphics.Color.red(pixel) / 255f,
    android.graphics.Color.green(pixel) / 255f,
    android.graphics.Color.blue(pixel) / 255f,
)
