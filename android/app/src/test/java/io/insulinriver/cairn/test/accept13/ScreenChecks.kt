// Copied from accept/ScreenChecks.kt @6f978a1; changed only by H1-H7 (round13 spec 5.0)
package io.insulinriver.cairn.test.accept13

import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class Box(
    val label: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val fontSp: Float = 14f,
    val bold: Boolean = false,
    /** Lines of one text node share a group and are not gaps against each other. -1 compares with everyone. */
    val group: Int = -1,
)

fun largeText(fontSp: Float, bold: Boolean): Boolean = fontSp >= 24f || (bold && fontSp >= 18.66f)

fun contrastRatio(pixels: PixelMap, box: Box, ringPx: Int): Double? {
    val ink = inkPixels(pixels, box, ringPx)
    val around = ring(pixels, box, ringPx)
    val cut = if (around.isNotEmpty()) dominant(around) else return null
    val background = around.filter { distance2(it, cut) <= 800 }
    if (ink.isEmpty() || background.isEmpty()) return 1.0
    return wcag(average(ink), average(background))
}

fun medianInk(pixels: PixelMap, box: Box): Color? {
    val ink = inkPixels(pixels, box, ringPx = 2)
    if (ink.isEmpty()) return null
    val rs = ink.map { AndroidColor.red(it) }.sorted()
    val gs = ink.map { AndroidColor.green(it) }.sorted()
    val bs = ink.map { AndroidColor.blue(it) }.sorted()
    val mid = ink.size / 2
    return Color(rs[mid] / 255f, gs[mid] / 255f, bs[mid] / 255f)
}

/**
 * Fill is the button's interior, in the top padding: past the 1.5dp border and above the label.
 * Compared with a pixel just outside the button, which is the sheet behind an outline button.
 */
fun interiorFillDelta(
    pixels: PixelMap,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    density: Float,
): Double {
    val y0 = (top + 8f * density).toInt()
    val y1 = (top + 12f * density).toInt().coerceAtMost((bottom - 8f * density).toInt())
    val x0 = (left + (right - left) * 0.35f).toInt()
    val x1 = (right - (right - left) * 0.35f).toInt()
    if (y1 <= y0 || x1 <= x0) return 100.0
    val sample = ArrayList<Color>()
    var y = y0
    while (y < y1) {
        var x = x0.coerceAtLeast(0)
        val end = x1.coerceAtMost(pixels.width)
        while (x < end) {
            if (y in 0 until pixels.height) sample += pixels[x, y]
            x += 1
        }
        y += 1
    }
    if (sample.isEmpty()) return 100.0
    fun mid(channel: (Color) -> Float) = sample.map(channel).sorted()[sample.size / 2]
    val fill = Color(mid { it.red }, mid { it.green }, mid { it.blue })
    val outsideX = (left - 4f).toInt().coerceIn(0, pixels.width - 1)
    val outsideY = ((top + bottom) / 2f).toInt().coerceIn(0, pixels.height - 1)
    return deltaE2000(fill, pixels[outsideX, outsideY])
}

fun gapPx(a: Box, b: Box): Float {
    val overlapX = a.right > b.left && b.right > a.left
    val overlapY = a.bottom > b.top && b.bottom > a.top
    val sepX = when {
        a.right <= b.left -> b.left - a.right
        b.right <= a.left -> a.left - b.right
        else -> 0f
    }
    val sepY = when {
        a.bottom <= b.top -> b.top - a.bottom
        b.bottom <= a.top -> a.top - b.bottom
        else -> 0f
    }
    return when {
        overlapX && overlapY -> 0f
        overlapX -> sepY
        overlapY -> sepX
        else -> hypot(sepX, sepY)
    }
}

fun contrastFailures(pixels: PixelMap, boxes: List<Box>, ringPx: Int): List<String> {
    val out = ArrayList<String>()
    for (box in boxes) {
        if (box.label.isBlank() || box.right - box.left < 1f || box.bottom - box.top < 1f) continue
        val ratio = contrastRatio(pixels, box, ringPx) ?: continue
        val floor = if (largeText(box.fontSp, box.bold)) 3.0 else 4.5
        if (ratio < floor) out += "C1 \"${box.label}\": ${"%.2f".format(ratio)} vs $floor"
    }
    return out
}

fun overlapFailures(boxes: List<Box>, minGapPx: Float): List<String> {
    val out = ArrayList<String>()
    for (i in boxes.indices) {
        for (j in i + 1 until boxes.size) {
            val a = boxes[i]
            val b = boxes[j]
            if (a.label.isBlank() || b.label.isBlank()) continue
            if (a.group >= 0 && a.group == b.group) continue
            val gap = gapPx(a, b)
            if (gap < minGapPx) {
                out += "C2 \"${a.label}\" and \"${b.label}\": ${"%.1f".format(gap)}px vs ${"%.1f".format(minGapPx)}px"
            }
        }
    }
    return out
}

/**
 * A text node cut by a line limit. Compose also sets hasVisualOverflow when the paragraph was
 * measured wider than the placed width even though every glyph fits, so that flag counts only
 * together with a real cut. Robolectric's getEllipsisCount stays 0, so a line wider than the box
 * is the one-line ellipsis it fails to mark.
 */
fun textClipFailures(text: String, layout: TextLayoutResult): List<String> {
    if (layout.lineCount == 0) return emptyList()
    val last = layout.lineCount - 1
    val ellipsized = (0 until layout.lineCount).any { layout.isLineEllipsized(it) }
    val exceeded = layout.multiParagraph.didExceedMaxLines
    val short = layout.getLineEnd(last) < layout.layoutInput.text.length
    val taller = layout.didOverflowHeight && layout.multiParagraph.height > layout.size.height + 1f
    val width = layout.size.width.toFloat()
    val wider = width > 0f && (0 until layout.lineCount).any { line ->
        layout.getLineRight(line) - layout.getLineLeft(line) > width + 1f
    }
    val visualCut = layout.hasVisualOverflow && (ellipsized || exceeded || short || taller || wider)
    val cut = ellipsized || exceeded || short || taller || wider || visualCut ||
        (layout.didOverflowHeight && (exceeded || short || taller))
    return if (cut) listOf("C3 \"$text\": overflow vs fully visible") else emptyList()
}

/**
 * One box per line. Left and right are the glyph edges. Top and bottom are the ink rows
 * inside the line, so C2 is the gap between ink on all four sides.
 */
/**
 * H3. A specified-size layout is fake when it is internally inconsistent (last line bottom under
 * 75% of the layout height) or wider than the node. Node height is not compared.
 * F3. An unspecified font size is the drawn layout. It is not remeasured at a guessed size,
 * because that invents lines the screen did not paint. An inconsistent unspecified layout is one
 * HARNESS and no substitute boxes, so C1 and C2 do not run on it.
 */
@Suppress("UNUSED_PARAMETER")
fun resolveTextLayouts(
    reported: List<TextLayoutResult>,
    text: String,
    nodeWidth: Int,
    nodeHeight: Int,
    density: Density,
    resolver: FontFamily.Resolver,
): Pair<List<TextLayoutResult>, String?> {
    fun inconsistent(layout: TextLayoutResult): Boolean {
        if (layout.lineCount <= 0 || layout.size.height <= 0) return false
        return layout.getLineBottom(layout.lineCount - 1) < 0.75f * layout.size.height
    }
    fun tooWide(layout: TextLayoutResult): Boolean =
        nodeWidth > 0 && layout.size.width > nodeWidth + 1
    fun specified(layout: TextLayoutResult) = layout.layoutInput.style.fontSize.isSpecified
    if (reported.isEmpty()) {
        return emptyList<TextLayoutResult>() to "HARNESS \"$text\": none vs consistent layout"
    }
    val reportedHeight = reported.first().size.height.toString()
    val brokenSpecified = reported.any { specified(it) && (inconsistent(it) || tooWide(it)) }
    if (brokenSpecified) {
        return emptyList<TextLayoutResult>() to "HARNESS \"$text\": $reportedHeight vs consistent layout"
    }
    val unspecified = reported.any { !specified(it) }
    if (unspecified && reported.any { inconsistent(it) || tooWide(it) }) {
        return emptyList<TextLayoutResult>() to "HARNESS \"$text\": $reportedHeight vs consistent layout"
    }
    return reported to null
}

fun glyphBoxes(
    text: String,
    layout: TextLayoutResult,
    originX: Float,
    originY: Float,
    fontSp: Float,
    bold: Boolean,
    group: Int,
    pixels: PixelMap? = null,
): List<Box> {
    val out = ArrayList<Box>()
    for (line in 0 until layout.lineCount) {
        val start = layout.getLineStart(line)
        val end = layout.getLineEnd(line, true)
        if (start >= end) continue
        var left = Float.POSITIVE_INFINITY
        var right = Float.NEGATIVE_INFINITY
        for (offset in start until end) {
            val glyph = layout.getBoundingBox(offset)
            if (glyph.right <= glyph.left) continue
            if (glyph.left < left) left = glyph.left
            if (glyph.right > right) right = glyph.right
        }
        if (!left.isFinite() || right <= left) continue
        val lineBox = Box(
            text,
            originX + left,
            originY + layout.getLineTop(line),
            originX + right,
            originY + layout.getLineBottom(line),
            fontSp,
            bold,
            group,
        )
        // H1: no ink keeps the untrimmed line so contrast still runs. Never drop the line.
        val trimmed = if (pixels == null) lineBox else trimVerticalToInk(pixels, lineBox) ?: lineBox
        out += trimmed
    }
    return out
}

/**
 * H2. Off-page boxes are dropped, not clamped to a 1 px edge. Boxes fully on the page are
 * ink-trimmed, and a line with no ink keeps its untrimmed box (H1).
 */
/** The part of a box that lies on the bitmap. A box that only crosses the edge keeps its visible part. */
fun clipBoxToBitmap(box: Box, width: Int, height: Int): Box? {
    val left = box.left.coerceAtLeast(0f)
    val top = box.top.coerceAtLeast(0f)
    val right = box.right.coerceAtMost(width.toFloat())
    val bottom = box.bottom.coerceAtMost(height.toFloat())
    if (right - left < 1f || bottom - top < 1f) return null
    return box.copy(left = left, top = top, right = right, bottom = bottom)
}

fun inkTouchesCanvas(local: Box, canvasWidth: Float, canvasHeight: Float): Boolean =
    local.left <= 0.5f || local.top <= 0.5f || local.right >= canvasWidth - 0.5f || local.bottom >= canvasHeight - 0.5f

fun boxesFullyOnPage(pixels: PixelMap, boxes: List<Box>): List<Box> {
    val width = pixels.width.toFloat()
    val height = pixels.height.toFloat()
    val out = ArrayList<Box>()
    for (box in boxes) {
        val inside = box.left >= -0.5f && box.top >= -0.5f && box.right <= width + 0.5f && box.bottom <= height + 0.5f
        if (!inside) continue
        out += trimVerticalToInk(pixels, box) ?: box
    }
    return out
}

/** Shrink top and bottom to rows that contain ink. Left and right stay put. */
fun trimVerticalToInk(pixels: PixelMap, box: Box, clip: Box? = null, mask: List<Box> = emptyList()): Box? {
    val tight = inkBounds(pixels, box, clip, mask) ?: return null
    if (tight.bottom - tight.top < 1f) return null
    return box.copy(top = tight.top, bottom = tight.bottom)
}

/** Shrink every side to the ink inside the box. */
fun trimToInk(pixels: PixelMap, box: Box, clip: Box? = null, mask: List<Box> = emptyList()): Box? {
    val tight = inkBounds(pixels, box, clip, mask) ?: return null
    if (tight.right - tight.left < 1f || tight.bottom - tight.top < 1f) return null
    return box.copy(left = tight.left, top = tight.top, right = tight.right, bottom = tight.bottom)
}

/**
 * H2: a region that is not fully inside the bitmap returns null. It is never clamped to the edge.
 * H4: ink is a pixel whose distance² from the background is at least 25% of the distance² to the
 * farthest colour cluster in the box. H5: pixels inside [mask] are ignored.
 */
fun inkBounds(pixels: PixelMap, box: Box, clip: Box? = null, mask: List<Box> = emptyList()): Box? {
    val region = if (clip == null) box else intersectBox(box, clip) ?: return null
    if (region.left < 0f || region.top < 0f || region.right > pixels.width || region.bottom > pixels.height) return null
    val bg = backgroundNear(pixels, region, clip)
    val cutoff = inkCutoff(pixels, region, bg)
    val l = region.left.toInt()
    val t = region.top.toInt()
    val r = region.right.toInt()
    val b = region.bottom.toInt()
    if (r <= l || b <= t) return null
    var minX = r
    var maxX = l
    var minY = b
    var maxY = t
    var y = t
    while (y < b) {
        var x = l
        while (x < r) {
            if (!masked(mask, x, y) && distance2(packed(pixels[x, y]), bg) >= cutoff) {
                if (x < minX) minX = x
                if (x + 1 > maxX) maxX = x + 1
                if (y < minY) minY = y
                if (y + 1 > maxY) maxY = y + 1
            }
            x += 1
        }
        y += 1
    }
    if (maxX <= minX || maxY <= minY) return null
    return box.copy(left = minX.toFloat(), top = minY.toFloat(), right = maxX.toFloat(), bottom = maxY.toFloat())
}

private fun masked(mask: List<Box>, x: Int, y: Int): Boolean {
    val px = x + 0.5f
    val py = y + 0.5f
    return mask.any { px >= it.left && px < it.right && py >= it.top && py < it.bottom }
}

/** 25% of distance² from the background to the farthest colour cluster in the box. */
internal fun inkCutoff(pixels: PixelMap, box: Box, bg: Int): Int {
    val samples = pixelsIn(pixels, box.left, box.top, box.right, box.bottom)
    if (samples.isEmpty()) return 1
    val fg = farthestCluster(samples, bg)
    val span = distance2(fg, bg)
    if (span <= 0) return 1
    return (0.25 * span).toInt().coerceAtLeast(1)
}

private fun farthestCluster(colors: List<Int>, bg: Int): Int {
    val clusters = HashMap<Int, ArrayList<Int>>()
    for (color in colors) {
        val bucket = color and 0x00F8F8F8.toInt()
        clusters.getOrPut(bucket) { ArrayList() }.add(color)
    }
    var best = bg
    var bestD = -1
    for (members in clusters.values) {
        var r = 0
        var g = 0
        var b = 0
        for (color in members) {
            r += AndroidColor.red(color)
            g += AndroidColor.green(color)
            b += AndroidColor.blue(color)
        }
        val n = members.size
        val mean = AndroidColor.rgb(r / n, g / n, b / n)
        val d = distance2(mean, bg)
        if (d > bestD) {
            bestD = d
            best = mean
        }
    }
    return best
}

private fun intersectBox(a: Box, b: Box): Box? {
    val left = max(a.left, b.left)
    val top = max(a.top, b.top)
    val right = min(a.right, b.right)
    val bottom = min(a.bottom, b.bottom)
    if (right <= left || bottom <= top) return null
    return a.copy(left = left, top = top, right = right, bottom = bottom)
}

/**
 * H6. When ink sits on a canvas edge, the overshoot is measured from the reported box on that
 * side. A label past the edge reports how far it crosses the edge, not the 1 dp margin.
 */
fun chartClipFailures(
    box: Box,
    canvasWidth: Float,
    canvasHeight: Float,
    marginPx: Float,
    density: Float,
    reported: Box = box,
): List<String> {
    val out = ArrayList<String>()
    fun over(px: Float) = "${"%.1f".format(px)}px (${"%.2f".format(px / density)}dp)"
    fun outsidePast(inkEdge: Float, reportedEdge: Float, canvasEdge: Float, lowSide: Boolean): Pair<Float, Float> {
        val touches = abs(inkEdge - canvasEdge) <= 0.5f
        val edge = if (touches) reportedEdge else inkEdge
        val px = if (lowSide) {
            if (edge < canvasEdge) canvasEdge - edge else marginPx - (edge - canvasEdge)
        } else {
            if (edge > canvasEdge) edge - canvasEdge else edge - (canvasEdge - marginPx)
        }
        return edge to px
    }
    val (leftEdge, leftPx) = outsidePast(box.left, reported.left, 0f, true)
    if (leftEdge < marginPx) out += "C3 \"${box.label}\" left: ${over(leftPx)} vs inside ${"%.2f".format(marginPx / density)}dp"
    val (rightEdge, rightPx) = outsidePast(box.right, reported.right, canvasWidth, false)
    if (rightEdge > canvasWidth - marginPx) out += "C3 \"${box.label}\" right: ${over(rightPx)} vs inside ${"%.2f".format(marginPx / density)}dp"
    val (topEdge, topPx) = outsidePast(box.top, reported.top, 0f, true)
    if (topEdge < 0f) out += "C3 \"${box.label}\" top: ${over(topPx)} vs inside the canvas"
    val (bottomEdge, bottomPx) = outsidePast(box.bottom, reported.bottom, canvasHeight, false)
    if (bottomEdge > canvasHeight) out += "C3 \"${box.label}\" bottom: ${over(bottomPx)} vs inside the canvas"
    return out
}

/**
 * Ink just outside a chart label's left or right edge that continues from ink inside the box.
 * A row inked across the whole box width is a gridline and does not count.
 */
fun labelInkEscapes(pixels: PixelMap, box: Box): Boolean {
    val left = box.left.toInt()
    val right = box.right.toInt() - 1
    val top = box.top.toInt().coerceIn(0, pixels.height - 1)
    val bottom = box.bottom.toInt().coerceIn(0, pixels.height)
    if (right - left < 2 || bottom <= top) return false
    val innerLeft = left.coerceIn(0, pixels.width - 1)
    val innerRight = right.coerceIn(0, pixels.width - 1)
    val bg = backgroundNear(pixels, box)
    val cutoff = inkCutoff(pixels, box, bg)
    fun ink(x: Int, y: Int): Boolean = x in 0 until pixels.width && y in 0 until pixels.height && distance2(packed(pixels[x, y]), bg) >= cutoff
    var y = top
    while (y < bottom) {
        val spans = (innerLeft..innerRight).all { ink(it, y) }
        val farLeft = ink(innerLeft - 8, y) && ink(innerLeft - 7, y)
        val farRight = ink(innerRight + 8, y) && ink(innerRight + 7, y)
        val gridline = spans && farLeft && farRight
        if (!gridline) {
            if (ink(innerLeft - 1, y) && ink(innerLeft, y)) return true
            if (ink(innerRight + 1, y) && ink(innerRight, y)) return true
        }
        y += 1
    }
    return false
}

/** Most common colour in the 1 px ring just outside the box, clipped to the canvas when one is given. */
fun backgroundNear(pixels: PixelMap, box: Box, clip: Box? = null): Int {
    val ring = onePixelRing(pixels, box, clip)
    if (ring.isNotEmpty()) return dominant(ring)
    val inside = pixelsIn(pixels, box.left, box.top, box.right, box.bottom)
    return if (inside.isNotEmpty()) dominant(inside) else 0
}

private fun onePixelRing(pixels: PixelMap, box: Box, clip: Box?): List<Int> {
    val out = ArrayList<Int>()
    val limit = clip ?: Box("", 0f, 0f, pixels.width.toFloat(), pixels.height.toFloat())
    val l = (box.left.toInt() - 1).coerceAtLeast(0)
    val t = (box.top.toInt() - 1).coerceAtLeast(0)
    val r = (box.right.toInt() + 1).coerceAtMost(pixels.width - 1)
    val b = (box.bottom.toInt() + 1).coerceAtMost(pixels.height - 1)
    val il = box.left.toInt()
    val it = box.top.toInt()
    val ir = box.right.toInt()
    val ib = box.bottom.toInt()
    var y = t
    while (y <= b) {
        var x = l
        while (x <= r) {
            val outside = x < il || x >= ir || y < it || y >= ib
            val inClip = x + 0.5f >= limit.left && x + 0.5f < limit.right && y + 0.5f >= limit.top && y + 0.5f < limit.bottom
            if (outside && inClip && x in 0 until pixels.width && y in 0 until pixels.height) out += packed(pixels[x, y])
            x += 1
        }
        y += 1
    }
    return out
}

/** True when stale ink differs by delta E >= 20, or stale has an extra mark covering >= 5% of the box. */
fun staleIsDistinct(live: PixelMap, stale: PixelMap, box: Box): Boolean {
    val liveInk = medianInk(live, box)
    val staleInk = medianInk(stale, box)
    if (liveInk != null && staleInk != null && deltaE2000(liveInk, staleInk) >= 20.0) return true
    return extraMarkFraction(live, stale, box) >= 0.05
}

fun extraMarkFraction(live: PixelMap, stale: PixelMap, box: Box): Double {
    val liveBg = backgroundOf(live, box)
    val staleBg = backgroundOf(stale, box)
    val l = box.left.toInt().coerceIn(0, live.width - 1)
    val t = box.top.toInt().coerceIn(0, live.height - 1)
    val r = box.right.toInt().coerceIn(l + 1, min(live.width, stale.width))
    val b = box.bottom.toInt().coerceIn(t + 1, min(live.height, stale.height))
    var extra = 0
    var total = 0
    var y = t
    while (y < b) {
        var x = l
        while (x < r) {
            val liveInk = distance2(packed(live[x, y]), liveBg) > 800
            val staleInk = distance2(packed(stale[x, y]), staleBg) > 800
            if (staleInk && !liveInk) extra += 1
            total += 1
            x += 1
        }
        y += 1
    }
    if (total == 0) return 0.0
    return extra.toDouble() / total.toDouble()
}

private fun backgroundOf(pixels: PixelMap, box: Box): Int {
    val around = ring(pixels, box, 2)
    if (around.isNotEmpty()) return dominant(around)
    val inside = pixelsIn(pixels, box.left, box.top, box.right, box.bottom)
    return if (inside.isNotEmpty()) dominant(inside) else 0
}

fun edgeInk(pixels: PixelMap, canvasLeft: Int, canvasTop: Int, canvasWidth: Int, canvasHeight: Int): Boolean {
    if (canvasWidth < 4 || canvasHeight < 4) return false
    val sampleX = (canvasLeft + canvasWidth / 2).coerceIn(0, pixels.width - 1)
    val sampleY = (canvasTop + 2).coerceIn(0, pixels.height - 1)
    val bg = packed(pixels[sampleX, sampleY])
    val region = Box(
        "",
        canvasLeft.toFloat(),
        canvasTop.toFloat(),
        (canvasLeft + canvasWidth).toFloat(),
        (canvasTop + canvasHeight).toFloat(),
    )
    val cutoff = if (region.left >= 0f && region.top >= 0f && region.right <= pixels.width && region.bottom <= pixels.height) {
        inkCutoff(pixels, region, bg)
    } else {
        1
    }
    fun dirty(x: Int): Boolean {
        if (x < 0 || x >= pixels.width) return false
        var hits = 0
        var y = canvasTop.coerceAtLeast(0)
        val end = (canvasTop + canvasHeight).coerceAtMost(pixels.height)
        while (y < end) {
            if (distance2(packed(pixels[x, y]), bg) >= cutoff) hits += 1
            y += 1
        }
        return hits > 2
    }
    return dirty(canvasLeft) || dirty(canvasLeft + canvasWidth - 1)
}

fun deltaE2000(a: Color, b: Color): Double = ciede2000(lab(a), lab(b))

private fun inkPixels(pixels: PixelMap, box: Box, ringPx: Int): List<Int> {
    val inside = pixelsIn(pixels, box.left, box.top, box.right, box.bottom)
    if (inside.isEmpty()) return emptyList()
    val around = ring(pixels, box, ringPx)
    val cut = if (around.isNotEmpty()) dominant(around) else dominant(inside)
    return inside.filter { distance2(it, cut) > 800 }
}

private fun pixelsIn(pixels: PixelMap, left: Float, top: Float, right: Float, bottom: Float): List<Int> {
    val out = ArrayList<Int>()
    val l = left.toInt().coerceIn(0, pixels.width - 1)
    val t = top.toInt().coerceIn(0, pixels.height - 1)
    val r = right.toInt().coerceIn(l + 1, pixels.width)
    val b = bottom.toInt().coerceIn(t + 1, pixels.height)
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

private fun ring(pixels: PixelMap, box: Box, pad: Int): List<Int> {
    val out = ArrayList<Int>()
    val l = (box.left.toInt() - pad).coerceAtLeast(0)
    val t = (box.top.toInt() - pad).coerceAtLeast(0)
    val r = (box.right.toInt() + pad).coerceAtMost(pixels.width - 1)
    val b = (box.bottom.toInt() + pad).coerceAtMost(pixels.height - 1)
    val il = box.left.toInt().coerceIn(0, pixels.width - 1)
    val it = box.top.toInt().coerceIn(0, pixels.height - 1)
    val ir = box.right.toInt().coerceIn(0, pixels.width - 1)
    val ib = box.bottom.toInt().coerceIn(0, pixels.height - 1)
    var y = t
    while (y <= b) {
        var x = l
        while (x <= r) {
            if (x < il || x > ir || y < it || y > ib) out += packed(pixels[x, y])
            x += 1
        }
        y += 1
    }
    return out
}

/** Cluster nearby colours, then return the mean of the largest cluster, not the bucket key. */
private fun dominant(colors: List<Int>): Int {
    if (colors.isEmpty()) return 0
    val clusters = HashMap<Int, ArrayList<Int>>()
    for (color in colors) {
        val bucket = color and 0x00F8F8F8.toInt()
        clusters.getOrPut(bucket) { ArrayList() }.add(color)
    }
    val members = clusters.maxBy { it.value.size }.value
    var r = 0
    var g = 0
    var b = 0
    for (color in members) {
        r += AndroidColor.red(color)
        g += AndroidColor.green(color)
        b += AndroidColor.blue(color)
    }
    val n = members.size
    return AndroidColor.rgb(r / n, g / n, b / n)
}

private fun distance2(a: Int, b: Int): Int {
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

private fun lab(color: Color): DoubleArray {
    fun channel(v: Float): Double {
        val s = v.toDouble()
        return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }
    val r = channel(color.red)
    val g = channel(color.green)
    val b = channel(color.blue)
    val x = (r * 0.4124 + g * 0.3576 + b * 0.1805) / 0.95047
    val y = r * 0.2126 + g * 0.7152 + b * 0.0722
    val z = (r * 0.0193 + g * 0.1192 + b * 0.9505) / 1.08883
    fun f(t: Double) = if (t > 0.008856) t.pow(1.0 / 3.0) else 7.787 * t + 16.0 / 116.0
    val fx = f(x)
    val fy = f(y)
    val fz = f(z)
    return doubleArrayOf(116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz))
}

private fun ciede2000(l1: DoubleArray, l2: DoubleArray): Double {
    val lStar = (l1[0] + l2[0]) / 2.0
    val c1 = hypot(l1[1], l1[2])
    val c2 = hypot(l2[1], l2[2])
    val cBar = (c1 + c2) / 2.0
    val cBar7 = cBar.pow(7)
    val g = 0.5 * (1 - sqrt(cBar7 / (cBar7 + 25.0.pow(7))))
    val a1 = l1[1] * (1 + g)
    val a2 = l2[1] * (1 + g)
    val c1p = hypot(a1, l1[2])
    val c2p = hypot(a2, l2[2])
    fun hue(a: Double, b: Double): Double {
        if (a == 0.0 && b == 0.0) return 0.0
        val h = Math.toDegrees(atan2(b, a))
        return if (h < 0) h + 360 else h
    }
    val h1 = hue(a1, l1[2])
    val h2 = hue(a2, l2[2])
    val dL = l2[0] - l1[0]
    val dC = c2p - c1p
    var dh = h2 - h1
    if (c1p * c2p == 0.0) dh = 0.0
    else if (dh > 180) dh -= 360
    else if (dh < -180) dh += 360
    val dH = 2 * sqrt(c1p * c2p) * sin(Math.toRadians(dh / 2))
    val lBar = lStar
    val cBarP = (c1p + c2p) / 2.0
    var hBar = h1 + h2
    if (c1p * c2p == 0.0) hBar = h1 + h2
    else if (abs(h1 - h2) > 180) hBar = (h1 + h2 + 360) / 2.0
    else hBar = (h1 + h2) / 2.0
    val t = 1 - 0.17 * cos(Math.toRadians(hBar - 30)) + 0.24 * cos(Math.toRadians(2 * hBar)) +
        0.32 * cos(Math.toRadians(3 * hBar + 6)) - 0.20 * cos(Math.toRadians(4 * hBar - 63))
    val dTheta = 30 * exp(-(((hBar - 275) / 25).pow(2)))
    val cBarP7 = cBarP.pow(7)
    val rC = 2 * sqrt(cBarP7 / (cBarP7 + 25.0.pow(7)))
    val sL = 1 + (0.015 * (lBar - 50).pow(2)) / sqrt(20 + (lBar - 50).pow(2))
    val sC = 1 + 0.045 * cBarP
    val sH = 1 + 0.015 * cBarP * t
    val rT = -sin(Math.toRadians(2 * dTheta)) * rC
    return sqrt((dL / sL).pow(2) + (dC / sC).pow(2) + (dH / sH).pow(2) + rT * (dC / sC) * (dH / sH))
}

private fun exp(v: Double) = kotlin.math.exp(v)
