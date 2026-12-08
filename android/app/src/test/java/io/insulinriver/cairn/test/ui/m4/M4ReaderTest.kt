package io.insulinriver.cairn.test.ui.m4

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import io.insulinriver.cairn.test.gmail.NanoSession
import io.insulinriver.cairn.test.gmail.NanoSessions
import io.insulinriver.cairn.test.shadow.CATALOG_TOP_N
import io.insulinriver.cairn.test.shadow.CatalogKey1
import io.insulinriver.cairn.test.shadow.CatalogRow
import io.insulinriver.cairn.test.shadow.GenericLineNormalizer
import io.insulinriver.cairn.test.shadow.Item
import io.insulinriver.cairn.test.shadow.ItemMapRow
import io.insulinriver.cairn.test.shadow.KEY1_PROMPT_TEXT
import io.insulinriver.cairn.test.shadow.KEY1_PROMPT_VERSION
import io.insulinriver.cairn.test.shadow.Key1Answer
import io.insulinriver.cairn.test.shadow.Key1SessionException
import io.insulinriver.cairn.test.shadow.Key1Status
import io.insulinriver.cairn.test.shadow.MatchCandidate
import io.insulinriver.cairn.test.shadow.OfficialCatalog
import io.insulinriver.cairn.test.shadow.OfficialFood
import io.insulinriver.cairn.test.shadow.OfficialGrams
import io.insulinriver.cairn.test.shadow.OnDeviceCatalogKey1
import io.insulinriver.cairn.test.shadow.Order
import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.shadow.ShowGrams
import io.insulinriver.cairn.test.shadow.UnavailableKey1
import io.insulinriver.cairn.test.shadow.alignToCatalog
import io.insulinriver.cairn.test.shadow.decideWithOfficialCatalog
import io.insulinriver.cairn.test.shadow.engineDecide
import io.insulinriver.cairn.test.shadow.interpretReceipt
import io.insulinriver.cairn.test.shadow.key1CassetteKey
import io.insulinriver.cairn.test.shadow.key1Prompt
import io.insulinriver.cairn.test.shadow.loadBundledCatalog
import io.insulinriver.cairn.test.shadow.mainClaim
import io.insulinriver.cairn.test.shadow.parse
import io.insulinriver.cairn.test.shadow.parseKey1Output
import io.insulinriver.cairn.test.shadow.productionCatalogKey1
import io.insulinriver.cairn.test.shadow.retrieveCandidates
import io.insulinriver.cairn.test.shadow.shouldCreateCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Modifier
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.concurrent.atomic.AtomicInteger

class M4ReaderTest {
    @Test fun agreementTruthTable() {
        val catalog = catalog(row("Oat Bar", 12.0))
        val order = order(Item("Oat Bar", 1))
        val top = retrieveCandidates("Oat Bar", catalog.rows.map { io.insulinriver.cairn.test.shadow.candidateOf(it) })
        assertNotNull(top.chosen)
        assertEquals(12.0, shown(order, catalog, agreeTop()), 0.0)
        assertNull(shownOrNull(order, catalog, CatalogKey1 { _, _ -> Key1Answer(Key1Status.CANDIDATE, "someone-else") }))
        assertNull(shownOrNull(order, catalog, NoneModel()))
        assertNull(shownOrNull(order, catalog, UnavailableModel()))
        assertNull(shownOrNull(order, catalog, CatalogKey1 { _, _ -> Key1Answer(Key1Status.CANDIDATE, "not-on-the-list") }))
        val tied = catalog(row("Noodle Bowl", 20.0), row("Noodle Plate", 21.0))
        assertNull(shownOrNull(order(Item("Noodle", 1)), tied, agreeTop()))
        val weak = catalog(row("Oat Bar", 12.0))
        assertNull(shownOrNull(order(Item("Zqxwv", 1)), weak, agreeTop()))
        val invalid = decideWithOfficialCatalog(
            order,
            catalog,
            key1 = CatalogKey1 { _, _ -> Key1Answer(Key1Status.CANDIDATE, "not-on-the-list") },
        )
        assertTrue(invalid.notes.any { it.contains("invalid=") && !it.contains("invalid=0") })
    }

    @Test fun modelFailuresFailClosedWithNoNumberAndNoNetwork() {
        val catalog = catalog(row("Oat Bar", 12.0))
        val order = order(Item("Oat Bar", 1))
        val cases = listOf(
            FeatureStatus.UNAVAILABLE,
            FeatureStatus.DOWNLOADABLE,
            FeatureStatus.DOWNLOADING,
        )
        for (status in cases) {
            val fake = scripted(status = status, text = "c1")
            val decision = decideWithOfficialCatalog(order, catalog, key1 = device(fake, foreground = true))
            assertNull(status.toString(), decision.estCarbsG)
            assertEquals(0, fake.generated.get())
        }
        val deadline = System.nanoTime() + 2_000_000_000L
        while (io.insulinriver.cairn.test.gmail.NanoReceiptBackend.downloading.get() && System.nanoTime() < deadline) {
            Thread.sleep(20)
        }
        assertNull(runFail(catalog, order, Key1SessionException("BACKGROUND_USE_BLOCKED")).estCarbsG)
        val busySession = scripted(boom = Key1SessionException("BUSY"))
        val busyKey = device(busySession)
        val busy = decideWithOfficialCatalog(order, catalog, key1 = busyKey)
        assertNull(busy.estCarbsG)
        assertTrue(busyKey.busy)
        val timed = scripted(text = "c1", delayMs = 5_000)
        val slow = OnDeviceCatalogKey1(NanoSessions { timed }, foreground = { true }, callTimeoutMs = 40)
        assertNull(decideWithOfficialCatalog(order, catalog, key1 = slow).estCarbsG)
        assertNull(runFail(catalog, order, IllegalStateException("boom")).estCarbsG)
        val empty = scripted(text = "")
        assertNull(decideWithOfficialCatalog(order, catalog, key1 = device(empty)).estCarbsG)
        val malformed = scripted(text = "hello there")
        assertNull(decideWithOfficialCatalog(order, catalog, key1 = device(malformed)).estCarbsG)
        val overflow = scripted(text = "c1", tokens = 9_000)
        val capped = device(overflow)
        assertNull(decideWithOfficialCatalog(order, catalog, key1 = capped).estCarbsG)
        assertEquals(0, overflow.generated.get())
        val cancelled = scripted(boom = CancellationException("stopped"))
        try {
            device(cancelled).choose(GenericLineNormalizer.normalize("Oat Bar", null, 1, null), listOf(MatchCandidate("x", "Oat Bar")))
            throw AssertionError("cancellation should leave the call")
        } catch (error: CancellationException) {
            assertEquals("stopped", error.message)
        }
    }

    @Test fun modelTextIsNeverACarbValue() {
        val catalog = catalog(row("Oat Bar", 12.0))
        val order = order(Item("Oat Bar", 1))
        for (text in listOf("31", "31 g", "carbs 99", "c1 31", "12")) {
            val fake = scripted(text = text)
            val decision = decideWithOfficialCatalog(order, catalog, key1 = device(fake))
            assertNull(text, decision.estCarbsG)
            assertTrue(decision.notes.any { it.contains("invalid=") && !it.contains("invalid=0") })
        }
        assertEquals(Key1Status.INVALID, parseKey1Output("31", setOf("c1")).first)
        assertEquals(Key1Status.INVALID, parseKey1Output("c1 31", setOf("c1")).first)
        val fields = Key1Answer::class.java.declaredFields.map { it.name }
        assertFalse(fields.any { it.contains("carb", ignoreCase = true) || it.equals("grams", ignoreCase = true) })
        val usable = OfficialGrams::class.java.declaredConstructors.filter { ctor ->
            ctor.parameterTypes.none { it.name.contains("DefaultConstructorMarker") }
        }
        assertTrue(usable.toString(), usable.isNotEmpty() && usable.all { Modifier.isPrivate(it.modifiers) })
        val mentions = mainKotlin().filter { it.readText().contains("OfficialGrams") }.map { it.name }
        assertEquals(listOf("OfficialCatalog.kt"), mentions)
        val reader = mainFile("shadow/CatalogMatch.kt").readText()
        assertFalse(reader.contains("key 2 unique, key 1 unavailable"))
    }

    @Test fun promptHasOnlyTheLineAndTheCandidates() {
        val receipt = """
            person@example.test
            555-0100
            Crsp ndl Qty 1 ${'$'}4.00
            Other side Qty 1 ${'$'}1.00
            Total ${'$'}9.99
            Order date 2026-12-02
        """.trimIndent()
        val line = GenericLineNormalizer.normalize("Crsp ndl", "small", 1, 400)
        val prompt = key1Prompt(line, listOf(MatchCandidate("id-1", "Crisp Noodle Bowl", "small")))
        assertTrue(prompt.contains("Crsp ndl"))
        assertTrue(prompt.contains("Crisp Noodle Bowl"))
        assertTrue(prompt.contains("small"))
        assertTrue(prompt.contains("400"))
        assertFalse(prompt.contains("person@example.test"))
        assertFalse(prompt.contains("555-0100"))
        assertFalse(prompt.contains("9.99"))
        assertFalse(prompt.contains("Other side"))
        assertFalse(prompt.contains("2026-12-02"))
        assertFalse(prompt.contains(receipt.lines().first()))
        assertTrue(prompt.contains("Match one receipt line to one listed menu item."))
        assertEquals("key1.1", KEY1_PROMPT_VERSION)
    }

    @Test fun newReaderDoesNotReferenceCloudOrASocket() {
        val names = listOf(
            "shadow/CatalogMatch.kt",
            "shadow/Key1Prompt.kt",
            "shadow/OnDeviceKey1.kt",
            "shadow/ReadQueue.kt",
            "shadow/AppForeground.kt",
            "shadow/StoredRead.kt",
            "shadow/ReceiptLlm.kt",
        )
        val banned = listOf("GeminiCloudBackend", "HttpURLConnection", "java.net.URL", "generativelanguage.googleapis.com")
        for (name in names) {
            val text = mainFile(name).readText()
            for (word in banned) assertFalse("$name $word", text.contains(word))
        }
        val reader = functionBody(mainFile("shadow/ReceiptLlm.kt").readText(), "fun interpretReceipt(")
        assertFalse(reader.contains("ReceiptLlmParser"))
        assertFalse(reader.contains(".cloud"))
    }

    @Test fun shorthandRanksTheInventedItemAndNearMissesStayClosed() {
        val bowl = row("Crisp Noodle Bowl", 22.0)
        val salad = row("Crisp Salad", 9.0)
        val catalog = catalog(bowl, salad)
        val hit = retrieveCandidates("Crsp ndl", catalog.rows.map { io.insulinriver.cairn.test.shadow.candidateOf(it) })
        assertEquals(bowl.matchId(), hit.chosen?.id)
        assertTrue(hit.top.size <= CATALOG_TOP_N)
        assertEquals(22.0, shown(order(Item("Crsp ndl", 1)), catalog, EchoKey2Model()), 0.0)

        val dropped = catalog(row("Crisp", 8.0), row("Salad", 3.0))
        assertEquals("Crisp", nameOf(retrieveCandidates("crsp", dropped.rows.map { io.insulinriver.cairn.test.shadow.candidateOf(it) })))

        val sized = catalog(row("Oat Bar", 11.0, size = "small"), row("Oat Bar", 20.0, size = "large"))
        assertEquals(11.0, shown(order(Item("Sm oat bar", 1)), sized, EchoKey2Model()), 0.0)
        val onlyLarge = catalog(row("Oat Bar", 20.0, size = "large"))
        assertNull(shownOrNull(order(Item("Sm oat bar", 1)), onlyLarge, EchoKey2Model()))

        val drink = catalog(row("Diet Cola", 1.0), row("Cola Water", 30.0))
        assertEquals(1.0, shown(order(Item("Dt cola", 1)), drink, EchoKey2Model()), 0.0)

        assertNull(shownOrNull(order(Item("Noodle", 1)), catalog(row("Noodle Bowl", 20.0), row("Noodle Plate", 21.0)), EchoKey2Model()))
        assertNull(shownOrNull(order(Item("8 Pc Nuggets", 1)), catalog(row("20 Pc Nuggets", 40.0)), EchoKey2Model()))
        assertNull(shownOrNull(order(Item("Double Oat Bar", 1)), catalog(row("Oat Bar", 12.0)), EchoKey2Model()))
        assertNull(shownOrNull(order(Item("ndl", 1)), catalog(row("Noodle Bowl", 20.0), row("Noodle Plate", 21.0)), EchoKey2Model()))
        assertNull(shownOrNull(order(Item("Zqxwv", 1)), catalog(row("Oat Bar", 12.0)), EchoKey2Model()))

        val eight = io.insulinriver.cairn.test.shadow.ParsedReceiptItem("8 Pc. Chicken Nuggets", "8 Pc. Chicken Nuggets", null, 1, null, 0.9)
        val onlyTwenty = mapOf(("bk" to "20 Pc. Chicken Nuggets") to ItemMapRow("example.item", "main"))
        assertEquals("8 Pc. Chicken Nuggets", alignToCatalog("bk", eight, onlyTwenty))
    }

    @Test fun replayModelsOnASyntheticReceipt() {
        val catalog = catalog(row("Crisp Noodle Bowl", 22.0, chain = "other"), row("Crisp Salad", 9.0, chain = "other"))
        val body = "Crsp ndl Qty 1 \$4.00\nSubtotal \$4.00\nTax \$0.00\nTotal \$4.00\n"
        val receipt = Receipt("synth-1", "Example Cafe <orders@example-cafe.test>", "2026-12-02T18:00:00Z", body)
        assertTrue(shouldCreateCard(receipt))
        val parsed = parse(receipt)
        assertEquals("Crsp ndl", parsed.items.single().name)
        assertNull(read(receipt, catalog, UnavailableModel()).engine?.estCarbsG)
        assertNull(read(receipt, catalog, NoneModel()).engine?.estCarbsG)
        assertNull(read(receipt, catalog, AdversarialModel()).engine?.estCarbsG)
        val ceiling = read(receipt, catalog, EchoKey2Model())
        assertEquals(22.0, ceiling.engine?.estCarbsG!!, 0.0)
        assertEquals(22, ShowGrams.preDoseTotal(ceiling.lines, mainClaim(ceiling.lines)))
        val key = key1CassetteKey("Crsp ndl", catalog.rows.map { it.matchId() })
        assertNull(read(receipt, catalog, CassetteModel(mapOf(key to "none"))).engine?.estCarbsG)
        assertNull(read(receipt, catalog, CassetteModel(emptyMap())).engine?.estCarbsG)
        val bad = "Crsp ndl Qty 1 \$4.00\nSubtotal \$4.00\nTax \$0.00\nTotal \$9.00\n"
        assertNull(read(receipt.copy(body = bad), catalog, EchoKey2Model()).engine?.estCarbsG)
        val combo = "Crsp ndl Qty 1 \$4.00\nMystery Soup Qty 1 \$3.00\nSubtotal \$7.00\nTax \$0.00\nTotal \$7.00\n"
        val mixed = read(receipt.copy(body = combo), catalog, EchoKey2Model())
        assertNull(mixed.engine?.estCarbsG)
        assertNull(ShowGrams.preDoseTotal(mixed.lines, mainClaim(mixed.lines)))
    }

    @Test fun committedCassetteIsSyntheticAndAMissingKeyIsUnavailable() {
        val file = repoFile("android/app/src/test/resources/m4/synthetic-cassette.txt")
        val text = file.readText()
        val banned = listOf("chocfrsty", "Mpbcnchkcrs", "seaspot", "Spcy", "carb", " g")
        for (word in banned) assertFalse(text.contains(word))
        assertFalse(Regex("""\d+\s*g""").containsMatchIn(text))
        val script = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
            .associate { line -> val parts = line.split(" ", limit = 2); parts[0] to parts[1] }
        val words = "crsp ndl"
        val ids = listOf(
            "example|US|Crisp Noodle Bowl|Crisp Noodle Bowl|",
            "example|US|Crisp Salad|Crisp Salad|",
        )
        val key = key1CassetteKey(words, ids)
        assertEquals("none", script[key])
        val model = CassetteModel(script)
        val line = GenericLineNormalizer.normalize("crsp ndl", null, 1, null)
        val candidates = ids.map { MatchCandidate(it, it.substringAfterLast("|").ifBlank { "Item" }) }
        assertEquals(Key1Status.NONE, model.choose(line, candidates).status)
        val missing = GenericLineNormalizer.normalize("other words", null, 1, null)
        assertEquals(Key1Status.UNAVAILABLE, model.choose(missing, candidates).status)
    }

    @Test fun legacyChainDoesNotCallTheModel() {
        var calls = 0
        val key1 = CatalogKey1 { _, _ ->
            calls += 1
            Key1Answer(Key1Status.NONE, null)
        }
        val nutrition = mapOf(
            "mcd.mcdouble" to OfficialFood("mcd.mcdouble", 32.0, "Example", "mcd", "https://example.test/mcd", "2026-12-02"),
        )
        val items = mapOf(("mcdonalds" to "McDouble") to ItemMapRow("mcd.mcdouble", "main"))
        val catalog = catalog(row("Crisp Noodle Bowl", 22.0, chain = "other"))
        val meal = order(Item("McDouble", 1)).copy(chain = "mcdonalds")
        val withCatalog = engineDecide(meal, nutrition, items, emptyMap(), catalog = catalog, key1 = key1)
        val without = engineDecide(meal, nutrition, items, emptyMap())
        assertEquals(0, calls)
        assertEquals(without.estCarbsG, withCatalog.estCarbsG)
        assertEquals(32.0, withCatalog.estCarbsG!!, 0.0)
        val bundled = loadBundledCatalog()
        assertNotNull(bundled)
        assertEquals(33, bundled!!.rowsFor("mcdonalds", "US").size)
        assertEquals(45.0, bundled.rows.single { it.chainId == "mcdonalds" && it.officialName == "Big Mac" }.carbsG, 0.0)
        assertTrue(bundled.rowsFor("starbucks", "US").isEmpty())
    }

    @Test fun versionIs63() {
        val gradle = repoFile("android/app/build.gradle.kts").readText()
        assertTrue(gradle.contains("versionCode = 70"))
        assertTrue(gradle.contains("versionName = \"0.7.0-shadow\""))
    }

    @Test fun promptNamesNoChainAndNoShippedItem() {
        val catalog = loadBundledCatalog()
        assertNotNull(catalog)
        val chains = listOf(
            "mcdonald", "wendy", "chick", "burger", "sonic", "starbucks", "taco",
            "McDonald", "Wendy", "Chick-fil", "Burger King", "Starbucks",
        )
        for (word in chains) assertFalse(word, KEY1_PROMPT_TEXT.contains(word, ignoreCase = true))
        val banned = listOf("chocfrsty", "Mpbcnchkcrs", "seaspot", "Spcy")
        for (word in banned) assertFalse(KEY1_PROMPT_TEXT.contains(word))
        val names = catalog!!.rows.map { it.officialName }.filter { it.length >= 8 }.distinct()
        val hits = names.filter { KEY1_PROMPT_TEXT.contains(it) }
        assertTrue(hits.take(5).toString(), hits.isEmpty())
        assertTrue(productionCatalogKey1() is OnDeviceCatalogKey1)
    }

    private fun runFail(catalog: OfficialCatalog, meal: Order, error: Throwable) =
        decideWithOfficialCatalog(meal, catalog, key1 = device(scripted(boom = error)))

    private fun device(session: ScriptedSession, foreground: Boolean = true) =
        OnDeviceCatalogKey1(NanoSessions { session }, foreground = { foreground }, callTimeoutMs = session.timeoutMs)

    private fun scripted(
        status: Int = FeatureStatus.AVAILABLE,
        text: String? = "c1",
        tokens: Int? = 12,
        delayMs: Long = 0,
        boom: Throwable? = null,
    ) = ScriptedSession(status, text, tokens, delayMs, boom)

    private fun read(receipt: Receipt, catalog: OfficialCatalog, key1: CatalogKey1) =
        interpretReceipt(receipt, emptyMap(), emptyMap(), emptyMap(), catalog = catalog, key1 = key1)

    private fun shown(meal: Order, catalog: OfficialCatalog, key1: CatalogKey1): Double =
        decideWithOfficialCatalog(meal, catalog, key1 = key1).estCarbsG!!

    private fun shownOrNull(meal: Order, catalog: OfficialCatalog, key1: CatalogKey1): Double? =
        decideWithOfficialCatalog(meal, catalog, key1 = key1).estCarbsG

    private fun agreeTop() = CatalogKey1 { _, candidates ->
        Key1Answer(Key1Status.CANDIDATE, candidates.firstOrNull()?.id)
    }

    private fun nameOf(hit: io.insulinriver.cairn.test.shadow.RetrieveHit): String? = hit.chosen?.name

    private fun catalog(vararg rows: CatalogRow) = OfficialCatalog("test", "test", emptyList(), rows.toList())

    private fun row(
        name: String,
        carbs: Double,
        size: String = "",
        chain: String = "example",
    ) = CatalogRow(
        catalogVersion = "test",
        chainId = chain,
        country = "US",
        itemId = name,
        officialName = name,
        size = size,
        variant = "",
        carbsG = carbs,
        fiberG = null,
        caloriesKcal = carbs * 4,
        proteinG = 0.0,
        fatG = 0.0,
        servingNote = "",
        sourceType = "api",
        sourceUrl = "https://example.official/nutrition?id=$name",
        retrievedAt = "2026-12-02",
        rawSha256 = "a".repeat(64),
        rawFile = "example.json",
        nameRawSha256 = "",
        nameRawFile = "",
        extractorVersion = "test",
        calorieCheck = "ok",
        evidenceLine = "",
    )

    private fun order(vararg items: Item) = Order(
        messageId = "example",
        chain = "example",
        store = "Example",
        localTime = ZonedDateTime.of(2026, 12, 2, 12, 0, 0, 0, ZoneOffset.UTC),
        timeSource = "example",
        orderNumber = "1",
        items = items.toList(),
    )

    private fun mainFile(rel: String): File = repoFile("android/app/src/main/java/io/insulinriver/cairn/test/$rel")

    private fun mainKotlin(): List<File> {
        val root = repoRoot().resolve("android/app/src/main/java")
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    private fun functionBody(text: String, header: String): String {
        val start = text.indexOf(header)
        val next = text.indexOf("\nfun ", start + header.length)
        return if (next < 0) text.substring(start) else text.substring(start, next)
    }

    private fun repoFile(rel: String): File {
        val root = repoRoot()
        val candidates = listOf(File(rel), root.resolve(rel), root.resolve("android").resolve(rel.removePrefix("android/")))
        return candidates.firstOrNull { it.isFile } ?: error("missing $rel from ${File(".").absolutePath}")
    }

    private fun repoRoot(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null && !File(dir, "android/app/build.gradle.kts").isFile) dir = dir.parentFile
        return dir ?: error("repo root not found")
    }

    private class ScriptedSession(
        private val status: Int,
        private val text: String?,
        private val tokens: Int?,
        private val delayMs: Long,
        private val boom: Throwable?,
    ) : NanoSession {
        val generated = AtomicInteger()
        val timeoutMs: Long = if (delayMs > 0) 40 else 15_000
        override suspend fun checkStatus(): Int = status
        override suspend fun generateContent(prompt: String): String? = generateMatch(prompt)
        override suspend fun generateMatch(prompt: String): String? {
            generated.incrementAndGet()
            if (delayMs > 0) delay(delayMs)
            if (boom != null) throw boom
            return text
        }
        override suspend fun countTokens(prompt: String): Int? = tokens
        override suspend fun download(onStep: (DownloadStatus) -> Unit) = Unit
        override fun close() = Unit
    }
}
