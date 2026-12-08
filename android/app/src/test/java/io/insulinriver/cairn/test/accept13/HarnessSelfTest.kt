package io.insulinriver.cairn.test.accept13

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** H1–H7. Each case is the proof named in round 13 section 5.0. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HarnessSelfTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun invisibleTextIsFlaggedThroughTheMatrixPath() {
        rule.setContent {
            Box(Modifier.fillMaxSize().background(Color.White)) {
                Text("Ghost", color = Color.White, fontSize = 20.sp)
            }
        }
        rule.waitForIdle()
        val pipeline = ScreenPipeline(rule)
        val bitmap = pipeline.draw()
        val page = pipeline.inspect(bitmap)
        assertTrue(page.problems.toString(), page.problems.any { it.startsWith("C1") && it.contains("Ghost") && it.contains("1.00") })
    }

    @Test fun offPageBoxesDoNotClampOrOverlap() {
        rule.setContent {
            Box(Modifier.fillMaxSize()) {
                Text("One", color = Color.Black, fontSize = 20.sp, modifier = Modifier.offset(y = 4000.dp))
                Text("Two", color = Color.Black, fontSize = 20.sp, modifier = Modifier.offset(y = 4040.dp))
            }
        }
        rule.waitForIdle()
        val pipeline = ScreenPipeline(rule)
        val page = pipeline.inspect(pipeline.draw())
        val gaps = page.problems.filter { it.startsWith("C2") && (it.contains("One") || it.contains("Two")) }
        assertTrue(page.problems.toString(), gaps.isEmpty())
        assertTrue(page.problems.toString(), page.problems.none { it.contains("1.0px") && it.contains("One") })
    }

    @Test @Config(fontScale = 1.0f) fun paddedClickableIsCheckedAt10() = paddedClickable()
    @Test @Config(fontScale = 1.3f) fun paddedClickableIsCheckedAt13() = paddedClickable()
    @Test @Config(fontScale = 2.0f) fun paddedClickableIsCheckedAt20() = paddedClickable()

    private fun paddedClickable() {
        rule.setContent {
            Box(Modifier.background(Color.White)) {
                Text(
                    "Save as usual",
                    color = Color.Black,
                    fontSize = 15.sp,
                    modifier = Modifier.clickable {}.padding(vertical = 6.dp),
                )
            }
        }
        rule.waitForIdle()
        val node = rule.onAllNodes(SemanticsMatcher("text") {
            it.config.getOrNull(SemanticsProperties.Text)?.any { part -> part.text == "Save as usual" } == true
        }, useUnmergedTree = true).fetchSemanticsNodes().first()
        val metrics = rule.activity.resources.displayMetrics
        val density = Density(metrics.density, rule.activity.resources.configuration.fontScale)
        val reported = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(reported)
        val (layouts, harness) = resolveTextLayouts(
            reported,
            "Save as usual",
            node.size.width,
            node.size.height,
            density,
            createFontFamilyResolver(rule.activity),
        )
        assertTrue("harness=$harness node=${node.size}", harness == null && layouts.isNotEmpty())
        val pipeline = ScreenPipeline(rule)
        val page = pipeline.inspect(pipeline.draw())
        assertFalse(page.problems.toString(), page.problems.any { it.startsWith("HARNESS") && it.contains("Save as usual") })
        val pixels = pipeline.draw().asImageBitmap().toPixelMap()
        val clips = layouts.flatMap { textClipFailures("Save as usual", it) }
        val boxes = layouts.flatMap { glyphBoxes("Save as usual", it, node.positionInRoot.x, node.positionInRoot.y, 15f, false, 1, pixels) }
        val contrast = contrastFailures(pixels, boxes, 4)
        val overlap = overlapFailures(boxes, 6f)
        assertTrue("C3 $clips", clips.isEmpty())
        assertTrue("C1 $contrast", contrast.isEmpty())
        assertTrue("C2 $overlap", overlap.isEmpty())
    }

    @Test fun shortLineInsideTallLayoutIsFlagged() {
        val metrics = rule.activity.resources.displayMetrics
        val density = Density(metrics.density, rule.activity.resources.configuration.fontScale)
        val resolver = createFontFamilyResolver(rule.activity)
        val measurer = TextMeasurer(resolver, density, LayoutDirection.Ltr)
        val measured = measurer.measure(
            text = AnnotatedString("Hi"),
            style = TextStyle(fontSize = 12.sp),
            constraints = Constraints(maxWidth = 400, minHeight = 285),
        )
        assertTrue("height=${measured.size.height} line=${measured.getLineBottom(0)}", measured.size.height >= 285)
        assertTrue(measured.getLineBottom(0) < 0.75f * measured.size.height)
        val (_, harness) = resolveTextLayouts(listOf(measured), "Hi", 400, measured.size.height, density, resolver)
        assertNotNull(harness)
        assertTrue(harness!!, harness.contains(measured.size.height.toString()))
    }

    @Test fun fringeAbove800IsInkForTheOldRuleAndNotForTheRelativeRule() {
        val background = AndroidColor.WHITE
        val ink = AndroidColor.BLACK
        val fringe = blend(background, ink, 20f / 255f)
        val d2 = channelDistance(fringe, background)
        assertTrue("distance2=$d2", d2 > 800)
        val full = channelDistance(ink, background)
        assertTrue(d2 < 0.25 * full)
        val bitmap = Bitmap.createBitmap(20, 12, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(background)
        for (y in 2..9) bitmap.setPixel(5, y, fringe)
        for (x in 6..10) for (y in 2..9) bitmap.setPixel(x, y, ink)
        val trimmed = trimToInk(bitmap.asImageBitmap().toPixelMap(), Box("250", 2f, 1f, 16f, 11f))
        assertNotNull(trimmed)
        assertTrue(trimmed.toString(), trimmed!!.left.toInt() == 6)
    }

    private fun channelDistance(a: Int, b: Int): Int {
        val dr = AndroidColor.red(a) - AndroidColor.red(b)
        val dg = AndroidColor.green(a) - AndroidColor.green(b)
        val db = AndroidColor.blue(a) - AndroidColor.blue(b)
        return dr * dr + dg * dg + db * db
    }

    @Test fun fringeColumnDoesNotMoveTheInkEdge() {
        val light = trimEdge(AndroidColor.WHITE, AndroidColor.BLACK)
        val dark = trimEdge(AndroidColor.BLACK, AndroidColor.WHITE)
        assertTrue("light=$light dark=$dark", light == dark && light == 6)
    }

    private fun trimEdge(background: Int, ink: Int): Int {
        val bitmap = Bitmap.createBitmap(20, 12, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(background)
        val fringe = blend(background, ink, 0.04f)
        for (y in 2..9) bitmap.setPixel(5, y, fringe)
        for (x in 6..10) for (y in 2..9) bitmap.setPixel(x, y, ink)
        val pixels = bitmap.asImageBitmap().toPixelMap()
        val trimmed = trimToInk(pixels, Box("250", 2f, 1f, 16f, 11f))
        assertNotNull(trimmed)
        return trimmed!!.left.toInt()
    }

    @Test fun maskedLabelDoesNotAbsorbItsNeighbour() {
        val bitmap = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(AndroidColor.WHITE)
        for (x in 4..8) for (y in 4..14) bitmap.setPixel(x, y, AndroidColor.BLACK)
        for (x in 14..18) for (y in 4..14) bitmap.setPixel(x, y, AndroidColor.BLACK)
        val pixels = bitmap.asImageBitmap().toPixelMap()
        val a = Box("70", 2f, 2f, 22f, 16f)
        val b = Box("54", 12f, 2f, 24f, 16f)
        val trimmed = trimToInk(pixels, a, mask = listOf(b))
        assertNotNull(trimmed)
        assertTrue(trimmed.toString(), trimmed!!.right <= 12f)
    }

    @Test fun overshootUsesTheReportedBoxNotTheMarginCap() {
        val hits = chartClipFailures(Box("250", -39f, 10f, 20f, 24f), canvasWidth = 400f, canvasHeight = 300f, marginPx = 3f, density = 3f)
        assertTrue(hits.toString(), hits.any { it.substringBefore(" vs ").contains("13.00dp") })
        assertFalse(hits.toString(), hits.any { it.substringBefore(" vs ").contains("1.00dp") })
        val clamped = chartClipFailures(
            Box("250", 0f, 10f, 20f, 24f),
            canvasWidth = 400f,
            canvasHeight = 300f,
            marginPx = 3f,
            density = 3f,
            reported = Box("250", -39f, 10f, 20f, 24f),
        )
        assertTrue(clamped.toString(), clamped.any { it.substringBefore(" vs ").contains("13.00dp") })
        assertFalse(clamped.toString(), clamped.any { it.substringBefore(" vs ").contains("1.00dp") })
    }

    private fun blend(from: Int, to: Int, t: Float): Int {
        fun channel(a: Int, b: Int) = (a + (b - a) * t).toInt().coerceIn(0, 255)
        return AndroidColor.rgb(
            channel(AndroidColor.red(from), AndroidColor.red(to)),
            channel(AndroidColor.green(from), AndroidColor.green(to)),
            channel(AndroidColor.blue(from), AndroidColor.blue(to)),
        )
    }
}
