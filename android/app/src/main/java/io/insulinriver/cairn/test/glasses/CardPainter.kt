package io.insulinriver.cairn.test.glasses

import android.content.Context
import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object CardPainter {
    const val SIZE = 600
    private const val NUMBER = 0
    private const val SENSOR = 1
    private const val REACH = 2
    private const val SENTENCE = 3
    private const val UNIT = 4
    private const val TREND = 5
    private const val IOB = 6
    private const val SMALL = 7
    private const val WORD = 8
    private const val MIST = 0xE9F4FA
    private const val SKY = 0x75A2C3
    private const val AQUA = 0x8DD2DA
    private const val PALE = 0xF8EAB0
    private const val ROSE = 0xEB5A71
    private const val AMBER = 0xFAA826
    private const val PLOT_LEFT = 44
    private const val PLOT_TOP = 322
    private const val PLOT_W = 512
    private const val PLOT_H = 152
    private const val TRACE = 0xF8FFFF

    fun axisMarks(mmol: Boolean): List<Pair<Double, String>> {
        val values = if (mmol) doubleArrayOf(22.2, 10.0, 3.9) else doubleArrayOf(400.0, 180.0, 70.0)
        return values.map { value -> value to axisText(value, mmol) }
    }

    fun timeAxisX(xStart: Long, xEnd: Long, at: Long): Int {
        if (xEnd <= xStart) return PLOT_LEFT
        val t = ((at - xStart).toDouble() / (xEnd - xStart).toDouble()).coerceIn(0.0, 1.0)
        return PLOT_LEFT + (t * PLOT_W).roundToInt()
    }

    fun hourLabelX(xStart: Long, xEnd: Long, hoursAgo: Int): Int =
        timeAxisX(xStart, xEnd, xEnd - hoursAgo * 3_600_000L)

    fun valueY(yMin: Double, yMax: Double, value: Double): Int {
        val t = ((value - yMin) / (yMax - yMin)).coerceIn(0.0, 1.0)
        return PLOT_TOP + 16 + ((1.0 - t) * (PLOT_H - 36)).toInt()
    }

    private fun axisText(value: Double, mmol: Boolean): String {
        if (!mmol) return value.roundToInt().toString()
        val tenths = (value * 10.0).roundToInt()
        val whole = tenths / 10
        val frac = abs(tenths % 10)
        return whole.toString() + '.' + frac.toString()
    }

    fun png(card: GlassesCard, context: Context? = null): ByteArray {
        val bitmap = draw(card, context) ?: return PngBytes.encode(SIZE, SIZE, IntArray(SIZE * SIZE) { 0xFF000000.toInt() })
        val stream = java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        return stream.toByteArray()
    }

    fun draw(card: GlassesCard, context: Context?): Bitmap? {
        if (context == null) return null
        val argb = IntArray(SIZE * SIZE) { 0xFF000000.toInt() }
        paint(argb, card, context)
        val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(argb, 0, SIZE, 0, 0, SIZE, SIZE)
        return bitmap
    }

    private fun paint(argb: IntArray, card: GlassesCard, context: Context) {
        blit(argb, HudAtlas.header(context), 44, 24)
        blit(argb, HudAtlas.logo(context), 31, 17)
        text(argb, context, WORD, GlassesStrings.WORDMARK, 104, 64, PALE, false)
        if (card.example) text(argb, context, SMALL, GlassesStrings.EXAMPLE, 556, 60, AQUA, true)
        val line = card.glucoseLine
        when {
            line == GlassesStrings.CANT_REACH -> reach(argb, context, line)
            line.startsWith(GlassesStrings.NO_RECENT) -> stale(argb, context, line)
            line.startsWith(GlassesStrings.READS_HIGH) || line.startsWith(GlassesStrings.READS_LOW) -> sensor(argb, context, line, card)
            line == GlassesStrings.CANT_READ -> sentences(argb, context, line, 180, 48)
            line.isNotEmpty() -> reading(argb, context, card, line)
        }
        card.graph?.let { plot(argb, context, it) }
        iob(argb, context, card.iobLine)
    }

    private fun reading(argb: IntArray, context: Context, card: GlassesCard, line: String) {
        val number = line.substringBefore(GlassesStrings.SPACE)
        val rest = line.substringAfter(GlassesStrings.SPACE)
        val unit = rest.substringBefore(GlassesStrings.COMMA_SPACE) + GlassesStrings.COMMA_SPACE.trimEnd()
        val trend = rest.substringAfter(GlassesStrings.COMMA_SPACE, GlassesStrings.EMPTY)
        val color = numberColor(card)
        if (card.colorToken == RangeColor.TIE_DYE) {
            val box = stampBox(argb, context, NUMBER, number, 38, 250)
            dye(argb, box)
        } else {
            text(argb, context, NUMBER, number, 38, 250, color, false)
        }
        val width = measure(context, NUMBER, number)
        text(argb, context, UNIT, unit, 38 + width + 14, 250, MIST, false)
        if (trend.isNotEmpty()) text(argb, context, TREND, trend, 44, 298, MIST, false)
    }

    private fun sensor(argb: IntArray, context: Context, line: String, card: GlassesCard) {
        val prefix = if (line.startsWith(GlassesStrings.READS_HIGH)) GlassesStrings.READS_HIGH else GlassesStrings.READS_LOW
        val title = prefix.trimEnd()
        val age = line.removePrefix(prefix)
        text(argb, context, SENSOR, title, 44, 190, numberColor(card), false)
        text(argb, context, SENTENCE, age, 44, 244, MIST, false)
    }

    private fun stale(argb: IntArray, context: Context, line: String) {
        val head = line.substringBefore(GlassesStrings.PERIOD) + GlassesStrings.PERIOD
        val rest = line.substringAfter(GlassesStrings.PERIOD_SPACE)
        val marker = GlassesStrings.NO_RECENT.substringAfter(GlassesStrings.PERIOD_SPACE)
        val whenRead = rest.removePrefix(marker)
        text(argb, context, SENTENCE, head, 44, 160, MIST, false)
        text(argb, context, SENTENCE, marker.trimEnd(), 44, 208, MIST, false)
        text(argb, context, SENTENCE, whenRead, 44, 256, MIST, false)
    }

    private fun reach(argb: IntArray, context: Context, line: String) {
        val first = line.substringBefore(GlassesStrings.PERIOD)
        val cut = first.lastIndexOf(GlassesStrings.SPACE)
        val left = if (cut < 0) first else first.substring(0, cut)
        val right = if (cut < 0) GlassesStrings.EMPTY else first.substring(cut + 1) + GlassesStrings.PERIOD
        val tail = line.substringAfter(GlassesStrings.PERIOD_SPACE)
        text(argb, context, REACH, left, 44, 250, MIST, false)
        text(argb, context, REACH, right, 44, 303, MIST, false)
        text(argb, context, REACH, tail, 44, 356, MIST, false)
    }

    private fun sentences(argb: IntArray, context: Context, line: String, firstBaseline: Int, gap: Int) {
        val parts = line.split(GlassesStrings.PERIOD_SPACE)
        var baseline = firstBaseline
        for (part in parts) {
            val shown = if (part.endsWith(GlassesStrings.PERIOD)) part else part + GlassesStrings.PERIOD
            text(argb, context, SENTENCE, shown, 44, baseline, MIST, false)
            baseline += gap
        }
    }

    private fun iob(argb: IntArray, context: Context, line: String) {
        if (line.isEmpty()) return
        if (line.contains(GlassesStrings.PERIOD_SPACE)) {
            val parts = line.split(GlassesStrings.PERIOD_SPACE)
            text(argb, context, IOB, parts[0] + GlassesStrings.PERIOD, 44, 508, MIST, false)
            if (parts.size > 1) text(argb, context, IOB, parts[1], 44, 546, MIST, false)
        } else {
            text(argb, context, IOB, line, 44, 546, MIST, false)
        }
    }

    private fun numberColor(card: GlassesCard): Int = when (card.colorToken) {
        RangeColor.ROSE -> ROSE
        RangeColor.AMBER -> AMBER
        RangeColor.GREEN, RangeColor.TIE_DYE -> IN_RANGE_GREEN
        else -> MIST
    }

    private fun plot(argb: IntArray, context: Context, graph: GraphModel) {
        val left = PLOT_LEFT
        val w = PLOT_W
        val h = PLOT_H
        fun sx(at: Long) = timeAxisX(graph.xStart, graph.xEnd, at)
        fun sy(value: Double) = valueY(graph.yMin, graph.yMax, value)
        val marks = axisMarks(graph.yMax <= 40.0)
        val topLine = sy(marks[0].first)
        val high = sy(marks[1].first)
        val low = sy(marks[2].first)
        dash(argb, left, topLine, left + w - 36, 0x8270A0, 2, 6)
        dash(argb, left, high, left + w - 36, AMBER, 8, 6)
        dash(argb, left, low, left + w - 36, ROSE, 8, 6)
        val pins = graph.points.filter { it.pin != 0 }.map { sx(it.at) to sy(it.y) }
        for (segment in graph.segments) {
            line(
                argb,
                sx(graph.points[segment.from].at),
                sy(graph.points[segment.from].y),
                sx(graph.points[segment.to].at),
                sy(graph.points[segment.to].y),
                TRACE,
                pins,
            )
        }
        for (point in graph.points) {
            val x = sx(point.at)
            val y = sy(point.y)
            if (point.pin == 0) dot(argb, x, y, TRACE) else openTriangle(argb, x, y, point.pin == 1, TRACE)
        }
        val labelX = left + w - 4
        text(argb, context, SMALL, marks[0].second, labelX, topLine + 4, SKY, true)
        text(argb, context, SMALL, marks[1].second, labelX, high + 4, SKY, true)
        text(argb, context, SMALL, marks[2].second, labelX, low + 4, SKY, true)
        val axis = PLOT_TOP + h - 4
        val x0 = graph.xStart
        val x1 = graph.xEnd
        text(argb, context, SMALL, GlassesStrings.MINUS + charArrayOf('3', 'h').concatToString(), hourLabelX(x0, x1, 3), axis, SKY, false)
        text(argb, context, SMALL, GlassesStrings.MINUS + charArrayOf('2', 'h').concatToString(), hourLabelX(x0, x1, 2), axis, SKY, false)
        text(argb, context, SMALL, GlassesStrings.MINUS + charArrayOf('1', 'h').concatToString(), hourLabelX(x0, x1, 1), axis, SKY, false)
        text(argb, context, SMALL, charArrayOf('n', 'o', 'w').concatToString(), hourLabelX(x0, x1, 0), axis, SKY, false)
    }

    private fun text(
        argb: IntArray,
        context: Context,
        style: Int,
        value: String,
        x: Int,
        baseline: Int,
        rgb: Int,
        alignRight: Boolean,
    ): Int {
        val width = measure(context, style, value)
        var pen = if (alignRight) x - width else x
        val sheet = HudAtlas.sheet(context)
        for (ch in value) {
            val glyph = HudAtlas.glyph(context, style, ch) ?: continue
            tint(argb, sheet, glyph, pen, baseline, rgb)
            pen += glyph.advance
        }
        return width
    }

    private fun measure(context: Context, style: Int, value: String): Int {
        var width = 0
        for (ch in value) width += HudAtlas.glyph(context, style, ch)?.advance ?: 0
        return width
    }

    private fun stampBox(argb: IntArray, context: Context, style: Int, value: String, x: Int, baseline: Int): IntArray {
        val width = measure(context, style, value)
        text(argb, context, style, value, x, baseline, 0xFFFFFF, false)
        return intArrayOf(x, baseline - 120, x + width, baseline + 20)
    }

    private fun dye(argb: IntArray, box: IntArray) {
        val minX = box[0].coerceIn(0, SIZE - 1)
        val minY = box[1].coerceIn(0, SIZE - 1)
        val maxX = box[2].coerceIn(0, SIZE - 1)
        val maxY = box[3].coerceIn(0, SIZE - 1)
        val rad = Math.toRadians(TieDyeConfig.TIEDYE_ANGLE_DEG)
        val dx = sin(rad)
        val dy = -cos(rad)
        val cx = (minX + maxX) / 2.0
        val cy = (minY + maxY) / 2.0
        val half = abs((maxX - minX) / 2.0 * dx) + abs((maxY - minY) / 2.0 * dy)
        val lut = IntArray(1024) { TieDyeMath.colorAt(it / 1023.0) }
        for (y in minY..maxY) {
            for (x in minX..maxX) {
                val index = y * SIZE + x
                if ((argb[index] and 0xFFFFFF) != 0xFFFFFF) continue
                val t = if (half == 0.0) 0.5 else ((x - cx) * dx + (y - cy) * dy) / (2.0 * half) + 0.5
                val slot = (t.coerceIn(0.0, 1.0) * 1023.0).roundToInt().coerceIn(0, 1023)
                argb[index] = (0xFF shl 24) or lut[slot]
            }
        }
    }

    private fun tint(argb: IntArray, sheet: Bitmap, glyph: HudGlyph, pen: Int, baseline: Int, rgb: Int) {
        val destX = pen - glyph.baseX
        val destY = baseline - glyph.baseY
        val rr = (rgb shr 16) and 255
        val gg = (rgb shr 8) and 255
        val bb = rgb and 255
        for (y in 0 until glyph.h) {
            val dy = destY + y
            if (dy !in 0 until SIZE) continue
            for (x in 0 until glyph.w) {
                val dx = destX + x
                if (dx !in 0 until SIZE) continue
                val src = sheet.getPixel(glyph.x + x, glyph.y + y)
                val a = src ushr 24
                if (a == 0) continue
                argb[dy * SIZE + dx] = (0xFF shl 24) or ((rr * a / 255) shl 16) or ((gg * a / 255) shl 8) or (bb * a / 255)
            }
        }
    }

    private fun blit(argb: IntArray, bitmap: Bitmap, x0: Int, y0: Int) {
        for (y in 0 until bitmap.height) {
            val dy = y0 + y
            if (dy !in 0 until SIZE) continue
            for (x in 0 until bitmap.width) {
                val dx = x0 + x
                if (dx !in 0 until SIZE) continue
                val color = bitmap.getPixel(x, y)
                val alpha = color ushr 24
                if (alpha == 0) continue
                val dst = argb[dy * SIZE + dx]
                val inv = 255 - alpha
                val r = ((color shr 16) and 255) * alpha + ((dst shr 16) and 255) * inv
                val g = ((color shr 8) and 255) * alpha + ((dst shr 8) and 255) * inv
                val b = (color and 255) * alpha + (dst and 255) * inv
                argb[dy * SIZE + dx] = (0xFF shl 24) or ((r / 255) shl 16) or ((g / 255) shl 8) or (b / 255)
            }
        }
    }

    private fun dash(argb: IntArray, x0: Int, y: Int, x1: Int, rgb: Int, on: Int, off: Int) {
        var x = x0
        var draw = true
        var left = on
        while (x <= x1) {
            if (draw && y in 0 until SIZE) argb[y * SIZE + x] = (0xFF shl 24) or rgb
            x += 1
            left -= 1
            if (left <= 0) {
                draw = !draw
                left = if (draw) on else off
            }
        }
    }

    private fun line(
        argb: IntArray,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
        rgb: Int,
        avoid: List<Pair<Int, Int>> = emptyList(),
    ) {
        val steps = maxOf(kotlin.math.abs(x1 - x0), kotlin.math.abs(y1 - y0), 1)
        for (i in 0..steps) {
            val x = x0 + (x1 - x0) * i / steps
            val y = y0 + (y1 - y0) * i / steps
            if (avoid.any { kotlin.math.abs(it.first - x) <= 6 && kotlin.math.abs(it.second - y) <= 8 }) continue
            dot(argb, x, y, rgb)
        }
    }

    private fun openTriangle(argb: IntArray, x: Int, y: Int, up: Boolean, rgb: Int) {
        val dir = if (up) 1 else -1
        val baseY = y + dir * 11
        hairline(argb, x, y, x - 7, baseY, rgb)
        hairline(argb, x, y, x + 7, baseY, rgb)
        hairline(argb, x - 7, baseY, x + 7, baseY, rgb)
    }

    private fun hairline(argb: IntArray, x0: Int, y0: Int, x1: Int, y1: Int, rgb: Int) {
        val steps = maxOf(kotlin.math.abs(x1 - x0), kotlin.math.abs(y1 - y0), 1)
        val color = (0xFF shl 24) or rgb
        for (i in 0..steps) {
            val x = x0 + (x1 - x0) * i / steps
            val y = y0 + (y1 - y0) * i / steps
            if (x in 0 until SIZE && y in 0 until SIZE) argb[y * SIZE + x] = color
        }
    }

    private fun dot(argb: IntArray, x: Int, y: Int, rgb: Int) {
        for (dy in -1..1) {
            for (dx in -1..1) {
                val px = x + dx
                val py = y + dy
                if (px in 0 until SIZE && py in 0 until SIZE) argb[py * SIZE + px] = (0xFF shl 24) or rgb
            }
        }
    }
}
