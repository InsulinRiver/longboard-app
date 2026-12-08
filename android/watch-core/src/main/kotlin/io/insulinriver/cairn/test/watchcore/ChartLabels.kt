package io.insulinriver.cairn.test.watchcore

import kotlin.math.max

/**
 * 5×7 glyphs for the chart's hour labels and the 70 / 180 rails.
 * Drawn at 2× so a label is 14 px tall, the mock's hour-label size.
 */
object AxisGlyph {
    const val SCALE = 2
    private const val CELL = 5
    private const val GAP = 2

    private val rows = mapOf(
        '0' to intArrayOf(0x0E, 0x11, 0x13, 0x15, 0x19, 0x11, 0x0E),
        '1' to intArrayOf(0x04, 0x0C, 0x04, 0x04, 0x04, 0x04, 0x0E),
        '2' to intArrayOf(0x0E, 0x11, 0x01, 0x06, 0x08, 0x10, 0x1F),
        '3' to intArrayOf(0x0E, 0x11, 0x01, 0x06, 0x01, 0x11, 0x0E),
        '4' to intArrayOf(0x02, 0x06, 0x0A, 0x12, 0x1F, 0x02, 0x02),
        '5' to intArrayOf(0x1F, 0x10, 0x1E, 0x01, 0x01, 0x11, 0x0E),
        '6' to intArrayOf(0x06, 0x08, 0x10, 0x1E, 0x11, 0x11, 0x0E),
        '7' to intArrayOf(0x1F, 0x01, 0x02, 0x04, 0x08, 0x08, 0x08),
        '8' to intArrayOf(0x0E, 0x11, 0x11, 0x0E, 0x11, 0x11, 0x0E),
        '9' to intArrayOf(0x0E, 0x11, 0x11, 0x0F, 0x01, 0x02, 0x0C),
        'a' to intArrayOf(0x00, 0x00, 0x0E, 0x01, 0x0F, 0x11, 0x0F),
        'm' to intArrayOf(0x00, 0x00, 0x1A, 0x15, 0x15, 0x15, 0x15),
        'p' to intArrayOf(0x00, 0x00, 0x1E, 0x11, 0x1E, 0x10, 0x10),
    )

    fun width(text: String): Double {
        if (text.isEmpty()) return 0.0
        val cell = CELL * SCALE
        return (text.length * cell + (text.length - 1) * GAP).toDouble()
    }

    fun height(): Double = (7 * SCALE).toDouble()

    fun draw(pixels: IntArray, n: Int, text: String, cx: Double, cy: Double, color: Int) {
        val w = width(text)
        var x0 = (cx - w / 2.0).toInt()
        val y0 = (cy - height() / 2.0).toInt()
        val cell = CELL * SCALE
        for (ch in text) {
            val glyph = rows[ch.lowercaseChar()]
            if (glyph != null) {
                for (row in glyph.indices) {
                    val bits = glyph[row]
                    for (col in 0 until CELL) {
                        if ((bits shr (CELL - 1 - col)) and 1 == 0) continue
                        val px = x0 + col * SCALE
                        val py = y0 + row * SCALE
                        for (dy in 0 until SCALE) for (dx in 0 until SCALE) {
                            stamp(pixels, n, px + dx, py + dy, color)
                        }
                    }
                }
            }
            x0 += cell + GAP
        }
    }

    private fun stamp(pixels: IntArray, n: Int, x: Int, y: Int, color: Int) {
        if (x !in 0 until n || y !in 0 until n) return
        pixels[y * n + x] = color
    }
}

data class PlacedTag(
    val text: String,
    val cx: Double,
    val cy: Double,
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
)

data class TargetLayout(val tags: List<PlacedTag>, val note: String)

/**
 * 70 and 180 stay marked. Their centres follow [scale]. If the two pills
 * would sit closer than 4 px, they move apart (180 up, 70 down). If that
 * would meet an hour pill, both tags step left until the air is back.
 * Hour labels themselves stay on the fixed row under the chart.
 */
fun layoutTargets(scale: ChartScale, hours: List<XLabel>, ambient: Boolean = false): TargetLayout {
    val padX = if (ambient) 0.0 else 3.0
    val padY = if (ambient) 0.0 else 1.8
    val rightEdge = Layout.CHART_L + 20.0 + padX
    fun tag(text: String, cy: Double, dx: Double = 0.0): PlacedTag {
        val rw = AxisGlyph.width(text) + 2.0 * padX
        val rh = AxisGlyph.height() + 2.0 * padY
        val right = rightEdge + dx
        val left = right - rw
        return PlacedTag(text, (left + right) / 2.0, cy, left, cy - rh / 2.0, right, cy + rh / 2.0)
    }
    val y180 = scale.pixelY(Layout.BAND_HI)
    val y70 = scale.pixelY(Layout.BAND_LO)
    var hi = tag("180", y180)
    var lo = tag("70", y70)
    val notes = ArrayList<String>()
    val gap = lo.top - hi.bottom
    if (gap < 4.0) {
        val push = (4.0 - gap) / 2.0
        hi = tag("180", y180 - push)
        lo = tag("70", y70 + push)
        notes += "70 and 180 were %.1f px apart on the %.0f–%.0f axis, so each label moved %.1f px away from the other (180 up, 70 down) to keep a 4 px gap."
            .format(y70 - y180, scale.yLo, scale.yHi, push)
    } else {
        notes += "70 and 180 sit on their rails."
    }
    val hourBoxes = hours.map { hourBox(it, ambient) }
    val hourTop = hourBoxes.minOfOrNull { it.top } ?: (Layout.HOUR_LABEL_CY - 8.0)
    val half = lo.cy - lo.top
    val lowestSafe = hi.bottom + 4.0 + half
    val highestClearOfHours = hourTop - 4.0 - half
    if (lo.cy > highestClearOfHours && highestClearOfHours >= lowestSafe) {
        lo = tag("70", highestClearOfHours)
        notes += "The 70 pill is kept above the hour-label row."
    }
    var shifted = 0.0
    var guard = 0
    while (guard < 40 && (hourBoxes.any { near(hi, it) } || hourBoxes.any { near(lo, it) })) {
        if (lo.left - 2.0 < 6.0) break
        shifted += 2.0
        hi = tag("180", hi.cy, -shifted)
        lo = tag("70", lo.cy, -shifted)
        guard += 1
    }
    if (shifted > 0.0) {
        notes += "Shifted the target labels left by %.0f px so they stay 4 px clear of an hour label.".format(shifted)
    } else {
        notes += "They do not collide with the hour labels."
    }
    return TargetLayout(listOf(lo, hi), notes.joinToString(" "))
}

private fun hourBox(label: XLabel, ambient: Boolean): PlacedTag {
    val padY = if (ambient) 0.0 else 2.0
    val bh = InkWidths.height(label.text)
    val top = Layout.HOUR_LABEL_CY - bh / 2.0 - padY
    val bottom = Layout.HOUR_LABEL_CY + bh / 2.0 + padY
    return PlacedTag(label.text, label.centerX, Layout.HOUR_LABEL_CY, label.left, top, label.right, bottom)
}

private fun near(a: PlacedTag, b: PlacedTag): Boolean {
    val gx = max(a.left - b.right, b.left - a.right)
    val gy = max(a.top - b.bottom, b.top - a.bottom)
    return gx < 4.0 && gy < 4.0
}

fun paintChartChrome(
    pixels: IntArray,
    n: Int,
    nowMillis: Long,
    ambient: Boolean,
    zone: java.time.ZoneId,
    mode24: Boolean,
    scale: ChartScale,
): TargetLayout {
    val zdt = java.time.Instant.ofEpochMilli(nowMillis).atZone(zone)
    val axis = civilHourLabels(zdt, mode24, ambient)
    val targets = layoutTargets(scale, axis.labels, ambient)
    val ink = if (ambient) Palette.CREAM.packed() else Palette.SKY.packed()
    val night = Palette.NIGHT.packed(230)
    for (label in axis.labels) {
        val box = hourBox(label, ambient)
        if (!ambient) fillPill(pixels, n, box, night)
        tick(pixels, n, curveX(label.hoursAgo), ambient)
        AxisGlyph.draw(pixels, n, label.text, box.cx, box.cy, ink)
    }
    for (tag in targets.tags) {
        if (!ambient) fillPill(pixels, n, tag, night)
        AxisGlyph.draw(pixels, n, tag.text, tag.cx, tag.cy, ink)
    }
    return targets
}

private fun fillPill(pixels: IntArray, n: Int, box: PlacedTag, color: Int) {
    val left = box.left.toInt().coerceIn(0, n - 1)
    val right = box.right.toInt().coerceIn(0, n - 1)
    val top = box.top.toInt().coerceIn(0, n - 1)
    val bottom = box.bottom.toInt().coerceIn(0, n - 1)
    for (y in top..bottom) for (x in left..right) pixels[y * n + x] = color
}

private fun tick(pixels: IntArray, n: Int, x: Double, ambient: Boolean) {
    val xi = x.toInt()
    if (xi !in 1 until n - 1) return
    val color = if (ambient) Palette.CREAM.packed(140) else Palette.SKY.packed(180)
    val y0 = (Layout.CHART_B - 8).toInt().coerceIn(0, n - 1)
    val y1 = (Layout.CHART_B - 1).toInt().coerceIn(0, n - 1)
    for (y in y0..y1) pixels[y * n + xi] = color
}
