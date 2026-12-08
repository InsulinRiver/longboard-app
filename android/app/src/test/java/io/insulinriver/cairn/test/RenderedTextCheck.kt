package io.insulinriver.cairn.test

import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class RenderedBox(val label: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

/** Contrast and overlap for one rendered screen. Foreground and background are different pixels. */
fun renderedTextFailures(pixels: PixelMap, boxes: List<RenderedBox>, density: Float): List<String> {
    val failures = ArrayList<String>()
    for (box in boxes) {
        if (box.label.isBlank() || box.right - box.left < 1f || box.bottom - box.top < 1f) continue
        val ratio = contrastOf(pixels, box)
        val height = box.bottom - box.top
        val large = height >= 28f * density && height < 48f * density
        val floor = if (large) 3.0 else 4.5
        if (ratio < floor) failures += "${box.label} contrast ${"%.2f".format(ratio)} needs $floor"
    }
    for (i in boxes.indices) {
        for (j in i + 1 until boxes.size) {
            val a = boxes[i]
            val b = boxes[j]
            if (a.label.isBlank() || b.label.isBlank() || a.label == b.label) continue
            if (overlaps(a, b)) failures += "\"${a.label}\" overlaps \"${b.label}\""
        }
    }
    return failures
}

private fun overlaps(a: RenderedBox, b: RenderedBox): Boolean {
    val w = min(a.right, b.right) - max(a.left, b.left)
    val h = min(a.bottom, b.bottom) - max(a.top, b.top)
    return w > 1f && h > 1f
}

private fun contrastOf(pixels: PixelMap, box: RenderedBox): Double {
    val ring = ring(pixels, box)
    val inside = pixelsIn(pixels, box.left.toInt(), box.top.toInt(), box.right.toInt(), box.bottom.toInt())
    if (inside.isEmpty()) return 1.0
    val background = if (ring.isNotEmpty()) dominant(ring) else dominant(inside)
    val glyphs = inside.filter { distance(it, background) > 800 }
    if (glyphs.isEmpty()) return 1.0
    return wcag(average(glyphs), colorOf(background))
}

private fun pixelsIn(pixels: PixelMap, left: Int, top: Int, right: Int, bottom: Int): List<Int> {
    val out = ArrayList<Int>()
    val l = left.coerceIn(0, pixels.width - 1)
    val t = top.coerceIn(0, pixels.height - 1)
    val r = right.coerceIn(l + 1, pixels.width)
    val b = bottom.coerceIn(t + 1, pixels.height)
    var y = t
    while (y < b) {
        var x = l
        while (x < r) {
            out += packed(pixels[x, y])
            x += 1
        }
        y += 1
    }
    return out
}

private fun ring(pixels: PixelMap, box: RenderedBox): List<Int> {
    val out = ArrayList<Int>()
    val l = (box.left.toInt() - 3).coerceAtLeast(0)
    val t = (box.top.toInt() - 3).coerceAtLeast(0)
    val r = (box.right.toInt() + 3).coerceAtMost(pixels.width - 1)
    val b = (box.bottom.toInt() + 3).coerceAtMost(pixels.height - 1)
    val il = box.left.toInt().coerceIn(0, pixels.width - 1)
    val it = box.top.toInt().coerceIn(0, pixels.height - 1)
    val ir = box.right.toInt().coerceIn(0, pixels.width - 1)
    val ib = box.bottom.toInt().coerceIn(0, pixels.height - 1)
    var y = t
    while (y <= b) {
        var x = l
        while (x <= r) {
            val outside = x < il || x > ir || y < it || y > ib
            if (outside) out += packed(pixels[x, y])
            x += 1
        }
        y += 1
    }
    return out
}

private fun dominant(colors: List<Int>): Int {
    val counts = HashMap<Int, Int>()
    for (color in colors) {
        val bucket = (color and 0x00F0F0F0.toInt())
        counts[bucket] = (counts[bucket] ?: 0) + 1
    }
    return counts.maxBy { it.value }.key
}

private fun distance(a: Int, b: Int): Int {
    val dr = AndroidColor.red(a) - AndroidColor.red(b)
    val dg = AndroidColor.green(a) - AndroidColor.green(b)
    val db = AndroidColor.blue(a) - AndroidColor.blue(b)
    return dr * dr + dg * dg + db * db
}

private fun average(colors: List<Int>): Color {
    var r = 0.0
    var g = 0.0
    var b = 0.0
    for (color in colors) {
        r += AndroidColor.red(color)
        g += AndroidColor.green(color)
        b += AndroidColor.blue(color)
    }
    val n = colors.size.toFloat()
    return Color(r.toFloat() / n / 255f, g.toFloat() / n / 255f, b.toFloat() / n / 255f)
}

private fun colorOf(packed: Int): Color = Color(
    AndroidColor.red(packed) / 255f,
    AndroidColor.green(packed) / 255f,
    AndroidColor.blue(packed) / 255f,
)

private fun packed(color: Color): Int = AndroidColor.rgb(
    (color.red * 255).toInt().coerceIn(0, 255),
    (color.green * 255).toInt().coerceIn(0, 255),
    (color.blue * 255).toInt().coerceIn(0, 255),
)

private fun wcag(a: Color, b: Color): Double {
    val lighter = max(lum(a), lum(b))
    val darker = min(lum(a), lum(b))
    return (lighter + 0.05) / (darker + 0.05)
}

private fun lum(color: Color): Double {
    fun channel(v: Float): Double {
        val s = v.toDouble()
        return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
}
