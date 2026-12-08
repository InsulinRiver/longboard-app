package io.insulinriver.cairn.test.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

enum class LandscapeKind { Hero, Thin }

/**
 * Cut-paper sunset from the design geometry. View box is 400 wide.
 * Drawn with xMidYMid slice so the scene covers the header and the river stays inside it.
 */
@Composable
fun LandscapeHeader(modifier: Modifier = Modifier, kind: LandscapeKind = LandscapeKind.Hero) {
    Canvas(modifier.fillMaxWidth()) {
        val scene = if (kind == LandscapeKind.Hero) heroScene() else thinScene()
        val scale = maxOf(size.width / 400f, size.height / scene.height)
        val dx = (size.width - 400f * scale) / 2f
        val dy = (size.height - scene.height * scale) / 2f
        withTransform({
            translate(dx, dy)
            scale(scale, scale, Offset.Zero)
        }) {
            drawScene(scene)
        }
    }
}

private class Scene(
    val height: Float,
    val bands: List<Band>,
    val starY: Float,
    val stars: Int,
    val sun: Offset,
    val sunR1: Float,
    val sunR2: Float,
    val ridges: List<Ridge>,
    val river: River,
    val banks: List<Bank>,
)

private class Band(val y: Float, val color: Color, val amp: Float, val freq: Float, val phase: Float)
private class Ridge(val points: List<Offset>, val base: Color, val lit: Color, val shadow: Color?)
private class River(val p0: Offset, val p1: Offset, val p2: Offset, val p3: Offset, val steps: Int, val w0: Float, val w1: Float, val power: Float)
private class Bank(val color: Color, val points: List<Offset>)

private fun heroScene(): Scene {
    val c = LongboardColors
    return Scene(
        height = 270f,
        bands = listOf(
            Band(48f, c.Plum, 5f, 1.2f, 0.2f),
            Band(72f, c.Crimson, 4.6f, 1.3f, 1.1f),
            Band(98f, c.Ruby, 4f, 1.25f, 1.8f),
            Band(118f, c.Vermilion, 3.4f, 1.4f, 2.4f),
            Band(134f, c.Rose, 3f, 1.35f, 3f),
            Band(148f, c.Coral, 2.6f, 1.2f, 3.6f),
            Band(162f, c.AmberGold, 2.4f, 1.15f, 4.2f),
            Band(176f, c.PaleSky, 2f, 1.1f, 4.8f),
        ),
        starY = 50f,
        stars = 40,
        sun = Offset(268f, 178f),
        sunR1 = 36f,
        sunR2 = 29f,
        ridges = listOf(
            ridge(c.MauveHaze, c.Blush, null, pts(-8, 168, 40, 148, 78, 166, 120, 150, 168, 172, 214, 160, 260, 176, 310, 158, 348, 148, 408, 166)),
            ridge(c.VioletRidge, c.MagentaPink, c.Plum, pts(-8, 186, 50, 164, 96, 184, 148, 168, 200, 190, 250, 180, 300, 168, 348, 184, 408, 170)),
            ridge(c.Plum, c.MagentaPink, null, pts(-8, 204, 70, 190, 140, 204, 210, 188, 280, 202, 340, 186, 408, 200)),
            ridge(c.Plum, c.Coral, c.Crimson, pts(-8, 198, 46, 180, 100, 200, 160, 188, 214, 216, 248, 250, 268, 270)),
            ridge(c.DeepRiver, c.RiverTeal, c.NightIndigo, pts(248, 270, 280, 222, 318, 204, 352, 216, 380, 192, 408, 210)),
            ridge(c.DeepRiver, c.Mint, null, pts(300, 270, 328, 236, 356, 226, 380, 214, 408, 230)),
        ),
        river = River(Offset(268f, 180f), Offset(300f, 200f), Offset(150f, 230f), Offset(200f, 270f), 90, 14f, 86f, 1.25f),
        banks = listOf(
            Bank(c.AmberGold, pts(0, 228, 90, 238, 140, 270, 0, 270)),
            Bank(c.Vermilion, pts(0, 246, 60, 254, 90, 270, 0, 270)),
            Bank(c.Ruby, pts(0, 258, 36, 270, 0, 270)),
            Bank(c.Plum, pts(400, 228, 340, 240, 300, 270, 400, 270)),
            Bank(c.Crimson, pts(400, 248, 360, 258, 330, 270, 400, 270)),
        ),
    )
}

private fun thinScene(): Scene {
    val c = LongboardColors
    return Scene(
        height = 112f,
        bands = listOf(
            Band(28f, c.Plum, 3f, 1.2f, 0.3f),
            Band(42f, c.Crimson, 2.6f, 1.3f, 1f),
            Band(56f, c.Ruby, 2.3f, 1.2f, 1.7f),
            Band(68f, c.Vermilion, 2f, 1.3f, 2.4f),
            Band(78f, c.Rose, 1.7f, 1.2f, 3f),
            Band(86f, c.Coral, 1.5f, 1.15f, 3.6f),
            Band(94f, c.AmberGold, 1.3f, 1.1f, 4.2f),
            Band(100f, c.PaleSky, 1.1f, 1.05f, 4.8f),
        ),
        starY = 26f,
        stars = 22,
        sun = Offset(280f, 98f),
        sunR1 = 18f,
        sunR2 = 14f,
        ridges = listOf(
            ridge(c.MauveHaze, c.Blush, null, pts(-8, 86, 40, 74, 90, 88, 140, 76, 200, 90, 260, 80, 320, 74, 408, 86)),
            ridge(c.VioletRidge, c.MagentaPink, c.Plum, pts(-8, 96, 60, 84, 120, 98, 180, 86, 250, 96, 320, 84, 408, 94)),
            ridge(c.Plum, c.MagentaPink, null, pts(-8, 104, 80, 96, 160, 104, 240, 96, 320, 104, 408, 98)),
            ridge(c.Plum, c.Coral, c.Crimson, pts(-8, 98, 50, 90, 110, 104, 170, 100, 210, 112)),
            ridge(c.DeepRiver, c.RiverTeal, c.NightIndigo, pts(230, 112, 270, 100, 310, 104, 350, 92, 408, 102)),
            ridge(c.DeepRiver, c.Mint, null, pts(300, 112, 340, 102, 370, 98, 408, 106)),
        ),
        river = River(Offset(280f, 98f), Offset(300f, 104f), Offset(180f, 108f), Offset(210f, 112f), 50, 8f, 40f, 1.2f),
        banks = listOf(
            Bank(c.AmberGold, pts(0, 104, 70, 108, 110, 112, 0, 112)),
            Bank(c.Plum, pts(400, 104, 340, 108, 300, 112, 400, 112)),
        ),
    )
}

private fun ridge(base: Color, lit: Color, shadow: Color?, points: List<Offset>) = Ridge(points, base, lit, shadow)

private fun pts(vararg n: Int): List<Offset> {
    val out = ArrayList<Offset>(n.size / 2)
    var i = 0
    while (i < n.size) {
        out += Offset(n[i].toFloat(), n[i + 1].toFloat())
        i += 2
    }
    return out
}

private fun DrawScope.drawScene(scene: Scene) {
    val c = LongboardColors
    drawRect(c.NightIndigo, Offset.Zero, androidx.compose.ui.geometry.Size(400f, scene.height))
    val random = Random(7)
    val starColors = listOf(c.PaleSky, c.Mint, c.Blush, c.AmberGold, c.Mist, c.Aqua)
    val radii = floatArrayOf(0.7f, 0.8f, 0.9f, 1.1f, 1.3f, 1.6f)
    repeat(scene.stars) {
        val y = random.nextFloat().pow(1.35f) * scene.starY
        val x = random.nextFloat() * 400f
        val radius = radii[random.nextInt(radii.size)]
        val color = starColors[random.nextInt(starColors.size)].copy(alpha = 0.78f)
        drawCircle(color, radius, Offset(x, y))
    }
    scene.bands.forEach { band ->
        val path = Path()
        path.moveTo(0f, scene.height)
        path.lineTo(0f, bandTop(band, 0f))
        for (step in 0..64) {
            val x = 400f * step / 64f
            path.lineTo(x, bandTop(band, x))
        }
        path.lineTo(400f, scene.height)
        path.close()
        drawPath(path, band.color)
    }
    drawCircle(c.AmberGold, scene.sunR1, scene.sun)
    drawCircle(c.PaleSky, scene.sunR2, scene.sun)
    scene.ridges.forEach { drawRidge(it, scene.height) }
    drawRiver(scene.river)
    scene.banks.forEach { bank ->
        val path = Path()
        bank.points.forEachIndexed { index, point ->
            if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
        }
        path.close()
        drawPath(path, bank.color)
    }
}

private fun bandTop(band: Band, x: Float): Float {
    val u = x / 400f
    return band.y +
        band.amp * sin(u * 2.0 * PI * band.freq + band.phase).toFloat() +
        0.35f * band.amp * sin(u * PI * 7.3 + 2.0 * band.phase).toFloat()
}

private fun DrawScope.drawRidge(ridge: Ridge, bottom: Float) {
    val path = Path()
    val first = ridge.points.first()
    path.moveTo(first.x, bottom)
    ridge.points.forEach { path.lineTo(it.x, it.y) }
    val last = ridge.points.last()
    path.lineTo(last.x, bottom)
    path.close()
    drawPath(path, ridge.base)
    for (i in 1 until ridge.points.lastIndex) {
        val left = ridge.points[i - 1]
        val peak = ridge.points[i]
        val right = ridge.points[i + 1]
        if (peak.y < left.y && peak.y < right.y) {
            val litY = maxOf(left.y, peak.y) + 10f
            val lit = Path().apply {
                moveTo(peak.x, peak.y)
                lineTo(left.x, left.y)
                lineTo((left.x + peak.x) / 2f, litY)
                close()
            }
            drawPath(lit, ridge.lit)
            val shadow = ridge.shadow
            if (shadow != null) {
                val shade = Path().apply {
                    moveTo(peak.x, peak.y)
                    lineTo(right.x, right.y)
                    lineTo((peak.x + right.x) / 2f + 4f, maxOf(peak.y, right.y) + 10f)
                    close()
                }
                drawPath(shade, shadow)
            }
        }
    }
}

private val riverStripes = listOf(
    -0.04f to 0.08f,
    0.08f to 0.18f,
    0.18f to 0.34f,
    0.34f to 0.40f,
    0.40f to 0.55f,
    0.55f to 0.61f,
    0.59f to 0.76f,
    0.76f to 0.86f,
    0.86f to 0.95f,
    0.95f to 1.06f,
)

private fun DrawScope.drawRiver(river: River) {
    val c = LongboardColors
    val colors = listOf(c.AmberGold, c.DeepRiver, c.RiverTeal, c.Aqua, c.Mint, c.Mist, c.Blush, c.MagentaPink, c.RiverTeal, c.DeepRiver)
    val samples = ArrayList<Offset>(river.steps + 1)
    val normals = ArrayList<Offset>(river.steps + 1)
    val widths = FloatArray(river.steps + 1)
    for (step in 0..river.steps) {
        val t = step.toFloat() / river.steps
        samples += cubic(river.p0, river.p1, river.p2, river.p3, t)
        val tangent = cubic(river.p0, river.p1, river.p2, river.p3, (t + 0.01f).coerceAtMost(1f)) -
            cubic(river.p0, river.p1, river.p2, river.p3, (t - 0.01f).coerceAtLeast(0f))
        val length = kotlin.math.hypot(tangent.x, tangent.y).coerceAtLeast(0.001f)
        normals += Offset(-tangent.y / length, tangent.x / length)
        widths[step] = river.w0 + river.w1 * t.pow(river.power)
    }
    for (stripe in riverStripes.indices) {
        val (from, to) = riverStripes[stripe]
        val path = Path()
        fun edge(step: Int, across: Float): Offset {
            val half = widths[step] / 2f
            val left = samples[step] - normals[step] * half
            val right = samples[step] + normals[step] * half
            return Offset(left.x + (right.x - left.x) * across, left.y + (right.y - left.y) * across)
        }
        val start = edge(0, from)
        path.moveTo(start.x, start.y)
        for (step in 1..river.steps) {
            val point = edge(step, from)
            path.lineTo(point.x, point.y)
        }
        for (step in river.steps downTo 0) {
            val point = edge(step, to)
            path.lineTo(point.x, point.y)
        }
        path.close()
        drawPath(path, colors[stripe])
    }
}

private fun cubic(p0: Offset, p1: Offset, p2: Offset, p3: Offset, t: Float): Offset {
    val u = 1f - t
    return p0 * (u * u * u) + p1 * (3f * u * u * t) + p2 * (3f * u * t * t) + p3 * (t * t * t)
}
