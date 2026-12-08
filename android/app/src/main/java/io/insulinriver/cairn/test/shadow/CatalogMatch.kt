package io.insulinriver.cairn.test.shadow

import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Plain-code match against the official catalog.
 *
 * [CATALOG_TOP_N] is the candidate list the on-device reader may see.
 * [CATALOG_SCORE_MARGIN] is how far the best score must lead the second.
 * [CATALOG_MIN_SCORE] is the floor when every query word is an exact word or a long prefix.
 * [CATALOG_ABBREV_MIN_SCORE] is a lower floor used only when every query word is covered
 * by a generic abbreviation (letters dropped, word start kept). Key 1 still has to agree,
 * and the margin, the unique-best rule, and the size or count conflict rule are unchanged.
 * [CATALOG_STRONG_SCORE] applies when a query word is not covered.
 * A different size or a different count is a conflict, not a near match.
 * Two candidates inside the margin fail closed.
 * A shown number requires Key 2's unique best and Key 1 naming that same id.
 */
const val CATALOG_TOP_N = 8
const val CATALOG_SCORE_MARGIN = 0.08
const val CATALOG_MIN_SCORE = 0.50
const val CATALOG_STRONG_SCORE = 0.72

/**
 * Abbreviation matches may sit under [CATALOG_MIN_SCORE]. The margin and the unique-best
 * rule still apply, and Key 1 has to name the same id before a number is shown.
 */
const val CATALOG_ABBREV_MIN_SCORE = 0.62

enum class LineDisposition {
    FOOD,
    DRINK,
    MODIFIER,
    CONTAINER,
    COMBO,
    FEE,
    TAX,
    DISCOUNT,
    HEADER,
    NOISE,
    UNKNOWN,
}

data class NormalizedLine(
    val raw: String,
    val words: String,
    val size: String?,
    val pieceCount: Int?,
    val productCount: String?,
    val ounce: String?,
    val qty: Int?,
    val priceCents: Int?,
    val disposition: LineDisposition,
    val reason: String,
)

fun interface LineNormalizer {
    fun normalize(raw: String, size: String?, qty: Int?, priceCents: Int?): NormalizedLine
}

/** Later screen. No copy and no question flow in this run. */
fun interface LineQuestion {
    fun ask(rawLine: String, priceCents: Int?): String?
}

object NoLineQuestion : LineQuestion {
    override fun ask(rawLine: String, priceCents: Int?): String? = null
}

enum class Key1Status { UNAVAILABLE, NONE, CANDIDATE, INVALID }

/** The model may name one shown id, or none. It has no carb field. */
data class Key1Answer(
    val status: Key1Status,
    val itemId: String?,
    val modelVersion: String? = null,
)

fun interface CatalogKey1 {
    fun choose(line: NormalizedLine, candidates: List<MatchCandidate>): Key1Answer
}

object UnavailableKey1 : CatalogKey1 {
    override fun choose(line: NormalizedLine, candidates: List<MatchCandidate>): Key1Answer =
        Key1Answer(Key1Status.UNAVAILABLE, null)
}

data class MatchCandidate(
    val id: String,
    val name: String,
    val size: String? = null,
    val pieceCount: Int? = null,
    val productCount: String? = null,
    val ounce: String? = null,
)

data class ScoredCandidate(val candidate: MatchCandidate, val score: Double, val abbreviated: Boolean = false)

/** Counts only. No receipt text. One summary is logged per receipt. */
class Key1Tally {
    var agree: Int = 0
    var none: Int = 0
    var other: Int = 0
    var unavailable: Int = 0
    var invalid: Int = 0
    var modelVersion: String? = null

    fun add(resolution: LineResolution) {
        if (!resolution.reachedKey1) return
        if (modelVersion == null) modelVersion = resolution.key1.modelVersion
        when (resolution.key1.status) {
            Key1Status.UNAVAILABLE -> unavailable += 1
            Key1Status.NONE -> none += 1
            Key1Status.INVALID -> invalid += 1
            Key1Status.CANDIDATE -> if (resolution.shown) agree += 1 else other += 1
        }
    }

    fun summary(): String =
        "key1_tally agree=$agree none=$none other=$other unavailable=$unavailable invalid=$invalid"

    fun reached(): Boolean = agree + none + other + unavailable + invalid > 0
}

data class RetrieveHit(
    val chosen: MatchCandidate?,
    val top: List<ScoredCandidate>,
    val reason: String,
)

object GenericLineNormalizer : LineNormalizer {
    override fun normalize(raw: String, size: String?, qty: Int?, priceCents: Int?): NormalizedLine {
        val words = cleanup(raw)
        val givenSize = size?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        val parsedSize = canonicalSize(givenSize) ?: sizeToken(words)
        val piece = pieceCount(words)
        val product = productCount(words)
        val ounce = ounceToken(words)
        val (disposition, reason) = classify(words)
        return NormalizedLine(raw, words, parsedSize, piece, product, ounce, qty, priceCents, disposition, reason)
    }
}

private val SIZE_WORDS = mapOf(
    "small" to "small", "sm" to "small",
    "medium" to "medium", "med" to "medium", "md" to "medium",
    "regular" to "regular", "reg" to "regular",
    "large" to "large", "lg" to "large",
    "junior" to "jr", "jr" to "jr",
)

private val PRODUCT_WORDS = mapOf(
    "single" to "single",
    "double" to "double",
    "triple" to "triple",
    "quad" to "quad",
)

private val VESSEL = setOf("drink", "cup", "lid", "bag", "tray", "container", "box", "straw", "napkin", "utensil", "utensils", "carrier")
private val DRINK = setOf("drink", "soda", "coffee", "tea", "latte", "shake", "water", "juice", "frappe", "cola", "milk", "lemonade")
private val STOP = setOf("with", "and", "the", "of", "or", "a")
private val PIECE = Regex("""\b(\d+)\s*-?\s*(?:pc|pcs|piece|pieces|ct|count)\b""", RegexOption.IGNORE_CASE)
private val OUNCE = Regex("""\b(\d+)\s*(?:fl\.?\s*)?oz\b""", RegexOption.IGNORE_CASE)

private fun cleanup(raw: String): String =
        raw.replace("\u00AE", " ")
        .replace("\u2122", " ")
        .replace("\u00A9", " ")
        .replace(Regex("[^\\p{L}\\p{N}\\s.'-]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

private fun tokens(text: String): List<String> =
    text.lowercase(Locale.US).split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }

private fun canonicalSize(word: String?): String? {
    val key = word?.lowercase(Locale.US)?.trim('.') ?: return null
    return SIZE_WORDS[key]
}

private fun sizeToken(text: String): String? =
    tokens(text).firstNotNullOfOrNull { SIZE_WORDS[it] }

private fun pieceCount(text: String): Int? =
    PIECE.find(text)?.groupValues?.get(1)?.toIntOrNull()

private fun productCount(text: String): String? =
    tokens(text).firstNotNullOfOrNull { PRODUCT_WORDS[it] }

private fun ounceToken(text: String): String? =
    OUNCE.find(text)?.groupValues?.get(1)

private fun classify(words: String): Pair<LineDisposition, String> {
    val low = words.lowercase(Locale.US)
    val toks = tokens(low)
    if (toks.isEmpty()) return LineDisposition.NOISE to "empty line"
    if (toks.size == 1 && toks[0] in setOf("tax")) return LineDisposition.TAX to "tax line"
    if (toks.any { it in setOf("tip", "fee", "delivery") } && toks.size <= 4) return LineDisposition.FEE to "fee line"
    if (low.startsWith("free ") || toks.any { it in setOf("discount", "coupon", "promo") }) {
        return LineDisposition.DISCOUNT to "deal or discount line"
    }
    if (toks.all { it in setOf("subtotal", "total", "your", "order", "receipt", "qty", "quantity", "item", "items", "amount") }) {
        return LineDisposition.HEADER to "header line"
    }
    if (childVerb(low) == ChildVerb.REMOVE) {
        return LineDisposition.MODIFIER to "removal line"
    }
    val content = toks.filter { it !in SIZE_WORDS }
    if (content.isNotEmpty() && content.all { it in VESSEL }) return LineDisposition.CONTAINER to "container line"
    if (toks.any { it in DRINK }) return LineDisposition.DRINK to "drink line"
    return LineDisposition.FOOD to "food line"
}

fun contentTokens(text: String): List<String> {
    val piece = pieceCount(text)
    val ounce = ounceToken(text)
    return tokens(text).filter { token ->
        token !in SIZE_WORDS && token !in PRODUCT_WORDS && token !in STOP &&
            token !in setOf("pc", "pcs", "piece", "pieces", "ct", "count", "oz", "fl") &&
            token != piece?.toString() && token != ounce
    }
}

fun sizesOrCountsConflict(query: String, candidate: MatchCandidate): Boolean {
    val qSize = sizeToken(query)
    val stored = candidate.size?.takeIf { it.isNotBlank() && !it.endsWith("oz") }
    val cSize = stored?.let { canonicalSize(it) } ?: sizeToken(candidate.name)
    if (qSize != cSize && (qSize != null || cSize != null)) return true
    val qPiece = pieceCount(query)
    val cPiece = candidate.pieceCount ?: pieceCount(candidate.name)
    if (qPiece != cPiece && (qPiece != null || cPiece != null)) return true
    val qProduct = productCount(query)
    val cProduct = candidate.productCount ?: productCount(candidate.name)
    if (qProduct != cProduct && (qProduct != null || cProduct != null)) return true
    val qOz = ounceToken(query)
    val cOz = candidate.ounce ?: ounceToken(candidate.name)
    if (qOz != cOz && (qOz != null || cOz != null)) return true
    return false
}

fun nameScore(query: String, candidateName: String): Double = scoreNames(query, candidateName).first

/**
 * General food-word expansions. Catalog names stay as printed.
 * Size words in the table are the same words [SIZE_WORDS] already knows.
 */
fun parseAbbrevTokens(csv: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    for (line in csv.split('\n')) {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("token")) continue
        val parts = trimmed.split(',')
        if (parts.size < 2) continue
        val token = parts[0].trim().lowercase(Locale.US)
        val expansion = parts[1].trim().lowercase(Locale.US)
        if (token.isNotEmpty() && expansion.isNotEmpty()) out[token] = expansion
    }
    return out
}

private var installedAbbrev: Map<String, String>? = null
private var fileAbbrev: Map<String, String>? = null

fun installAbbrevCsv(csv: String) {
    installedAbbrev = parseAbbrevTokens(csv)
}

fun abbrevMap(): Map<String, String> {
    installedAbbrev?.let { return it }
    fileAbbrev?.let { return it }
    val text = readAbbrevFile() ?: return emptyMap()
    return parseAbbrevTokens(text).also { fileAbbrev = it }
}

private fun readAbbrevFile(): String? {
    val candidates = listOf(
        java.io.File("src/main/assets/nutrition/abbrev_tokens.csv"),
        java.io.File("android/app/src/main/assets/nutrition/abbrev_tokens.csv"),
    )
    return candidates.firstOrNull { it.isFile }?.readText()
}

/** Query tokens only. A catalog name is never rewritten. */
fun expandedQuery(query: String): String {
    val map = abbrevMap()
    if (map.isEmpty()) return query
    val parts = tokens(cleanup(query)).map { token -> map[token] ?: token }
    return parts.joinToString(" ")
}

/** Score, and whether the winning alignment used an abbreviation rather than exact words. */
fun scoreNames(query: String, candidateName: String): Pair<Double, Boolean> {
    val left = contentTokens(expandedQuery(query))
    val right = contentTokens(candidateName)
    if (left.isEmpty() || right.isEmpty()) return 0.0 to false
    val aligned = alignedTokenScore(left, right)
    val smashed = if (left.size == 1 && left[0].length >= 6 && right.size >= 2) {
        smashScore(left[0], right)
    } else {
        0.0
    }
    return if (smashed > aligned) smashed to true else aligned to abbreviated(left, right)
}

private fun alignedTokenScore(left: List<String>, right: List<String>): Double {
    val used = BooleanArray(right.size)
    var sum = 0.0
    for (token in left) {
        var bestAt = -1
        var best = 0.0
        for (index in right.indices) {
            if (used[index]) continue
            val score = abbrevTokenScore(token, right[index])
            if (score > best) {
                best = score
                bestAt = index
            }
        }
        if (bestAt >= 0 && best > 0.0) {
            used[bestAt] = true
            sum += best
        }
    }
    if (used.none { it }) return 0.0
    val extra = right.size - used.count { it }
    return sum / left.size - extra * 0.04
}

private fun abbreviated(left: List<String>, right: List<String>): Boolean {
    if (left.isEmpty()) return false
    return left.any { token ->
        val best = right.maxOfOrNull { abbrevTokenScore(token, it) } ?: 0.0
        best in 0.75..0.93
    }
}

/**
 * Generic abbreviation of one word. Keeps the first letter, allows dropped vowels,
 * and allows a truncated consonant run. No item table.
 */
fun abbrevTokenScore(query: String, word: String): Double {
    if (query.isEmpty() || word.isEmpty()) return 0.0
    if (query == word) return 1.0
    if (query.length >= 3 && word.startsWith(query)) return 0.94
    if (query[0] != word[0]) return 0.0
    val queryConsonants = consonants(query)
    val wordConsonants = consonants(word)
    if (queryConsonants.length >= 2 && queryConsonants == wordConsonants) return 0.90
    if (queryConsonants.length >= 3 && wordConsonants.startsWith(queryConsonants)) return 0.84
    if (query.length >= 3 && isSubsequence(query, word)) {
        return 0.55 + 0.30 * (query.length.toDouble() / word.length.toDouble())
    }
    if (query.length == 2 && wordConsonants.startsWith(query)) return 0.78
    return 0.0
}

private fun consonants(word: String): String = word.filter { it !in VOWELS }

private val VOWELS = setOf('a', 'e', 'i', 'o', 'u')

/**
 * One smashed receipt token against several catalog words, in order.
 * A word may be skipped. Every letter of the token has to be used.
 */
fun smashScore(token: String, words: List<String>): Double {
    if (token.length < 4 || words.size < 2) return 0.0
    val best = Array(token.length + 1) { DoubleArray(words.size + 1) { Double.NEGATIVE_INFINITY } }
    val matched = Array(token.length + 1) { IntArray(words.size + 1) }
    best[0][0] = 0.0
    for (wordIndex in words.indices) {
        for (used in 0..token.length) {
            val soFar = best[used][wordIndex]
            if (soFar == Double.NEGATIVE_INFINITY) continue
            if (soFar > best[used][wordIndex + 1]) {
                best[used][wordIndex + 1] = soFar
                matched[used][wordIndex + 1] = matched[used][wordIndex]
            }
            val limit = min(token.length - used, max(words[wordIndex].length + 1, 2))
            for (length in 2..limit) {
                val chunk = token.substring(used, used + length)
                val score = abbrevTokenScore(chunk, words[wordIndex])
                if (score < 0.75) continue
                val next = soFar + score
                if (next > best[used + length][wordIndex + 1]) {
                    best[used + length][wordIndex + 1] = next
                    matched[used + length][wordIndex + 1] = matched[used][wordIndex] + 1
                }
            }
        }
    }
    val end = best[token.length][words.size]
    val hits = matched[token.length][words.size]
    if (end == Double.NEGATIVE_INFINITY || hits < 2) return 0.0
    val extra = words.size - hits
    return end / hits - extra * 0.04
}

private fun isSubsequence(needle: String, hay: String): Boolean {
    var index = 0
    for (ch in hay) {
        if (index < needle.length && ch == needle[index]) index += 1
    }
    return index == needle.length
}

fun retrieveCandidates(query: String, candidates: List<MatchCandidate>): RetrieveHit {
    val cleaned = cleanup(query)
    if (cleaned.isBlank() || candidates.isEmpty()) return RetrieveHit(null, emptyList(), "no candidates")
    val scoredQuery = expandedQuery(cleaned)
    val filtered = candidates.filter { !sizesOrCountsConflict(scoredQuery, it) }
    if (filtered.isEmpty()) return RetrieveHit(null, emptyList(), "size or count conflict")
    val scored = filtered.map { candidate ->
        val (score, abbreviated) = scoreNames(cleaned, candidate.name)
        ScoredCandidate(candidate, score, abbreviated)
    }.sortedByDescending { it.score }
    val top = scored.take(CATALOG_TOP_N)
    val best = scored.first()
    val second = scored.getOrNull(1)
    val floor = scoreFloor(cleaned, best)
    if (best.score < floor) return RetrieveHit(null, top, "below the score floor")
    if (second != null && best.score - second.score < CATALOG_SCORE_MARGIN) {
        if (baseBeatsFlavor(best, second)) return RetrieveHit(best.candidate, top, "unique best")
        return RetrieveHit(null, top, "within the margin")
    }
    return RetrieveHit(best.candidate, top, "unique best")
}

/**
 * Inside the margin, a base item wins when its content words are a strict subset of the runner-up.
 * A flavored variant the receipt did not name stays the runner-up.
 */
private fun baseBeatsFlavor(best: ScoredCandidate, second: ScoredCandidate): Boolean {
    val winner = contentTokens(best.candidate.name).toSet()
    val runner = contentTokens(second.candidate.name).toSet()
    if (winner.isEmpty() || winner == runner) return false
    return winner.all { it in runner }
}

private fun scoreFloor(query: String, best: ScoredCandidate): Double {
    val left = contentTokens(expandedQuery(query))
    val right = contentTokens(best.candidate.name)
    if (left.isEmpty()) return CATALOG_STRONG_SCORE
    val exact = left.all { token -> right.any { abbrevTokenScore(token, it) >= 0.94 } }
    if (exact && !best.abbreviated) return CATALOG_MIN_SCORE
    val covered = left.all { token -> right.any { abbrevTokenScore(token, it) >= 0.75 } } || best.abbreviated
    return if (covered) CATALOG_ABBREV_MIN_SCORE else CATALOG_STRONG_SCORE
}

fun candidateOf(row: CatalogRow): MatchCandidate = MatchCandidate(
    id = row.matchId(),
    name = row.officialName,
    size = row.size.takeIf { it.isNotBlank() },
    pieceCount = pieceCount(row.officialName),
    productCount = productCount(row.officialName),
    ounce = ounceToken(row.officialName),
)

data class LineResolution(
    val line: NormalizedLine,
    val key2: MatchCandidate?,
    val key1: Key1Answer,
    val row: CatalogRow?,
    val shown: Boolean,
    val reason: String,
    val reachedKey1: Boolean = false,
)

fun resolveCatalogLine(
    raw: String,
    chainId: String,
    country: String,
    catalog: OfficialCatalog,
    qty: Int?,
    priceCents: Int?,
    size: String? = null,
    key1: CatalogKey1 = UnavailableKey1,
    normalizer: LineNormalizer = GenericLineNormalizer,
): LineResolution {
    val line = normalizer.normalize(raw, size, qty, priceCents)
    if (line.disposition != LineDisposition.FOOD && line.disposition != LineDisposition.DRINK) {
        return LineResolution(line, null, Key1Answer(Key1Status.UNAVAILABLE, null), null, false, line.reason)
    }
    if (qty == null || qty < 1) {
        return LineResolution(line, null, Key1Answer(Key1Status.UNAVAILABLE, null), null, false, "quantity unknown")
    }
    val pool = catalog.rowsFor(chainId, country)
    if (pool.isEmpty()) {
        return LineResolution(line, null, Key1Answer(Key1Status.UNAVAILABLE, null), null, false, "no official catalog for this chain and country")
    }
    val hit = retrieveCandidates(line.words, pool.map { candidateOf(it) })
    val shownIds = hit.top.map { it.candidate.id }.toSet()
    val rawAnswer = key1.choose(line, hit.top.map { it.candidate })
    val answer = acceptedAnswer(rawAnswer, shownIds)
    val chosen = hit.chosen
    fun finish(row: CatalogRow?, shown: Boolean, reason: String) = LineResolution(
        line, chosen, answer, row, shown, reason, reachedKey1 = true,
    )
    if (chosen == null) return finish(null, false, hit.reason)
    if (answer.status != Key1Status.CANDIDATE || answer.itemId != chosen.id || answer.itemId !in shownIds) {
        val why = when (answer.status) {
            Key1Status.NONE -> "key 1 said none"
            Key1Status.UNAVAILABLE -> "key 1 unavailable"
            Key1Status.INVALID -> "key 1 invalid"
            Key1Status.CANDIDATE -> "keys disagree"
        }
        return finish(null, false, why)
    }
    val row = pool.firstOrNull { it.matchId() == chosen.id }
    if (row == null || !CatalogRules.sourced(row, catalog)) {
        return finish(null, false, "matched row has no source")
    }
    val grams = catalogCarbs(row)
    if (grams < 0 || grams.isNaN()) return finish(null, false, "matched row has no source")
    return finish(row, true, "keys agree")
}

/** An id that was not on the list shown to Key 1 is invalid. Model text is never a carb value. */
fun acceptedAnswer(answer: Key1Answer, shownIds: Set<String>): Key1Answer {
    if (answer.status != Key1Status.CANDIDATE) return answer
    val id = answer.itemId
    if (id.isNullOrBlank() || id !in shownIds) return answer.copy(status = Key1Status.INVALID, itemId = null)
    return answer
}

/** Carbs are read from the catalog row. Nothing in a model answer is consulted. */
fun catalogCarbs(row: CatalogRow): Double = row.carbsG

fun decideWithOfficialCatalog(
    order: Order,
    catalog: OfficialCatalog,
    cfg: EngineConfig = EngineConfig(),
    key1: CatalogKey1 = UnavailableKey1,
    country: String = "US",
    normalizer: LineNormalizer = GenericLineNormalizer,
): EngineDecision {
    val chain = chainLabel(order.chain) ?: order.chain
    val notes = mutableListOf<String>()
    val uncounted = mutableListOf<String>()
    val lines = mutableListOf<FoodLine>()
    val mains = linkedMapOf<String, Int>()
    val tally = Key1Tally()
    var known = 0.0
    var blocked = false
    fun block(name: String, why: String) {
        blocked = true
        uncounted += "$name: carbs unknown, nothing was counted for it."
        notes += "unknown_not_counted: \"$name\" $why"
    }
    for (item in order.items) {
        val qtyKnown = item.qtySource == "printed" && item.qty >= 1
        val resolved = resolveCatalogLine(
            item.name, order.chain, country, catalog,
            if (qtyKnown) item.qty else null,
            item.priceCents, null, key1, normalizer,
        )
        tally.add(resolved)
        val parent = lines.size
        if (resolved.shown && resolved.row != null && qtyKnown) {
            val grams = catalogCarbs(resolved.row) * item.qty
            known += grams
            val role = if (resolved.line.disposition == LineDisposition.DRINK) "drink" else "main"
            if (role == "main") mains[item.name] = (mains[item.name] ?: 0) + item.qty
            lines += FoodLine(
                item.name, item.qty, role, grams, resolved.row.citation(), null, null,
                disposition = resolved.line.disposition.name.lowercase(Locale.US),
                officialName = resolved.row.officialName,
            )
            notes += "official: \"${item.name}\" ${resolved.reason}"
        } else if (resolved.line.disposition != LineDisposition.FOOD && resolved.line.disposition != LineDisposition.DRINK) {
            lines += FoodLine(
                item.name, item.qty, resolved.line.disposition.name.lowercase(Locale.US),
                null, null, null, null,
                disposition = resolved.line.disposition.name.lowercase(Locale.US),
            )
            notes += "${resolved.line.disposition.name.lowercase(Locale.US)}: \"${item.name}\" ${resolved.reason}"
        } else {
            block(item.name, resolved.reason)
            lines += FoodLine(
                item.name, item.qty, "", null, null, "unknown_not_counted", null,
                disposition = resolved.line.disposition.name.lowercase(Locale.US),
            )
        }
        for (modifier in item.modifiers) {
            val modQty = modifier.count * item.qty
            val modLine = normalizer.normalize(modifier.text, null, modQty, null)
            if (modLine.disposition == LineDisposition.MODIFIER || modLine.disposition == LineDisposition.CONTAINER ||
                modLine.disposition == LineDisposition.DISCOUNT || modLine.disposition == LineDisposition.FEE ||
                modLine.disposition == LineDisposition.TAX || modLine.disposition == LineDisposition.HEADER ||
                modLine.disposition == LineDisposition.NOISE
            ) {
                lines += FoodLine(
                    modifier.text, modQty, "addon", null, null, null, null, parent = parent,
                    disposition = modLine.disposition.name.lowercase(Locale.US),
                )
                notes += "${modLine.disposition.name.lowercase(Locale.US)}: \"${modifier.text}\" ${modLine.reason}"
            } else {
                val modResolved = resolveCatalogLine(
                    modifier.text, order.chain, country, catalog, modQty, null, null, key1, normalizer,
                )
                tally.add(modResolved)
                if (modResolved.shown && modResolved.row != null) {
                    val grams = catalogCarbs(modResolved.row) * modQty
                    known += grams
                    lines += FoodLine(
                        modifier.text, modQty, "addon", grams, modResolved.row.citation(), null, null, parent = parent,
                        disposition = "addon",
                        officialName = modResolved.row.officialName,
                    )
                } else {
                    block(modifier.text, modResolved.reason)
                    lines += FoodLine(
                        modifier.text, modQty, "addon", null, null, "unknown_not_counted", null, parent = parent,
                        disposition = "unknown",
                    )
                }
            }
        }
    }
    if (tally.reached()) {
        notes += tally.summary()
        io.insulinriver.cairn.test.gmail.DiagLog.record(tally.summary())
        val version = tally.modelVersion
        if (!version.isNullOrBlank()) io.insulinriver.cairn.test.gmail.DiagLog.record("key1 model=$version")
    }
    if (tally.unavailable > 0) notes += "key1_awaiting"
    val pricesThere = order.subtotalCents != null || order.totalCents != null || order.items.any { it.priceCents != null }
    if (pricesThere && !addsUp(order)) {
        blocked = true
        notes += "parse_incomplete: prices did not add up"
        uncounted += "Prices: carbs unknown, nothing was counted for it."
        lines += FoodLine("Prices", 1, "", null, null, "unknown_not_counted", null, disposition = "fee")
    }
    val questions = mutableListOf<String>()
    var rule: String? = null
    var mainName: String? = null
    var mainQty = 0
    val totalMains = mains.values.sum()
    if (mains.size == 1 && totalMains > 1) {
        val (name, n) = mains.entries.first()
        mainName = name
        mainQty = n
        questions += "Your order had ${n}x $name. How many were yours?"
        rule = "multiple_of_one_main"
    } else if (mains.size > 1 && cfg.askOnMixedMains) {
        val listed = mains.entries.joinToString(" and ") { (name, n) -> "${n}x $name" }
        questions += "Your order had $listed ($totalMains main items). How many were yours, and which?"
        rule = "mixed_mains"
    }
    val est = if (blocked) null else round1(known)
    val mainPairs = mains.entries.map { it.key to it.value }
    val whenText = "${order.localTime.monthValue}/${order.localTime.dayOfMonth}"
    if (questions.isNotEmpty()) {
        val body = questions.mapIndexed { i, q -> "${i + 1}. $q" }.joinToString("\n")
        return EngineDecision(
            order.messageId, "ASK", est, round1(known), questions,
            "$chain, $whenText: quick question.\n$body",
            notes, rule!!, RULES.getValue(rule), uncounted, lines, mainName, mainQty, mainPairs,
        )
    }
    if (est != null && est < cfg.skipBelowG) {
        return EngineDecision(
            order.messageId, "SKIP", est, round1(known), emptyList(),
            "(no message: $chain order at $whenText is about ${trimNum(est)} g carbs, under ${trimNum(cfg.skipBelowG)} g)",
            notes, "under_skip_floor", RULES.getValue("under_skip_floor"), uncounted, lines, mainName, mainQty, mainPairs,
        )
    }
    val ruleName = if (blocked) "inform_with_unknown" else "all_official"
    val shown = est?.let { trimNum(it) } ?: trimNum(round1(known))
    val text = "$chain, $whenText: about $shown g carbs, per official $chain nutrition info."
    return EngineDecision(
        order.messageId, "INFORM", est, round1(known), emptyList(), text,
        notes, ruleName, RULES.getValue(ruleName), uncounted, lines, mainName, mainQty, mainPairs,
    )
}
