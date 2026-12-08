package io.insulinriver.cairn.test.watchcore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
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

class LongboardWatchTest {
    private val now = 1_700_000_000_000L

    private fun atAge(minutes: Double) = now - (minutes * 60_000.0).toLong()

    private fun reading(
        mgdl: Double? = 98.0,
        minutes: Double = 2.0,
        direction: String? = "Flat",
        word: String? = null,
        connected: Boolean = true,
        warmup: Boolean = false,
        has: Boolean = true,
        sensorMin: Double? = null,
        sensorMax: Double? = null,
        sensorLow: Double? = null,
        iob: Double? = 1.4,
        date: Long? = atAge(minutes),
    ) = FaceInput(
        hasReading = has,
        phoneConnected = connected,
        warmup = warmup,
        nowMillis = now,
        dateMillis = if (has) date else null,
        mgdl = if (word == null) mgdl else null,
        sensorWord = word,
        direction = direction,
        sensorMin = sensorMin,
        sensorMax = sensorMax,
        sensorLowLimit = sensorLow,
        iob = iob,
    )

    @Test fun urgentCutoffIsStrictlyBelow55() {
        assertTrue(urgentAllowed(54.0, 0.0))
        assertFalse(urgentAllowed(55.0, 0.0))
        assertTrue(urgentAllowed(45.0, 14.0))
        assertFalse(urgentAllowed(45.0, 15.0))
        assertFalse(urgentAllowed(45.0, -3.0))
        val low = decide(reading(mgdl = 54.0, minutes = 1.0, direction = "FortyFiveDown"))
        assertEquals(FaceState.URGENT, low.state)
        assertTrue(low.plate)
        assertEquals(1.0, low.plateDim, 0.001)
        assertEquals("54", low.hero)
        assertEquals("FortyFiveDown", low.arrow)
        assertEquals("1 min", low.ageLabel)
        val boundary = decide(reading(mgdl = 55.0, minutes = 1.0, direction = "Flat"))
        assertEquals(FaceState.NUMERIC, boundary.state)
        assertFalse(boundary.plate)
        assertEquals(NumberStyle.LOW, boundary.style)
        assertEquals(Palette.LOW, styleColor(boundary.style))
    }

    @Test fun artExample45IsUrgentWithAgeAndArrow() {
        val face = decide(reading(mgdl = 45.0, minutes = 2.0, direction = "FortyFiveDown"))
        assertEquals(FaceState.URGENT, face.state)
        assertEquals("45", face.hero)
        assertEquals("2 min", face.ageLabel)
        assertEquals("FortyFiveDown", face.arrow)
        assertEquals("mg/dL", face.unit)
        assertEquals(Palette.DIGIT, styleColor(face.style))
    }

    @Test fun tenMinutesDimsOnlyThePlateAndDropsTheArrow() {
        val face = decide(reading(mgdl = 45.0, minutes = 10.0, direction = "DoubleDown"))
        assertEquals(FaceState.URGENT_DIM, face.state)
        assertEquals("45", face.hero)
        assertTrue(face.plate)
        assertEquals(Palette.DIM_FACTOR, face.plateDim, 0.001)
        assertEquals(Palette.DIM_FRAME, face.frameDim, 0.001)
        assertNull(face.arrow)
        assertEquals("10 min", face.ageLabel)
    }

    @Test fun fifteenMinutesIsDashesWithoutPlateOrArrow() {
        val face = decide(reading(mgdl = 45.0, minutes = 15.0, direction = "Flat"))
        assertEquals(FaceState.DASHED, face.state)
        assertEquals("---", face.hero)
        assertFalse(face.plate)
        assertEquals(NumberStyle.NEUTRAL, face.style)
        assertNull(face.arrow)
        assertEquals("15 min ago", face.ageLabel)
        assertFalse(face.hero.contains("45"))
    }

    @Test fun futureDateIsDashedWithNoNegativeAge() {
        val face = decide(reading(mgdl = 45.0, date = now + 3 * 60_000L, direction = "Flat"))
        assertEquals(FaceState.DASHED, face.state)
        assertEquals("---", face.hero)
        assertFalse(face.plate)
        assertNull(face.arrow)
        assertNull(face.ageLabel)
        assertNull(face.ageMinutes)
        assertFalse(urgentAllowed(45.0, -3.0))
    }

    @Test fun sensorLowWordHasNoArrowAndAFreshPlate() {
        val face = decide(reading(word = "LOW", mgdl = null, minutes = 2.0, direction = "DoubleDown"))
        assertEquals(FaceState.LOW_WORD, face.state)
        assertEquals("LOW", face.hero)
        assertTrue(face.plate)
        assertNull(face.arrow)
        assertEquals("mg/dL", face.unit)
        assertNull(face.limitCaption)
        val captioned = decide(reading(word = "LOW", mgdl = null, sensorLow = 40.0))
        assertEquals("below 40", captioned.limitCaption)
        assertEquals("mg/dL", captioned.unit)
    }

    @Test fun highIsPaleSkyAndNeverTheUrgentPlate() {
        val word = decide(reading(word = "HIGH", mgdl = null, direction = "SingleUp"))
        assertEquals(FaceState.HIGH_WORD, word.state)
        assertEquals("HIGH", word.hero)
        assertFalse(word.plate)
        assertEquals(NumberStyle.HIGH, word.style)
        assertEquals(Palette.HIGH, styleColor(word.style))
        assertEquals("#F8EAB0", Palette.HIGH.hex())
        assertNull(word.arrow)
        val number = decide(reading(mgdl = 250.0, direction = "SingleUp"))
        assertEquals(NumberStyle.HIGH, number.style)
        assertFalse(number.plate)
        assertEquals("250", number.hero)
        assertEquals(Palette.SKY, Palette.HIGH)
    }

    @Test fun outsideSensorRangeIsNotShownAsANumber() {
        val low = decide(reading(mgdl = 39.0, sensorMin = 40.0, sensorMax = 400.0))
        assertEquals("LOW", low.hero)
        assertEquals(FaceState.LOW_WORD, low.state)
        val high = decide(reading(mgdl = 401.0, sensorMin = 40.0, sensorMax = 400.0))
        assertEquals("HIGH", high.hero)
        assertFalse(high.plate)
        val stale = decide(reading(mgdl = 39.0, minutes = 16.0, sensorMin = 40.0, sensorMax = 400.0))
        assertEquals("---", stale.hero)
        assertFalse(stale.plate)
    }

    @Test fun emptyStatesInventNothing() {
        val none = decide(reading(has = false, mgdl = null, iob = null))
        assertEquals(FaceState.NO_DATA, none.state)
        assertEquals("---", none.hero)
        assertEquals("--", none.iobText)
        assertNull(none.ageLabel)
        assertEquals("No data", none.status)
        val phone = decide(reading(has = false, mgdl = null, connected = false))
        assertEquals(FaceState.PHONE_DISCONNECTED, phone.state)
        assertEquals("---", phone.hero)
        assertEquals("--", phone.iobText)
        assertNull(phone.ageLabel)
        val warm = decide(reading(has = false, mgdl = null, warmup = true))
        assertEquals(FaceState.WARMUP, warm.state)
        assertEquals("---", warm.hero)
        assertNull(warm.ageLabel)
    }

    @Test fun missingDirectionUsesNoneAssetNotASlope() {
        val face = decide(reading(mgdl = 98.0, direction = null))
        assertEquals("NONE", face.arrow)
        assertEquals(NumberStyle.IN_RANGE, face.style)
        val triple = decide(reading(mgdl = 110.0, direction = "TripleUp"))
        assertEquals("NONE", triple.arrow)
        assertEquals(NumberStyle.IN_RANGE, triple.style)
        val stale = decide(reading(mgdl = 98.0, minutes = 12.0, direction = null))
        assertEquals(FaceState.STALE_DIM, stale.state)
        assertNull(stale.arrow)
        assertEquals(NumberStyle.STALE, stale.style)
        assertEquals("98", stale.hero)
    }

    @Test fun numberColoursFollowTheAppGate() {
        assertEquals(NumberStyle.IN_RANGE, decide(reading(mgdl = 180.0, direction = "Flat")).style)
        assertEquals(NumberStyle.HIGH, decide(reading(mgdl = 181.0, direction = "Flat")).style)
        assertEquals(NumberStyle.TIEDYE, decide(reading(mgdl = 75.0, direction = "FortyFiveDown")).style)
        assertEquals(NumberStyle.IN_RANGE, decide(reading(mgdl = 74.0, direction = "Flat")).style)
        assertEquals(NumberStyle.IN_RANGE, decide(reading(mgdl = 98.0, direction = "SingleDown")).style)
        assertEquals(Palette.RUBY, plotStrokeColor(53.0))
        assertEquals(Palette.ROSE, plotStrokeColor(54.0))
        assertEquals(Palette.RIVER_TEAL, plotStrokeColor(100.0))
        assertEquals(Palette.AMBER_GOLD, plotStrokeColor(180.0))
        val urgent54 = decide(reading(mgdl = 54.0))
        assertEquals(FaceState.URGENT, urgent54.state)
        assertEquals(Palette.ROSE, plotStrokeColor(54.0))
    }

    @Test fun ageComesFromTheReadingDate() {
        val fetchedEarlier = now - 60_000L
        val face = decide(reading(mgdl = 98.0, date = now - 2 * 60_000L))
        assertEquals("2 min", face.ageLabel)
        assertNotEquals(fetchedEarlier, face.ageMinutes)
        assertEquals(2.0, face.ageMinutes!!, 0.01)
    }

    @Test fun heldReadingSurvivesADisconnect() {
        val packet = packetFromNightscout(entry(98, now - 2 * 60_000, "Flat"), device(1.4), true, now)
        val dropped = reducePacket(packet, packetFromNightscout(null, null, false, now + 1000))
        val face = decide(faceInputOf(dropped, now + 16 * 60_000, watchSeesPhone = false))
        assertEquals(FaceState.DASHED, face.state)
        assertEquals("---", face.hero)
    }

    @Test fun hourRolloverChangesAxisLabels() {
        val before = axisLabels(10, 59, mode24 = false).labels.map { it.text }
        val after = axisLabels(11, 0, mode24 = false).labels.map { it.text }
        assertEquals(listOf("8am", "9am", "10am"), before)
        assertTrue(after.contains("11am"))
        assertNotEquals(before, after)
        assertNotEquals(axisKey(10, 59, false), axisKey(11, 0, false))
        assertEquals(listOf("11", "12", "13"), axisLabels(13, 24, mode24 = true).labels.map { it.text })
        assertEquals("12am", hourLabel(0, false))
        assertEquals("12pm", hourLabel(12, false))
        assertEquals("00", hourLabel(0, true))
    }

    @Test fun closePillsDropTheOlderLabel() {
        val noon = axisLabels(12, 50, mode24 = false)
        assertTrue(noon.dropped.contains("11am") || !noon.labels.map { it.text }.contains("11am"))
        val night = axisLabels(22, 50, mode24 = false)
        assertTrue(night.dropped.contains("9pm") || !night.labels.map { it.text }.contains("9pm"))
        assertTrue(axisLabels(13, 24, mode24 = true).dropped.isEmpty())
    }

    @Test fun daylightGapOmitsTheMissingHour() {
        val zone = ZoneId.of("America/Denver")
        val now = ZonedDateTime.of(2026, 3, 8, 3, 30, 0, 0, zone)
        val labels = civilHourLabels(now, mode24 = false).labels.map { it.text }
        assertFalse(labels.toString(), labels.contains("2am"))
        assertTrue(labels.toString(), labels.contains("1am") || labels.contains("12am"))
        assertTrue(labels.toString(), labels.contains("3am"))
    }

    @Test fun chartGapsStayGapsAndBandIsInteractiveOnly() {
        val samples = listOf(
            Sample(now - 50 * 60_000, 100.0),
            Sample(now - 40 * 60_000, 110.0),
            Sample(now - 2 * 60_000, 98.0),
        )
        val runs = chartPoints(samples, now)
        assertEquals(2, runs.size)
        val interactive = renderChart(emptyList(), now, ambient = false, neutral = false)
        val y = curveY(120.0).roundToInt()
        val pixel = argb(interactive, 200, y)
        assertEquals(96, (pixel ushr 24) and 0xFF)
        assertEquals(Palette.DEEP_RIVER.r, (pixel ushr 16) and 0xFF)
        val ambient = renderChart(emptyList(), now, ambient = true, neutral = false)
        assertEquals(0, argb(ambient, 200, y))
        val line = renderChart(listOf(Sample(now - 30 * 60_000, 100.0), Sample(now - 5 * 60_000, 100.0)), now, false, false)
        val midY = curveY(100.0).roundToInt()
        var sawTeal = false
        for (x in 300 until 400) {
            val stroke = argb(line, x, midY)
            if ((stroke ushr 16 and 0xFF) == Palette.IN_RANGE.r && (stroke ushr 8 and 0xFF) == Palette.IN_RANGE.g) {
                sawTeal = true
            }
        }
        assertTrue(sawTeal)
    }

    @Test fun hotRodPlateMatchesTheMeasuredBoxAndAodHasNoCandy() {
        val active = renderHotRod(wide = false, ambient = false, plateDim = 1.0)
        val center = argb(active, 225, 119)
        assertEquals(Palette.WELL.r, (center ushr 16) and 0xFF)
        assertEquals(Palette.WELL.g, (center ushr 8) and 0xFF)
        val frame = argb(active, 225, 84)
        assertTrue((frame ushr 16 and 0xFF) > 200)
        val dimmed = renderHotRod(wide = false, ambient = false, plateDim = Palette.DIM_FACTOR)
        val dimWell = argb(dimmed, 225, 119)
        val expected = Palette.WELL.dim(Palette.DIM_FACTOR)
        assertEquals(expected.r, (dimWell ushr 16) and 0xFF)
        assertEquals(expected.g, (dimWell ushr 8) and 0xFF)
        assertEquals(frame, argb(dimmed, 225, 84))
        for (wide in listOf(false, true)) {
            val aod = renderHotRod(wide, ambient = true, plateDim = 1.0)
            val dimAod = renderHotRod(wide, ambient = true, plateDim = Palette.DIM_FACTOR)
            assertEquals(0, candyRedCount(aod))
            assertEquals(0, candyRedCount(dimAod))
            val stats = illumination(aod, Layout.FACE)
            assertTrue("aod plate ${stats.binaryPercent}", stats.binaryPercent <= 15.0)
            assertTrue(stats.meanPercent <= 15.0)
        }
    }

    @Test fun oraclePngsMatchTheReportsAndStayUnderTheLitCap() {
        val root = repoRoot()
        val art = File(root, "design/watchface/art")
        val v8 = ImageIO.read(File(art, "longboard-watchface-450-v8.png"))
        val aod = ImageIO.read(File(art, "longboard-watchface-450-aod-v5.png"))
        assertEquals(450, v8.width)
        assertEquals(450, aod.height)
        val report = File(art, "v8-centering-report.json").readText()
        assertTrue(report.contains("\"time_ink_center_x\": 225.0"))
        assertTrue(report.contains("\"number_ink_center_x\": 225.0"))
        assertTrue(report.contains("\"unit_ink_center_x\": 225.0"))
        assertTrue(report.contains("262.25"))
        assertTrue(report.contains("\"label_ink_center_x\": 225.46"))
        assertEquals(Layout.AGE_PILL[0], 262.25, 0.001)
        assertEquals(Layout.AGE_CLEARANCE, 28.0, 0.001)
        val aodStats = illumination(aod.toArgb(), 450)
        assertEquals(Layout.CIRCLE_PIXELS, aodStats.circlePixels)
        assertEquals(Layout.AOD_LIT_PIXELS, aodStats.litPixels)
        assertEquals(Layout.AOD_LIT_PERCENT, aodStats.binaryPercent, 0.02)
        assertTrue(aodStats.meanPercent <= 15.0)
        assertTrue(aodStats.meanPercent < 6.0)
        val masked = aod.toArgb()
        for (y in 400 until 440) for (x in 140 until 320) masked[y * 450 + x] = 0xFF000000.toInt()
        val maskedStats = illumination(masked, 450)
        assertTrue(maskedStats.binaryPercent <= 15.0)
        assertTrue(maskedStats.litPixels < aodStats.litPixels)
        val openings = listOf(
            "states/urgent-v2/hotrod/hotrod-urgent-aod-450.png",
            "states/urgent-v2/hotrod/hotrod-lowflag-aod-450.png",
            "states/urgent-v2/hotrod/hotrod-10min-aod-450.png",
            "states/urgent-v2/hotrod/hotrod-stale-aod-450.png",
        )
        for (name in openings) {
            val image = ImageIO.read(File(art, name)).toArgb()
            val stats = illumination(image, 450)
            assertTrue("$name binary ${stats.binaryPercent}", stats.binaryPercent <= 15.0)
            assertTrue("$name mean ${stats.meanPercent}", stats.meanPercent <= 15.0)
            if (!name.contains("stale")) {
                assertEquals(name, 0, candyRedCount(image, region = intArrayOf(120, 70, 340, 170)))
            }
        }
    }

    @Test fun designedContrastDoesNotFallBelowTheSpec() {
        assertTrue(contrastRatio(Palette.SKY, Palette.NIGHT) >= 13.29)
        assertTrue(contrastRatio(Palette.IN_RANGE, Palette.NIGHT) >= 10.38)
        assertTrue(contrastRatio(Palette.CREAM, Palette.BLACK) >= 9.33)
        assertTrue(contrastRatio(Palette.AOD_AQUA, Palette.BLACK) >= 7.54)
        assertTrue(contrastRatio(Palette.SILVER_DARK, Palette.NIGHT) >= 7.20)
        assertTrue(contrastRatio(Palette.DIGIT, Palette.WELL) >= 7.31)
    }

    @Test fun packetRoundTripHasNoSecretAndNoWrite() {
        val json = """[{"type":"sgv","sgv":"LOW","date":${now - 60_000},"direction":"DoubleDown","sensor_low_limit":40}]"""
        val device = """[{"created_at":"2026-12-03T12:00:00Z","openaps":{"iob":{"iob":1.4,"time":"2026-12-03T12:00:00Z"}}}]"""
        val packet = packetFromNightscout(json, device, true, now)
        assertEquals("LOW", packet.sensorWord)
        assertNull(packet.mgdl)
        assertEquals("DoubleDown", packet.direction)
        assertEquals(1.4, packet.iob!!, 0.001)
        val again = decodePacket(packet.encode())
        assertEquals(packet.sensorWord, again.sensorWord)
        assertEquals(packet.direction, again.direction)
        val text = packet.encode()
        assertFalse(text.contains("http"))
        assertFalse(text.contains("token"))
        assertFalse(text.contains("api-secret"))
        val numeric = packetFromNightscout(entry(45, now - 60_000, "Flat"), null, true, now)
        assertEquals(45.0, numeric.mgdl!!, 0.001)
        assertEquals(1, numeric.samples.size)
    }

    @Test fun updateBudgetRefusesARepeatInsideFiveMinutes() {
        val budget = UpdateBudget()
        assertTrue(budget.allow(0, "sgv-1"))
        assertFalse(budget.allow(60_000, "sgv-1"))
        assertTrue(budget.allow(60_000, "sgv-2"))
        assertTrue(budget.allow(120_000, "hour-11"))
        assertFalse(budget.allow(180_000, "hour-11"))
        val transitions = futureTransitions(now - 2 * 60_000, now)
        assertEquals(2, transitions.size)
        assertTrue(transitions[0] > now)
    }

    @Test fun watchfaceXmlIsResourceOnlyAndHasSixSlots() {
        val root = repoRoot()
        val xml = File(root, "android/watchface/src/watchface/watchface.xml").readText()
        val manifest = File(root, "android/watchface/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:hasCode=\"false\""))
        assertTrue(manifest.contains("com.google.wear.watchface.format.version"))
        assertTrue(manifest.contains(">2<") || manifest.contains("value=\"2\""))
        assertFalse(xml.contains("EXAMPLE DATA"))
        assertFalse(xml.contains("PendingIntent"))
        assertFalse(xml.contains("preview_picker"))
        assertEquals(6, Regex("<ComplicationSlot").findAll(xml).count())
        assertTrue(xml.contains("SMALL_IMAGE_AMBIENT"))
        assertTrue(xml.contains("mode=\"AMBIENT\""))
        assertTrue(xml.contains("SHORT_TEXT"))
        assertTrue(xml.contains("HEART_RATE"))
        assertTrue(xml.contains("STEP_COUNT"))
        assertEquals(4, Regex("""primaryProvider="@LONGBOARD_PACKAGE@/io\.insulinriver\.cairn\.test\.wear\.\w+ComplicationService"""").findAll(xml).count())
        assertFalse(xml.contains("primaryProvider=\"io.insulinriver.cairn.test"))
        assertFalse(File(root, "android/watchface/src/main/res/raw/watchface.xml").exists())
        val kotlin = File(root, "android/watchface/src/main").walkTopDown().filter { it.extension == "kt" || it.extension == "java" }.toList()
        assertTrue(kotlin.isEmpty())
        var bytes = 0L
        File(root, "android/watchface/src/main/res").walkTopDown().filter { it.isFile }.forEach { bytes += it.length() }
        assertTrue("interactive bytes $bytes", bytes < 100L * 1024 * 1024)
        val aod = File(root, "android/watchface/src/main/res/drawable/landscape_aod.png").length()
        assertTrue(aod < 10L * 1024 * 1024)
    }

    @Test fun noNetworkWritePathInTheNewModules() {
        val root = repoRoot()
        val hits = WriteScan.scan(
            listOf(
                File(root, "android/wear/src"),
                File(root, "android/watchface/src"),
                File(root, "android/app/src/main/java/io/insulinriver/cairn/test/wear"),
            ),
        )
        assertTrue(hits.joinToString("\n"), hits.isEmpty())
    }

    @Test fun glucosePathFollowsTheInstallPackage() {
        assertEquals("/io.insulinriver.cairn.test/glucose", glucoseDataPath("io.insulinriver.cairn.test"))
        assertEquals("/com.insulinriver.longboard/glucose", glucoseDataPath("com.insulinriver.longboard"))
        assertEquals("longboard_glucose", GLUCOSE_CAPABILITY)
        val wearXml = File(repoRoot(), "android/wear/src/main/res/values/wear.xml").readText()
        assertTrue(wearXml.contains(">${GLUCOSE_CAPABILITY}<"))
        val manifest = File(repoRoot(), "android/wear/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("""android:pathPrefix="/${'$'}{longboardPackage}/glucose""""))
        assertFalse(manifest.contains("/longboard/glucose"))
    }

    @Test fun wearSourcesHaveNoInstallPackageLiteral() {
        val root = repoRoot()
        val banned = listOf("io.insulinriver.cairn.test", "com.insulinriver.longboard")
        val allowed = listOf(
            "package io.insulinriver.cairn.test.wear",
            "import io.insulinriver.cairn.test.watchcore",
            "import io.insulinriver.cairn.test.wear",
        )
        val textExt = setOf("kt", "kts", "xml", "java", "properties", "txt", "json")
        File(root, "android/wear/src").walkTopDown().filter { it.isFile && it.extension.lowercase() in textExt }.forEach { file ->
            file.readLines().forEachIndexed { index, line ->
                val trimmed = line.trim()
                if (allowed.any { trimmed.startsWith(it) }) return@forEachIndexed
                for (word in banned) {
                    assertFalse("${file.name}:${index + 1} contains $word", line.contains(word))
                }
            }
        }
        val gradle = File(root, "android/wear/build.gradle.kts").readText()
        assertTrue(gradle.contains("""applicationId = longboardPackage"""))
        assertTrue(gradle.contains("""namespace = "io.insulinriver.cairn.test.wear""""))
        assertTrue(gradle.contains("""?: "io.insulinriver.cairn.test""""))
        assertFalse(gradle.contains("com.insulinriver.longboard"))
        val stripped = gradle
            .replace("""namespace = "io.insulinriver.cairn.test.wear"""", "")
            .replace("""?: "io.insulinriver.cairn.test"""", "")
        assertFalse(stripped.contains("io.insulinriver.cairn.test"))
        val forwarder = File(root, "android/app/src/main/java/io/insulinriver/cairn/test/wear/WearGlucoseForwarder.kt").readText()
        assertFalse(forwarder.contains("/longboard/glucose"))
        assertFalse(forwarder.contains("com.insulinriver.longboard"))
        assertTrue(forwarder.contains("GLUCOSE_CAPABILITY"))
        assertTrue(forwarder.contains("glucoseDataPath(app.packageName)"))
    }

    @Test fun stateScreenshotsStayInsideTheLitCap() {
        val root = repoRoot()
        val dir = File(root, "design/watchface/screenshots")
        dir.mkdirs()
        val fontFile = File(root, "android/watchface/src/main/res/font/inter_extrabold.ttf")
        val font = Font.createFont(Font.TRUETYPE_FONT, fontFile)
        val cases = listOf(
            "in-range" to reading(98.0, direction = "SingleDown"),
            "tiedye" to reading(98.0, direction = "Flat"),
            "low-55" to reading(55.0),
            "urgent-54" to reading(54.0, direction = "FortyFiveDown"),
            "urgent-45" to reading(45.0, direction = "FortyFiveDown"),
            "urgent-10" to reading(45.0, minutes = 10.0),
            "dash-15" to reading(45.0, minutes = 15.0),
            "future" to reading(45.0, date = now + 60_000),
            "low-word" to reading(word = "LOW", mgdl = null),
            "high-word" to reading(word = "HIGH", mgdl = null),
            "high-250" to reading(250.0),
            "no-data" to reading(has = false, mgdl = null),
            "phone" to reading(has = false, mgdl = null, connected = false),
            "warmup" to reading(has = false, mgdl = null, warmup = true),
            "stale-98" to reading(98.0, minutes = 12.0),
        )
        for ((name, input) in cases) {
            for (ambient in listOf(false, true)) {
                val image = drawState(decide(input), ambient, font)
                ImageIO.write(image, "png", File(dir, "$name-${if (ambient) "aod" else "active"}.png"))
                if (ambient) {
                    val stats = illumination(image.toArgb(), 450)
                    assertTrue("$name ${stats.binaryPercent}", stats.binaryPercent <= 15.0)
                    assertTrue("$name mean ${stats.meanPercent}", stats.meanPercent <= 15.0)
                    if (name.startsWith("urgent") || name == "low-word") {
                        assertEquals(name, 0, candyRedCount(image.toArgb()))
                    }
                }
            }
        }
    }

    private fun drawState(decision: FaceDecision, ambient: Boolean, font: Font): BufferedImage {
        val image = BufferedImage(450, 450, BufferedImage.TYPE_INT_ARGB)
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.color = Color.BLACK
        g.fillRect(0, 0, 450, 450)
        if (decision.plate) {
            val plate = renderHotRod(decision.hero == "LOW", ambient, decision.plateDim)
            blit(image, plate)
        }
        val color = when {
            decision.style == NumberStyle.NEUTRAL && ambient -> Palette.CREAM
            decision.style == NumberStyle.STALE -> Palette.STALE
            decision.style == NumberStyle.URGENT -> if (ambient) Palette.SILVER_LIGHT else Palette.DIGIT
            decision.style == NumberStyle.TIEDYE -> Palette.IN_RANGE
            else -> styleColor(decision.style) ?: Palette.SKY
        }
        g.font = font.deriveFont(78f)
        g.color = Color(color.r, color.g, color.b)
        val metrics = g.fontMetrics
        val width = metrics.stringWidth(decision.hero)
        g.drawString(decision.hero, 225 - width / 2, 119 + metrics.ascent / 2 - 8)
        g.font = font.deriveFont(21f)
        g.color = if (ambient) Color(Palette.CREAM.r, Palette.CREAM.g, Palette.CREAM.b) else Color(Palette.SKY.r, Palette.SKY.g, Palette.SKY.b)
        val unit = g.fontMetrics.stringWidth("mg/dL")
        g.drawString("mg/dL", 225 - unit / 2, 175)
        decision.ageLabel?.let { g.drawString(it, 262, 172) }
        g.dispose()
        return image
    }

    private fun blit(image: BufferedImage, pixels: IntArray) {
        image.setRGB(0, 0, 450, 450, pixels, 0, 450)
    }

    private fun entry(mgdl: Int, date: Long, direction: String) =
        """[{"type":"sgv","sgv":$mgdl,"date":$date,"direction":"$direction"}]"""

    private fun device(iob: Double) =
        """[{"openaps":{"iob":{"iob":$iob,"time":"2026-12-03T12:00:00Z"}}}]"""

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        repeat(8) {
            if (File(dir, "design/watchface/longboard-watchface-spec-v2.md").exists()) return dir
            dir = dir.parentFile ?: return dir
        }
        error("repo root not found from ${System.getProperty("user.dir")}")
    }
}

private fun BufferedImage.toArgb(): IntArray {
    val out = IntArray(width * height)
    getRGB(0, 0, width, height, out, 0, width)
    return out
}
