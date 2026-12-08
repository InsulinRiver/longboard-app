package io.insulinriver.cairn.test

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * DAT credentials come from Gradle properties, then the environment, and otherwise stay 0.
 * Failure text does not include the resolved values.
 */
class MwdatCredentialTest {
    @Test fun sourceManifestKeepsPlaceholdersInsideApplication() {
        val text = sourceManifest()
        val application = applicationBlock(text)
        assertTrue(application.contains("""android:name="com.meta.wearable.mwdat.APPLICATION_ID""""))
        assertTrue(application.contains("""android:name="com.meta.wearable.mwdat.CLIENT_TOKEN""""))
        assertTrue(application.contains("""android:value="${'$'}{mwdat_application_id}""""))
        assertTrue(application.contains("""android:value="${'$'}{mwdat_client_token}""""))
        val outside = text.removeRange(text.indexOf("<application"), text.lastIndexOf("</application>"))
        assertFalse(outside.contains("com.meta.wearable.mwdat.APPLICATION_ID"))
        assertFalse(outside.contains("com.meta.wearable.mwdat.CLIENT_TOKEN"))
    }

    @Test fun gradleReadsProjectPropertyThenEnvThenDevDefault() {
        val gradle = gradleFile()
        assertTrue(gradle.contains("""manifestPlaceholders["mwdat_application_id"] = mwdatApplicationId"""))
        assertTrue(gradle.contains("""manifestPlaceholders["mwdat_client_token"] = mwdatClientToken"""))
        assertTrue(gradle.contains("""mwdatCredential("MWDAT_APPLICATION_ID")"""))
        assertTrue(gradle.contains("""mwdatCredential("MWDAT_CLIENT_TOKEN")"""))
        assertTrue(gradle.contains("findProperty(name)"))
        assertTrue(gradle.contains("System.getenv(name)"))
        assertTrue(gradle.contains("""?: "0""""))
    }

    @Test fun mergedManifestUsesDevDefaultWhenUnset() {
        val application = applicationBlock(mergedManifest().readText())
        val flags = flagFile().readLines().associate { line ->
            val parts = line.split("=", limit = 2)
            parts[0] to parts.getOrElse(1) { "" }
        }
        checkDefault(application, "com.meta.wearable.mwdat.APPLICATION_ID", flags["application"])
        checkDefault(application, "com.meta.wearable.mwdat.CLIENT_TOKEN", flags["token"])
    }

    private fun checkDefault(application: String, name: String, flag: String?) {
        val value = metaValue(application, name)
        if (flag == "default") {
            assertTrue("$name is not the Developer Mode default", value == "0")
        } else {
            assertTrue("$name was supplied but did not reach the merged manifest", value.isNotEmpty() && !value.startsWith("$"))
        }
    }

    private fun metaValue(application: String, name: String): String {
        val pattern = Regex("""<meta-data\b([^>]*android:name="$name"[^>]*)/>""", RegexOption.DOT_MATCHES_ALL)
        val attrs = pattern.find(application)?.groupValues?.get(1)
            ?: error("missing meta-data $name")
        return Regex("""android:value="([^"]*)"""").find(attrs)?.groupValues?.get(1)
            ?: error("missing value for $name")
    }

    private fun applicationBlock(text: String): String {
        val start = text.indexOf("<application")
        val end = text.lastIndexOf("</application>")
        check(start >= 0 && end > start)
        return text.substring(start, end)
    }

    private fun sourceManifest(): String {
        val direct = File("src/main/AndroidManifest.xml")
        val file = if (direct.isFile) direct else File("app/src/main/AndroidManifest.xml")
        return file.readText()
    }

    private fun gradleFile(): String {
        val direct = File("build.gradle.kts")
        val file = if (direct.isFile) direct else File("app/build.gradle.kts")
        return file.readText()
    }

    private fun flagFile(): File {
        val direct = File("build/mwdat/source.txt")
        if (direct.isFile) return direct
        return File("app/build/mwdat/source.txt")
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
