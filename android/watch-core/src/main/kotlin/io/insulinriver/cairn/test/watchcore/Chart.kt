package io.insulinriver.cairn.test.watchcore

import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class XLabel(val hoursAgo: Double, val text: String, val centerX: Double, val left: Double, val right: Double)

data class AxisResult(val labels: List<XLabel>, val dropped: List<String>)

fun hourLabel(hour24: Int, mode24: Boolean): String {
    val h = Math.floorMod(hour24, 24)
    if (mode24) return "%02d".format(h)
    val h12 = if (h % 12 == 0) 12 else h % 12
    return "$h12${if (h < 12) "am" else "pm"}"
}

fun curveX(hoursAgo: Double): Double {
    val w = Layout.CHART_R - Layout.CHART_L
    return Layout.CHART_L + Layout.INSET_L +
        (1.0 - hoursAgo / 3.0) * (w - Layout.INSET_L - Layout.INSET)
}

fun curveY(mgdl: Double, scale: ChartScale = chartScale(emptyList())): Double = scale.pixelY(mgdl)

fun axisLabels(hour: Int, minute: Int, mode24: Boolean, ambient: Boolean = false): AxisResult {
    val nowMin = hour * 60 + minute
    val cands = ArrayList<Pair<Double, String>>()
    for (k in 0..3) {
        val tMin = (nowMin / 60 - k) * 60
        val ago = (nowMin - tMin) / 60.0
        if (ago >= 0.0 && ago <= 3.0 + 1e-9) {
            cands += (-ago) to hourLabel(Math.floorMod(tMin / 60, 24), mode24)
        }
    }
    cands.sortBy { it.first }
    return dropCloseLabels(cands.map { -it.first to it.second }, ambient)
}

/**
 * Civil hours that actually occur in [zone] during the three hours ending at [now].
 * A spring-forward gap is not labelled.
 */
fun civilHourLabels(now: ZonedDateTime, mode24: Boolean, ambient: Boolean = false): AxisResult {
    val start = now.minusHours(3)
    val labels = ArrayList<Pair<Double, String>>()
    var cursor = now.withMinute(0).withSecond(0).withNano(0)
    val rules = now.zone.rules
    repeat(4) {
        val gap = rules.getValidOffsets(cursor.toLocalDateTime()).isEmpty()
        if (!gap && !cursor.isAfter(now) && !cursor.isBefore(start)) {
            val ago = java.time.Duration.between(cursor, now).toMillis() / 3_600_000.0
            if (ago >= 0.0 && ago <= 3.0 + 1e-6) {
                labels += ago to hourLabel(cursor.hour, mode24)
            }
        }
        cursor = cursor.minusHours(1)
    }
    labels.sortBy { -it.first }
    return dropCloseLabels(labels, ambient)
}

private fun dropCloseLabels(leftToRightAgo: List<Pair<Double, String>>, ambient: Boolean): AxisResult {
    val dropped = ArrayList<String>()
    var current = leftToRightAgo
    while (true) {
        val geo = placeLabels(current, ambient)
        var bad: Int? = null
        for (i in 0 until geo.size - 1) {
            if (geo[i + 1].left - geo[i].right < 4.0) {
                bad = i
                break
            }
        }
        if (bad == null) return AxisResult(geo, dropped)
        dropped += current[bad].second
        current = current.filterIndexed { index, _ -> index != bad }
    }
}

private fun placeLabels(items: List<Pair<Double, String>>, ambient: Boolean): List<XLabel> {
    val padX = if (ambient) 0.0 else 3.5
    val padY = if (ambient) 0.0 else 2.0
    val clear = Layout.SUN_R + if (ambient) 10.0 else 4.0
    val labelCy = Layout.HOUR_LABEL_CY
    return items.map { (ago, text) ->
        val bw = InkWidths.width(text)
        val bh = InkWidths.height(text)
        var cx = curveX(ago)
        val step = if (cx >= Layout.SUN_X) -0.5 else 0.5
        var guard = 0
        while (guard < 240) {
            val left = cx - bw / 2.0 - padX
            val right = cx + bw / 2.0 + padX
            val top = labelCy - bh / 2.0 - padY
            val bot = labelCy + bh / 2.0 + padY
            val sx = min(max(Layout.SUN_X, left), right)
            val sy = min(max(Layout.SUN_Y, top), bot)
            val clearOfSun = (sx - Layout.SUN_X) * (sx - Layout.SUN_X) + (sy - Layout.SUN_Y) * (sy - Layout.SUN_Y) >= clear * clear
            if (clearOfSun) break
            cx -= step
            guard += 1
        }
        val left = cx - bw / 2.0 - padX
        val right = cx + bw / 2.0 + padX
        XLabel(ago, text, cx, left, right)
    }
}

data class Sample(val dateMillis: Long, val mgdl: Double)

data class ChartPoint(
    val x: Double,
    val y: Double,
    val mgdl: Double,
    val mark: PlotMark = PlotMark.READING,
)

fun chartPoints(
    samples: List<Sample>,
    nowMillis: Long,
    gapMillis: Long = CHART_GAP_MILLIS,
    scale: ChartScale? = null,
): List<List<ChartPoint>> {
    val windowStart = nowMillis - 3L * 60L * 60L * 1000L
    val inWindow = samples.filter { it.dateMillis in windowStart..nowMillis }.sortedBy { it.dateMillis }
    if (inWindow.isEmpty()) return emptyList()
    val axis = scale ?: chartScale(inWindow.map { it.mgdl })
    val runs = ArrayList<List<ChartPoint>>()
    var numeric = ArrayList<Sample>()
    fun flushNumeric() {
        if (numeric.isEmpty()) return
        val knots = numeric.map { sample ->
            val ago = (nowMillis - sample.dateMillis) / 3_600_000.0
            ChartPoint(curveX(ago), axis.pixelY(sample.mgdl), sample.mgdl, PlotMark.READING)
        }
        val yTop = axis.pixelY(axis.yHi)
        val yBot = axis.pixelY(axis.yLo)
        val lo = min(yTop, yBot)
        val hi = max(yTop, yBot)
        runs += catmull(knots).map { point ->
            if (point.y in lo..hi) point else point.copy(y = point.y.coerceIn(lo, hi))
        }
        numeric = ArrayList()
    }
    for (sample in inWindow) {
        val sent = sentinelOf(sample.mgdl)
        if (sent != null) {
            flushNumeric()
            val ago = (nowMillis - sample.dateMillis) / 3_600_000.0
            val mark = if (sent == Sentinel.LOW) PlotMark.LOW_SENTINEL else PlotMark.HIGH_SENTINEL
            runs += listOf(ChartPoint(curveX(ago), axis.edgeY(sent), sample.mgdl, mark))
            continue
        }
        if (numeric.isNotEmpty() && sample.dateMillis - numeric.last().dateMillis > gapMillis) flushNumeric()
        numeric += sample
    }
    flushNumeric()
    return runs
}

fun catmull(knots: List<ChartPoint>, per: Int = 24): List<ChartPoint> {
    if (knots.size < 2) return knots
    val p = listOf(knots.first()) + knots + listOf(knots.last())
    val out = ArrayList<ChartPoint>()
    for (i in 1 until p.size - 2) {
        val p0 = p[i - 1]
        val p1 = p[i]
        val p2 = p[i + 1]
        val p3 = p[i + 2]
        val steps = if (i < p.size - 3) per else per + 1
        for (s in 0 until steps) {
            val t = s / per.toDouble()
            val t2 = t * t
            val t3 = t2 * t
            fun coord(a: Double, b: Double, c: Double, d: Double) =
                0.5 * ((2 * b) + (-a + c) * t + (2 * a - 5 * b + 4 * c - d) * t2 + (-a + 3 * b - 3 * c + d) * t3)
            val mg = p1.mgdl + (p2.mgdl - p1.mgdl) * t
            out += ChartPoint(coord(p0.x, p1.x, p2.x, p3.x), coord(p0.y, p1.y, p2.y, p3.y), mg)
        }
    }
    return out
}

fun axisKey(hour: Int, minute: Int, mode24: Boolean): String =
    axisLabels(hour, minute, mode24).labels.joinToString(",") { it.text }

data class LitStats(val circlePixels: Int, val litPixels: Int, val binaryPercent: Double, val meanPercent: Double)

fun illumination(pixels: IntArray, n: Int): LitStats {
    val radius = (n - 1) / 2.0 - 0.5
    val cx = (n - 1) / 2.0
    var circle = 0
    var lit = 0
    var sum = 0.0
    for (y in 0 until n) {
        for (x in 0 until n) {
            val dx = x - cx
            val dy = y - cy(cx)
            if (dx * dx + dy * dy > radius * radius) continue
            circle += 1
            val p = pixels[y * n + x]
            val a = (p ushr 24) and 0xFF
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            sum += (r + g + b) / 3.0
            if (a > 16 && max(r, max(g, b)) >= 16) lit += 1
        }
    }
    val binary = if (circle == 0) 0.0 else 100.0 * lit / circle
    val mean = if (circle == 0) 0.0 else 100.0 * (sum / circle) / 255.0
    return LitStats(circle, lit, binary, mean)
}

private fun cy(cx: Double) = cx

fun candyRedCount(pixels: IntArray, n: Int = Layout.FACE, region: IntArray? = null): Int {
    var count = 0
    val left = region?.get(0) ?: 0
    val top = region?.get(1) ?: 0
    val right = region?.get(2) ?: (n - 1)
    val bottom = region?.get(3) ?: (n - 1)
    for (y in top..bottom) {
        for (x in left..right) {
            if (x !in 0 until n || y !in 0 until n) continue
            val p = pixels[y * n + x]
            val a = (p ushr 24) and 0xFF
            if (a <= 16) continue
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            if (r > 180 && g < 40 && b < 70 && r > g * 3) count += 1
        }
    }
    return count
}

fun renderChart(
    samples: List<Sample>,
    nowMillis: Long,
    ambient: Boolean,
    neutral: Boolean,
    zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    mode24: Boolean = false,
    labels: Boolean = true,
): IntArray {
    val n = Layout.FACE
    val pixels = IntArray(n * n)
    val windowStart = nowMillis - 3L * 60L * 60L * 1000L
    val scale = chartScale(samples.filter { it.dateMillis in windowStart..nowMillis }.map { it.mgdl })
    val x0 = Layout.CHART_L + 6
    val x1 = Layout.CHART_R - 6
    val yHi = scale.pixelY(Layout.BAND_HI)
    val yLo = scale.pixelY(Layout.BAND_LO)
    if (!ambient) {
        val band = Palette.DEEP_RIVER.packed(96)
        fillRect(pixels, n, x0, yHi, x1, yLo, band)
    }
    val rail = if (ambient) Palette.CREAM.packed(70) else Palette.SKY.packed(150)
    hline(pixels, n, x0, x1, yHi, rail)
    hline(pixels, n, x0, x1, yLo, rail)
    val runs = chartPoints(samples, nowMillis, scale = scale)
    val latest = runs.indexOfLast { run -> run.any { it.mark == PlotMark.READING } }
    val coreWidth = if (ambient) 2.6 else 8.2
    val edgeWidth = if (ambient) 3.8 else 11.0
    val casing = if (ambient) Palette.BLACK.packed() else Palette.NIGHT.packed()
    // Night edge first, for every segment, then the coloured core on top.
    // A later segment's edge must not paint over an earlier segment's core.
    for (run in runs) {
        if (run.size == 1 && run[0].mark != PlotMark.READING) continue
        for (i in 0 until run.size - 1) {
            stroke(pixels, n, run[i].x, run[i].y, run[i + 1].x, run[i + 1].y, casing, edgeWidth)
        }
    }
    for (run in runs) {
        if (run.size == 1 && run[0].mark != PlotMark.READING) continue
        for (i in 0 until run.size - 1) {
            val col = if (neutral) Palette.STALE else traceCoreColor(run[i].mgdl)
            val drawn = if (ambient) col.dim(0.88) else col
            stroke(pixels, n, run[i].x, run[i].y, run[i + 1].x, run[i + 1].y, drawn.packed(), coreWidth)
        }
    }
    for ((index, run) in runs.withIndex()) {
        val end = run.last()
        if (end.mark == PlotMark.LOW_SENTINEL || end.mark == PlotMark.HIGH_SENTINEL) {
            val col = when {
                neutral -> Palette.STALE
                end.mark == PlotMark.LOW_SENTINEL -> Palette.CANDY_LIT
                else -> Palette.SKY
            }
            val drawn = if (ambient) col.dim(0.88) else col
            hollowDiamond(pixels, n, end.x, end.y, if (ambient) 3.6 else 6.4, drawn.packed())
        } else if (index == latest) {
            val dot = if (neutral) Palette.STALE else if (ambient) traceCoreColor(end.mgdl).dim(0.90) else traceCoreColor(end.mgdl)
            endDotRing(pixels, n, end.x, end.y, dot, ambient)
        } else {
            val dot = if (neutral) Palette.STALE else if (ambient) traceCoreColor(end.mgdl).dim(0.90) else traceCoreColor(end.mgdl)
            disc(pixels, n, end.x, end.y, if (ambient) 2.2 else 4.6, dot.packed())
        }
    }
    if (labels) paintChartChrome(pixels, n, nowMillis, ambient, zone, mode24, scale)
    return pixels
}

/** Night disc, sky ring, coloured centre. Marks the latest reading. */
private fun endDotRing(px: IntArray, n: Int, x: Double, y: Double, color: Rgb, ambient: Boolean) {
    if (ambient) {
        disc(px, n, x, y, 4.4, Palette.BLACK.packed())
        disc(px, n, x, y, 3.0, Palette.CREAM.packed())
        disc(px, n, x, y, 1.6, color.packed())
    } else {
        disc(px, n, x, y, 10.0, Palette.NIGHT.packed())
        disc(px, n, x, y, 7.2, Palette.SKY.packed())
        disc(px, n, x, y, 4.6, color.packed())
    }
}

fun renderHotRod(wide: Boolean, ambient: Boolean, plateDim: Double): IntArray {
    val n = Layout.FACE
    val pixels = IntArray(n * n)
    val plate = if (wide) Layout.HOTROD_LOW_PLATE else Layout.HOTROD_PLATE
    val w = Layout.HOTROD_W
    val outer = doubleArrayOf(plate[0] - w, plate[1] - w, plate[2] + w, plate[3] + w)
    val c = Layout.HOTROD_C
    if (ambient) {
        strokeOctagon(pixels, n, outer, c + w, Palette.SILVER_LIGHT.packed(), 2.0)
        strokeOctagon(pixels, n, plate, c, Palette.SILVER_DARK.packed(), 1.5)
        return pixels
    }
    fillOctagon(pixels, n, outer, c + w, Palette.SILVER_LIGHT.packed())
    val candy = Palette.CANDY_LIT.dim(plateDim)
    fillOctagon(pixels, n, plate, c, candy.packed())
    val inset = 8.0
    val wellBox = doubleArrayOf(plate[0] + inset, plate[1] + inset, plate[2] - inset, plate[3] - inset)
    fillOctagon(pixels, n, wellBox, max(4.0, c - 4), Palette.WELL.dim(plateDim).packed())
    return pixels
}

private fun fillRect(px: IntArray, n: Int, x0: Double, y0: Double, x1: Double, y1: Double, color: Int) {
    val left = min(x0, x1).roundToInt().coerceIn(0, n - 1)
    val right = max(x0, x1).roundToInt().coerceIn(0, n - 1)
    val top = min(y0, y1).roundToInt().coerceIn(0, n - 1)
    val bot = max(y0, y1).roundToInt().coerceIn(0, n - 1)
    for (y in top..bot) for (x in left..right) px[y * n + x] = color
}

private fun hline(px: IntArray, n: Int, x0: Double, x1: Double, y: Double, color: Int) {
    fillRect(px, n, x0, y, x1, y, color)
}

private fun disc(px: IntArray, n: Int, cx: Double, cy: Double, r: Double, color: Int) {
    val r2 = r * r
    val x0 = (cx - r).toInt().coerceIn(0, n - 1)
    val x1 = (cx + r).toInt().coerceIn(0, n - 1)
    val y0 = (cy - r).toInt().coerceIn(0, n - 1)
    val y1 = (cy + r).toInt().coerceIn(0, n - 1)
    for (y in y0..y1) for (x in x0..x1) {
        val dx = x - cx
        val dy = y - cy
        if (dx * dx + dy * dy <= r2) px[y * n + x] = color
    }
}

private fun stroke(px: IntArray, n: Int, x0: Double, y0: Double, x1: Double, y1: Double, color: Int, width: Double) {
    val steps = max(1, (abs(x1 - x0) + abs(y1 - y0)).toInt())
    val r = width / 2.0
    for (i in 0..steps) {
        val t = i / steps.toDouble()
        disc(px, n, x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, r, color)
    }
}

private fun inOctagon(x: Double, y: Double, box: DoubleArray, c: Double): Boolean {
    val l = box[0]
    val t = box[1]
    val r = box[2]
    val b = box[3]
    if (x < l || x > r || y < t || y > b) return false
    if (x < l + c && y < t + c && (l + c - x) + (t + c - y) > c) return false
    if (x > r - c && y < t + c && (x - (r - c)) + (t + c - y) > c) return false
    if (x < l + c && y > b - c && (l + c - x) + (y - (b - c)) > c) return false
    if (x > r - c && y > b - c && (x - (r - c)) + (y - (b - c)) > c) return false
    return true
}

private fun fillOctagon(px: IntArray, n: Int, box: DoubleArray, c: Double, color: Int) {
    val l = box[0].toInt().coerceIn(0, n - 1)
    val t = box[1].toInt().coerceIn(0, n - 1)
    val r = box[2].toInt().coerceIn(0, n - 1)
    val b = box[3].toInt().coerceIn(0, n - 1)
    for (y in t..b) for (x in l..r) {
        if (inOctagon(x.toDouble(), y.toDouble(), box, c)) px[y * n + x] = color
    }
}

private fun strokeOctagon(px: IntArray, n: Int, box: DoubleArray, c: Double, color: Int, width: Double) {
    val l = (box[0] - width).toInt().coerceIn(0, n - 1)
    val t = (box[1] - width).toInt().coerceIn(0, n - 1)
    val r = (box[2] + width).toInt().coerceIn(0, n - 1)
    val b = (box[3] + width).toInt().coerceIn(0, n - 1)
    for (y in t..b) for (x in l..r) {
        val on = inOctagon(x.toDouble(), y.toDouble(), box, c)
        val inner = inOctagon(x.toDouble(), y.toDouble(), doubleArrayOf(box[0] + width, box[1] + width, box[2] - width, box[3] - width), max(1.0, c - width))
        if (on && !inner) px[y * n + x] = color
    }
}

fun paintTrendArrow(
    pixels: IntArray,
    w: Int,
    h: Int,
    originX: Double,
    originY: Double,
    length: Double,
    angleDeg: Double,
    width: Double,
    color: Int,
) {
    val ang = Math.toRadians(angleDeg)
    val ux = kotlin.math.cos(ang)
    val uy = kotlin.math.sin(ang)
    val pxv = -uy
    val pyv = ux
    val tipX = originX + ux * length
    val tipY = originY + uy * length
    val headLen = length * 0.52
    val headW = width * 2.15
    val baseX = tipX - ux * headLen
    val baseY = tipY - uy * headLen
    val hw = width * 0.55
    val shaftX = tipX - ux * headLen * 0.55
    val shaftY = tipY - uy * headLen * 0.55
    fillTriangle(
        pixels, w, h, color,
        tipX, tipY,
        baseX + pxv * headW, baseY + pyv * headW,
        baseX - pxv * headW, baseY - pyv * headW,
    )
    fillTriangle(
        pixels, w, h, color,
        originX + pxv * hw, originY + pyv * hw,
        originX - pxv * hw, originY - pyv * hw,
        shaftX - pxv * hw, shaftY - pyv * hw,
    )
    fillTriangle(
        pixels, w, h, color,
        originX + pxv * hw, originY + pyv * hw,
        shaftX - pxv * hw, shaftY - pyv * hw,
        shaftX + pxv * hw, shaftY + pyv * hw,
    )
    discBox(pixels, w, h, originX, originY, hw, color)
}

private fun fillTriangle(
    px: IntArray,
    w: Int,
    h: Int,
    color: Int,
    ax: Double,
    ay: Double,
    bx: Double,
    by: Double,
    cx: Double,
    cy: Double,
) {
    val minX = min(ax, min(bx, cx)).toInt().coerceIn(0, w - 1)
    val maxX = max(ax, max(bx, cx)).toInt().coerceIn(0, w - 1)
    val minY = min(ay, min(by, cy)).toInt().coerceIn(0, h - 1)
    val maxY = max(ay, max(by, cy)).toInt().coerceIn(0, h - 1)
    val area = (bx - ax) * (cy - ay) - (cx - ax) * (by - ay)
    if (kotlin.math.abs(area) < 1e-6) return
    for (y in minY..maxY) for (x in minX..maxX) {
        val pxv = x + 0.5
        val pyv = y + 0.5
        val w0 = (bx - ax) * (pyv - ay) - (pxv - ax) * (by - ay)
        val w1 = (cx - bx) * (pyv - by) - (pxv - bx) * (cy - by)
        val w2 = (ax - cx) * (pyv - cy) - (pxv - cx) * (ay - cy)
        val inside = if (area > 0) w0 >= 0 && w1 >= 0 && w2 >= 0 else w0 <= 0 && w1 <= 0 && w2 <= 0
        if (inside) px[y * w + x] = color
    }
}

private fun discBox(px: IntArray, w: Int, h: Int, cx: Double, cy: Double, r: Double, color: Int) {
    val r2 = r * r
    val x0 = (cx - r).toInt().coerceIn(0, w - 1)
    val x1 = (cx + r).toInt().coerceIn(0, w - 1)
    val y0 = (cy - r).toInt().coerceIn(0, h - 1)
    val y1 = (cy + r).toInt().coerceIn(0, h - 1)
    for (y in y0..y1) for (x in x0..x1) {
        val dx = x - cx
        val dy = y - cy
        if (dx * dx + dy * dy <= r2) px[y * w + x] = color
    }
}

private fun hollowDiamond(px: IntArray, n: Int, cx: Double, cy: Double, r: Double, color: Int) {
    val inner = r * 0.42
    val x0 = (cx - r).toInt().coerceIn(0, n - 1)
    val x1 = (cx + r).toInt().coerceIn(0, n - 1)
    val y0 = (cy - r).toInt().coerceIn(0, n - 1)
    val y1 = (cy + r).toInt().coerceIn(0, n - 1)
    for (y in y0..y1) for (x in x0..x1) {
        val d = kotlin.math.abs(x - cx) + kotlin.math.abs(y - cy)
        if (d <= r && d >= inner) px[y * n + x] = color
    }
}

fun argb(pixels: IntArray, x: Int, y: Int, n: Int = Layout.FACE): Int = pixels[y * n + x]

fun crop(pixels: IntArray, n: Int, x: Int, y: Int, w: Int, h: Int): IntArray {
    val out = IntArray(w * h)
    for (row in 0 until h) {
        val src = (y + row) * n + x
        if (y + row in 0 until n && x >= 0 && x + w <= n) {
            pixels.copyInto(out, row * w, src, src + w)
        }
    }
    return out
}

fun ZoneId.nowAt(year: Int, month: Int, day: Int, hour: Int, minute: Int): ZonedDateTime =
    ZonedDateTime.of(year, month, day, hour, minute, 0, 0, this)
