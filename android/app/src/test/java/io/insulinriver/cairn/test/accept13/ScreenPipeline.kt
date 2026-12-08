// Copied from accept/ScreenAcceptanceTest.kt @6f978a1; changed only by H1-H7 (round13 spec 5.0)
package io.insulinriver.cairn.test.accept13

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.rules.ActivityScenarioRule
import io.insulinriver.cairn.test.ui.ChartLabelBoxesKey

/**
 * Text and chart-label collection, occlusion, and ink trimming from the round 12 runner.
 * H1 keeps an ink-less box. H2 judges occlusion on the untrimmed box and trims only on-page boxes.
 * H5 masks other chart labels before trimming.
 */
class ScreenPipeline(
    private val rule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>,
) {
    fun review(): Pair<Bitmap, List<String>> {
        val problems = LinkedHashSet<String>()
        val pages = ArrayList<Bitmap>()
        val seen = LinkedHashMap<String, String>()
        val cleared = HashSet<String>()
        scrollToStart()
        repeat(12) {
            draw()
            rule.waitForIdle()
            val bitmap = draw()
            if (pages.isEmpty() || signature(pages.last()) != signature(bitmap)) pages += bitmap
            val page = inspect(bitmap)
            for (item in page.seen) seen.putIfAbsent(item.key, item.label)
            cleared += page.cleared
            problems += page.problems
            if (!scrollForward()) return@repeat
        }
        for ((key, label) in seen) {
            if (key !in cleared) problems += "C3 \"$label\": never fully visible vs on screen"
        }
        if (pages.isEmpty()) pages += draw()
        return stitch(pages) to problems.toList()
    }

    fun inspect(bitmap: Bitmap): Page {
        val pixels = bitmap.asImageBitmap().toPixelMap()
        val density = rule.activity.resources.displayMetrics.density
        val gap = 2f * density
        val margin = 1f * density
        val ring = (2f * density).toInt().coerceAtLeast(2)
        val nodes = rule.onAllNodes(anything, useUnmergedTree = true).fetchSemanticsNodes()
        val viewports = scrollViewports()
        val overlays = overlayRects(viewports, nodes, pixels.width.toFloat(), pixels.height.toFloat())
        val problems = ArrayList<String>()
        val seen = ArrayList<Seen>()
        val cleared = HashSet<String>()
        val openBoxes = ArrayList<Box>()
        for (node in nodes) {
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
            if (text.isNotBlank() && !node.hasTextChild()) {
                val scrolling = node.insideScroll()
                val key = "text:${node.id}"
                val resolved = resolvedLayouts(node, text)
                problems += resolved.harness
                if (scrolling && resolved.layouts.isNotEmpty()) seen += Seen(key, text)
                val (sp, bold) = styleOf(resolved.layouts)
                val raw = ArrayList<Box>()
                for (layout in resolved.layouts) {
                    problems += textClipFailures(text, layout)
                    raw += glyphBoxes(text, layout, node.positionInRoot.x, node.positionInRoot.y, sp, bold, node.id, pixels = null)
                }
                // H2: uncovered on the untrimmed box. Trim only after the line is fully on the page.
                val open = raw.isNotEmpty() && raw.all {
                    uncovered(it, viewports, overlays, pixels.width.toFloat(), pixels.height.toFloat(), scrolling)
                }
                if (open) {
                    if (scrolling) cleared += key
                    openBoxes += raw.map { trimVerticalToInk(pixels, it) ?: it }
                }
            }
            val marks = node.config.getOrNull(ChartLabelBoxesKey) ?: continue
            val origin = node.positionInRoot
            val canvasWidth = node.size.width.toFloat()
            val canvasHeight = node.size.height.toFloat()
            val scrolling = node.insideScroll()
            val canvasBox = Box("", origin.x, origin.y, origin.x + canvasWidth, origin.y + canvasHeight)
            val canvasOpen = uncovered(canvasBox, viewports, overlays, pixels.width.toFloat(), pixels.height.toFloat(), scrolling)
            val reported = marks.map { mark ->
                Box(mark.text, origin.x + mark.left, origin.y + mark.top, origin.x + mark.right, origin.y + mark.bottom)
            }
            for ((index, mark) in marks.withIndex()) {
                val raw = reported[index]
                val others = reported.filterIndexed { i, _ -> i != index }
                val onPage = uncovered(raw, viewports, overlays, pixels.width.toFloat(), pixels.height.toFloat(), scrolling)
                // H5: the gap box keeps this label's own rows, so a real 70/54 overlap is still measured.
                val gapInk = if (onPage) trimVerticalToInk(pixels, raw, canvasBox) ?: raw else raw
                if (canvasOpen) {
                    // F4: a box that crosses the canvas is judged by the ink that is actually visible.
                    // The reported box supplies the overshoot only when that ink touches the edge (H6).
                    val visible = clipBoxToBitmap(raw, pixels.width, pixels.height)
                    val ink = if (visible != null) trimToInk(pixels, visible, mask = others) else null
                    val localRaw = toLocal(raw, origin.x, origin.y)
                    if (ink != null) {
                        val localInk = toLocal(ink, origin.x, origin.y)
                        val clippedLeft = localRaw.left < 0f && localInk.left < margin
                        val clippedRight = localRaw.right > canvasWidth && localInk.right > canvasWidth - margin
                        val judged = when {
                            clippedLeft -> localInk.copy(left = 0f)
                            clippedRight -> localInk.copy(right = canvasWidth)
                            else -> localInk
                        }
                        val reportedForClip = if (clippedLeft || clippedRight || inkTouchesCanvas(localInk, canvasWidth, canvasHeight)) localRaw else localInk
                        problems += chartClipFailures(judged, canvasWidth, canvasHeight, margin, density, reportedForClip)
                    } else if (localRaw.left >= -0.5f && localRaw.top >= -0.5f && localRaw.right <= canvasWidth + 0.5f && localRaw.bottom <= canvasHeight + 0.5f) {
                        problems += chartClipFailures(localRaw, canvasWidth, canvasHeight, margin, density, localRaw)
                    }
                }
                val key = "chart:${node.id}:$index:${mark.text}"
                if (scrolling) seen += Seen(key, mark.text)
                if (onPage) {
                    if (scrolling) cleared += key
                    openBoxes += gapInk
                    val escape = clipBoxToBitmap(raw, pixels.width, pixels.height)?.let { trimToInk(pixels, it, mask = others) }
                    if (escape != null && labelInkEscapes(pixels, escape)) {
                        problems += "C3 \"${mark.text}\": ink outside box vs inside the reported box"
                    }
                }
            }
            if (canvasOpen && marks.isNotEmpty() &&
                edgeInk(pixels, origin.x.toInt(), origin.y.toInt(), canvasWidth.toInt(), canvasHeight.toInt())
            ) {
                problems += "C3 chart edge: ink in column 0 or last vs clear edge columns"
            }
        }
        problems += contrastFailures(pixels, openBoxes, ring)
        problems += overlapFailures(openBoxes, gap)
        problems += iconInk(pixels, density)
        return Page(problems, seen, cleared)
    }

    private fun toLocal(box: Box, originX: Float, originY: Float) = Box(
        box.label,
        box.left - originX,
        box.top - originY,
        box.right - originX,
        box.bottom - originY,
        box.fontSp,
        box.bold,
        box.group,
    )

    class Page(val problems: List<String>, val seen: List<Seen>, val cleared: Set<String>)

    class Seen(val key: String, val label: String)

    fun staleDistinct(forceStale: androidx.compose.runtime.MutableState<Boolean>): List<String> {
        scrollToStart()
        val liveShot = draw().asImageBitmap().toPixelMap()
        val liveGlucose = boxForDescription("glucose current")
        val liveIob = boxForValue(" U", "IOB")
        val liveCob = boxForValue(" g", "COB")
        forceStale.value = true
        rule.waitForIdle()
        scrollToStart()
        val staleShot = draw().asImageBitmap().toPixelMap()
        val staleGlucose = boxForDescription("glucose stale")
        val staleIob = boxForValue(" U", "IOB")
        val staleCob = boxForValue(" g", "COB")
        forceStale.value = false
        rule.waitForIdle()
        val out = ArrayList<String>()
        fun check(name: String, liveBox: Box?, staleBox: Box?) {
            val box = liveBox ?: staleBox
            if (box == null || liveBox == null || staleBox == null) {
                out += "C4 stale $name: missing ink vs distinct"
                return
            }
            if (staleIsDistinct(liveShot, staleShot, box)) return
            val before = medianInk(liveShot, box)
            val after = medianInk(staleShot, box)
            if (before == null || after == null) {
                out += "C4 stale $name: missing ink vs distinct"
            } else {
                out += "C4 stale $name: deltaE ${"%.1f".format(deltaE2000(before, after))} vs 20"
            }
        }
        check("glucose", liveGlucose, staleGlucose)
        check("IOB", liveIob, staleIob)
        check("COB", liveCob, staleCob)
        return out
    }

    private fun boxForDescription(description: String): Box? {
        val node = rule.onAllNodes(anything, useUnmergedTree = true).fetchSemanticsNodes().filter {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { line -> line == description } == true &&
                it.size.width > 0 && it.size.height > 0
        }.maxByOrNull { it.size.width.toLong() * it.size.height } ?: return null
        val b = node.boundsInRoot
        return Box(description, b.left, b.top, b.right, b.bottom)
    }

    private fun boxForValue(suffix: String, owner: String): Box? {
        val nodes = rule.onAllNodes(anything, useUnmergedTree = true).fetchSemanticsNodes()
        val host = nodes.filter {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { line -> line.startsWith(owner) } == true &&
                it.size.width > 0 && it.size.height > 0
        }.maxByOrNull { it.size.width.toLong() * it.size.height } ?: return null
        val text = nodes.filter {
            val label = it.config.getOrNull(SemanticsProperties.Text)?.joinToString { part -> part.text }.orEmpty()
            valueLabel(label, suffix) && it.boundsInRoot.left >= host.boundsInRoot.left &&
                it.boundsInRoot.right <= host.boundsInRoot.right + 2 && it.size.width > 0
        }.maxByOrNull { it.size.width.toLong() * it.size.height } ?: return null
        val b = text.boundsInRoot
        return Box(suffix, b.left, b.top, b.right, b.bottom)
    }

    private fun valueLabel(label: String, suffix: String): Boolean =
        label.endsWith(suffix) || (suffix == " U" && label.contains(" U · "))

    private fun iconInk(pixels: androidx.compose.ui.graphics.PixelMap, density: Float): List<String> {
        val out = ArrayList<String>()
        val nodes = rule.onAllNodes(anything, useUnmergedTree = true).fetchSemanticsNodes()
        for (name in listOf("IOB", "COB")) {
            val host = nodes.filter {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { line -> line.startsWith(name) } == true &&
                    it.size.width > 0 && it.size.height > 0
            }.maxByOrNull { it.size.width.toLong() * it.size.height } ?: continue
            val b = host.boundsInRoot
            if (b.width < 8f || b.height < 8f) continue
            if (b.bottom < 0f || b.top > pixels.height || b.right < 0f || b.left > pixels.width) continue
            val pad = (8f * density).toInt()
            val suffix = if (name == "IOB") " U" else " g"
            val value = nodes.mapNotNull { candidate ->
                val label = candidate.config.getOrNull(SemanticsProperties.Text)?.joinToString { part -> part.text }.orEmpty()
                if (!valueLabel(label, suffix)) return@mapNotNull null
                val box = candidate.boundsInRoot
                if (box.left >= b.left && box.right <= b.right + 2f && box.top >= b.top) box else null
            }.minByOrNull { it.left }
            val left = (b.left + pad / 2f).toInt().coerceAtLeast(0)
            val end = ((value?.left ?: (b.left + pad + 18f * density)) - 2f).toInt().coerceAtMost(pixels.width)
            var hits = 0
            var y = (b.top + b.height * 0.45f).toInt().coerceAtLeast(0)
            val bottom = (b.bottom - 4f).toInt().coerceAtMost(pixels.height)
            val bg = if (b.left.toInt() + 2 < pixels.width && b.top.toInt() + 2 < pixels.height) {
                packedPixel(pixels[b.left.toInt().coerceAtLeast(0) + 2, b.top.toInt().coerceAtLeast(0) + 2])
            } else 0
            if (end - left < 4) continue
            while (y < bottom) {
                var x = left
                while (x < end) {
                    if (distanceGuess(packedPixel(pixels[x, y]), bg) > 800) hits += 1
                    x += 1
                }
                y += 1
            }
            if (hits < 8) out += "C4 $name icon: no ink vs ink"
        }
        return out
    }

    private class Resolved(val layouts: List<androidx.compose.ui.text.TextLayoutResult>, val harness: List<String>)

    private fun styleOf(layouts: List<androidx.compose.ui.text.TextLayoutResult>): Pair<Float, Boolean> {
        val style = layouts.firstOrNull()?.layoutInput?.style ?: return 14f to false
        val sp = if (style.fontSize.isSp) style.fontSize.value else 14f
        val bold = (style.fontWeight?.weight ?: 400) >= FontWeight.Bold.weight
        return sp to bold
    }

    private fun reportedLayouts(node: SemanticsNode): List<androidx.compose.ui.text.TextLayoutResult> {
        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult) ?: return emptyList()
        val out = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        action.action?.invoke(out)
        return out
    }

    private fun resolvedLayouts(node: SemanticsNode, text: String): Resolved {
        val metrics = rule.activity.resources.displayMetrics
        val fontScale = rule.activity.resources.configuration.fontScale
        val density = Density(metrics.density, fontScale)
        val (layouts, harness) = resolveTextLayouts(
            reportedLayouts(node),
            text,
            node.size.width,
            node.size.height,
            density,
            createFontFamilyResolver(rule.activity),
        )
        return Resolved(layouts, listOfNotNull(harness))
    }

    fun scrollToStart() {
        for (node in scrollables()) {
            node.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, -1_000_000f)
        }
        rule.waitForIdle()
    }

    private fun scrollForward(): Boolean {
        val node = scrollables().maxByOrNull { it.size.height } ?: return false
        val action = node.config.getOrNull(SemanticsActions.ScrollBy)?.action ?: return false
        val dy = node.size.height * 0.8f
        if (dy < 1f) return false
        val moved = action.invoke(0f, dy)
        rule.waitForIdle()
        return moved
    }

    private fun scrollables() =
        rule.onAllNodes(hasScrollAction(), useUnmergedTree = true).fetchSemanticsNodes()

    private fun uncovered(box: Box, viewports: List<Rect>, overlays: List<Rect>, width: Float, height: Float, scrolling: Boolean): Boolean {
        if (!contains(Rect(0f, 0f, width, height), box)) return false
        if (!scrolling) return true
        if (overlays.any { intersects(it, box) }) return false
        if (viewports.isNotEmpty() && viewports.none { contains(it, box) }) return false
        return true
    }

    private fun overlayRects(viewports: List<Rect>, nodes: List<SemanticsNode>, width: Float, height: Float): List<Rect> {
        if (viewports.isEmpty()) return emptyList()
        val overlays = ArrayList<Rect>()
        val top = viewports.minOf { it.top }
        val bottom = viewports.maxOf { it.bottom }
        if (top > 1f) overlays += Rect(0f, 0f, width, top)
        if (bottom < height - 1f) overlays += Rect(0f, bottom, width, height)
        for (node in nodes) {
            if (node.insideScroll()) continue
            val bounds = node.boundsInRoot
            if (bounds.width < 1f || bounds.height < 1f) continue
            val pokesIn = viewports.any { viewport ->
                intersects(viewport, bounds) && !contains(bounds, viewport)
            }
            if (pokesIn) overlays += bounds
        }
        return overlays
    }

    private fun scrollViewports(): List<Rect> =
        scrollables().map { it.boundsInRoot }.filter { it.width > 1f && it.height > 1f }

    private fun SemanticsNode.insideScroll(): Boolean {
        var current: SemanticsNode? = this
        while (current != null) {
            if (current.config.contains(SemanticsActions.ScrollBy)) return true
            current = current.parent
        }
        return false
    }

    private fun contains(outer: Rect, box: Box): Boolean =
        box.left >= outer.left - 0.5f && box.top >= outer.top - 0.5f &&
            box.right <= outer.right + 0.5f && box.bottom <= outer.bottom + 0.5f

    private fun contains(outer: Rect, inner: Rect): Boolean =
        inner.left >= outer.left - 0.5f && inner.top >= outer.top - 0.5f &&
            inner.right <= outer.right + 0.5f && inner.bottom <= outer.bottom + 0.5f

    private fun intersects(a: Rect, b: Rect): Boolean =
        a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom

    private fun intersects(a: Rect, box: Box): Boolean =
        a.left < box.right && box.left < a.right && a.top < box.bottom && box.top < a.bottom

    private fun SemanticsNode.hasTextChild(): Boolean =
        children.any { child ->
            child.config.contains(SemanticsProperties.Text) || child.hasTextChild()
        }

    private fun signature(bitmap: Bitmap): Int {
        var hash = bitmap.width * 31 + bitmap.height
        val step = (bitmap.height / 24).coerceAtLeast(1)
        var y = 0
        val x = bitmap.width / 2
        while (y < bitmap.height) {
            hash = 31 * hash + bitmap.getPixel(x, y)
            y += step
        }
        return hash
    }

    private fun stitch(pages: List<Bitmap>): Bitmap {
        if (pages.size == 1) return pages.single()
        val width = pages.maxOf { it.width }
        val height = pages.sumOf { it.height }
        val tall = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(tall)
        var y = 0f
        for (page in pages) {
            canvas.drawBitmap(page, 0f, y, null)
            y += page.height
        }
        return tall
    }

    fun draw(): Bitmap {
        val metrics = rule.activity.resources.displayMetrics
        val width = metrics.widthPixels.coerceAtLeast(1)
        val height = metrics.heightPixels.coerceAtLeast(1)
        val view = rule.activity.window.decorView
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        return bitmap
    }

    fun texts(): List<String> = rule.onAllNodes(anything, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
        val text = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
        val desc = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        text + desc
    }

    fun nodeBounds(description: String): Box? = boxForDescription(description)
}

private val anything = SemanticsMatcher("any") { true }

private fun packedPixel(color: androidx.compose.ui.graphics.Color): Int = android.graphics.Color.rgb(
    (color.red * 255).toInt().coerceIn(0, 255),
    (color.green * 255).toInt().coerceIn(0, 255),
    (color.blue * 255).toInt().coerceIn(0, 255),
)

private fun distanceGuess(a: Int, b: Int): Int {
    val dr = android.graphics.Color.red(a) - android.graphics.Color.red(b)
    val dg = android.graphics.Color.green(a) - android.graphics.Color.green(b)
    val db = android.graphics.Color.blue(a) - android.graphics.Color.blue(b)
    return dr * dr + dg * dg + db * db
}
