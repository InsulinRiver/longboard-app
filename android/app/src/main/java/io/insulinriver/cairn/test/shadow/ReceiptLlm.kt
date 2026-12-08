package io.insulinriver.cairn.test.shadow

import org.json.JSONObject
import java.time.Instant
import java.time.ZonedDateTime
import java.util.ArrayDeque
import java.util.Locale

data class ParsedReceiptItem(
    val rawText: String,
    val normalizedName: String,
    val size: String?,
    val quantity: Int,
    val priceCents: Int?,
    val confidence: Double,
)

data class LlmReceipt(
    val isReceipt: Boolean,
    val merchant: String,
    val items: List<ParsedReceiptItem>,
    val totalCents: Int?,
    val overallConfidence: Double,
    val path: String,
    val latencyMs: Long,
)

fun interface ReceiptLlmBackend {
    fun parse(rawText: String): LlmReceipt
}

/** Last parse paths only. No receipt text, addresses, or keys. */
object ReceiptParseLog {
    private val rows = ArrayDeque<String>()

    fun record(result: LlmReceipt) {
        val line = "path=${result.path} confidence=${"%.2f".format(Locale.US, result.overallConfidence)} latencyMs=${result.latencyMs} items=${result.items.size}"
        synchronized(rows) {
            rows.addLast(line)
            while (rows.size > 12) rows.removeFirst()
        }
    }

    fun text(): String = synchronized(rows) {
        if (rows.isEmpty()) "No parse log yet." else rows.joinToString("\n")
    }

    fun clear() {
        synchronized(rows) { rows.clear() }
    }
}

object ReceiptLlmParser {
    private const val MIN_CONFIDENCE = 0.70

    var primary: ReceiptLlmBackend = UnavailableBackend("nano")
    var cloud: ReceiptLlmBackend = CloudUnconfiguredBackend

    fun resetDefaults() {
        primary = UnavailableBackend("nano")
        cloud = CloudUnconfiguredBackend
    }

    fun parse(rawText: String): LlmReceipt {
        val started = System.nanoTime()
        val nano = try {
            primary.parse(rawText)
        } catch (_: Exception) {
            emptyReceipt("nano")
        }
        if (accepted(nano)) return finish(nano, "nano", started)
        val cloudResult = try {
            cloud.parse(rawText)
        } catch (_: Exception) {
            emptyReceipt("cloud")
        }
        val path = when {
            cloudResult.path == "cloud_unconfigured" -> "cloud_unconfigured"
            accepted(cloudResult) -> "cloud"
            else -> "nano_failed_cloud_failed"
        }
        return finish(cloudResult, path, started)
    }

    private fun accepted(result: LlmReceipt): Boolean =
        result.isReceipt && result.overallConfidence >= MIN_CONFIDENCE && result.items.isNotEmpty()

    private fun finish(result: LlmReceipt, path: String, started: Long): LlmReceipt {
        val done = result.copy(path = path, latencyMs = ((System.nanoTime() - started) / 1_000_000L).coerceAtLeast(result.latencyMs))
        ReceiptParseLog.record(done)
        if (done.path == "cloud_unconfigured") io.insulinriver.cairn.test.gmail.DiagLog.record("cloud unconfigured")
        return done
    }
}

class UnavailableBackend(private val path: String) : ReceiptLlmBackend {
    override fun parse(rawText: String): LlmReceipt = emptyReceipt(path)
}

object CloudUnconfiguredBackend : ReceiptLlmBackend {
    override fun parse(rawText: String): LlmReceipt = emptyReceipt("cloud_unconfigured")
}

fun emptyReceipt(path: String) = LlmReceipt(
    isReceipt = false,
    merchant = "",
    items = emptyList(),
    totalCents = null,
    overallConfidence = 0.0,
    path = path,
    latencyMs = 0,
)

/** Shared prompt. The key never belongs in this text. */
fun receiptPrompt(rawText: String): String {
    val body = rawText.take(6000)
    return """
        Read this receipt text and return one JSON object only.
        Keys: isReceipt (boolean), merchant (string), items (array), totalCents (integer or null), overallConfidence (number from 0 to 1).
        Each item has rawText, normalizedName, size (string or null), quantity (integer), priceCents (integer or null), confidence (number).
        Keep the item words that are printed. Example: "1 Lg Coffee" stays normalizedName "Large Coffee", size "Large", quantity 1.
        Do not invent prices or carb grams.
        Receipt text:
        $body
    """.trimIndent()
}

fun parseModelJson(text: String): LlmReceipt? {
    val start = text.indexOf('{')
    val end = text.lastIndexOf('}')
    if (start < 0 || end <= start) return null
    return try {
        val obj = JSONObject(text.substring(start, end + 1))
        val items = obj.optJSONArray("items")
        val parsed = ArrayList<ParsedReceiptItem>()
        if (items != null) {
            for (i in 0 until items.length()) {
                val row = items.optJSONObject(i) ?: continue
                val raw = row.optString("rawText", "")
                val name = row.optString("normalizedName", raw).ifBlank { raw }
                if (name.isBlank()) continue
                parsed += ParsedReceiptItem(
                    rawText = raw.ifBlank { name },
                    normalizedName = name,
                    size = cleanModelSize(row),
                    quantity = row.optInt("quantity", 1).coerceAtLeast(1),
                    priceCents = if (row.has("priceCents") && !row.isNull("priceCents")) row.optInt("priceCents") else null,
                    confidence = row.optDouble("confidence", 0.0).coerceIn(0.0, 1.0),
                )
            }
        }
        LlmReceipt(
            isReceipt = obj.optBoolean("isReceipt", parsed.isNotEmpty()),
            merchant = obj.optString("merchant", ""),
            items = parsed,
            totalCents = if (obj.has("totalCents") && !obj.isNull("totalCents")) obj.optInt("totalCents") else null,
            overallConfidence = obj.optDouble("overallConfidence", 0.0).coerceIn(0.0, 1.0),
            path = "model",
            latencyMs = 0,
        )
    } catch (_: Exception) {
        null
    }
}

/**
 * Line reader used by tests and as the cloud stand-in when a model response is not available.
 * It reads the raw text. It does not drop the message through a chain regex first.
 */
class DeterministicReceiptBackend : ReceiptLlmBackend {
    override fun parse(rawText: String): LlmReceipt = readReceiptLines(rawText)
}

fun readReceiptLines(rawText: String): LlmReceipt {
    val lines = rawText.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
    var merchant = ""
    val items = ArrayList<ParsedReceiptItem>()
    var total: Int? = null
    for (line in lines) {
        val low = line.lowercase(Locale.US)
        if (low.startsWith("from:")) {
            merchant = line.substringAfter(":").substringBefore("<").trim().trim('"')
            continue
        }
        if (low.startsWith("subject:") || low.startsWith("printed:") || low.startsWith("order #") ||
            low.startsWith("order number") || low == "subtotal" || low.startsWith("subtotal ") ||
            low.startsWith("tax") || low.startsWith("total") || low.startsWith("discount") ||
            low.startsWith("location") || low.all { it == '-' || it == '*' }
        ) {
            val cents = moneyCents(line).lastOrNull()
            if (low.startsWith("subtotal") || low.startsWith("total")) total = cents ?: total
            continue
        }
        if (items.isNotEmpty() && (low.startsWith("no ") || low.startsWith("add ") || low == "plain" || low.startsWith("plain "))) {
            continue
        }
        val item = itemLine(line)
        if (item != null) {
            items += item
            continue
        }
        if (merchant.isBlank() && line.length <= 40 && !line.any { it.isDigit() }) merchant = line
    }
    val confidence = if (items.isEmpty()) 0.2 else 0.93
    return LlmReceipt(
        isReceipt = items.isNotEmpty(),
        merchant = merchant,
        items = items,
        totalCents = total,
        overallConfidence = confidence,
        path = "deterministic",
        latencyMs = 0,
    )
}

private fun itemLine(line: String): ParsedReceiptItem? {
    val match = Regex("""^(\d+)\s+(.+)$""").matchEntire(line) ?: return null
    val qty = match.groupValues[1].toIntOrNull() ?: return null
    val rest = match.groupValues[2]
    val prices = moneyCents(rest)
    val nameRaw = rest.replace(Regex("""\(?\$?\d+\.\d{2}\)?"""), " ").replace(Regex("\\s+"), " ").trim()
    if (nameRaw.isBlank()) return null
    val (name, size) = normalizeItemName(nameRaw)
    return ParsedReceiptItem(line, name, size, qty, prices.lastOrNull(), 0.9)
}

fun moneyCents(text: String): List<Int> {
    val out = ArrayList<Int>()
    Regex("""\$?\(?(\d+)\.(\d{2})\)?""").findAll(text).forEach { match ->
        val dollars = match.groupValues[1].toIntOrNull() ?: return@forEach
        val cents = match.groupValues[2].toIntOrNull() ?: return@forEach
        out += dollars * 100 + cents
    }
    return out
}

fun normalizeItemName(raw: String): Pair<String, String?> {
    val sizes = mapOf(
        "sm" to "Small",
        "small" to "Small",
        "md" to "Medium",
        "med" to "Medium",
        "medium" to "Medium",
        "lg" to "Large",
        "large" to "Large",
        "jr" to "Jr.",
        "junior" to "Jr.",
    )
    var size: String? = null
    val words = raw.split(Regex("\\s+")).filter { it.isNotBlank() }.map { token ->
        val key = token.lowercase(Locale.US).trim('.')
        val named = sizes[key]
        if (named != null && size == null) {
            size = named
            named
        } else {
            token.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString() }
        }
    }
    return words.joinToString(" ") to size
}

fun normalizedItemQuery(size: String?, normalizedName: String): String {
    val name = collapseRepeatedWords(stripNullWords(normalizedName))
    val given = size?.trim().orEmpty()
    if (given.isEmpty() || given.equals("null", ignoreCase = true) || hasWord(name, given) || startsWithSizeWord(name)) return name
    return collapseRepeatedWords("$given $name")
}

fun cleanModelSize(row: org.json.JSONObject): String? {
    if (!row.has("size") || row.isNull("size")) return null
    val raw = row.optString("size", "").trim()
    if (raw.isEmpty() || raw.equals("null", ignoreCase = true)) return null
    return raw
}

private fun stripNullWords(text: String): String =
    wordsOf(text).filter { !it.equals("null", ignoreCase = true) }.joinToString(" ")

private val SIZE_WORD = setOf(
    "small", "sm", "medium", "med", "md", "regular", "reg",
    "large", "lg", "xlarge", "xl", "jr", "junior",
)

private fun wordStem(token: String): String =
    token.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")

private fun wordsOf(text: String): List<String> =
    text.split(Regex("\\s+")).filter { it.isNotBlank() }

private fun hasWord(text: String, word: String): Boolean {
    val stem = wordStem(word)
    if (stem.isEmpty()) return false
    return wordsOf(text).any { wordStem(it) == stem }
}

private fun startsWithSizeWord(text: String): Boolean {
    val first = wordsOf(text).firstOrNull() ?: return false
    return wordStem(first) in SIZE_WORD
}

private fun collapseRepeatedWords(text: String): String {
    val out = ArrayList<String>()
    for (word in wordsOf(text)) {
        val prev = out.lastOrNull()
        if (prev != null && wordStem(prev) == wordStem(word) && wordStem(word).isNotEmpty()) continue
        out += word
    }
    return out.joinToString(" ")
}

fun alignToCatalog(chain: String, item: ParsedReceiptItem, itemMap: Map<Pair<String, String>, ItemMapRow>): String {
    val query = normalizedItemQuery(item.size, item.normalizedName)
    val names = itemMap.keys.filter { it.first == chain }.map { it.second }
    val hit = retrieveCandidates(query, names.map { MatchCandidate(id = it, name = it) })
    return hit.chosen?.name ?: query
}

fun carbMatchLabel(
    chain: String,
    name: String,
    nutrition: Map<String, OfficialFood>,
    itemMap: Map<Pair<String, String>, ItemMapRow>,
    catalog: OfficialCatalog? = loadBundledCatalog(),
): String {
    val official = catalog?.rowsFor(chain, "US").orEmpty()
    if (official.isNotEmpty()) {
        val hit = retrieveCandidates(name, official.map { candidateOf(it) })
        val row = official.firstOrNull { it.matchId() == hit.chosen?.id } ?: return "unknown / Count yourself"
        return "${trimCarb(row.carbsG)} g"
    }
    val row = itemMap[chain to name] ?: return "unknown / Count yourself"
    val food = nutrition[row.nutritionKey] ?: return "unknown / Count yourself"
    return "${trimCarb(food.carbsG)} g"
}

private fun trimCarb(value: Double): String {
    val asLong = value.toLong()
    return if (value == asLong.toDouble()) asLong.toString() else value.toString()
}

/**
 * Card reader. Line extraction is the rules reader. Key 1 is selected by the caller.
 * The whole-receipt model and [ReceiptLlmParser.cloud] are not on this path.
 * A harness passes [key1] (for example a recorded or echoing stand-in). The default
 * fails closed: Key 1 unavailable shows no number on an official-catalog chain.
 */
fun interpretReceipt(
    receipt: Receipt,
    nutrition: Map<String, OfficialFood>,
    itemMap: Map<Pair<String, String>, ItemMapRow>,
    modMap: Map<Pair<String, String>, ModifierMapRow>,
    lookup: OfficialLookup? = null,
    catalog: OfficialCatalog? = null,
    key1: CatalogKey1 = UnavailableKey1,
): Assessed {
    val active = catalog ?: loadBundledCatalog()
    val rules = assess(receipt, nutrition, itemMap, modMap, lookup, active, key1)
    if (rules.lines.isEmpty()) io.insulinriver.cairn.test.gmail.DiagLog.record("fallback_rules items=0")
    return rules
}

fun assessedFromLlm(
    receipt: Receipt,
    llm: LlmReceipt,
    nutrition: Map<String, OfficialFood>,
    itemMap: Map<Pair<String, String>, ItemMapRow>,
    modMap: Map<Pair<String, String>, ModifierMapRow>,
    catalog: OfficialCatalog? = null,
): Assessed? {
    if (!llm.isReceipt || llm.overallConfidence < 0.70 || llm.items.isEmpty()) return null
    if (llm.path != "nano" && llm.path != "cloud") return null
    val chain = chainOf(receipt.from) ?: "other"
    val items = llm.items.map { item ->
        val query = normalizedItemQuery(item.size, item.normalizedName)
        Item(
            name = if (catalog == null) alignToCatalog(chain, item, itemMap) else query,
            qty = item.quantity.coerceAtLeast(1),
            priceCents = item.priceCents,
        )
    }
    val whenAt = runCatching { Instant.parse(receipt.dateUtc).atZone(RECEIPT_ZONE) }
        .getOrElse { ZonedDateTime.now(RECEIPT_ZONE) }
    val order = Order(
        messageId = receipt.messageId,
        chain = chain,
        store = llm.merchant.ifBlank { senderDisplay(receipt.from).ifBlank { "Unknown merchant" } },
        localTime = whenAt,
        timeSource = "email_sent_time",
        orderNumber = null,
        items = items,
        totalCents = llm.totalCents,
    )
    val engine = try {
        engineDecide(order, nutrition, itemMap, modMap, catalog = catalog, key1 = UnavailableKey1)
    } catch (_: Exception) {
        return null
    }
    return Assessed(
        outcome = engine.decision,
        shownAs = engine.decision,
        rule = engine.rule,
        reason = engine.reason,
        question = null,
        engine = engine,
        order = order,
        lines = engine.lines,
        choices = listOf(MealChoice("yes", "Yes"), MealChoice("no", "No")),
    )
}
