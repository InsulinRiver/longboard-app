package io.insulinriver.cairn.test.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Merged manifest: each provider trusts this build's watch-face package
 * and advertises the type that face slot asks for.
 */
class SafeWatchFaceManifestTest {
    @Test fun sourcePlaceholderMatchesSupportedType() {
        val manifest = sourceManifest()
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
            assertEquals("\${safeWatchFaces}", meta(block, "android.support.wearable.complications.SAFE_WATCH_FACES"))
        }
        val gradle = gradleFile()
        assertTrue(gradle.contains("""manifestPlaceholders["safeWatchFaces"] = "${'$'}longboardPackage.watchface""""))
    }

    @Test fun mergedManifestTrustsThisBuildFacePackage() {
        val text = mergedManifest().readText()
        val pkg = Regex("""package="([^"]+)"""").find(text)?.groupValues?.get(1)
            ?: error("merged manifest has no package attribute")
        val face = "$pkg.watchface"
        val expected = mapOf(
            ".GlucoseComplicationService" to "SHORT_TEXT",
            ".TrendComplicationService" to "SMALL_IMAGE",
            ".ChartComplicationService" to "SMALL_IMAGE",
            ".IobComplicationService" to "SHORT_TEXT",
        )
        for ((service, type) in expected) {
            val block = serviceBlock(text, service.removePrefix("."))
            assertEquals(type, meta(block, "android.support.wearable.complications.SUPPORTED_TYPES"))
            assertEquals(
                type,
                meta(block, "androidx.wear.watchface.complications.datasource.SAFE_WATCH_FACE_SUPPORTED_TYPES"),
            )
            val safe = meta(block, "android.support.wearable.complications.SAFE_WATCH_FACES")
            assertFalse(safe, safe.contains("\${"))
            assertTrue(safe, safe.split(',').contains(face))
            assertTrue(safe, safe.none { it.isWhitespace() })
        }
    }

    private fun serviceBlock(manifest: String, service: String): String {
        val start = manifest.indexOf(service)
        check(start >= 0) { "missing $service" }
        val end = manifest.indexOf("</service>", start)
        check(end > start)
        return manifest.substring(start, end)
    }

    private fun meta(block: String, name: String): String {
        val pattern = Regex("""<meta-data\b([^>]*android:name="$name"[^>]*)/?>""", RegexOption.DOT_MATCHES_ALL)
        val attrs = pattern.find(block)?.groupValues?.get(1) ?: error("missing $name in $block")
        return Regex("""android:value="([^"]*)"""").find(attrs)?.groupValues?.get(1) ?: error("missing value $name")
    }

    private fun sourceManifest(): String {
        val direct = File("src/main/AndroidManifest.xml")
        val file = if (direct.isFile) direct else File("wear/src/main/AndroidManifest.xml")
        return file.readText()
    }

    private fun gradleFile(): String {
        val direct = File("build.gradle.kts")
        val file = if (direct.isFile) direct else File("wear/build.gradle.kts")
        return file.readText()
    }

    private fun mergedManifest(): File {
        val roots = listOf(
            File("build/intermediates/merged_manifest"),
            File("wear/build/intermediates/merged_manifest"),
            File("build/intermediates/merged_manifests"),
            File("wear/build/intermediates/merged_manifests"),
        )
        for (root in roots) {
            if (!root.isDirectory) continue
            val hit = root.walkTopDown().filter { it.isFile && it.name == "AndroidManifest.xml" }.firstOrNull()
            if (hit != null) return hit
        }
        error("merged manifest was not produced")
    }
}
