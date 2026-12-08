package io.insulinriver.cairn.test.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import io.insulinriver.cairn.test.R
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import io.insulinriver.cairn.test.ui.theme.plotStrokeColor
import io.insulinriver.cairn.test.ui.theme.toMgDl
import io.insulinriver.cairn.test.model.ChartModel
import io.insulinriver.cairn.test.model.GlucosePoint
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

data class ChartLabelBox(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

val ChartLabelBoxesKey = SemanticsPropertyKey<List<ChartLabelBox>>("ChartLabelBoxes")

@Composable
fun GlucoseChart(
    chart: ChartModel,
    showEmptyCopy: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val darkPlot = isSystemInDarkTheme()
    val plot = if (darkPlot) LongboardColors.NightIndigo else LongboardColors.Paper
    val axis = if (darkPlot) LongboardColors.PaleSky else LongboardColors.NightIndigo
    val typeface = remember {
        try {
            ResourcesCompat.getFont(context, R.font.inter)
        } catch (_: Exception) {
            null
        }
    }
    var drawnLabels by remember { mutableStateOf(emptyList<ChartLabelBox>()) }
    Canvas(modifier.clipToBounds().semantics { set(ChartLabelBoxesKey, drawnLabels) }) {
        drawRect(plot)
        val labelPx = 10.sp.toPx()
        val found = ArrayList<ChartLabelBox>()
        fun paintLabel(text: String, x: Float, y: Float, size: Float, color: Color, align: Paint.Align = Paint.Align.LEFT) {
            found += drawLabel(typeface, text, x, y, size, color, align)
        }
        val measure = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = labelPx
            if (typeface != null) this.typeface = typeface
        }
        val left = listOf("250", "180", "100", "70", "54").maxOf { measure.measureText(it) } + 8.dp.toPx()
        val right = size.width - 8.dp.toPx()
        val top = 8.dp.toPx()
        val axisH = 16.dp.toPx()
        val plotBottom = size.height - axisH
        if (chart.points.isEmpty() && chart.forecast.isEmpty()) {
            if (showEmptyCopy) {
                paintLabel("No readings in this window.", size.width / 2f, size.height / 2f, labelPx, axis, Paint.Align.CENTER)
            }
            if (found != drawnLabels) drawnLabels = found
            return@Canvas
        }
        val values = chart.points.map { it.value } +
            chart.forecast.flatMap { line -> line.points.map { it.value } } +
            listOfNotNull(chart.thresholds?.targetTop, chart.thresholds?.targetBottom)
        var minV = values.min()
        var maxV = values.max()
        val mmolAxis = mmolBand(chart)
        val range = glucoseAxis(values, mmolAxis)
        minV = range.first
        maxV = range.second
        val plotTopInset = 28.dp.toPx()
        val plotTop = top + plotTopInset
        fun yOf(v: Double): Float = glucoseY(v, minV, maxV, plotTop, plotBottom)
        val startMs = chart.windowStart.toEpochMilli()
        val endMs = chart.forecastEnd.toEpochMilli().coerceAtLeast(startMs + 1)
        fun xOf(at: Instant): Float {
            val u = (at.toEpochMilli() - startMs).toFloat() / (endMs - startMs)
            return left + u.coerceIn(0f, 1f) * (right - left)
        }
        val lowBand = if (mmolBand(chart)) 70.0 / 18.0 else 70.0
        val highBand = if (mmolBand(chart)) 180.0 / 18.0 else 180.0
        val yTop = yOf(highBand)
        val yBot = yOf(lowBand)
        drawRect(
            if (darkPlot) LongboardColors.DeepRiver else LongboardColors.Mint,
            topLeft = Offset(left, minOf(yTop, yBot)),
            size = Size(right - left, kotlin.math.abs(yBot - yTop)),
        )
        val mmol = chart.units?.lowercase()?.startsWith("mmol") == true
        val step = when {
            mmol && maxV - minV > 10 -> 4.0
            mmol -> 2.0
            maxV - minV > 250 -> 100.0
            else -> 50.0
        }
        val grid = LongboardColors.MauveHaze
        val yLabelTops = ArrayList<Float>()
        fun paintY(text: String, y: Float) {
            val top = y - labelPx
            val gap = 2.dp.toPx()
            if (yLabelTops.any { kotlin.math.abs(it - top) < labelPx + gap }) return
            yLabelTops += top
            paintLabel(text, left - 4.dp.toPx(), y, labelPx, axis, Paint.Align.RIGHT)
        }
        listOf(70.0, 180.0, 250.0, 54.0).forEach { mark ->
            val shown = if (mmol) mark / 18.0 else mark
            val y = glucoseTickY(shown, minV, maxV, plotTop, plotBottom) ?: return@forEach
            val label = if (mmol) String.format(java.util.Locale.US, "%.1f", shown) else mark.toInt().toString()
            paintY(label, y)
        }
        var tick = ceil(minV / step) * step
        var guard = 0
        while (tick <= maxV && guard < 8) {
            val y = yOf(tick)
            drawLine(grid, Offset(left, y), Offset(right, y), strokeWidth = 1f)
            val label = if (mmol && step < 4.0) String.format(java.util.Locale.US, "%.0f", tick) else tick.roundToInt().toString()
            paintY(label, y + labelPx * 0.35f)
            tick += step
            guard += 1
        }
        var lastHourRight = -10000f
        hourTicks(chart.windowStart, chart.forecastEnd, chart.zone).forEach { at ->
            val x = xOf(at)
            drawLine(grid, Offset(x, plotTop), Offset(x, plotBottom), strokeWidth = 1f)
            val hour = DateTimeFormatter.ofPattern("HH").withZone(chart.zone).format(at)
            val half = hour.length * labelPx * 0.55f
            if (x - half > lastHourRight + 4f) {
                paintLabel(hour, x, size.height - labelPx * 0.35f - 2f, labelPx, axis, Paint.Align.CENTER)
                lastHourRight = x + half
            }
        }
        val guide = chart.forecast.firstOrNull { it.name == "IOB" } ?: chart.forecast.firstOrNull()
        if (guide != null && guide.points.size >= 2) {
            val path = pathOf(guide.points, ::xOf, ::yOf)
            drawPath(
                path,
                LongboardColors.AmberGold,
                style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
            )
        }
        val strokeW = 3.dp.toPx()
        chart.points.zipWithNext().forEach { (a, b) ->
            if (a.value == b.value) {
                val y = yOf(a.value)
                drawLine(
                    plotStrokeColor(toMgDl(a.value, mmol)),
                    Offset(xOf(a.at), y),
                    Offset(xOf(b.at), y),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round,
                )
            } else {
                splitAtThresholds(a.value, b.value, lowBand, highBand).forEach { (v0, v1) ->
                    val span = (b.value - a.value).takeIf { it != 0.0 } ?: 1.0
                    val t0 = (v0 - a.value) / span
                    val t1 = (v1 - a.value) / span
                    val x0 = xOf(a.at) + (xOf(b.at) - xOf(a.at)) * t0.toFloat()
                    val x1 = xOf(a.at) + (xOf(b.at) - xOf(a.at)) * t1.toFloat()
                    val mid = (v0 + v1) / 2.0
                    drawLine(
                        plotStrokeColor(toMgDl(mid, mmol)),
                        Offset(x0, yOf(v0)),
                        Offset(x1, yOf(v1)),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        chart.points.lastOrNull()?.let { point ->
            val center = Offset(xOf(point.at), yOf(point.value))
            if (darkPlot) {
                drawCircle(LongboardColors.PaleSky, 5.dp.toPx(), center)
                drawCircle(LongboardColors.NightIndigo, 2.25.dp.toPx(), center)
            } else {
                drawCircle(LongboardColors.NightIndigo, 5.dp.toPx(), center)
                drawCircle(LongboardColors.Paper, 2.25.dp.toPx(), center)
            }
        }
        val future = chart.forecast.flatMap { it.points }.filter { it.at.isAfter(chart.windowEnd) }
        future.forEach { point ->
            drawCircle(LongboardColors.MauveHaze, 2.4.dp.toPx(), Offset(xOf(point.at), yOf(point.value)))
        }
        chart.boluses.forEach { bolus ->
            val x = xOf(bolus.at)
            val y = yAt(chart.points, bolus.at, ::yOf) ?: (plotBottom - 8.dp.toPx())
            val s = 4.dp.toPx()
            val tri = Path().apply {
                moveTo(x, y - s)
                lineTo(x + s, y + s)
                lineTo(x - s, y + s)
                close()
            }
            drawPath(tri, if (darkPlot) LongboardColors.Mint else LongboardColors.DeepRiver)
        }
        val nowX = xOf(chart.windowEnd)
        drawLine(
            LongboardColors.MauveHaze,
            Offset(nowX, plotTop),
            Offset(nowX, plotBottom),
            strokeWidth = 1.2.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 6f)),
        )
        val carbText = 11.sp.toPx()
        val slots = placeCarbLabels(
            chart.carbs.map { carb ->
                val grams = if (carb.grams % 1.0 == 0.0) carb.grams.toInt().toString() else String.format(java.util.Locale.US, "%.1f", carb.grams)
                xOf(carb.at) to "$grams g"
            },
            carbText,
            (plotTop - 4.dp.toPx()).coerceAtLeast(carbText),
            carbText,
            4.dp.toPx(),
        )
        slots.forEach { slot ->
            paintLabel(slot.text, slot.x, slot.y, carbText, axis, Paint.Align.CENTER)
        }
        if (found != drawnLabels) drawnLabels = found
    }
}

internal data class CarbLabelSlot(val x: Float, val y: Float, val text: String)

/**
 * Puts carb tags on the glucose chart without stacking them on the same pixels.
 * Tags that would overlap in x are moved down a line until they clear.
 */
internal fun placeCarbLabels(
    carbs: List<Pair<Float, String>>,
    top: Float,
    bottom: Float,
    textHeight: Float,
    gap: Float,
): List<CarbLabelSlot> {
    val placed = ArrayList<CarbLabelSlot>()
    for ((startX, text) in carbs.sortedBy { it.first }) {
        val half = (text.length * textHeight * 0.32f) + gap
        var x = startX
        var y = top
        var nudge = 0
        while (nudge < 24 && placed.any { other ->
            val otherHalf = (other.text.length * textHeight * 0.32f) + gap
            kotlin.math.abs(other.x - x) < half + otherHalf && kotlin.math.abs(other.y - y) < textHeight
        }) {
            y += textHeight
            if (y > bottom) {
                y = top
                x += half
            }
            nudge += 1
        }
        placed += CarbLabelSlot(x, y, text)
    }
    return placed
}

/** Pieces of a segment, split where it crosses 70 or 180 so each piece stays on one side. */
internal fun splitAtThresholds(start: Double, end: Double, low: Double, high: Double): List<Pair<Double, Double>> {
    if (start == end) return listOf(start to end)
    val marks = listOf(low, high).filter { mark ->
        (mark in start..end) || (mark in end..start)
    }.sortedBy { kotlin.math.abs(it - start) }
    val out = ArrayList<Pair<Double, Double>>()
    var cursor = start
    for (mark in marks) {
        if (mark != cursor && mark != end) {
            out += cursor to mark
            cursor = mark
        }
    }
    if (cursor != end) out += cursor to end
    return if (out.isEmpty()) listOf(start to end) else out
}

private fun pathOf(points: List<GlucosePoint>, xOf: (Instant) -> Float, yOf: (Double) -> Float): Path {
    val path = Path()
    points.forEachIndexed { i, point ->
        val x = xOf(point.at)
        val y = yOf(point.value)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    return path
}

private fun areaPath(points: List<GlucosePoint>, xOf: (Instant) -> Float, yOf: (Double) -> Float, baseline: Float): Path {
    val path = pathOf(points, xOf, yOf)
    if (points.isNotEmpty()) {
        path.lineTo(xOf(points.last().at), baseline)
        path.lineTo(xOf(points.first().at), baseline)
        path.close()
    }
    return path
}

private fun mmolBand(chart: ChartModel): Boolean = chart.units?.lowercase()?.startsWith("mmol") == true

/**
 * Same rule as the watch: in-range stays about 60–190, and a 50-to-400 spike
 * opens the axis so neither end is clipped. 70 and 180 stay inside the box.
 */
fun glucoseAxis(values: List<Double>, mmol: Boolean): Pair<Double, Double> {
    val factor = if (mmol) 18.0 else 1.0
    val scale = io.insulinriver.cairn.test.watchcore.chartScale(values.map { it * factor })
    return (scale.yLo / factor) to (scale.yHi / factor)
}

/** The IOB frame is hidden when a status snapshot has no history to draw. */
fun showIobChart(chart: ChartModel): Boolean = chart.iob.size >= 2 || chart.basals.isNotEmpty()

/** Y of a tick that falls strictly inside the plot. Null when it would sit on the edge. */
fun glucoseTickY(value: Double, minV: Double, maxV: Double, plotTop: Float, plotBottom: Float): Float? {
    if (maxV <= minV) return null
    val t = ((value - minV) / (maxV - minV)).toFloat()
    if (t <= 0f || t >= 1f) return null
    return plotBottom - t * (plotBottom - plotTop)
}

fun glucoseY(value: Double, minV: Double, maxV: Double, plotTop: Float, plotBottom: Float): Float {
    if (maxV <= minV) return plotTop
    val t = ((value - minV) / (maxV - minV)).toFloat().coerceIn(0f, 1f)
    return plotBottom - t * (plotBottom - plotTop)
}

private fun pointColor(value: Double, chart: ChartModel): Color {
    val thresholds = chart.thresholds ?: return AapsGreen
    return when {
        value > thresholds.targetTop -> AapsHighDot
        value < thresholds.targetBottom -> AapsLow
        else -> AapsGreen
    }
}

private fun yAt(points: List<GlucosePoint>, time: Instant, yOf: (Double) -> Float): Float? {
    if (points.isEmpty()) return null
    val before = points.lastOrNull { !it.at.isAfter(time) }
    val after = points.firstOrNull { !it.at.isBefore(time) }
    if (before == null || after == null) return null
    val gap = Duration.between(before.at, after.at).abs()
    if (gap > Duration.ofMinutes(20)) return null
    if (before.at == after.at) return yOf(before.value)
    val span = Duration.between(before.at, after.at).toMillis().coerceAtLeast(1)
    val u = Duration.between(before.at, time).toMillis().toFloat() / span.toFloat()
    return yOf(before.value + (after.value - before.value) * u)
}

private fun hourTicks(start: Instant, end: Instant, zone: ZoneId): List<Instant> {
    val hours = Duration.between(start, end).toHours()
    val stride = if (hours <= 8) 1 else 3
    val out = ArrayList<Instant>()
    var z = start.atZone(zone).withMinute(0).withSecond(0).withNano(0)
    if (z.toInstant().isBefore(start)) z = z.plusHours(1)
    while (!z.toInstant().isAfter(end)) {
        if (z.hour % stride == 0) out += z.toInstant()
        z = z.plusHours(1)
    }
    return out
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLabel(
    typeface: Typeface?,
    text: String,
    x: Float,
    y: Float,
    size: Float,
    color: Color,
    align: Paint.Align = Paint.Align.LEFT,
): ChartLabelBox {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = android.graphics.Color.argb(
            (color.alpha * 255).roundToInt(),
            (color.red * 255).roundToInt(),
            (color.green * 255).roundToInt(),
            (color.blue * 255).roundToInt(),
        )
        textSize = size
        textAlign = align
        if (typeface != null) this.typeface = typeface
    }
    drawContext.canvas.nativeCanvas.drawText(text, x, y, paint)
    val width = paint.measureText(text).coerceAtLeast(1f)
    val left = when (align) {
        Paint.Align.CENTER -> x - width / 2f
        Paint.Align.RIGHT -> x - width
        else -> x
    }
    return ChartLabelBox(text, left, y - size, left + width, y + size * 0.25f)
}

@Composable
fun IobBasalChart(chart: ChartModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val plot = if (isSystemInDarkTheme()) LongboardColors.NightIndigo else LongboardColors.Paper
    val axis = if (isSystemInDarkTheme()) LongboardColors.PaleSky else LongboardColors.NightIndigo
    val typeface = remember {
        try {
            ResourcesCompat.getFont(context, R.font.inter)
        } catch (_: Exception) {
            null
        }
    }
    Canvas(modifier) {
        drawRect(plot)
        val labelPx = 10.dp.toPx()
        val left = 28.dp.toPx()
        val right = size.width - 8.dp.toPx()
        val top = 4.dp.toPx()
        val axisH = 4.dp.toPx()
        val plotBottom = size.height - axisH
        val plotTop = top
        val startMs = chart.windowStart.toEpochMilli()
        val endMs = chart.forecastEnd.toEpochMilli().coerceAtLeast(startMs + 1)
        fun xOf(at: Instant): Float {
            val u = (at.toEpochMilli() - startMs).toFloat() / (endMs - startMs)
            return left + u.coerceIn(0f, 1f) * (right - left)
        }
        if (chart.basals.isEmpty() && chart.iob.isEmpty()) {
            drawLabel(typeface, "No insulin in this window.", size.width / 2f, size.height / 2f, labelPx, axis, Paint.Align.CENTER)
            return@Canvas
        }
        val maxIob = chart.iob.maxOfOrNull { it.value } ?: 0.0
        val maxBasal = chart.basals.maxOfOrNull { it.unitsPerHour } ?: 0.0
        val maxV = max(max(maxIob, maxBasal), 0.5)
        fun yOf(v: Double): Float {
            val t = (v / maxV).toFloat().coerceIn(0f, 1f)
            return plotBottom - t * (plotBottom - plotTop)
        }
        val grid = AapsGrid
        hourTicks(chart.windowStart, chart.forecastEnd, chart.zone).forEach { at ->
            drawLine(grid, Offset(xOf(at), plotTop), Offset(xOf(at), plotBottom), strokeWidth = 1f)
        }
        drawLine(grid, Offset(left, plotBottom), Offset(right, plotBottom), strokeWidth = 1f)
        if (chart.iob.size >= 2) {
            drawPath(areaPath(chart.iob, ::xOf, ::yOf, plotBottom), LongboardColors.Mint)
            drawPath(
                pathOf(chart.iob, ::xOf, ::yOf),
                LongboardColors.RiverTeal,
                style = Stroke(1.4.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        if (chart.activity.size >= 2) {
            val maxAct = chart.activity.maxOf { kotlin.math.abs(it.value) }.coerceAtLeast(0.0001)
            fun yAct(v: Double): Float {
                val t = (kotlin.math.abs(v) / maxAct).toFloat().coerceIn(0f, 1f)
                return plotBottom - t * (plotBottom - plotTop) * 0.45f
            }
            drawPath(
                pathOf(chart.activity, ::xOf, ::yAct),
                LongboardColors.AmberGold,
                style = Stroke(1.2.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        if (chart.basals.isNotEmpty()) {
            val sorted = chart.basals.sortedBy { it.start }
            val step = Path()
            var started = false
            sorted.forEach { span ->
                val x1 = xOf(span.start)
                val x2 = xOf(span.end)
                val y = yOf(span.unitsPerHour)
                if (!started) {
                    step.moveTo(x1, plotBottom)
                    step.lineTo(x1, y)
                    started = true
                } else {
                    step.lineTo(x1, y)
                }
                step.lineTo(x2, y)
            }
            if (started) {
                step.lineTo(xOf(sorted.last().end), plotBottom)
                step.close()
            }
            drawPath(step, LongboardColors.RiverTeal)
            val line = Path()
            started = false
            sorted.forEach { span ->
                val x1 = xOf(span.start)
                val x2 = xOf(span.end)
                val y = yOf(span.unitsPerHour)
                if (!started) {
                    line.moveTo(x1, y)
                    started = true
                } else {
                    line.lineTo(x1, y)
                }
                line.lineTo(x2, y)
            }
            drawPath(line, AapsBasal, style = Stroke(2.dp.toPx(), cap = StrokeCap.Butt))
        }
        val nowX = xOf(chart.windowEnd)
        drawLine(
            LongboardColors.MauveHaze,
            Offset(nowX, plotTop),
            Offset(nowX, plotBottom),
            strokeWidth = 1.2.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 6f)),
        )
        drawLabel(typeface, "IOB / BAS", left + 4.dp.toPx(), plotTop + labelPx, labelPx, axis)
    }
}

@Composable
fun CobChart(chart: ChartModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val plot = if (isSystemInDarkTheme()) LongboardColors.NightIndigo else LongboardColors.Paper
    val axis = if (isSystemInDarkTheme()) LongboardColors.PaleSky else LongboardColors.NightIndigo
    val typeface = remember {
        try {
            ResourcesCompat.getFont(context, R.font.inter)
        } catch (_: Exception) {
            null
        }
    }
    Canvas(modifier) {
        drawRect(plot)
        val labelPx = 10.dp.toPx()
        val left = 28.dp.toPx()
        val right = size.width - 8.dp.toPx()
        val top = 4.dp.toPx()
        val axisH = 4.dp.toPx()
        val plotBottom = size.height - axisH
        val plotTop = top
        val startMs = chart.windowStart.toEpochMilli()
        val endMs = chart.forecastEnd.toEpochMilli().coerceAtLeast(startMs + 1)
        fun xOf(at: Instant): Float {
            val u = (at.toEpochMilli() - startMs).toFloat() / (endMs - startMs)
            return left + u.coerceIn(0f, 1f) * (right - left)
        }
        if (chart.carbs.isEmpty() && chart.cob.isEmpty()) {
            drawLabel(typeface, "No carbs in this window.", size.width / 2f, size.height / 2f, labelPx, axis, Paint.Align.CENTER)
            return@Canvas
        }
        val maxG = max(
            chart.cob.maxOfOrNull { it.value } ?: 0.0,
            chart.carbs.maxOfOrNull { it.grams } ?: 0.0,
        ).coerceAtLeast(1.0)
        fun yOf(v: Double): Float {
            val t = (v / maxG).toFloat().coerceIn(0f, 1f)
            return plotBottom - t * (plotBottom - plotTop)
        }
        val grid = AapsGrid
        hourTicks(chart.windowStart, chart.forecastEnd, chart.zone).forEach { at ->
            drawLine(grid, Offset(xOf(at), plotTop), Offset(xOf(at), plotBottom), strokeWidth = 1f)
        }
        drawLine(grid, Offset(left, plotBottom), Offset(right, plotBottom), strokeWidth = 1f)
        if (chart.cob.size >= 2) {
            drawPath(areaPath(chart.cob, ::xOf, ::yOf, plotBottom), AapsCobFill)
        }
        chart.carbs.forEach { carb ->
            val x = xOf(carb.at)
            val y = if (chart.cob.size >= 2) yAt(chart.cob.map { GlucosePoint(it.at, it.value) }, carb.at, ::yOf) ?: yOf(carb.grams) else yOf(carb.grams)
            val s = 5.dp.toPx()
            val tri = Path().apply {
                moveTo(x, y)
                lineTo(x + s, y - s * 1.6f)
                lineTo(x - s, y - s * 1.6f)
                close()
            }
            drawPath(tri, AapsCobFill.copy(alpha = 1f))
        }
        val nowX = xOf(chart.windowEnd)
        drawLine(
            LongboardColors.MauveHaze,
            Offset(nowX, plotTop),
            Offset(nowX, plotBottom),
            strokeWidth = 1.2.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 6f)),
        )
        drawLabel(typeface, "COB", left + 4.dp.toPx(), plotTop + labelPx, labelPx, axis)
    }
}
