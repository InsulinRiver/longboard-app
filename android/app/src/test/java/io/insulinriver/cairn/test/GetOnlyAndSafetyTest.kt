package io.insulinriver.cairn.test

import io.insulinriver.cairn.test.model.aapsLaunch
import io.insulinriver.cairn.test.model.describeAapsChoice
import io.insulinriver.cairn.test.model.isLauncherClassName
import io.insulinriver.cairn.test.model.stockAapsLaunch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Fails if the networking code grows a write, or if the AAPS buttons grow a payload.
 * The forbidden method names are built from pieces so this file stays plain.
 */
class GetOnlyAndSafetyTest {
    private val verbs = listOf("PO" + "ST", "P" + "UT", "DE" + "LETE", "PA" + "TCH")

    @Test fun networkingCodeIsGetOnly() {
        val net = sourceDir("net")
        assertTrue("net sources missing from ${File(".").absolutePath}", net.exists())
        val files = net.walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue(files.isNotEmpty())
        val method = Regex("""requestMethod\s*=\s*"([^"]+)"""")
        var getters = 0
        for (file in files) {
            val text = file.readText()
            for (verb in verbs) {
                assertFalse("${file.name} contains $verb", Regex("""\b$verb\b""").containsMatchIn(text))
            }
            assertFalse(text.contains("doOutput = true"))
            assertFalse(text.contains("outputStream"))
            method.findAll(text).forEach {
                getters += 1
                assertEquals("GET", it.groupValues[1])
            }
        }
        val transport = files.single { it.name == "HttpsGetTransport.kt" }.readText()
        assertTrue(transport.contains("instanceFollowRedirects = false"))
        assertTrue(transport.contains("doOutput = false"))
        assertTrue(getters >= 1)
    }

    @Test fun onlyTheTransportOpensConnections() {
        val hits = mainKotlin().filter { file ->
            val text = file.readText()
            text.contains("openConnection") || text.contains("OkHttp") || text.contains("HttpURLConnection")
        }.map { it.name }.sorted()
        assertEquals(listOf("GeminiCloud.kt", "GmailGetTransport.kt", "HttpsGetTransport.kt", "LogoGetTransport.kt", "OfficialGetTransport.kt"), hits)
        val gmail = hitsFile("GmailGetTransport.kt").readText()
        assertTrue(gmail.contains("requestMethod = \"GET\""))
        assertTrue(gmail.contains("doOutput = false"))
        assertTrue(gmail.contains("instanceFollowRedirects = false"))
        assertFalse(gmail.contains("gmail.modify"))
    }

    @Test fun noAnalyticsOrCrashReporting() {
        val banned = listOf("firebase", "crashlytics", "sentry", "okhttp")
        val hits = mainKotlin().filter { file ->
            val text = file.readText().lowercase()
            banned.any { text.contains(it) }
        }.map { it.path }
        assertTrue(hits.toString(), hits.isEmpty())
    }

    @Test fun noLoggingOfSecrets() {
        val hits = mainKotlin().filter { file ->
            val text = file.readText().lineSequence().filterNot { line ->
                line.contains("Log.d(GlassesStrings.GLASSES_LOG") || line.contains("Log.w(GMAIL_AUTH_LOG") || line.contains("Log.w(LOG_TAG")
            }.joinToString("\n")
            text.contains("println(") || text.contains("Log.d") || text.contains("Log.e") ||
                text.contains("Log.i") || text.contains("Log.w") || text.contains("System.out")
        }.map { it.name }
        assertTrue(hits.toString(), hits.isEmpty())
    }

    @Test fun aapsLaunchIsMainLauncherWithNoPayload() {
        val spec = stockAapsLaunch()
        assertEquals("android.intent.action.MAIN", spec.action)
        assertEquals(setOf("android.intent.category.LAUNCHER"), spec.categories)
        assertEquals("info.nightscout.androidaps", spec.packageName)
        val opener = File(sourceDir("aaps"), "AapsOpener.kt").readText()
        assertTrue(opener.contains("queryIntentActivities"))
        assertTrue(opener.contains("setClassName"))
        assertFalse(opener.contains("putExtra"))
        assertFalse(opener.contains("setData"))
        assertFalse(opener.contains("sendBroadcast"))
        assertFalse(opener.contains("SmsManager"))
        assertFalse(opener.contains("AccessibilityService"))
        assertFalse(opener.contains("parseUri"))
        assertFalse(opener.contains("getLaunchIntentForPackage"))
        assertFalse(opener.contains("CATEGORY_INFO"))
        assertFalse(opener.contains("resolveActivity"))
        val packageHits = mainKotlin().filter { it.readText().contains("info.nightscout.androidaps") }.map { it.name }
        assertEquals(
            setOf("AapsLaunch.kt", "AapsBroadcastParser.kt", "AapsStatusReceiver.kt"),
            packageHits.toSet(),
        )
        val payload = listOf("putExtra", "sendBroadcast", "SmsManager", "AccessibilityService", "parseUri")
        for (dir in listOf("aaps", "ui", "net", "model", "store")) {
            for (file in sourceDir(dir).walkTopDown().filter { it.extension == "kt" }) {
                val text = file.readText()
                for (word in payload) assertFalse("${file.name} $word", text.contains(word))
            }
        }
    }

    @Test fun manifestDoesNotExportAppData() {
        val manifest = moduleFile("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("""android:allowBackup="false""""))
        assertFalse(manifest.contains("""android:allowBackup="true""""))
        assertFalse(manifest.contains("dataExtractionRules"))
        assertFalse(manifest.contains("fullBackupContent"))
        assertFalse(manifest.contains("QUERY_ALL_PACKAGES"))
        val queries = manifest.substringAfter("<queries>").substringBefore("</queries>")
        assertTrue(queries.contains("""<package android:name="info.nightscout.androidaps" />"""))
        assertTrue(queries.contains("android.intent.action.MAIN"))
        assertTrue(queries.contains("android.intent.category.LAUNCHER"))
        assertTrue(manifest.contains("""android:usesCleartextTraffic="false""""))
        val network = moduleFile("src/main/res/xml/network_security_config.xml").readText()
        assertTrue(network.contains("""cleartextTrafficPermitted="false""""))
    }

    @Test fun chosenPackageIsStillMainLauncherOnly() {
        val custom = aapsLaunch("com.example.myaaps")
        assertEquals("android.intent.action.MAIN", custom!!.action)
        assertEquals(setOf("android.intent.category.LAUNCHER"), custom.categories)
        assertEquals("com.example.myaaps", custom.packageName)
        assertNull(aapsLaunch(""))
        assertNull(aapsLaunch("not a package"))
        assertNull(aapsLaunch("com.example.app/SecretActivity"))
        assertNull(aapsLaunch("com.example.app?x=1"))
        assertNull(aapsLaunch(".hidden.App"))
        assertTrue(isLauncherClassName("com.example.App"))
        assertFalse(isLauncherClassName("com.example/App"))
        assertEquals("Standard AAPS", describeAapsChoice(null))
        assertEquals("Standard AAPS", describeAapsChoice("info.nightscout.androidaps"))
        assertEquals("com.example.myaaps", describeAapsChoice("com.example.myaaps"))
        val wrong = mainKotlin().filter { it.readText().contains("isn't installed") }.map { it.name }
        assertTrue(wrong.toString(), wrong.isEmpty())
    }

    @Test fun stockLaunchHasNoExtrasField() {
        val spec = stockAapsLaunch()
        assertNull(spec.packageName.takeIf { it.isBlank() })
        val names = spec.javaClass.declaredFields.map { it.name }
        assertFalse(names.any { it.contains("extra", ignoreCase = true) || it.contains("data", ignoreCase = true) })
    }

    @Test fun noGmailWriteScopeOrCall() {
        val banned = listOf(
            "gmail.modify",
            "gmail.send",
            "gmail.compose",
            "gmail.insert",
            "gmail.labels",
            "/messages/send",
            "/drafts",
            "batchModify",
            "batchDelete",
            "requestOfflineAccess",
        )
        val files = mainKotlin() + listOf(moduleFile("build.gradle.kts"), moduleFile("src/main/AndroidManifest.xml"))
        val hits = files.filter { file ->
            val text = file.readText()
            banned.any { text.contains(it) }
        }.map { it.name }
        assertTrue(hits.toString(), hits.isEmpty())
        val scopes = Regex("""auth/gmail\.[a-z.]+""")
        val found = mainKotlin().flatMap { scopes.findAll(it.readText()).map { m -> m.value } }.toSet()
        assertEquals(setOf("auth/gmail.readonly"), found)
    }

    @Test fun notificationsAreDecisionOnly() {
        val sources = mainKotlin().associate { it.name to it.readText() }
        // No foreground service, and no ongoing/status pings.
        val manifest = moduleFile("src/main/AndroidManifest.xml").readText()
        assertFalse(manifest.contains("FOREGROUND_SERVICE"))
        assertFalse(manifest.contains("foregroundServiceType"))
        sources.values.forEach { text ->
            assertFalse(text.contains("startForeground"))
            assertFalse(text.contains("setOngoing(true)"))
            assertFalse(text.contains("CATEGORY_STATUS"))
            assertFalse("showText(" in text && "fun showText" in text)
        }
        val notifier = sources.getValue("MealNotifier.kt")
        assertTrue(notifier.contains("setCategory(Notification.CATEGORY_REMINDER)"))
        assertTrue(notifier.contains("noticeButtons("))
        assertTrue(notifier.contains("addAction("))
        assertFalse(notifier.contains("fun showText"))
        // Production UI does not toast status after a tap. Failures stay on the card.
        for (name in listOf("MainActivity.kt", "ShadowModel.kt", "ShadowUi.kt", "OverviewScreen.kt", "ExampleActivity.kt", "ExampleShadowActivity.kt")) {
            assertFalse(name, sources.getValue(name).contains("Toast"))
        }
        // Every MealNotifier.show call site passes buttons, not an empty list.
        val showCall = Regex("""MealNotifier\.show\((.*?)\)""", setOf(RegexOption.DOT_MATCHES_ALL))
        sources.forEach { (name, text) ->
            showCall.findAll(text).forEach { match ->
                assertFalse("$name used emptyList() as notification actions", match.groupValues[1].contains("emptyList()"))
            }
        }
        assertTrue(sources.getValue("ShadowModel.kt").contains("cardNotice("))
        assertTrue(sources.getValue("ShadowModel.kt").contains("weeklyNotice().actions"))
    }

    @Test fun writesCannotHideBehindAnotherCall() {
        val built = listOf("PO" + "ST", "P" + "UT", "PA" + "TCH")
        val sqlDelete = "DE" + "LETE"
        val files = mainKotlin()
        assertTrue(files.isNotEmpty())
        for (file in files) {
            val text = file.readText()
            if (file.name == "GeminiCloud.kt") {
                assertTrue(text.contains("generativelanguage.googleapis.com"))
                assertTrue(text.contains("x-goog-api-key"))
                assertFalse(text.contains("gmail.modify"))
                assertFalse(text.contains("api/v1/treatments"))
                assertFalse(text.contains("sendBolus"))
                continue
            }
            for (verb in built) {
                assertFalse("${file.name} $verb", Regex("""\b$verb\b""").containsMatchIn(text))
                val pieces = "\"" + verb.take(2) + "\"\\s*\\+\\s*\"" + verb.drop(2) + "\""
                assertFalse("${file.name} builds $verb", Regex(pieces).containsMatchIn(text))
            }
            for (line in text.lines()) {
                val httpDelete = Regex("""\b$sqlDelete\b""").containsMatchIn(line) && !line.contains("FROM")
                assertFalse("${file.name} $sqlDelete", httpDelete)
            }
            assertFalse("${file.name} setDoOutput", Regex("""setDoOutput\(\s*true\s*\)""").containsMatchIn(text))
            assertFalse("${file.name} doOutput", text.contains("doOutput = true"))
            assertFalse("${file.name} output", text.contains("getOutputStream") || text.contains("conn.outputStream"))
            for (line in text.lines()) {
                if (Regex("""\.(post|patch)\(""", RegexOption.IGNORE_CASE).containsMatchIn(line)) {
                    val uiQueue = line.contains("handler.post") || line.contains("postDelayed") || line.contains("view.post")
                    assertTrue("${file.name} $line", uiQueue)
                }
            }
            assertFalse("${file.name} http put", Regex("""(?i)(http|okhttp|client)\.(put|delete|post|patch)\(""").containsMatchIn(text))
            Regex("""requestMethod\s*=\s*"([^"]+)"""").findAll(text).forEach {
                assertEquals("${file.name} method", "GET", it.groupValues[1])
            }
            if (text.contains("HttpURLConnection") || text.contains("OkHttp")) {
                assertFalse("${file.name} treats a connection as a write", text.contains("doOutput = true"))
            }
        }
        val transport = hitsFile("HttpsGetTransport.kt").readText()
        assertTrue(transport.contains("api-secret"))
        assertFalse(transport.contains("Authorization"))
        assertTrue(transport.contains("nightscoutAuthHeader"))
    }

    @Test fun onDeviceReaderDoesNotOpenAConnection() {
        val root = moduleFile("src/main/java/io/insulinriver/cairn/test")
        val names = listOf(
            "shadow/OnDeviceKey1.kt",
            "shadow/Key1Prompt.kt",
            "shadow/ReadQueue.kt",
            "shadow/CatalogMatch.kt",
            "shadow/StoredRead.kt",
        )
        val banned = listOf("GeminiCloudBackend", "HttpURLConnection", "java.net.URL", "OkHttp")
        for (name in names) {
            val text = root.resolve(name).readText()
            for (word in banned) assertFalse("$name $word", text.contains(word))
        }
    }

    @Test fun nightscoutUsesTheReadableTokenHeader() {
        val header = io.insulinriver.cairn.test.net.nightscoutAuthHeader("example-0123456789abcdef")
        assertEquals("api-secret", header?.first)
        assertEquals("example-0123456789abcdef", header?.second)
        assertNull(io.insulinriver.cairn.test.net.nightscoutAuthHeader("not-a-token"))
        val source = hitsFile("HttpsGetTransport.kt").readText()
        assertTrue(source.contains(""""api-secret"""" ) || source.contains("nightscoutAuthHeader"))
        assertFalse(source.contains("Bearer"))
    }

    private fun hitsFile(name: String): File = mainKotlin().single { it.name == name }

    private fun sourceDir(child: String): File {
        val direct = File("src/main/java/io/insulinriver/cairn/test/$child")
        if (direct.exists()) return direct
        return File("app/src/main/java/io/insulinriver/cairn/test/$child")
    }

    private fun mainKotlin(): List<File> {
        val root = moduleFile("src/main/java")
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    private fun moduleFile(rel: String): File {
        val direct = File(rel)
        if (direct.exists()) return direct
        val nested = File("app").resolve(rel)
        if (nested.exists()) return nested
        error("missing $rel from ${File(".").absolutePath}")
    }
}
