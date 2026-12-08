package io.insulinriver.cairn.test.glasses

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Merged debug permissions equal the tag v0.4.24-shadow-lastgood set
 * plus BLUETOOTH (maxSdkVersion 30), BLUETOOTH_CONNECT, and the five Health Connect reads.
 */
class GlassesPermissionGuardTest {
    @Test fun mergedPermissionsEqualTheTagPlusBluetooth() {
        val manifest = mergedManifest()
        val tag = tagPermissions()
        val expected = tag + setOf(
            "uses android.permission.BLUETOOTH maxSdk=30",
            "uses android.permission.BLUETOOTH_CONNECT",
            "uses android.permission.health.READ_EXERCISE",
            "uses android.permission.health.READ_SLEEP",
            "uses android.permission.health.READ_STEPS",
            "uses android.permission.health.READ_HEART_RATE",
            "uses android.permission.health.READ_ACTIVE_CALORIES_BURNED",
            "uses com.google.android.apps.aicore.service.BIND_SERVICE",
        )
        assertEquals(expected.sorted().joinToString("\n"), permissions(manifest).sorted().joinToString("\n"))
    }

    private fun tagPermissions(): Set<String> {
        val file = resource("glasses/tag-v0.4.24-debug-permissions.txt")
        return file.readLines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toSet()
    }

    private fun permissions(manifest: File): Set<String> {
        val text = manifest.readText()
        val uses = Regex("""<uses-permission\b([^>]*?)/>""", RegexOption.DOT_MATCHES_ALL)
        val declares = Regex("""<permission\b([^>]*?)/>""", RegexOption.DOT_MATCHES_ALL)
        val found = LinkedHashSet<String>()
        for (match in uses.findAll(text)) found += entry("uses", match.groupValues[1])
        for (match in declares.findAll(text)) found += entry("declares", match.groupValues[1])
        return found
    }

    private fun entry(kind: String, attrs: String): String {
        val name = attr(attrs, "android:name")
        val extra = when (kind) {
            "uses" -> attr(attrs, "android:maxSdkVersion")?.let { " maxSdk=$it" }.orEmpty()
            else -> attr(attrs, "android:protectionLevel")?.let { " protectionLevel=$it" }.orEmpty()
        }
        return "$kind $name$extra"
    }

    private fun attr(attrs: String, key: String): String? =
        Regex("""$key="([^"]*)"""").find(attrs)?.groupValues?.get(1)

    private fun resource(rel: String): File {
        val direct = File("src/test/resources/$rel")
        if (direct.isFile) return direct
        return File("app/src/test/resources/$rel")
    }

    private fun mergedManifest(): File {
        val roots = listOf(File("build/intermediates/merged_manifest"), File("app/build/intermediates/merged_manifest"))
        for (root in roots) {
            if (!root.isDirectory) continue
            val hit = root.walkTopDown().filter { it.isFile && it.name == "AndroidManifest.xml" }.firstOrNull()
            if (hit != null) return hit
        }
        return File("missing-merged-manifest.xml")
    }
}
