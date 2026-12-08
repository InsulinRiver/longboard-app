package io.insulinriver.cairn.test.watchcore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * v8.3: dynamic chart scale, group-centred number + arrow, labels on the chart.
 * Screenshots are synthetic traces rendered by this module's pixel face
 * (renderChart + placeGroup + Inter), not a Wear emulator.
 */
class WatchFaceV83Test {
    @Test fun scaleStaysOnTheTargetBandWhenReadingsAreInRange() {
        val scale = chartScale(listOf(90.0, 120.0, 160.0))
        assertEquals(60.0, scale.yLo, 0.001)
        assertEquals(190.0, scale.yHi, 0.001)
        for (mg in listOf(90.0, 120.0, 160.0, 70.0, 180.0)) assertInside(scale, mg)
    }

    @Test fun scaleOpensForAFiftyToFourHundredSpike() {
        val scale = chartScale(listOf(50.0, 140.0, 400.0, 388.0))
        assertEquals(40.0, scale.yLo, 0.001)
        assertEquals(410.0, scale.yHi, 0.001)
        assertTrue(scale.yLo >= AXIS_FLOOR)
        assertTrue(scale.yHi <= AXIS_CEILING)
        for (mg in listOf(50.0, 400.0, 70.0, 180.0)) assertInside(scale, mg)
        val low = scale.pixelY(50.0)
        val high = scale.pixelY(400.0)
        assertTrue(high < low)
        assertTrue(low < Layout.CHART_B)
        assertTrue(high > Layout.CHART_T)
    }

    @Test fun singleLowReadingOf45StopsAtTheFloor() {
        val scale = chartScale(listOf(45.0))
        assertEquals(AXIS_FLOOR, scale.yLo, 0.001)
        assertEquals(190.0, scale.yHi, 0.001)
        assertInside(scale, 45.0)
        assertInside(scale, 70.0)
    }

    @Test fun nanDoesNotMoveTheAxis() {
        val scale = chartScale(listOf(Double.NaN, Double.POSITIVE_INFINITY, 100.0))
        assertEquals(60.0, scale.yLo, 0.001)
        assertEquals(190.0, scale.yHi, 0.001)
        assertEquals(chartScale(emptyList()), chartScale(listOf(Double.NaN)))
    }

    @Test fun highSentinelDoesNotInventANumberOrMoveTheAxis() {
        val scale = chartScale(listOf(401.0))
        assertEquals(60.0, scale.yLo, 0.001)
        assertEquals(190.0, scale.yHi, 0.001)
        assertEquals(Sentinel.HIGH, sentinelOf(401.0))
        assertEquals(null, sentinelOf(400.0))
        val now = 1_700_000_000_000L
        val runs = chartPoints(listOf(Sample(now - 60_000L, 401.0)), now)
        assertEquals(1, runs.size)
        assertEquals(PlotMark.HIGH_SENTINEL, runs[0][0].mark)
        assertEquals(scale.edgeY(Sentinel.HIGH), runs[0][0].y, 0.001)
        assertTrue(runs[0][0].y > Layout.CHART_T && runs[0][0].y < Layout.CHART_B)
    }

    @Test fun lowSentinelPlotsOnTheBottomEdge() {
        val now = 1_700_000_000_000L
        val scale = chartScale(listOf(39.0, 110.0))
        assertEquals(60.0, scale.yLo, 0.001)
        val runs = chartPoints(listOf(Sample(now - 120_000L, 39.0), Sample(now - 60_000L, 110.0)), now, scale = scale)
        val marker = runs.flatten().single { it.mark == PlotMark.LOW_SENTINEL }
        assertEquals(scale.edgeY(Sentinel.LOW), marker.y, 0.001)
        val reading = runs.flatten().single { it.mark == PlotMark.READING && it.mgdl == 110.0 }
        assertInside(scale, reading.mgdl)
    }

    @Test fun emptyWindowUsesTheTargetBand() {
        val scale = chartScale(emptyList())
        assertEquals(60.0, scale.yLo, 0.001)
        assertEquals(190.0, scale.yHi, 0.001)
        assertTrue(chartPoints(emptyList(), 1_700_000_000_000L).isEmpty())
    }

    @Test fun oneReadingStaysInsideTheBox() {
        val scale = chartScale(listOf(120.0))
        assertEquals(60.0, scale.yLo, 0.001)
        assertEquals(190.0, scale.yHi, 0.001)
        val now = 1_700_000_000_000L
        val point = chartPoints(listOf(Sample(now - 5 * 60_000L, 120.0)), now, scale = scale).single().single()
        assertEquals(PlotMark.READING, point.mark)
        assertEquals(scale.pixelY(120.0), point.y, 0.001)
        assertInside(scale, 120.0)
    }

    @Test fun gapsDoNotChangeTheScaleAndStaySeparateRuns() {
        val now = 1_700_000_000_000L
        val samples = listOf(
            Sample(now - 40 * 60_000L, 50.0),
            Sample(now - 30 * 60_000L, 80.0),
            Sample(now - 5 * 60_000L, 400.0),
        )
        val scale = chartScale(samples.map { it.mgdl })
        assertEquals(40.0, scale.yLo, 0.001)
        assertEquals(410.0, scale.yHi, 0.001)
        val runs = chartPoints(samples, now, scale = scale)
        assertEquals(2, runs.size)
        val ys = runs.flatten().filter { it.mark == PlotMark.READING }.map { it.y }
        assertTrue(ys.all { it > Layout.CHART_T && it < Layout.CHART_B })
        assertInside(scale, 50.0)
        assertInside(scale, 400.0)
    }

    @Test fun targetLabelsMoveWithTheScaleAndStayReadable() {
        val zone = ZoneId.of("America/Denver")
        val now = ZonedDateTime.of(2026, 12, 7, 6, 40, 0, 0, zone)
        val inRange = chartScale(listOf(90.0, 160.0))
        val hours = civilHourLabels(now, mode24 = false).labels
        val calm = layoutTargets(inRange, hours)
        assertTrue(calm.note, calm.note.contains("sit on their rails"))
        assertSeparated(calm)
        val seventy = calm.tags.single { it.text == "70" }
        val hourTop = hours.minOf { label ->
            val padY = 2.0
            Layout.HOUR_LABEL_CY - InkWidths.height(label.text) / 2.0 - padY
        }
        assertTrue("70 bottom ${seventy.bottom} hour top $hourTop", seventy.bottom <= hourTop - 3.0)
        assertTrue(seventy.bottom < Layout.CHART_B)
        assertTrue(calm.tags.single { it.text == "180" }.top > Layout.CHART_T)

        val spike = chartScale(listOf(50.0, 400.0))
        val wide = layoutTargets(spike, civilHourLabels(now, mode24 = false).labels)
        assertTrue(wide.note, wide.note.contains("moved"))
        assertSeparated(wide)
        for (tag in wide.tags) {
            assertTrue(tag.text, tag.top > Layout.CHART_T && tag.bottom < Layout.CHART_B + 12)
        }
        val y70 = wide.tags.single { it.text == "70" }.cy
        val y180 = wide.tags.single { it.text == "180" }.cy
        assertTrue(y180 < y70)
    }

    @Test fun chartPaintsHourAndRangeLabels() {
        val zone = ZoneId.of("America/Denver")
        val now = ZonedDateTime.of(2026, 12, 7, 6, 40, 0, 0, zone).toInstant().toEpochMilli()
        val pixels = renderChart(emptyList(), now, ambient = false, neutral = false, zone = zone, mode24 = false)
        var sky = 0
        for (p in pixels) if (isSkyGlyph(p)) sky += 1
        assertTrue("sky label pixels $sky", sky > 40)
        val labels = civilHourLabels(ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), zone), false)
        assertEquals(listOf("4am", "5am", "6am"), labels.labels.map { it.text })
    }

    @Test fun groupCenteringMatchesTheV82Table() {
        val rows = listOf(
            Row("151", 0.0, 0.0, 106.0, 199.00, 146.12, 304.00, 33.00),
            Row("388", -45.0, 0.0, 145.0, 204.86, 132.73, 317.64, 19.36),
            Row("62", 45.0, 0.0, 93.0, 204.86, 157.98, 291.64, 45.36),
            Row("100", 0.0, 0.0, 135.0, 199.00, 132.12, 318.50, 18.50),
            Row("48", 45.0, HOTROD_FRAME_INSET, 99.0, 204.86, 155.48, 306.64, 30.36),
        )
        for (row in rows) {
            val lay = placeGroup(row.ink, row.angle, row.inset)
            assertNear(row.name, "digitsCx", row.cx, lay.digitsCx)
            assertNear(row.name, "inkLeft", row.left, lay.digitsLeft)
            assertNear(row.name, "tip", row.tip, lay.tipX)
            assertNear(row.name, "gapL", row.gap, lay.gapLeft)
            assertNear(row.name, "gapR", row.gap, lay.gapRight)
            assertEquals(row.name, 0.0, lay.gapLeft - lay.gapRight, 0.05)
            assertEquals(row.name, 80.0, lay.hrX, 0.01)
            assertEquals(row.name, 370.0, lay.stepsX, 0.01)
            assertEquals(row.name, 0.0, lay.chipShift, 0.01)
            assertEquals(row.name, 40.0, lay.arrowLength, 0.01)
            assertEquals(row.name, 12.0, lay.intraGap, 0.01)
            assertFalse(lay.shortened)
            assertEquals(row.name, 123.0, lay.midY, 0.01)
        }
    }

    @Test fun wideInkNudgesChipsInsteadOfShrinkingDigits() {
        val lay = placeGroup(inkWidth = 164.0, angleDeg = 0.0)
        assertTrue("gaps ${lay.gapLeft} ${lay.gapRight}", lay.gapLeft >= 6.0 && lay.gapRight >= 6.0)
        assertTrue(lay.chipShift > 0.0)
        assertEquals(lay.gapLeft, lay.gapRight, 0.05)
        assertEquals(12.0, lay.intraGap, 0.01)
        assertEquals(40.0, lay.arrowLength, 0.01)
        assertTrue(lay.hrX < 80.0)
        assertTrue(lay.stepsX > 370.0)
    }

    @Test fun under55IsHotRodAnd55To69StaysLow() {
        val urgent = decide(reading(48.0, "FortyFiveDown"))
        assertEquals(FaceState.URGENT, urgent.state)
        assertTrue(urgent.plate)
        assertNotEquals(NumberStyle.LOW, urgent.style)
        assertEquals(Palette.DIGIT, heroInk(urgent.hero, urgent.style, ambient = false))
        assertEquals(HOTROD_FRAME_INSET, frameInsetFor(urgent.hero, urgent.plate), 0.001)
        val low = decide(reading(62.0, "FortyFiveDown"))
        assertEquals(NumberStyle.LOW, low.style)
        assertFalse(low.plate)
        assertEquals(Palette.LOW, heroInk(low.hero, low.style, ambient = false))
        assertEquals("#FF6B6B", Palette.LOW.hex())
        val edge = decide(reading(55.0, "Flat"))
        assertEquals(NumberStyle.LOW, edge.style)
        assertFalse(edge.plate)
        val sixtyNine = decide(reading(69.0, "Flat"))
        assertEquals(NumberStyle.LOW, sixtyNine.style)
        assertEquals("3 min", decide(reading(151.0, "Flat", minutes = 3.0)).ageLabel)
    }

    @Test fun faceXmlFollowsTheV83Homes() {
        val xml = File(repoRoot(), "android/watchface/src/watchface/watchface.xml").readText()
        assertFalse(xml.contains("EXAMPLE DATA"))
        assertFalse(xml.contains("x=\"300\""))
        assertTrue(xml.contains("x=\"90\""))
        assertTrue(xml.contains("y=\"68\""))
        assertTrue(xml.contains("width=\"290\""))
        assertTrue(xml.contains("y=\"167\""))
        assertTrue(xml.contains("y=\"275\""))
        assertTrue(xml.contains("thickness=\"3.4\""))
        assertTrue(xml.contains("#1C1951"))
        assertTrue(xml.contains("y=\"304\""))
        assertEquals(225, Layout.CHIP_IOB[0])
        assertEquals(308, Layout.CHIP_IOB[1])
        assertEquals(80, Layout.CHIP_BPM[0])
        assertEquals(370, Layout.CHIP_STEPS[0])
        assertEquals(1, Regex("""name="iob"""").findAll(xml).count())
        assertFalse(xml.contains("y=\"333\""))
        assertFalse(xml.contains("y=\"325\""))
        assertFalse(xml.contains("y=\"358\""))
    }

    @Test fun landscapeDoesNotBakeTheOldIobDisc() {
        for (name in listOf("landscape_interactive.png", "landscape_aod.png")) {
            val land = ImageIO.read(File(repoRoot(), "android/watchface/src/main/res/drawable/$name"))
            var ghost = 0
            for (y in 330..400) for (x in 190..260) {
                val p = land.getRGB(x, y)
                val a = (p ushr 24) and 0xFF
                val r = (p ushr 16) and 0xFF
                val b = p and 0xFF
                if (a < 250 && r < 60 && b < 130) ghost += 1
            }
            assertEquals(name, 0, ghost)
            assertRingMatchesArt(land, name)
        }
    }

    @Test fun inRangeTraceCoreIsTeal() {
        val now = 1_700_000_000_000L
        val samples = curve151().map { (ago, mg) -> Sample(now - (ago * 3_600_000.0).toLong(), mg) }
        val pixels = renderChart(samples, now, ambient = false, neutral = false, labels = false)
        val mid = chartPoints(samples, now).flatten().filter { it.mark == PlotMark.READING }.let { it[it.size / 2] }
        val x = mid.x.roundToInt()
        val y = mid.y.roundToInt()
        val p = argb(pixels, x, y)
        assertChannel("r", (p ushr 16) and 0xFF, 0x3E)
        assertChannel("g", (p ushr 8) and 0xFF, 0xE8)
        assertChannel("b", p and 0xFF, 0xC8)
    }

    private fun assertChannel(name: String, actual: Int, expected: Int) {
        assertTrue("$name $actual vs $expected", kotlin.math.abs(actual - expected) <= 18)
    }

    private fun assertRingMatchesArt(image: BufferedImage, name: String) {
        var dark = 0
        var checked = 0
        for (deg in 0 until 360 step 6) {
            val angle = Math.toRadians(deg.toDouble())
            fun lum(radius: Double): Double {
                val x = (225.0 + radius * Math.cos(angle)).roundToInt()
                val y = (366.0 + radius * Math.sin(angle)).roundToInt()
                if (x !in 0 until image.width || y !in 0 until image.height) return -1.0
                val p = image.getRGB(x, y)
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                return (r + g + b) / 3.0
            }
            val mid = lum(33.0)
            val inner = lum(30.0)
            val outer = lum(36.0)
            if (mid < 0.0 || inner < 0.0 || outer < 0.0) continue
            checked += 1
            if (mid + 22.0 < inner && mid + 22.0 < outer) dark += 1
        }
        assertTrue("$name dark ring $dark of $checked", dark <= 2)
    }

    @Test fun fifteenMinuteGapKeepsTheLineAndALongerGapBreaksIt() {
        val now = 1_700_000_000_000L
        val close = chartPoints(
            listOf(Sample(now - 20 * 60_000L, 100.0), Sample(now - 7 * 60_000L, 110.0)),
            now,
        )
        assertEquals(1, close.size)
        val split = chartPoints(
            listOf(Sample(now - 40 * 60_000L, 100.0), Sample(now - 10 * 60_000L, 120.0)),
            now,
        )
        assertEquals(2, split.size)
    }

    @Test fun spikeTraceReachesBothEdgesOfTheChartBox() {
        val now = 1_700_000_000_000L
        val samples = spike50to400().map { (ago, mg) -> Sample(now - (ago * 3_600_000.0).toLong(), mg) }
        val points = chartPoints(samples, now).flatten().filter { it.mark == PlotMark.READING }
        assertTrue(points.size > 30)
        val low = points.minBy { it.mgdl }
        val high = points.maxBy { it.mgdl }
        assertTrue("low y ${low.y} mg ${low.mgdl}", kotlin.math.abs(low.y - Layout.CHART_B) <= 6.0)
        assertTrue("high y ${high.y} mg ${high.mgdl}", kotlin.math.abs(high.y - Layout.CHART_T) <= 6.0)
        assertTrue(points.all { it.y > Layout.CHART_T && it.y < Layout.CHART_B })
        assertTrue(low.mgdl < 60.0)
        assertTrue(high.mgdl > 390.0)
    }

    @Test fun syntheticFacesRenderRound() {
        val font = Font.createFont(
            Font.TRUETYPE_FONT,
            File(repoRoot(), "android/watchface/src/main/res/font/inter_extrabold.ttf"),
        )
        val labelFont = Font.createFont(
            Font.TRUETYPE_FONT,
            File(repoRoot(), "android/watchface/src/main/res/font/inter_bold.ttf"),
        )
        val outDir = File(repoRoot(), "android/watch-core/build/watch-shots")
        outDir.mkdirs()
        val artifacts = File("/opt/cursor/artifacts")
        if (!artifacts.isDirectory) artifacts.mkdirs()
        val shots = listOf(
            Shot("a-in-range-151-flat", 151.0, "Flat", curve151(), ambient = false),
            Shot("b-spike-50-400-388-fortyfiveup", 388.0, "FortyFiveUp", spike50to400(), ambient = false),
            Shot("c-62-fortyfivedown", 62.0, "FortyFiveDown", decline(110.0, 62.0), ambient = false),
            Shot("d-48-hotrod", 48.0, "FortyFiveDown", decline(90.0, 48.0), ambient = false),
            Shot("e-ambient-151-flat", 151.0, "Flat", curve151(), ambient = true),
        )
        val rendered = mutableMapOf<String, BufferedImage>()
        for (shot in shots) {
            val image = renderShot(shot, font, labelFont)
            assertEquals(450, image.width)
            assertEquals(450, image.height)
            rendered[shot.name] = image
            val file = File(outDir, "${shot.name}.png")
            ImageIO.write(image, "png", file)
            assertTrue(file.length() > 1000)
            if (artifacts.isDirectory) file.copyTo(File(artifacts, file.name), overwrite = true)
        }
        val mock = ImageIO.read(File(repoRoot(), "design/watch/v8.3/longboard-watchface-450-v8.3.png"))
        writePair(outDir, artifacts, "compare-mock-vs-a", mock, rendered.getValue("a-in-range-151-flat"))
        writePair(
            outDir,
            artifacts,
            "compare-151-vs-spike",
            rendered.getValue("a-in-range-151-flat"),
            rendered.getValue("b-spike-50-400-388-fortyfiveup"),
        )
    }

    private fun writePair(outDir: File, artifacts: File, name: String, left: BufferedImage, right: BufferedImage) {
        val pair = BufferedImage(900, 450, BufferedImage.TYPE_INT_ARGB)
        val g = pair.createGraphics()
        g.drawImage(left, 0, 0, 450, 450, null)
        g.drawImage(right, 450, 0, 450, 450, null)
        g.dispose()
        val file = File(outDir, "$name.png")
        ImageIO.write(pair, "png", file)
        if (artifacts.isDirectory) file.copyTo(File(artifacts, file.name), overwrite = true)
    }

    private fun assertInside(scale: ChartScale, mgdl: Double) {
        val t = (mgdl - scale.yLo) / (scale.yHi - scale.yLo)
        assertTrue("$mgdl t=$t on ${scale.yLo}..${scale.yHi}", t in 0.0..1.0)
        val y = scale.pixelY(mgdl)
        assertTrue("$mgdl y=$y", y > Layout.CHART_T && y < Layout.CHART_B)
    }

    private fun assertSeparated(layout: TargetLayout) {
        val a = layout.tags[0]
        val b = layout.tags[1]
        val gap = if (a.top > b.bottom) a.top - b.bottom else b.top - a.bottom
        assertTrue(layout.note, gap >= 4.0 - 0.05)
    }

    private fun assertNear(name: String, field: String, expected: Double, actual: Double) {
        assertTrue("$name $field expected $expected actual $actual", abs(expected - actual) <= 1.0)
    }

    private fun isSkyGlyph(p: Int): Boolean {
        val a = (p ushr 24) and 0xFF
        return a == 255 &&
            (p ushr 16 and 0xFF) == Palette.SKY.r &&
            (p ushr 8 and 0xFF) == Palette.SKY.g &&
            (p and 0xFF) == Palette.SKY.b
    }

    private data class Row(
        val name: String,
        val angle: Double,
        val inset: Double,
        val ink: Double,
        val cx: Double,
        val left: Double,
        val tip: Double,
        val gap: Double,
    )

    private data class Shot(
        val name: String,
        val mgdl: Double,
        val direction: String,
        val trace: List<Pair<Double, Double>>,
        val ambient: Boolean,
    )

    /** 36 readings at a 5-minute cadence, ending at now. t = 0 is the oldest, t = 1 is now. */
    private fun cadence(value: (t: Double) -> Double): List<Pair<Double, Double>> =
        (0 until 36).map { i ->
            val t = i / 35.0
            val agoHours = (35 - i) * 5.0 / 60.0
            agoHours to value(t)
        }

    private fun curve151() = cadence { t -> 151.0 + (1.0 - t) * 12.0 * kotlin.math.sin(t * Math.PI) }

    private fun spike50to400() = cadence { t ->
        if (t < 0.82) {
            val u = t / 0.82
            50.0 + 350.0 * u * u
        } else {
            val u = (t - 0.82) / 0.18
            400.0 + (388.0 - 400.0) * u
        }
    }

    private fun decline(start: Double, end: Double) = cadence { t -> start + (end - start) * t }

    private fun renderShot(shot: Shot, font: Font, labelFont: Font): BufferedImage {
        val zone = ZoneId.of("America/Denver")
        val whenDenver = ZonedDateTime.of(2026, 12, 7, 6, 40, 0, 0, zone)
        val now = whenDenver.toInstant().toEpochMilli()
        val face = decide(reading(shot.mgdl, shot.direction, minutes = 3.0, now = now))
        val samples = shot.trace.map { (ago, mg) -> Sample(now - (ago * 3_600_000.0).toLong(), mg) }
        val chart = renderChart(
            samples, now, shot.ambient, neutral = false, zone = zone, mode24 = false, labels = false,
        )
        val image = BufferedImage(450, 450, BufferedImage.TYPE_INT_ARGB)
        val landName = if (shot.ambient) "landscape_aod.png" else "landscape_interactive.png"
        val land = ImageIO.read(File(repoRoot(), "android/watchface/src/main/res/drawable/$landName"))
        image.graphics.drawImage(land, 0, 0, null)
        blit(image, chart)
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        drawChips(g, font, shot.ambient)
        val ink = measureInk(g, font.deriveFont(78f), shot.mgdl.roundToInt().toString())
        val layout = placeGroup(ink, directionAngle(shot.direction), frameInsetFor(face.hero, face.plate))
        if (face.plate) {
            val plate = renderHotRod(wide = false, ambient = shot.ambient, plateDim = 1.0)
            blitShift(image, plate, (layout.digitsCx - 225.0).roundToInt(), 0)
        }
        val numberColor = heroInk(face.hero, face.style, shot.ambient)
        drawCentered(g, font.deriveFont(78f), face.hero, layout.digitsCx, 119.0, numberColor, outline = true, ambient = shot.ambient)
        val arrow = IntArray(450 * 450)
        val arrowRgb = heroInk(face.hero, face.style, shot.ambient)
        val night = if (shot.ambient) 0xFF000000.toInt() else Palette.NIGHT.packed()
        paintTrendArrow(arrow, 450, 450, layout.originX, layout.originY, layout.arrowLength, directionAngle(shot.direction), layout.arrowWidth * 1.55, night)
        paintTrendArrow(arrow, 450, 450, layout.originX, layout.originY, layout.arrowLength, directionAngle(shot.direction), layout.arrowWidth, arrowRgb.packed())
        blit(image, arrow)
        val timeColor = if (shot.ambient) Palette.CREAM else Palette.SKY
        drawCentered(g, font.deriveFont(62f), "06:40", 225.0, 55.0, timeColor, outline = true, ambient = shot.ambient)
        drawCentered(g, labelFont.deriveFont(21f), "mg/dL", 225.0, 167.0, timeColor, outline = true, ambient = shot.ambient)
        drawAgePill(g, labelFont, shot.ambient)
        if (face.plate) {
            drawCentered(g, labelFont.deriveFont(14f), "LOW", 158.0, 167.0, Palette.DIGIT, outline = false, ambient = shot.ambient)
        }
        drawAxisLabels(g, labelFont, whenDenver, samples, shot.ambient)
        g.dispose()
        maskCircle(image)
        return image
    }

    private fun measureInk(g: Graphics2D, font: Font, text: String): Double {
        g.font = font
        val bounds = font.createGlyphVector(g.fontRenderContext, text).visualBounds
        return bounds.width
    }

    private fun drawCentered(
        g: Graphics2D,
        font: Font,
        text: String,
        cx: Double,
        cy: Double,
        color: Rgb,
        outline: Boolean,
        ambient: Boolean,
    ) {
        g.font = font
        val b = font.createGlyphVector(g.fontRenderContext, text).visualBounds
        val x = cx - (b.x + b.width / 2.0)
        val y = cy - (b.y + b.height / 2.0)
        if (outline) {
            g.color = if (ambient) Color.BLACK else Color(Palette.NIGHT.r, Palette.NIGHT.g, Palette.NIGHT.b)
            for (dx in -1..1) for (dy in -1..1) {
                if (dx == 0 && dy == 0) continue
                g.drawString(text, (x + dx).toFloat(), (y + dy).toFloat())
            }
        }
        g.color = Color(color.r, color.g, color.b)
        g.drawString(text, x.toFloat(), y.toFloat())
    }

    private fun drawChips(g: Graphics2D, font: Font, ambient: Boolean) {
        val sky = if (ambient) Palette.CREAM else Palette.SKY
        fun disc(cx: Int, cy: Int, ring: Color, keyline: Boolean) {
            g.color = if (ambient) Color.BLACK else Color(Palette.NIGHT.r, Palette.NIGHT.g, Palette.NIGHT.b, if (keyline) 255 else 218)
            g.fillOval(cx - 33, cy - 33, 66, 66)
            if (keyline && !ambient) {
                g.color = Color(Palette.NIGHT.r, Palette.NIGHT.g, Palette.NIGHT.b)
                g.stroke = java.awt.BasicStroke(3.4f)
                g.drawOval(cx - 33, cy - 33, 66, 66)
            }
            g.color = ring
            g.stroke = java.awt.BasicStroke(if (ambient) 1.5f else 2.2f)
            g.drawOval(cx - 33, cy - 33, 66, 66)
        }
        val rose = Color(Palette.ROSE.r, Palette.ROSE.g, Palette.ROSE.b)
        val gold = Color(Palette.AMBER_GOLD.r, Palette.AMBER_GOLD.g, Palette.AMBER_GOLD.b)
        val aqua = Color(0x8D, 0xD2, 0xDA)
        disc(80, 132, if (ambient) Color(Palette.CREAM.r, Palette.CREAM.g, Palette.CREAM.b) else rose, false)
        disc(370, 132, if (ambient) Color(Palette.CREAM.r, Palette.CREAM.g, Palette.CREAM.b) else gold, false)
        disc(225, 308, if (ambient) Color(Palette.CREAM.r, Palette.CREAM.g, Palette.CREAM.b) else aqua, true)
        val icon = if (ambient) Palette.CREAM else null
        drawHeart(g, 80.0, 116.0, 16.0, icon ?: Palette.ROSE)
        drawFeet(g, 370.0, 116.0, 16.0, icon ?: Palette.AMBER_GOLD)
        drawDrop(g, 225.0, 292.0, 16.0, icon ?: Rgb(0x8D, 0xD2, 0xDA))
        drawCentered(g, font.deriveFont(17f), "90", 80.0, 136.0, sky, false, ambient)
        drawCentered(g, font.deriveFont(13f), "bpm", 80.0, 152.0, sky, false, ambient)
        drawCentered(g, font.deriveFont(15f), "6,604", 370.0, 136.0, sky, false, ambient)
        drawCentered(g, font.deriveFont(13f), "steps", 370.0, 152.0, sky, false, ambient)
        drawCentered(g, font.deriveFont(17f), "9.1 U", 225.0, 312.0, sky, false, ambient)
        drawCentered(g, font.deriveFont(13f), "IOB", 225.0, 328.0, sky, false, ambient)
    }

    private fun drawHeart(g: Graphics2D, cx: Double, cy: Double, size: Double, color: Rgb) {
        val pts = java.awt.Polygon()
        for (k in 0 until 80) {
            val t = 2 * Math.PI * k / 80
            val x = 16 * Math.sin(t) * Math.sin(t) * Math.sin(t)
            val y = -(13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t))
            pts.addPoint((cx + x * size / 34.0).roundToInt(), (cy + y * size / 34.0).roundToInt())
        }
        g.color = Color(color.r, color.g, color.b)
        g.fillPolygon(pts)
    }

    private fun drawFeet(g: Graphics2D, cx: Double, cy: Double, size: Double, color: Rgb) {
        g.color = Color(color.r, color.g, color.b)
        val k = size / 20.0
        for (ox in doubleArrayOf(-5.2, 5.2)) {
            val x = cx + ox * k
            val y = cy
            g.fillOval((x - 2.6 * k).roundToInt(), (y - 4.0 * k).roundToInt(), (5.2 * k).roundToInt(), (8.0 * k).roundToInt())
            g.fillOval((x - 2.0 * k).roundToInt(), (y + 3.4 * k).roundToInt(), (4.0 * k).roundToInt(), (4.0 * k).roundToInt())
            g.fillOval((x - 3.6 * k).roundToInt(), (y - 7.0 * k).roundToInt(), (3.2 * k).roundToInt(), (3.2 * k).roundToInt())
            g.fillOval((x - 0.8 * k).roundToInt(), (y - 7.6 * k).roundToInt(), (3.0 * k).roundToInt(), (3.0 * k).roundToInt())
            g.fillOval((x + 1.8 * k).roundToInt(), (y - 6.6 * k).roundToInt(), (2.6 * k).roundToInt(), (2.6 * k).roundToInt())
        }
    }

    private fun drawDrop(g: Graphics2D, cx: Double, cy: Double, size: Double, color: Rgb) {
        g.color = Color(color.r, color.g, color.b)
        val k = size / 20.0
        val r = 6.4 * k
        val cyc = cy + 3.2 * k
        g.fillOval((cx - r).roundToInt(), (cyc - r).roundToInt(), (2 * r).roundToInt(), (2 * r).roundToInt())
        val tri = java.awt.Polygon()
        tri.addPoint(cx.roundToInt(), (cy - 10.2 * k).roundToInt())
        tri.addPoint((cx - r * 0.93).roundToInt(), (cyc - r * 0.35).roundToInt())
        tri.addPoint((cx + r * 0.93).roundToInt(), (cyc - r * 0.35).roundToInt())
        g.fillPolygon(tri)
    }

    private fun drawAgePill(g: Graphics2D, font: Font, ambient: Boolean) {
        val text = "3 min"
        val f = font.deriveFont(14f)
        g.font = f
        val b = f.createGlyphVector(g.fontRenderContext, text).visualBounds
        val padX = 6.0
        val padY = 3.2
        val unit = font.deriveFont(21f).createGlyphVector(g.fontRenderContext, "mg/dL").visualBounds
        val left = 225.0 + unit.width / 2.0 + 6.0
        val w = b.width + 2 * padX
        val h = b.height + 2 * padY
        val top = 167.0 - h / 2.0
        if (!ambient) {
            g.color = Color(Palette.NIGHT.r, Palette.NIGHT.g, Palette.NIGHT.b)
            g.fill(java.awt.geom.RoundRectangle2D.Double(left, top, w, h, h, h))
        }
        val ink = if (ambient) Palette.CREAM else Palette.SKY
        drawCentered(g, f, text, left + w / 2.0, 167.0, ink, outline = ambient, ambient = ambient)
    }

    private fun drawAxisLabels(g: Graphics2D, font: Font, now: ZonedDateTime, samples: List<Sample>, ambient: Boolean) {
        val hours = civilHourLabels(now, mode24 = false)
        val scale = chartScale(samples.map { it.mgdl })
        val ink = if (ambient) Palette.CREAM else Palette.SKY
        for (label in hours.labels) {
            val x = curveX(label.hoursAgo).roundToInt()
            val y0 = (Layout.CHART_B - 14.0).roundToInt()
            val y1 = Layout.CHART_B.roundToInt()
            if (!ambient) {
                g.stroke = java.awt.BasicStroke(3.2f)
                g.color = Color(Palette.NIGHT.r, Palette.NIGHT.g, Palette.NIGHT.b)
                g.drawLine(x, y0, x, y1)
            }
            g.stroke = java.awt.BasicStroke(1.6f)
            g.color = if (ambient) Color(Palette.CREAM.r, Palette.CREAM.g, Palette.CREAM.b) else Color(Palette.SKY.r, Palette.SKY.g, Palette.SKY.b)
            g.drawLine(x, y0, x, y1)
            drawLabelPill(g, font.deriveFont(14f), label.text, label.centerX, Layout.HOUR_LABEL_CY, ink, ambient)
        }
        val targets = layoutTargets(scale, hours.labels, ambient)
        for (tag in targets.tags) {
            drawLabelPill(g, font.deriveFont(13f), tag.text, tag.cx, tag.cy, ink, ambient)
        }
    }

    private fun drawLabelPill(
        g: Graphics2D,
        font: Font,
        text: String,
        cx: Double,
        cy: Double,
        ink: Rgb,
        ambient: Boolean,
    ) {
        g.font = font
        val b = font.createGlyphVector(g.fontRenderContext, text).visualBounds
        val padX = if (ambient) 0.0 else 3.5
        val padY = if (ambient) 0.0 else 2.0
        val w = b.width + 2 * padX
        val h = b.height + 2 * padY
        if (!ambient) {
            g.color = Color(Palette.NIGHT.r, Palette.NIGHT.g, Palette.NIGHT.b)
            g.fill(java.awt.geom.RoundRectangle2D.Double(cx - w / 2.0, cy - h / 2.0, w, h, 8.0, 8.0))
        }
        drawCentered(g, font, text, cx, cy, ink, outline = true, ambient = ambient)
    }

    private fun blit(image: BufferedImage, src: IntArray) {
        val dst = IntArray(450 * 450)
        image.getRGB(0, 0, 450, 450, dst, 0, 450)
        for (i in dst.indices) dst[i] = over(dst[i], src[i])
        image.setRGB(0, 0, 450, 450, dst, 0, 450)
    }

    private fun blitShift(image: BufferedImage, src: IntArray, dx: Int, dy: Int) {
        val dst = IntArray(450 * 450)
        image.getRGB(0, 0, 450, 450, dst, 0, 450)
        for (y in 0 until 450) for (x in 0 until 450) {
            val sx = x - dx
            val sy = y - dy
            if (sx !in 0 until 450 || sy !in 0 until 450) continue
            dst[y * 450 + x] = over(dst[y * 450 + x], src[sy * 450 + sx])
        }
        image.setRGB(0, 0, 450, 450, dst, 0, 450)
    }

    private fun over(dst: Int, src: Int): Int {
        val sa = (src ushr 24) and 0xFF
        if (sa == 0) return dst
        if (sa == 255) return src
        val da = (dst ushr 24) and 0xFF
        val sr = (src ushr 16) and 0xFF
        val sg = (src ushr 8) and 0xFF
        val sb = src and 0xFF
        val dr = (dst ushr 16) and 0xFF
        val dg = (dst ushr 8) and 0xFF
        val db = dst and 0xFF
        val outA = sa + da * (255 - sa) / 255
        if (outA == 0) return 0
        fun ch(sc: Int, dc: Int) = (sc * sa + dc * da * (255 - sa) / 255) / outA
        return (outA shl 24) or (ch(sr, dr) shl 16) or (ch(sg, dg) shl 8) or ch(sb, db)
    }

    private fun maskCircle(image: BufferedImage) {
        val pixels = IntArray(450 * 450)
        image.getRGB(0, 0, 450, 450, pixels, 0, 450)
        val r = 224.5
        for (y in 0 until 450) for (x in 0 until 450) {
            val dx = x - 224.5
            val dy = y - 224.5
            if (dx * dx + dy * dy > r * r) pixels[y * 450 + x] = 0xFF000000.toInt()
        }
        image.setRGB(0, 0, 450, 450, pixels, 0, 450)
    }

    private val nowFixed = 1_700_000_000_000L

    private fun reading(mgdl: Double, direction: String, minutes: Double = 1.0, now: Long = nowFixed) = FaceInput(
        hasReading = true,
        phoneConnected = true,
        warmup = false,
        nowMillis = now,
        dateMillis = now - (minutes * 60_000.0).toLong(),
        mgdl = mgdl,
        direction = direction,
        iob = 9.1,
    )

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        repeat(8) {
            if (File(dir, "design/watchface/longboard-watchface-spec-v2.md").exists()) return dir
            dir = dir.parentFile ?: return dir
        }
        error("repo root not found from ${System.getProperty("user.dir")}")
    }
}
