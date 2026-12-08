package io.insulinriver.cairn.test.ordertime

import io.insulinriver.cairn.test.shadow.CatalogRow
import io.insulinriver.cairn.test.shadow.OfficialCatalog
import io.insulinriver.cairn.test.shadow.loadBundledCatalog
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant

class OrderTimeEngineeringTest {
    @Test fun AccessibilityService_canPerformGesturesFalse() {
        val xml = serviceXml()
        assertTrue(xml.contains("""android:canPerformGestures="false""""))
        assertFalse(xml.contains("""android:canPerformGestures="true""""))
        assertTrue(xml.contains("""android:canRetrieveWindowContent="true""""))
    }

    @Test fun AccessibilityService_isAccessibilityToolFalse() {
        val xml = serviceXml()
        assertTrue(xml.contains("""android:isAccessibilityTool="false""""))
        assertFalse(xml.contains("""android:isAccessibilityTool="true""""))
        assertTrue(xml.contains("@string/order_time_accessibility_description"))
        val strings = File(repoRoot(), "android/app/src/main/res/values/strings.xml").readText()
        assertTrue(strings.contains("It reads only and does not tap or move around in other apps. It does not dose insulin."))
    }

    @Test fun AccessibilityService_packageNamesAllowListOnly() {
        val xml = serviceXml()
        val listed = Regex("""android:packageNames="([^"]+)"""").find(xml)!!.groupValues[1].split(",")
        assertEquals(OrderTimeAllowList.packages(), listed)
        assertFalse(listed.contains(OrderTimeAllowList.EXCLUDED_GLOBAL_OFFERS))
        assertFalse(xml.contains("nz.co.wendys"))
        val events = Regex("""android:accessibilityEventTypes="([^"]+)"""").find(xml)!!.groupValues[1]
        assertEquals("typeWindowStateChanged|typeWindowContentChanged|typeViewTextChanged", events)
    }

    @Test fun AccessibilityService_noPerformActionOrGesturesGrep() {
        val banned = listOf("performAction", "dispatchGesture", "performGlobalAction", "GLOBAL_ACTION_")
        val root = File(repoRoot(), "android/app/src/main/java/io/insulinriver/cairn/test/ordertime")
        val files = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue(files.any { it.name == "OrderTimeAccessibilityService.kt" })
        for (file in files) {
            val text = file.readText()
            for (word in banned) assertFalse("${file.name} $word", text.contains(word))
        }
    }

    @Test fun PerAppSwitches_defaultOff() {
        val prefs = MemoryOrderPrefs()
        OrderTimeAllowList.apps.forEach { app ->
            assertFalse(app.packageName, prefs.appEnabled(app.packageName))
        }
        prefs.setDisclosureAccepted(true)
        assertTrue(prefs.readerEnabled())
        assertFalse(OrderTimeGate.allow("com.mcdonalds.app", prefs))
        assertTrue(serviceXml().contains("com.mcdonalds.app"))
        prefs.setAppEnabled("com.mcdonalds.app", true)
        assertTrue(OrderTimeGate.allow("com.mcdonalds.app", prefs))
        prefs.setAppEnabled(OrderTimeAllowList.EXCLUDED_GLOBAL_OFFERS, true)
        assertFalse(OrderTimeGate.allow(OrderTimeAllowList.EXCLUDED_GLOBAL_OFFERS, prefs))
        prefs.setReaderEnabled(false)
        assertFalse(OrderTimeGate.allow("com.mcdonalds.app", prefs))
    }

    @Test fun Disclosure_isStandaloneAndRequiredBeforeSettings() {
        val copy = OrderTimeCopy.disclosureLines().joinToString("\n")
        assertFalse(copy.contains("Gmail"))
        assertFalse(copy.contains("privacy"))
        val screen = File(repoRoot(), "android/app/src/main/java/io/insulinriver/cairn/test/ordertime/OrderTimeScreens.kt").readText()
        assertFalse(screen.contains("Gmail"))
        assertFalse(screen.contains("CairnSans"))
        assertFalse(screen.contains("Inter"))
        val setup = OrderTimeSetup()
        assertFalse(setup.openSettings())
        setup.notNow()
        assertEquals("off", setup.step)
        assertFalse(setup.disclosureAccepted)
        assertFalse(setup.settingsOpened)
        setup.turnOnFromOff()
        assertEquals("disclosure", setup.step)
        setup.turnOn()
        assertTrue(setup.disclosureAccepted)
        assertFalse(setup.settingsOpened)
        assertTrue(setup.openSettings())
        assertTrue(setup.settingsOpened)
    }

    @Test fun PasswordAndPaymentScreens_areNotParsed() {
        val password = OrderTimeParser.parse(
            OrderNode(isPassword = true, text = "secret-password", children = listOf(marker())),
        )
        assertEquals(ParseKind.PASSWORD, password.kind)
        assertTrue(password.keptTexts.isEmpty())
        val typed = OrderTimeParser.parse(OrderNode(inputType = 0x00000081, text = "secret-password"))
        assertEquals(ParseKind.PASSWORD, typed.kind)
        val payment = OrderTimeParser.parse(
            OrderNode(text = "Card number 4242424242424242", children = listOf(OrderNode(text = "CVV 123"), marker())),
        )
        assertEquals(ParseKind.PAYMENT, payment.kind)
        assertTrue(payment.keptTexts.isEmpty())
        assertFalse(payment.keptTexts.any { it.contains("4242") })
    }

    @Test fun UnreadableScreen_stagesNothing_receiptRemainsFallback() {
        val parsed = OrderTimeParser.parse(OrderNode(text = "Your total is 99 g"))
        assertEquals(ParseKind.UNREADABLE, parsed.kind)
        assertTrue(parsed.items.isEmpty())
        assertEquals("Couldn't read this order", OrderTimeCopy.QUIET_TITLE)
        assertEquals("I'll catch the receipt.", OrderTimeCopy.QUIET_TEXT)
    }

    @Test fun OfficialGrams_onlyFromCatalogRow() {
        val catalog = loadBundledCatalog()!!
        val planted = OrderTimeGrams.quote(catalog, "mcdonalds", "McDonald's", listOf(OrderItem("Planted Soup", 1)), listOf(1))
        assertFalse(planted.complete)
        assertNull(planted.grams)
        val big = OrderTimeGrams.quote(catalog, "mcdonalds", "McDonald's", listOf(OrderItem("Big Mac", 1)), listOf(1))
        assertTrue(big.complete)
        assertEquals(45.0, big.grams!!, 0.0)
        assertEquals("From McDonald's nutrition info", big.provenance)
        assertTrue(big.lines.single().sourceUrl.contains("mcdonalds.com"))
        val nuggets = OrderTimeGrams.findRow(catalog, "mcdonalds", "Chicken McNuggets")
        assertNull(nuggets)
        val sized = OrderTimeGrams.findRow(catalog, "mcdonalds", "10 pc Chicken McNuggets")
        assertEquals(26.0, sized!!.carbsG, 0.0)
        val handmade = OfficialCatalog("test", "test", emptyList(), listOf(oat()))
        val oat = OrderTimeGrams.quote(handmade, "example", "Example", listOf(OrderItem("Oat Bar", 2)), listOf(2))
        assertEquals(24.0, oat.grams!!, 0.0)
    }

    @Test fun Mcdonalds_bigMac_resolvesToOfficial45g() {
        val catalog = loadBundledCatalog()!!
        val tree = confirmation("com.mcdonalds.app", "Big Mac", 1, "SYN-MCD-45")
        val parsed = OrderTimeParser.parse(tree)
        assertEquals(ParseKind.CONFIRMATION, parsed.kind)
        assertEquals(OrderTimeParser.LABEL, parsed.label?.let { if (it.contains("SYNTHETIC")) "SYNTHETIC" else it })
        val quote = OrderTimeGrams.quote(
            catalog,
            "mcdonalds",
            "McDonald's",
            parsed.items,
            parsed.items.map { it.qty },
        )
        assertEquals(45.0, quote.grams!!, 0.0)
        assertEquals("https://www.mcdonalds.com/us/en-us/product/big-mac.html", quote.lines.single().sourceUrl)
    }

    @Test fun NoNetworkSendOfOrderData() {
        val banned = listOf("HttpURLConnection", "OkHttp", "openConnection", "java.net.URL", "java.net.HttpURLConnection")
        val root = File(repoRoot(), "android/app/src/main/java/io/insulinriver/cairn/test/ordertime")
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            val text = file.readText()
            for (word in banned) assertFalse("${file.name} $word", text.contains(word))
        }
    }

    @Test fun NoNightscoutOrAapsWrite_andNeverABolus() {
        val banned = listOf("sendBolus", "api/v1/treatments", "entries.json")
        val root = File(repoRoot(), "android/app/src/main/java/io/insulinriver/cairn/test/ordertime")
        root.walkTopDown().filter { it.extension == "kt" }.forEach { file ->
            val text = file.readText()
            for (word in banned) assertFalse(file.name, text.contains(word))
        }
        assertFalse(OrderTimeUnapproved.showPendingMealOpenAaps)
        val result = StepResult()
        assertFalse(result.wroteCarbs)
        assertFalse(result.wroteBolus)
        assertFalse(result.wroteNightscout)
    }

    @Test fun DebugCapture_defaultOff_localOnly() {
        val prefs = MemoryOrderPrefs()
        assertFalse(prefs.debugCapture())
        val dir = File(System.getProperty("java.io.tmpdir"), "order-time-capture-test")
        dir.deleteRecursively()
        val secret = OrderNode(
            text = "card 4242424242424242 and a@b.example",
            isPassword = false,
            children = listOf(OrderNode(isPassword = true, text = "secret-password")),
        )
        val at = Instant.parse("2026-12-03T19:00:00Z")
        val body = OrderTimeCapture.document("com.mcdonalds.app", "synthetic.Confirmation", "save", at, secret)
        assertNull(OrderTimeCapture.write(dir, false, body, at))
        assertFalse(dir.resolve("CAPTURED-${at.toEpochMilli()}.json").exists())
        val written = OrderTimeCapture.write(dir, true, body, at)
        assertNotNull(written)
        assertTrue(written!!.name.startsWith("CAPTURED"))
        assertTrue(written.parentFile == dir)
        val text = written.readText()
        assertTrue(text.contains("\"label\":\"CAPTURED\"") || text.contains("\"label\": \"CAPTURED\""))
        assertTrue(text.contains("com.mcdonalds.app"))
        assertFalse(text.contains("4242424242424242"))
        assertFalse(text.contains("a@b.example"))
        assertFalse(text.contains("secret-password"))
        dir.deleteRecursively()
    }

    @Test fun syntheticConfirmations_onePerAllowListedPackage() {
        val catalog = loadBundledCatalog()!!
        val expected = mapOf(
            "com.mcdonalds.app" to ("Big Mac" to 45.0),
            "com.sonic.sonicdrivein" to ("CHILI CHEESE CONEY" to 34.0),
            "com.chickfila.cfaflagship" to ("Spicy Chicken Sandwich" to 44.0),
        )
        expected.forEach { (pkg, item) ->
            val file = File(repoRoot(), "android/app/src/test/resources/ordertime/synthetic/$pkg.json")
            assertTrue(file.path, file.isFile)
            val json = JSONObject(file.readText())
            assertEquals("SYNTHETIC", json.getString("label"))
            val parsed = OrderTimeParser.parse(node(json.getJSONObject("root")))
            assertEquals(pkg, ParseKind.CONFIRMATION, parsed.kind)
            assertEquals(item.first, parsed.items.single().name)
            val app = OrderTimeAllowList.byPackage(pkg)!!
            val quote = OrderTimeGrams.quote(catalog, app.chainId, app.displayName, parsed.items, listOf(parsed.items.single().qty))
            assertEquals(item.second, quote.grams!!, 0.0)
        }
        val bad = JSONObject(File(repoRoot(), "android/app/src/test/resources/ordertime/synthetic/bad.json").readText())
        assertEquals("SYNTHETIC", bad.getString("label"))
        assertEquals(ParseKind.UNREADABLE, OrderTimeParser.parse(node(bad.getJSONObject("root"))).kind)
        val payment = JSONObject(File(repoRoot(), "android/app/src/test/resources/ordertime/synthetic/payment.json").readText())
        assertEquals(ParseKind.PAYMENT, OrderTimeParser.parse(node(payment.getJSONObject("root"))).kind)
        val password = JSONObject(File(repoRoot(), "android/app/src/test/resources/ordertime/synthetic/password.json").readText())
        assertEquals(ParseKind.PASSWORD, OrderTimeParser.parse(node(password.getJSONObject("root"))).kind)
    }

    private fun marker() = OrderNode(viewId = OrderTimeParser.MARKER, text = OrderTimeParser.LABEL)

    private fun confirmation(pkg: String, name: String, qty: Int, orderId: String) = OrderNode(
        children = listOf(
            marker(),
            OrderNode(viewId = OrderTimeParser.ORDER_ID, text = orderId),
            OrderNode(viewId = OrderTimeParser.ITEM, text = name, contentDescription = qty.toString()),
        ),
    )

    private fun node(obj: JSONObject): OrderNode {
        val children = obj.optJSONArray("children")
        val kids = ArrayList<OrderNode>()
        if (children != null) for (i in 0 until children.length()) kids += node(children.getJSONObject(i))
        return OrderNode(
            className = obj.optString("className"),
            viewId = obj.optString("viewId"),
            text = obj.optString("text"),
            contentDescription = obj.optString("contentDescription"),
            isPassword = obj.optBoolean("isPassword"),
            inputType = obj.optInt("inputType"),
            clickable = obj.optBoolean("clickable"),
            editable = obj.optBoolean("editable"),
            children = kids,
        )
    }

    private fun oat() = CatalogRow(
        catalogVersion = "test",
        chainId = "example",
        country = "US",
        itemId = "oat",
        officialName = "Oat Bar",
        size = "",
        variant = "",
        carbsG = 12.0,
        fiberG = null,
        caloriesKcal = 48.0,
        proteinG = 0.0,
        fatG = 0.0,
        servingNote = "",
        sourceType = "api",
        sourceUrl = "https://example.official/nutrition?id=oat",
        retrievedAt = "2026-12-02",
        rawSha256 = "a".repeat(64),
        rawFile = "example.json",
        nameRawSha256 = "",
        nameRawFile = "",
        extractorVersion = "test",
        calorieCheck = "ok",
        evidenceLine = "",
    )

    private fun serviceXml(): String = File(repoRoot(), "android/app/src/main/res/xml/order_time_accessibility_service.xml").readText()

    private fun repoRoot(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null && !File(dir, "android/app/build.gradle.kts").isFile) dir = dir.parentFile
        return dir ?: error("repo root")
    }
}
