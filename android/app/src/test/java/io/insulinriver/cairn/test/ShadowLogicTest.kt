package io.insulinriver.cairn.test

import io.insulinriver.cairn.test.gmail.isGmailReadUrl
import io.insulinriver.cairn.test.gmail.mailWebUrl
import io.insulinriver.cairn.test.gmail.messageGetUrl
import io.insulinriver.cairn.test.gmail.messagesListUrl
import io.insulinriver.cairn.test.gmail.GMAIL_READONLY_SCOPE
import io.insulinriver.cairn.test.gmail.parseMessage
import io.insulinriver.cairn.test.shadow.Baseline
import io.insulinriver.cairn.test.shadow.COPY_GRAMS_ENABLED
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.DecisionSql
import io.insulinriver.cairn.test.shadow.ExampleData
import io.insulinriver.cairn.test.shadow.NO_OFFICIAL
import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.shadow.SHADOW_LABEL
import io.insulinriver.cairn.test.shadow.Segment
import io.insulinriver.cairn.test.shadow.addsUp
import io.insulinriver.cairn.test.shadow.Assessed
import io.insulinriver.cairn.test.shadow.assess
import io.insulinriver.cairn.test.shadow.shareFor
import io.insulinriver.cairn.test.shadow.TapOutcome
import io.insulinriver.cairn.test.shadow.cairnDataGone
import io.insulinriver.cairn.test.shadow.copyGrams
import io.insulinriver.cairn.test.shadow.decisionArgs
import io.insulinriver.cairn.test.shadow.decisionFrom
import io.insulinriver.cairn.test.shadow.driftRows
import io.insulinriver.cairn.test.shadow.endoAfterTwo
import io.insulinriver.cairn.test.shadow.eraseTree
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.shadow.NOT_YET_REVIEWED
import io.insulinriver.cairn.test.shadow.lineText
import io.insulinriver.cairn.test.shadow.loadItemMap
import io.insulinriver.cairn.test.shadow.loadManifest
import io.insulinriver.cairn.test.shadow.loadModifierMap
import io.insulinriver.cairn.test.shadow.loadNutrition
import io.insulinriver.cairn.test.shadow.parse
import io.insulinriver.cairn.test.shadow.reviewNote
import io.insulinriver.cairn.test.shadow.visibleChoices
import io.insulinriver.cairn.test.shadow.AfterTap
import io.insulinriver.cairn.test.shadow.AAPS_FAILED_ACTIONS
import io.insulinriver.cairn.test.shadow.GMAIL_LOST_ACTIONS
import io.insulinriver.cairn.test.shadow.OPEN_AAPS_ACTIONS
import io.insulinriver.cairn.test.shadow.WEEKLY_ACTIONS
import io.insulinriver.cairn.test.shadow.YES_NO_ACTIONS
import io.insulinriver.cairn.test.shadow.aapsFailedNotice
import io.insulinriver.cairn.test.shadow.afterNotificationTap
import io.insulinriver.cairn.test.shadow.gmailLostNotice
import io.insulinriver.cairn.test.shadow.mealNotice
import io.insulinriver.cairn.test.shadow.openAapsNotice
import io.insulinriver.cairn.test.shadow.requiredActions
import io.insulinriver.cairn.test.shadow.weeklyNotice
import io.insulinriver.cairn.test.shadow.merchantQuery
import io.insulinriver.cairn.test.shadow.nextMarks
import io.insulinriver.cairn.test.shadow.onTap
import io.insulinriver.cairn.test.shadow.parse
import io.insulinriver.cairn.test.shadow.parseProfiles
import io.insulinriver.cairn.test.shadow.parseSegments
import io.insulinriver.cairn.test.shadow.quietUsualText
import io.insulinriver.cairn.test.shadow.schemaHasNoSecretColumn
import io.insulinriver.cairn.test.shadow.setupFrom
import io.insulinriver.cairn.test.shadow.usualSignature
import io.insulinriver.cairn.test.shadow.weeklyPicture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.sql.DriverManager
import java.time.Instant

class ShadowLogicTest {
    @Test fun exampleReceiptAsksHowManyAndCitesOnlyTheFixture() {
        val assessed = ExampleData.assessed()
        assertTrue(addsUp(parse(ExampleData.receipt())))
        assertEquals("ASK", assessed.outcome)
        assertEquals("multiple_of_one_main", assessed.rule)
        assertEquals(listOf("1", "2", "none"), assessed.choices.map { it.id })
        val side = assessed.lines.first { it.name == "Example Side" }
        assertEquals(io.insulinriver.cairn.test.read.OFFICIAL_UNKNOWN, lineText(side))
        assertNull(side.carbsG)
        val hero = assessed.lines.first { it.name == "Example Sandwich" }
        assertEquals(ExampleData.SOURCE, hero.source)
        assertTrue(ExampleData.BADGE.contains("EXAMPLE"))
    }

    @Test fun claimedCountUsesEachLinesOwnPerUnitGrams() {
        val one = io.insulinriver.cairn.test.shadow.FoodLine("McDouble", 1, "main", 32.0, "McDonald's", null)
        val other = io.insulinriver.cairn.test.shadow.FoodLine("McDouble", 1, "main", 32.0, "McDonald's", null)
        val fries = io.insulinriver.cairn.test.shadow.FoodLine("Fries", 1, "side", 28.0, "McDonald's", null)
        val twoLines = assessed(listOf(one, other), "multiple_of_one_main", "McDouble", 2)
        assertEquals(32, shareFor(twoLines, "1").grams)
        assertEquals(64, shareFor(twoLines, "2").grams)
        assertTrue(shareFor(twoLines, "1").lines.any { it.startsWith("McDouble ") })
        val doubled = assessed(listOf(io.insulinriver.cairn.test.shadow.FoodLine("McDouble", 2, "main", 64.0, "McDonald's", null)), "multiple_of_one_main", "McDouble", 2)
        assertEquals(32, shareFor(doubled, "1").grams)
        val withSide = assessed(listOf(one, fries), "multiple_of_one_main", "McDouble", 1)
        assertNull(shareFor(withSide, "1").grams)
        assertEquals("1", shareFor(withSide, "1").followUpName)
        val burger = io.insulinriver.cairn.test.shadow.FoodLine("Burger", 1, "main", 40.0, "McDonald's", null)
        val mixed = assessed(
            listOf(io.insulinriver.cairn.test.shadow.FoodLine("McDouble", 2, "main", 64.0, "McDonald's", null), burger, fries),
            "mixed_mains", null, 0,
        )
        val follow = shareFor(mixed, "only:McDouble")
        assertEquals("McDouble", follow.followUpName)
        assertEquals(2, follow.followUpCount)
        val oneOfTwo = shareFor(mixed, "count:McDouble:1")
        assertNull(oneOfTwo.grams)
        assertNotNull(oneOfTwo.askText)
        val hidden = TapOutcome(true, "ok", 32, "McDonald's", true, true, null, null, false, "ok", allOfficial = false)
        val quiet = afterNotificationTap(hidden, true) as AfterTap.Ask
        assertFalse(quiet.notice.text.contains("32 g"))
        assertTrue(quiet.notice.text.contains("Open AAPS"))
        val shown = TapOutcome(true, "ok", 60, "McDonald's", true, true, null, null, false, "ok", allOfficial = true)
        val loud = afterNotificationTap(shown, true) as AfterTap.Ask
        assertTrue(loud.notice.text.contains("60 g"))
    }

    private fun assessed(lines: List<io.insulinriver.cairn.test.shadow.FoodLine>, rule: String, main: String?, qty: Int) = Assessed(
        "ASK", "ASK", rule, "because", "q",
        io.insulinriver.cairn.test.shadow.EngineDecision("m", "ASK", null, 0.0, emptyList(), "", emptyList(), rule, "because", emptyList(), lines, main, qty),
        null, lines, emptyList(),
    )

    @Test fun confirmShowsShadowCardAndDoesNotEnableCopy() {
        val outcome = ExampleData.confirmTwo()
        assertFalse(outcome.allowed)
        assertNull(outcome.grams)
        assertTrue(outcome.text.contains("Official so far: 20 g (Example Sandwich)"))
        assertTrue(outcome.text.contains("Count Example Side yourself in AAPS."))
        assertTrue(outcome.openAaps)
        assertFalse(COPY_GRAMS_ENABLED)
        assertFalse(outcome.copyEnabled)
        val copied = mutableListOf<String>()
        assertFalse(copyGrams(20, copied::add))
        assertTrue(copied.isEmpty())
    }

    @Test fun noneDoesNotOpenAndASecondDeviceIsRefused() {
        val assessed = ExampleData.assessed()
        val none = onTap(assessed, "none", "example-1", ExampleData.proposedAt, ExampleData.proposedAt, "t1", ExampleData.DEVICE, ExampleData.DEVICE, emptySet(), emptySet())
        assertFalse(none.allowed)
        assertFalse(none.openAaps)
        assertFalse(none.offerSaveUsual)
        val other = onTap(assessed, "2", "example-1", ExampleData.proposedAt, ExampleData.proposedAt, "t2", "other-phone", ExampleData.DEVICE, emptySet(), emptySet())
        assertEquals("wrong_device", other.reason)
        assertEquals("This tap is from another device. Nothing opened.", other.text)
        val stale = onTap(
            assessed, "2", "example-1", ExampleData.proposedAt,
            ExampleData.proposedAt.plusSeconds(10 * 60),
            "t3", ExampleData.DEVICE, ExampleData.DEVICE, emptySet(), emptySet(),
        )
        assertEquals("stale_tap", stale.reason)
        assertEquals("Expired. Nothing opened.", stale.text)
        val again = onTap(assessed, "2", "example-1", ExampleData.proposedAt, ExampleData.proposedAt, "t4", ExampleData.DEVICE, ExampleData.DEVICE, emptySet(), setOf("example-1"))
        assertEquals("entry_already_written", again.reason)
    }

    @Test fun aCentOffIsAskAndABrokenReceiptIsTheFixedAsk() {
        val body = ExampleData.body.replace("\$5.40", "\$5.41")
        val off = assess(ExampleData.receipt().copy(body = body), ExampleData.nutrition(), ExampleData.items(), ExampleData.mods())
        assertEquals("ASK", off.shownAs)
        assertEquals("parse_incomplete", off.rule)
        val broken = assess(Receipt("x", "receipts@wendys.example", "2026-10-24T18:23:00Z", "not a receipt"), ExampleData.nutrition(), ExampleData.items(), ExampleData.mods())
        assertEquals("ERROR", broken.outcome)
        assertEquals("INFORM", broken.shownAs)
        assertEquals(io.insulinriver.cairn.test.shadow.UNREADABLE, broken.question)
        assertTrue(broken.choices.isEmpty())
        val yes = onTap(off, "yes", "x", ExampleData.proposedAt, ExampleData.proposedAt, "t", ExampleData.DEVICE, ExampleData.DEVICE, emptySet(), emptySet())
        assertFalse(yes.openAaps)
    }

    @Test fun usualMealIsStillAskedOnAQuieterLine() {
        val order = parse(ExampleData.receipt())
        val sig = usualSignature(order)
        assertTrue(sig.startsWith("wendys:"))
        val notice = mealNotice("Cairn", "How many were yours?", "Example Sandwich")
        assertTrue(notice.usual)
        assertTrue(notice.quiet)
        assertEquals(listOf("open" to "Open"), notice.actions)
        assertFalse(notice.actions.any { it.second == "Yes" || it.second == "No" })
        assertEquals("How many were yours?\n" + quietUsualText("Example Sandwich"), notice.text)
        assertTrue(notice.text.contains("Answer on your phone"))
        val plain = mealNotice("Cairn", "How many were yours?", null)
        assertFalse(plain.usual)
        assertTrue(plain.text.contains("Answer on your phone"))
        assertEquals(YES_NO_ACTIONS, plain.actions)
    }

    @Test fun countNoticeUsesTheSameQuestionAsTheScreen() {
        val assessed = ExampleData.assessed()
        val screen = assessed.question.orEmpty()
        assertTrue(screen.contains("How many of the Example Sandwich were yours?"))
        assertTrue(screen.contains("2 Example Sandwich"))
        val notice = io.insulinriver.cairn.test.shadow.cardNotice(screen, null, assessed)
        assertTrue(notice.text.contains(screen))
        assertFalse(notice.text.contains("Was the Example Sandwich yours?"))
        assertEquals(listOf("1", "2", "none"), assessed.choices.map { it.id })
        assertEquals(assessed.choices.map { it.id to it.label }, io.insulinriver.cairn.test.shadow.noticeButtons(assessed.choices.map { it.id to it.label }))
        val mixed = io.insulinriver.cairn.test.shadow.mixedChoices(listOf("Burger" to 1, "Salad" to 1))
        assertEquals(listOf("Only Burger", "Only Salad", "All mine", "None"), mixed.map { it.label })
        val mixedOrder = assessed.order!!.copy(items = listOf(
            io.insulinriver.cairn.test.shadow.Item("Burger", 1, priceCents = 400),
            io.insulinriver.cairn.test.shadow.Item("Salad", 1, priceCents = 300),
        ))
        val mixedText = io.insulinriver.cairn.test.shadow.questionBlock(mixedOrder, "email", mixed = true)
        assertTrue(mixedText.contains("Which of these were yours?"))
        assertFalse(mixedText.contains("both yours"))
        assertNull(io.insulinriver.cairn.test.shadow.noticeButtons(mixed.map { it.id to it.label }))
    }

    @Test fun everyDecisionNoticeCarriesAnswerButtons() {
        assertEquals(YES_NO_ACTIONS, requiredActions(emptyList()))
        assertEquals(WEEKLY_ACTIONS, weeklyNotice().actions)
        val open = openAapsNotice(20, ExampleData.SOURCE)
        assertEquals(OPEN_AAPS_ACTIONS, open.actions)
        assertTrue(open.text.startsWith("20 g"))
        assertTrue(open.text.contains("Open AAPS"))
        assertEquals(AAPS_FAILED_ACTIONS, aapsFailedNotice().actions)
        assertTrue(aapsFailedNotice().text.contains("Couldn't open AAPS"))
        assertEquals(GMAIL_LOST_ACTIONS, gmailLostNotice().actions)
        assertEquals(listOf("reconnect", "later"), gmailLostNotice().actions.map { it.first })
        assertEquals("Tap to reconnect Gmail.", gmailLostNotice().text)
        assertTrue(gmailLostNotice().quiet)
        assertFalse(gmailLostNotice().text.contains("removed"))
    }

    @Test fun afterATapTheNoticeStaysADecisionOrIsDismissed() {
        val allowed = ExampleData.confirmTwo()
        val ask = afterNotificationTap(allowed, aapsAvailable = true)
        assertTrue(ask is AfterTap.Ask)
        ask as AfterTap.Ask
        assertTrue(ask.notice.text.contains("Official so far: 20 g (Example Sandwich)"))
        assertTrue(ask.notice.text.contains("Count Example Side yourself in AAPS."))
        val failed = afterNotificationTap(allowed, aapsAvailable = false) as AfterTap.Ask
        assertTrue(failed.notice.text.contains("Official so far: 20 g (Example Sandwich)"))
        assertTrue(failed.notice.text.contains("Count Example Side yourself in AAPS."))
        val assessed = ExampleData.assessed()
        val none = onTap(assessed, "none", "example-1", ExampleData.proposedAt, ExampleData.proposedAt, "t1", ExampleData.DEVICE, ExampleData.DEVICE, emptySet(), emptySet())
        assertEquals(AfterTap.Dismiss, afterNotificationTap(none, true))
        val stale = onTap(
            assessed, "2", "example-1", ExampleData.proposedAt,
            ExampleData.proposedAt.plusSeconds(10 * 60),
            "t3", ExampleData.DEVICE, ExampleData.DEVICE, emptySet(), emptySet(),
        )
        assertEquals(AfterTap.Dismiss, afterNotificationTap(stale, true))
    }

    @Test fun skipIsRefusedByTheGate() {
        val nutrition = io.insulinriver.cairn.test.shadow.loadNutrition(
            """[{"key":"example.crumb","carbs_g":1,"source":"EXAMPLE fixture, not an official chain value"}]""",
        )
        val items = io.insulinriver.cairn.test.shadow.loadItemMap("chain,receipt_name,nutrition_key,role\nwendys,Example Crumb,example.crumb,side\n")
        val body = """
            Date:
            10/24/26 6:23 PM
            Order Number:
            7
            Wendy's Restaurant #:
            123
            Store
            Example
            Order Summary
            1
            Example Crumb
            (${'$'}1.00)
            ${'$'}1.00
            Subtotal
            ${'$'}1.00
            Tax
            ${'$'}0.00
            Total
            ${'$'}1.00
        """.trimIndent()
        val assessed = assess(Receipt("crumb", "receipts@wendys.example", "2026-10-24T18:23:00Z", body), nutrition, items, ExampleData.mods())
        assertEquals("SKIP", assessed.outcome)
        val tap = onTap(assessed, "yes", "crumb", ExampleData.proposedAt, ExampleData.proposedAt, "t", ExampleData.DEVICE, ExampleData.DEVICE, emptySet(), emptySet())
        assertFalse(tap.openAaps)
        assertEquals("inform_never_writes", tap.reason)
    }

    @Test fun nightscoutProfileIsNotAnAutotuneSuggestion() {
        val json = """{"defaultProfile":"EXAMPLE","store":{"EXAMPLE":{"sens":[{"time":"00:00","value":60}],"carbratio":[{"time":"00:00","value":12}],"basal":[{"time":"00:00","value":1.0}],"autotune":{"isf":99}}}}"""
        val profiles = parseProfiles(json)
        assertEquals(1, profiles.size)
        assertEquals("EXAMPLE", profiles[0].name)
        assertEquals(60.0, profiles[0].isf.single().value, 0.001)
        val baseline = Baseline(listOf(Segment("00:00", 50.0)), listOf(Segment("00:00", 10.0)), listOf(Segment("00:00", 0.8)))
        val rows = driftRows(baseline, profiles[0])
        assertTrue(rows.none { it.current == 99.0 })
        val picture = weeklyPicture(baseline, profiles, emptyList())
        assertFalse(picture.endoPrompt)
        assertTrue(picture.note.contains("not suggesting"))
        val week = 7L * 24 * 60 * 60 * 1000
        val marks = nextMarks(baseline, profiles, emptyList(), 0L).let { nextMarks(baseline, profiles, it, week) }
        assertTrue(endoAfterTwo(marks))
        assertTrue(weeklyPicture(baseline, profiles, marks).endoPrompt)
        assertNull(parseSegments("nope"))
        assertNotNull(parseSegments("00:00 50"))
    }

    @Test fun wipeRemovesDatabasePrefsCacheFilesAndLogs() {
        val root = File.createTempFile("cairn-wipe", "").apply { delete(); mkdirs() }
        fun plant(path: String, text: String) {
            val file = File(root, path)
            file.parentFile.mkdirs()
            file.writeText(text)
        }
        plant("databases/cairn.db", "EXAMPLE db")
        plant("databases/cairn.db-wal", "wal")
        plant("databases/cairn.db-shm", "shm")
        plant("shared_prefs/cairn_nightscout.xml", "EXAMPLE-token-not-real")
        plant("files/cairn/decision-log.jsonl", "EXAMPLE decision")
        plant("cache/logs/cairn.log", "EXAMPLE log")
        plant("code_cache/x", "cache")
        plant("no_backup/note", "note")
        val outside = File(root.parentFile!!, "keep-me.txt").apply { writeText("stay") }
        val report = eraseTree(listOf(root))
        assertTrue(report.left.isEmpty())
        assertTrue(cairnDataGone(root))
        assertFalse(File(root, "databases/cairn.db").exists())
        assertFalse(File(root, "cache/logs/cairn.log").exists())
        assertFalse(File(root, "shared_prefs/cairn_nightscout.xml").exists())
        assertEquals("stay", outside.readText())
        outside.delete()
        root.deleteRecursively()
    }

    @Test fun decisionLogReplaysAndHasNoSecretColumn() {
        assertTrue(schemaHasNoSecretColumn())
        val row = DecisionRow("example-1", "2026-10-24T18:24:00Z", "example-1", "ASK", "ASK", "multiple_of_one_main", "Asked.", "How many?", "2", 20, ExampleData.SOURCE, "allowed", "EXAMPLE")
        Class.forName("org.sqlite.JDBC")
        val conn = DriverManager.getConnection("jdbc:sqlite::memory:")
        conn.createStatement().use { it.execute(DecisionSql.CREATE_DECISION) }
        conn.prepareStatement(DecisionSql.INSERT_DECISION).use { ps ->
            decisionArgs(row).forEachIndexed { i, value ->
                when (value) {
                    null -> ps.setNull(i + 1, java.sql.Types.VARCHAR)
                    is Int -> ps.setInt(i + 1, value)
                    else -> ps.setString(i + 1, value.toString())
                }
            }
            ps.executeUpdate()
        }
        val rs = conn.createStatement().executeQuery(DecisionSql.SELECT_DECISION)
        assertTrue(rs.next())
        val again = decisionFrom((1..14).map { rs.getString(it) })
        assertEquals(row, again)
        assertFalse(rs.next())
    }

    @Test fun everyShippedCarbTracesToAManifestSource() {
        val dir = File("src/main/assets/nutrition")
        val raw = dir.resolve("nutrition.json").readText()
        val manifestText = dir.resolve("manifest.json").readText()
        val foods = loadNutrition(raw, manifestText)
        val manifest = loadManifest(manifestText)
        val arr = org.json.JSONArray(raw)
        assertEquals(arr.length(), foods.size)
        for (i in 0 until arr.length()) {
            val row = arr.getJSONObject(i)
            val food = foods.getValue(row.getString("key"))
            val doc = manifest.getValue(row.getString("source_id"))
            assertEquals(row.getString("source_id"), food.sourceId)
            assertFalse(row.has("evidence_carbs") || row.has("evidence_fiber") || row.has("note"))
            val src = org.json.JSONObject(manifestText).getJSONObject(row.getString("source_id"))
            assertFalse(src.has("raw_file") || src.has("text_file") || src.has("sha256_raw") || src.has("sha256_text"))
            assertFalse(raw.contains("NutritionServices") || manifestText.contains("NutritionServices"))
            assertFalse(raw.contains("evidence_"))
            assertEquals(row.getDouble("carbs_g"), food.carbsG, 0.0)
            assertTrue(food.source.contains(doc.url))
            assertTrue(food.source.contains("retrieved ${doc.retrieved}"))
            assertTrue(food.url == doc.url && food.retrieved == doc.retrieved)
        }
        val items = loadItemMap(dir.resolve("item_map.csv").readText())
        val special = setOf("MEAL", "FLAVOR_CHOICE", "UNKNOWN")
        assertTrue(items.values.all { it.status == "needs_review" })
        for (row in items.values) {
            if (row.nutritionKey !in special) assertTrue(foods.containsKey(row.nutritionKey))
        }
        val mods = loadModifierMap(dir.resolve("modifier_map.csv").readText())
        assertTrue(mods.values.all { it.status == "needs_review" })
        for (row in mods.values) {
            if (row.cls == "known") assertTrue(foods.containsKey(row.nutritionKey))
        }
        val mcd = foods.getValue("mcd.mcdouble")
        val shown = lineText(FoodLine("McDouble", 1, "main", mcd.carbsG, mcd.source, null, reviewNote("needs_review")))
        assertTrue(shown.contains("32 g"))
        assertTrue(shown.contains(NOT_YET_REVIEWED))
        assertTrue(shown.contains("mcdonalds.com"))
        assertFalse(shown.contains("order."))
        assertEquals(io.insulinriver.cairn.test.read.OFFICIAL_UNKNOWN, lineText(FoodLine("Mystery", 1, "", null, null, "unknown_not_counted")))
        assertFalse(foods.containsKey("wendys.spicy_chicken_sandwich"))
        assertFalse(foods.containsKey("wendys.fries_jr"))
        val bacon = mods.getValue("wendys" to "Add bcn 3pc")
        assertEquals("unknown_could_matter", bacon.cls)
        assertTrue(bacon.nutritionKey.isNullOrBlank())
        assertEquals("needs_review", bacon.status)
    }

    @Test fun syntheticWendysReceiptAddsUpAndStillAsks() {
        val body = File("src/test/resources/synthetic-wendys-receipt.txt").readText()
        assertTrue(body.contains("EXAMPLE"))
        val receipt = io.insulinriver.cairn.test.shadow.Receipt(
            "example-wendys-2026-11-14",
            "receipts@wendys.example",
            "2026-11-14T19:00:00Z",
            body,
        )
        val order = parse(receipt)
        assertTrue(addsUp(order))
        assertEquals(529, order.discountCents)
        assertTrue(order.items.flatMap { it.modifiers }.any { it.text == "Add bcn 3pc" })
        val dir = File("src/main/assets/nutrition")
        val assessed = io.insulinriver.cairn.test.shadow.assess(
            receipt,
            loadNutrition(dir.resolve("nutrition.json").readText(), dir.resolve("manifest.json").readText()),
            loadItemMap(dir.resolve("item_map.csv").readText()),
            loadModifierMap(dir.resolve("modifier_map.csv").readText()),
        )
        assertEquals("INFORM", assessed.shownAs)
        assertTrue(assessed.lines.filter { it.parent == null }.all { it.carbsG == null })
        val bacon = assessed.lines.first { it.name == "Add bcn 3pc" }
        assertTrue(lineText(bacon).contains("uncounted"))
        val fries = assessed.lines.first { it.name == "Jr fries" }
        assertNull(fries.carbsG)
        assertEquals(listOf("yes" to "Yes", "no" to "No"), visibleChoices("ASK", null, emptyList()))
        assertTrue(visibleChoices("ASK", "2", listOf("1" to "1")).isEmpty())
    }

    @Test fun gmailSignInUsesTheAndroidClientWithoutACompiledId() {
        val auth = File("src/main/java/io/insulinriver/cairn/test/gmail/GmailAuth.kt").readText()
        val gradle = File("build.gradle.kts").readText()
        assertTrue(auth.contains("setRequestedScopes"))
        assertTrue(auth.contains("setOptOutIncludingGrantedScopes(true)"))
        assertTrue(auth.contains("GMAIL_READONLY_SCOPE"))
        assertFalse(auth.contains("GOOGLE_OAUTH_CLIENT_ID"))
        assertFalse(auth.contains("requestOfflineAccess"))
        assertFalse(gradle.contains("oauth.clientId"))
        assertTrue(gradle.contains("signingConfigs.getByName(\"debug\")"))
        assertFalse(gradle.contains("cairn-debug"))
        assertFalse(gradle.contains("/cursor/stores"))
        assertEquals("https://www.googleapis.com/auth/gmail.readonly", GMAIL_READONLY_SCOPE)
        val failure = io.insulinriver.cairn.test.gmail.gmailSignInFailure(10, "io.insulinriver.cairn.test", "AA:BB")
        assertTrue(failure.contains("status 10"))
        assertTrue(failure.contains("io.insulinriver.cairn.test"))
        assertTrue(failure.contains("AA:BB"))
        assertTrue(failure.contains("gmail.readonly"))
        assertFalse(auth.contains("gmail.modify"))
    }

    @Test fun gmailUrlsAreReadOnlyAndTheClientIdIsNotFaked() {
        val list = messagesListUrl(merchantQuery(), null)
        assertTrue(isGmailReadUrl(list))
        assertTrue(list.contains("wendys"))
        assertTrue(list.contains("receipt"))
        assertTrue(isGmailReadUrl(messageGetUrl("abc123")))
        assertFalse(isGmailReadUrl("https://gmail.googleapis.com/gmail/v1/users/me/messages/send"))
        assertFalse(isGmailReadUrl("https://gmail.googleapis.com/gmail/v1/users/me/drafts"))
        assertFalse(isGmailReadUrl("https://evil.example/gmail/v1/users/me/messages"))
        assertFalse(isGmailReadUrl("http://gmail.googleapis.com/gmail/v1/users/me/messages"))
        assertEquals("https://mail.google.com/mail/u/0/#all/abc", mailWebUrl("abc"))
        val raw = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("EXAMPLE receipt".toByteArray())
        val parsed = parseMessage("""{"id":"abc","internalDate":"1700000000000","payload":{"mimeType":"text/plain","headers":[{"name":"From","value":"receipts@wendys.example"}],"body":{"data":"$raw"}}}""")
        assertEquals("EXAMPLE receipt", parsed?.body)
        assertTrue(parsed!!.from.contains("wendys"))
    }

    @Test fun skipSetupIsNotAYes() {
        val saved = setupFrom("""{"promise":true,"gmail":"skipped","done":false}""")
        assertEquals("skipped", saved.gmail)
        assertFalse(saved.ready())
        assertFalse(setupFrom(null).promise)
    }
}
