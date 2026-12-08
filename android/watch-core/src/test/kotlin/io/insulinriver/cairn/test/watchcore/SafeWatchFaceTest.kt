package io.insulinriver.cairn.test.watchcore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The four Longboard slots stay visible when the phone has sent no glucose.
 * SAFE_WATCH_FACES is the face applicationId for that wear build.
 */
class SafeWatchFaceTest {
    @Test fun facePackageFollowsTheWearInstallPackage() {
        assertEquals(
            "io.insulinriver.cairn.test.watchface",
            watchFacePackage("io.insulinriver.cairn.test"),
        )
        assertEquals(
            "com.insulinriver.longboard.watchface",
            watchFacePackage("com.insulinriver.longboard"),
        )
        val gradle = File(repoRoot(), "android/wear/build.gradle.kts").readText()
        assertTrue(gradle.contains("""manifestPlaceholders["safeWatchFaces"] = "${'$'}longboardPackage.watchface""""))
        assertTrue(gradle.contains("versionCode = 1_000_070"))
    }

    @Test fun eachProviderTrustsTheFaceAndMatchesTheSlotType() {
        val manifest = File(repoRoot(), "android/wear/src/main/AndroidManifest.xml").readText()
        val face = File(repoRoot(), "android/watchface/src/watchface/watchface.xml").readText()
        val expected = mapOf(
            "GlucoseComplicationService" to "SHORT_TEXT",
            "TrendComplicationService" to "SMALL_IMAGE",
            "ChartComplicationService" to "SMALL_IMAGE",
            "IobComplicationService" to "SHORT_TEXT",
        )
        for ((service, type) in expected) {
            val block = serviceBlock(manifest, service)
            assertEquals(type, meta(block, "android.support.wearable.complications.SUPPORTED_TYPES"))
            assertEquals(
                type,
                meta(block, "androidx.wear.watchface.complications.datasource.SAFE_WATCH_FACE_SUPPORTED_TYPES"),
            )
            val safe = meta(block, "android.support.wearable.complications.SAFE_WATCH_FACES")
            assertEquals("\${safeWatchFaces}", safe)
            assertTrue(safe.split(',').none { it.isBlank() || it.contains(' ') })
            assertTrue(
                face.contains("""primaryProvider="@LONGBOARD_PACKAGE@/io.insulinriver.cairn.test.wear.$service""""),
            )
            assertTrue(face.contains("""primaryProviderType="$type""""))
        }
    }

    @Test fun noGlucoseYetPublishesAVisiblePlaceholder() {
        val now = 1_700_000_000_000L
        val copy = slotCopy(null, now, phoneNode = true)
        assertEquals("SHORT_TEXT", copy.getValue("glucose").type)
        assertEquals(NO_GLUCOSE_TEXT, copy.getValue("glucose").text)
        assertEquals("SMALL_IMAGE", copy.getValue("trend").type)
        assertEquals(NO_VALUE_TEXT, copy.getValue("trend").text)
        assertEquals("SMALL_IMAGE", copy.getValue("chart").type)
        assertEquals(NO_VALUE_TEXT, copy.getValue("chart").text)
        assertEquals("SHORT_TEXT", copy.getValue("iob").type)
        assertEquals(NO_VALUE_TEXT, copy.getValue("iob").text)
        for (slot in copy.values) {
            assertFalse(slot.text, slot.text.isBlank())
            assertFalse(slot.text, slot.text == "EMPTY" || slot.text == "NO_DATA")
            assertFalse(slot.text, slot.text.any { it.isDigit() })
        }
        val dash = noDataDash(48)
        assertTrue(dash.count { (it ushr 24) > 16 } > 0)
        val chart = crop(renderChart(emptyList(), now, ambient = false, neutral = true), Layout.FACE, 40, 170, 370, 120)
        assertTrue(chart.count { (it ushr 24) > 16 } > 0)
        val services = File(
            repoRoot(),
            "android/wear/src/main/kotlin/io/insulinriver/cairn/test/wear/ComplicationServices.kt",
        ).readText()
        assertTrue(services.contains("slotCopy("))
        assertTrue(services.contains("dashIcon()"))
        assertFalse(services.contains("NoDataComplicationData"))
        assertFalse(services.contains("EmptyComplicationData"))
        assertFalse(services.contains("ComplicationType.NO_DATA"))
        assertFalse(services.contains("ComplicationType.EMPTY"))
    }

    @Test fun aRealReadingIsNotReplacedByThePlaceholder() {
        val now = 1_700_000_000_000L
        val packet = WearPacket(
            sentAtMillis = now,
            phoneConnected = true,
            warmup = false,
            readingDateMillis = now - 60_000L,
            mgdl = 98.0,
            sensorWord = null,
            direction = "Flat",
            sensorMin = 40.0,
            sensorMax = 400.0,
            sensorLowLimit = 40.0,
            samples = listOf(SgvSample(now - 60_000L, 98.0, null)),
            iob = 1.4,
            iobDateMillis = now,
        )
        val copy = slotCopy(packet, now, phoneNode = true)
        assertEquals("98", copy.getValue("glucose").text)
        assertEquals("Flat", copy.getValue("trend").text)
        assertEquals("chart", copy.getValue("chart").text)
        assertEquals("1.4 U", copy.getValue("iob").text)
        assertFalse(copy.getValue("glucose").text == NO_GLUCOSE_TEXT)
    }

    private fun serviceBlock(manifest: String, service: String): String {
        val start = manifest.indexOf("""android:name=".$service"""")
        check(start >= 0) { "missing $service" }
        val end = manifest.indexOf("</service>", start)
        check(end > start)
        return manifest.substring(start, end)
    }

    private fun meta(block: String, name: String): String {
        val pattern = Regex("""<meta-data\b([^>]*android:name="$name"[^>]*)/>""", RegexOption.DOT_MATCHES_ALL)
        val attrs = pattern.find(block)?.groupValues?.get(1) ?: error("missing $name")
        return Regex("""android:value="([^"]*)"""").find(attrs)?.groupValues?.get(1) ?: error("missing value $name")
    }

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir")).absoluteFile
        repeat(8) {
            if (File(dir, "design/watchface/longboard-watchface-spec-v2.md").exists()) return dir
            dir = dir.parentFile ?: return dir
        }
        error("repo root not found from ${System.getProperty("user.dir")}")
    }
}
