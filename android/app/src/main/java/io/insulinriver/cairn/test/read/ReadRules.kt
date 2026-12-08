package io.insulinriver.cairn.test.read

import io.insulinriver.cairn.test.shadow.ItemMapRow
import io.insulinriver.cairn.test.shadow.NO_OFFICIAL
import io.insulinriver.cairn.test.shadow.OfficialFood
import io.insulinriver.cairn.test.shadow.UNREADABLE
import io.insulinriver.cairn.test.shadow.chainLabel
import java.security.MessageDigest
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** On lets an official pre-dose total show when every gate holds. The estimate still waits until a dose is confirmed. */
object EstimateMode {
    const val SHOW_BEFORE_DOSE = true
}

const val ESTIMATE_LABEL = "Longboard's estimate:"

const val ESTIMATE_AFTER = "For comparison only. Don't add carbs because of this number."

fun estimateLine(grams: Int) = "Longboard's estimate: $grams g. $ESTIMATE_AFTER"

const val OFFICIAL_UNKNOWN = "I don't know"

const val SUBTOTAL_MISMATCH = "The items don't add up to the subtotal. Count this meal in AAPS yourself."

fun officialQtyLine(qty: Int, each: Double, final: Boolean): String {
    val shown = if (each % 1.0 == 0.0) each.toInt().toString() else each.toString()
    val body = "$qty x $shown g"
    return if (final) body else "$body, not final"
}

fun officialMissing(count: Int) = "$count item(s) have no official number. Count those yourself."

fun officialLabel(source: String) = "Official nutrition info from $source. Not a dose. Your count in AAPS is what counts."

const val ANSWER_FIRST = "Answer the open questions before a carb number can be shown."

const val CANNOT_CHECK = "Longboard can't check this receipt for duplicates. Check AAPS before entering anything."

const val SAVED_PREFIX = "Saved: "

enum class ReceiptKind { EMAIL, PHOTO }

data class CitedCarb(
    val merchant: String,
    val item: String,
    val field: String,
    val value: Double,
    val unit: String,
    val sourceName: String,
    val url: String,
    val fetchedAt: String,
    val sha256: String,
)

/** Official rows already on the phone. A pasted or photographed line uses the same table as email. */
fun officialCitations(foods: Map<String, OfficialFood>, items: Map<Pair<String, String>, ItemMapRow>): List<CitedCarb> {
    val out = mutableListOf<CitedCarb>()
    for ((key, row) in items) {
        val food = foods[row.nutritionKey] ?: continue
        val url = food.url ?: continue
        if (!url.startsWith("https://")) continue
        val merchant = chainLabel(key.first) ?: continue
        val fetched = food.retrieved ?: continue
        out += CitedCarb(
            merchant = merchant,
            item = key.second,
            field = "carbohydrate_g",
            value = food.carbsG,
            unit = "g",
            sourceName = merchant,
            url = url,
            fetchedAt = fetched,
            sha256 = sha256Hex(url + "|" + food.key),
        )
    }
    return out
}

fun citationMatches(row: CitedCarb, item: String, merchant: String): Boolean {
    if (row.field != "carbohydrate_g") return false
    if (row.unit != "g") return false
    if (row.value < 0) return false
    if (norm(row.merchant) != norm(merchant)) return false
    if (!row.url.startsWith("https://")) return false
    if (row.sha256.length != 64 || row.sha256.any { it !in '0'..'9' && it !in 'a'..'f' }) return false
    if (row.fetchedAt.isBlank() || row.sourceName.isBlank()) return false
    return norm(row.item) == norm(item)
}

data class ReadLine(
    val name: String,
    val qty: Int?,
    val lineCents: Int?,
    val modifiers: List<String>,
    val questions: List<String>,
)

data class ReceiptRead(
    val receiptId: String,
    val kind: ReceiptKind,
    val merchant: String?,
    val orderNumber: String?,
    val printedTime: String?,
    val totalCents: Int?,
    val lines: List<ReadLine>,
    val questions: List<OpenQuestion>,
    val redactedText: String,
    val carbGrams: Double?,
    val carbText: String,
    val citationLine: String?,
)

data class OpenQuestion(val id: String, val prompt: String, val kind: String)

data class Fingerprint(
    val merchant: String,
    val whenKey: String,
    val totalCents: Int,
    val orderNumber: String?,
    val items: String = "",
) {
    fun key(): String = listOf(norm(merchant), whenKey, totalCents.toString(), orderNumber?.let { norm(it) } ?: "", items).joinToString("|")
}

data class MealSave(val meals: List<LearnedMeal>, val note: String, val writeEstimate: Boolean)

/** A matching full receipt does not write another estimate. A date or time alone does not block. */
fun saveLearned(current: ReceiptRead, meals: List<LearnedMeal>, grams: Int, itemKey: String, at: ZonedDateTime): MealSave {
    val clock = at.format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
    val saved = "Saved: $grams g at $clock"
    val fp = fingerprintOf(current)
    if (fp == null) {
        val meal = LearnedMeal("", grams, at, current.receiptId, itemKey, current.merchant.orEmpty())
        return MealSave(meals + meal, saved, true)
    }
    val clash = meals.firstOrNull { it.fingerprint == fp.key() }
    if (clash != null) {
        val note = alreadySavedLine(clash.grams, clash.at)
        return MealSave(meals, note, false)
    }
    val meal = LearnedMeal(fp.key(), grams, at, current.receiptId, itemKey, current.merchant.orEmpty())
    return MealSave(meals + meal, saved, true)
}

fun fingerprintOf(read: ReceiptRead): Fingerprint? {
    val merchant = read.merchant ?: return null
    val whenKey = read.printedTime?.let { normalizeWhen(it) } ?: return null
    if (whenKey.startsWith("time:") || whenKey.startsWith("date:")) return null
    val total = read.totalCents ?: return null
    if (merchant.isBlank()) return null
    val items = read.lines.joinToString(",") { "${it.qty ?: 0}|${norm(it.name)}" }
    return Fingerprint(merchant, whenKey, total, read.orderNumber, items)
}

/** Turns common printed clocks into one key. Order number is not required. */
fun normalizeWhen(text: String): String? {
    val cleaned = text.trim().replace("(?i)\\s*(am|pm)\\b".toRegex()) { " " + it.value.trim().uppercase(Locale.US) }
    val patterns = listOf(
        "M/d/yyyy h:mm a",
        "M/d/yyyy H:mm",
        "M/d/yy h:mm a",
        "yyyy-MM-dd HH:mm",
        "h:mm a",
    )
    for (pattern in patterns) {
        val parsed = try {
            java.time.LocalDateTime.parse(cleaned, java.time.format.DateTimeFormatter.ofPattern(pattern, Locale.US))
        } catch (_: Exception) {
            null
        }
        if (parsed != null) {
            return java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US).format(parsed)
        }
    }
    val dateOnly = listOf("M/d/yyyy", "M/d/yy", "yyyy-MM-dd", "MMM d, yyyy", "d MMM yyyy")
    for (pattern in dateOnly) {
        val parsed = try {
            java.time.LocalDate.parse(cleaned, java.time.format.DateTimeFormatter.ofPattern(pattern, Locale.US))
        } catch (_: Exception) {
            null
        }
        if (parsed != null) return "date:" + parsed.toString()
    }
    val timeOnly = try {
        java.time.LocalTime.parse(cleaned, java.time.format.DateTimeFormatter.ofPattern("h:mm a", Locale.US))
    } catch (_: Exception) {
        null
    }
    if (timeOnly != null) return "time:" + timeOnly.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm", Locale.US))
    return null
}

fun whenKeysCompatible(left: String, right: String): Boolean {
    val leftTimeOnly = left.startsWith("time:")
    val rightTimeOnly = right.startsWith("time:")
    if (leftTimeOnly != rightTimeOnly) return false
    return left == right
}

fun readReceipt(
    raw: String,
    kind: ReceiptKind,
    citations: List<CitedCarb> = emptyList(),
    answers: Map<String, String> = emptyMap(),
    claimed: Set<String> = emptySet(),
): ReceiptRead {
    val redacted = redact(raw)
    val parsed = applyAnswers(parseBody(redacted, kind), answers)
    val open = parsed.questions
    val lines = parsed.lines
    val picked = if (claimed.isEmpty()) emptyList() else lines.filter { groupId(it) in claimed }
    val carb = carbsFor(parsed.merchant, picked, citations, open.isNotEmpty() || claimed.isEmpty())
    val badSubtotal = answers["subtotal"]?.trim()?.toDoubleOrNull() != null && open.any { it.kind == "subtotal" }
    val id = sha256Hex(redacted).take(16)
    return ReceiptRead(
        receiptId = id,
        kind = kind,
        merchant = parsed.merchant,
        orderNumber = parsed.orderNumber,
        printedTime = parsed.printedTime,
        totalCents = parsed.totalCents,
        lines = lines,
        questions = open,
        redactedText = redacted,
        carbGrams = if (badSubtotal) null else carb.grams,
        carbText = when {
            !badSubtotal -> carb.text
            moneyToCents(answers["subtotal"]) == parsed.totalCents -> unreadReceiptText(lines, parsed.totalCents)
            else -> SUBTOTAL_MISMATCH
        },
        citationLine = if (badSubtotal) null else carb.citation,
    )
}

private fun groupId(line: ReadLine) = norm(line.name) + "|" + line.modifiers.map { norm(it) }.sorted().joinToString()

private fun applyAnswers(draft: Draft, answers: Map<String, String>): Draft {
    var merchant = draft.merchant
    answers["place"]?.takeIf { it.isNotBlank() }?.let { merchant = it.trim() }
    val lines = draft.lines.map { line ->
        val qtyAnswer = answers["qty-${line.name}"] ?: answers["photo-${line.name}"] ?: answers["unread-${line.name}"] ?: answers["price-${line.lineCents}"]
        val qty = qtyAnswer?.trim()?.toIntOrNull()
        val cap = line.questions.firstNotNullOfOrNull { Regex("""How many of the (\d+)""").find(it)?.groupValues?.get(1)?.toIntOrNull() }
        if (qty != null && qty >= 0) line.copy(qty = cap?.let { qty.coerceIn(0, it) } ?: qty, questions = emptyList()) else line
    }
    val kept = lines.filter { line ->
        val raw = (answers["qty-${line.name}"] ?: answers["photo-${line.name}"])?.trim()
        !raw.equals("Not an item", ignoreCase = true)
    }
    var questions = draft.questions.filter { q ->
        when (q.kind) {
            "place" -> answers["place"].isNullOrBlank()
            "qty" -> {
                val raw = answers[q.id]?.trim()
                if (raw.equals("Not an item", ignoreCase = true)) return@filter false
                val name = q.id.removePrefix("qty-").removePrefix("photo-")
                val answered = raw?.toIntOrNull()
                answered == null || lines.none { it.name == name && it.qty != null }
            }
            "subtotal" -> !subtotalMatches(answers["subtotal"], kept, draft.totalCents)
            else -> answers[q.id].isNullOrBlank()
        }
    }
    return draft.copy(merchant = merchant, lines = kept, questions = questions)
}

private fun moneyToCents(raw: String?): Int? {
    val typed = raw?.trim()?.toDoubleOrNull() ?: return null
    return kotlin.math.round(typed * 100.0).toInt()
}

private fun subtotalMatches(raw: String?, lines: List<ReadLine>, printedCents: Int?): Boolean {
    val typed = moneyToCents(raw) ?: return false
    val sum = lines.sumOf { it.lineCents ?: 0 }
    val printed = printedCents ?: return false
    return typed == printed && printed == sum
}

fun unreadReceiptText(lines: List<ReadLine>, printedCents: Int?): String {
    val printed = printedCents ?: return SUBTOTAL_MISMATCH
    val gap = kotlin.math.abs(printed - lines.sumOf { it.lineCents ?: 0 })
    if (gap == 0) return SUBTOTAL_MISMATCH
    return SUBTOTAL_MISMATCH + " Couldn't read " + String.format(Locale.US, "%.2f", gap / 100.0) + " of this receipt."
}

data class ShownOfficial(
    val lines: List<String>,
    val totalText: String?,
    val note: String?,
    val label: String?,
)

/** Official cited grams. This is not Cairn's estimate and is not gated by SHOW_BEFORE_DOSE. */
fun shownOfficial(
    lines: List<ReadLine>,
    merchant: String?,
    citations: List<CitedCarb>,
    unresolved: Boolean,
    selected: Set<String>? = null,
): ShownOfficial {
    if (selected != null && selected.isEmpty()) {
        return ShownOfficial(emptyList(), null, "Which items were yours?", null)
    }
    val picked = if (selected == null) lines else lines.filter { groupId(it) in selected }
    val out = mutableListOf<String>()
    var missing = 0
    var uncounted = false
    var sum = 0.0
    var known = 0
    var source: String? = null
    for (line in picked) {
        val qty = line.qty
        val hit = if (merchant != null && qty != null) citations.firstOrNull { citationMatches(it, line.name, merchant) } else null
        if (hit != null && qty != null) {
            out += "${line.name}: " + officialQtyLine(qty, hit.value, !unresolved)
            sum += hit.value * qty
            known++
            source = hit.sourceName
        } else {
            out += "${line.name}: $OFFICIAL_UNKNOWN"
            missing++
        }
        for (mod in line.modifiers) {
            val modHit = if (merchant != null) citations.firstOrNull { citationMatches(it, mod, merchant) } else null
            if (modHit == null) {
                out += "$mod: uncounted"
                uncounted = true
            } else {
                out += "$mod: " + officialQtyLine(1, modHit.value, !unresolved)
                sum += modHit.value
                known++
                source = source ?: modHit.sourceName
            }
        }
    }
    val complete = !unresolved && missing == 0 && !uncounted && known > 0
    val total = if (!complete) null else {
        val shown = if (sum % 1.0 == 0.0) sum.toInt().toString() else sum.toString()
        "$shown g"
    }
    val note = if (!unresolved && missing > 0) officialMissing(missing) else null
    val label = if (known > 0 && source != null) officialLabel(source) else null
    return ShownOfficial(out, total, note, label)
}

private data class CarbView(val grams: Double?, val text: String, val citation: String?)

private fun carbsFor(merchant: String?, lines: List<ReadLine>, citations: List<CitedCarb>, blocked: Boolean): CarbView {
    if (blocked || lines.isEmpty() || lines.any { it.qty == null || it.questions.isNotEmpty() }) {
        return CarbView(null, if (lines.isEmpty() && !blocked) "Tap which items were yours." else ANSWER_FIRST, null)
    }
    val place = merchant ?: return CarbView(null, NO_OFFICIAL, null)
    val hits = mutableListOf<CitedCarb>()
    var total = 0.0
    for (line in lines) {
        if (line.modifiers.isNotEmpty()) return CarbView(null, NO_OFFICIAL, null)
        val hit = citations.firstOrNull { citationMatches(it, line.name, place) } ?: return CarbView(null, NO_OFFICIAL, null)
        total += hit.value * (line.qty ?: return CarbView(null, ANSWER_FIRST, null))
        hits += hit
    }
    val cite = hits.map { it.sourceName + " " + it.url }.distinct().joinToString("; ")
    val shown = if (total % 1.0 == 0.0) total.toInt().toString() else total.toString()
    return CarbView(total, "$shown g ($cite)", cite)
}

private data class Draft(
    val merchant: String?,
    val orderNumber: String?,
    val printedTime: String?,
    val totalCents: Int?,
    val lines: List<ReadLine>,
    val questions: List<OpenQuestion>,
)

private fun parseBody(text: String, kind: ReceiptKind): Draft {
    val rawLines = text.replace("\r\n", "\n").split("\n").map { it.trim() }.filter { it.isNotEmpty() }
    val merchant = merchantOf(text, rawLines)
    val orderNumber = rawLines.firstNotNullOfOrNull { orderNo(it) }
    val datePart = rawLines.firstNotNullOfOrNull { labeled("date", it) }
    val timePart = rawLines.firstNotNullOfOrNull { labeled("time", it) }
    val printedTime = when {
        datePart != null && timePart != null -> "$datePart $timePart"
        datePart != null -> datePart
        else -> rawLines.firstNotNullOfOrNull { printedTime(it) }
    }
    var subtotal: Int? = null
    val items = mutableListOf<ReadLine>()
    val questions = mutableListOf<OpenQuestion>()
    if (merchant == null) questions += OpenQuestion("place", "Which place?", "place")
    for (line in rawLines) {
        if (isSubtotal(line)) {
            subtotal = trailingMoney(line)
            continue
        }
        if (isTotal(line) || isSkipLabel(line)) continue
        if (line.contains(REDACTED)) {
            val food = foodWordsLeft(line)
            val price = trailingMoney(line)
            if (food != null) {
                val prompt = "Is \"$food\" an item? How many?"
                questions += OpenQuestion("qty-$food", prompt, "qty")
                items += ReadLine(food, null, price, emptyList(), listOf(prompt))
            } else if (price != null) {
                val priced = priceLabel(price)
                val prompt = "I couldn't read the line priced $priced. Is it an item? How many?"
                questions += OpenQuestion("qty-$priced", prompt, "qty")
                items += ReadLine(priced, null, price, emptyList(), listOf(prompt))
            }
            continue
        }
        val mod = modifierOf(line)
        if (mod != null && items.isNotEmpty()) {
            val last = items.removeAt(items.lastIndex)
            items += last.copy(modifiers = last.modifiers + mod)
            continue
        }
        val item = itemOf(line, kind)
        if (item == null) {
            val price = trailingMoney(line)
            if (price != null && !isMoneyLabel(line) && !isPaymentLine(line)) {
                val name = line.replace(Regex("""\s+\d+\.\d{2}\s*$"""), "").trim()
                val prompt = if (name.isBlank()) {
                    "I couldn't read the line priced ${priceLabel(price)}. Is it an item? How many?"
                } else {
                    "Is \"$name\" an item? How many?"
                }
                questions += OpenQuestion("qty-${name.ifBlank { priceLabel(price) }}", prompt, "qty")
                items += ReadLine(name.ifBlank { priceLabel(price) }, null, price, emptyList(), listOf(prompt))
            }
            continue
        }
        items += item.line
        questions += item.questions
    }
    val lineSum = items.mapNotNull { it.lineCents }
    if (subtotal != null && (lineSum.size != items.size || lineSum.sum() != subtotal)) {
        questions += OpenQuestion("subtotal", "What is the subtotal printed on your receipt?", "subtotal")
    }
    return Draft(merchant, orderNumber, printedTime, subtotal ?: items.mapNotNull { it.lineCents }.sum().takeIf { items.isNotEmpty() }, items, questions)
}

private data class ItemDraft(val line: ReadLine, val questions: List<OpenQuestion>)

private fun smallQty(token: String): Int? {
    if (token.length > 3) return null
    val n = token.toLongOrNull() ?: return null
    if (n !in 1..999) return null
    return n.toInt()
}

private fun itemOf(line: String, kind: ReceiptKind): ItemDraft? {
    if (line.contains("[redacted]")) return null
    val two = Regex("""^(\d+)\s+(.+?)\s+(\d+\.\d{2})\s+(\d+\.\d{2})$""").matchEntire(line)
    if (two != null) {
        val qty = smallQty(two.groupValues[1]) ?: return null
        val name = two.groupValues[2].trim()
        val unit = moneyCents(two.groupValues[3])
        val total = moneyCents(two.groupValues[4])
        val questions = mutableListOf<OpenQuestion>()
        if (qty > 1) {
            questions += OpenQuestion("qty-$name", "How many of the $qty $name were yours?", "qty")
        } else if (unit == null || total == null || qty * unit != total) {
            questions += OpenQuestion("qty-$name", "How many $name? The quantity times the unit price does not match the line total.", "qty")
        }
        return ItemDraft(ReadLine(name, if (questions.isEmpty()) qty else null, total, emptyList(), questions.map { it.prompt }), questions)
    }
    val one = Regex("""^(\d+)\s+(.+?)\s+(\d+\.\d{2})$""").matchEntire(line) ?: return null
    val qty = smallQty(one.groupValues[1]) ?: return null
    val name = one.groupValues[2].trim()
    val cents = moneyCents(one.groupValues[3]) ?: return null
    val questions = mutableListOf<OpenQuestion>()
    if (qty > 1) {
        questions += OpenQuestion("qty-$name", "How many of the $qty $name were yours?", "qty")
    }
    val knownQty = if (questions.any { it.kind == "qty" }) null else qty
    return ItemDraft(ReadLine(name, knownQty, cents, emptyList(), questions.map { it.prompt }), questions)
}

private fun modifierOf(line: String): String? {
    if (trailingMoney(line) != null) return null
    val t = line.trim().trimStart('-', '•', '*').trim()
    val low = t.lowercase(Locale.US)
    val ok = low == "plain" || low.startsWith("no ") || low.startsWith("combo") || low.contains("upgrade") ||
        low.contains("syrup") || low.startsWith("add ") || low.startsWith("extra ") || low.startsWith("large ")
    return if (ok) t else null
}

private fun merchantOf(text: String, lines: List<String>): String? {
    val from = Regex("(?im)^From:\\s*(.+)$").find(text)?.groupValues?.get(1)
    if (from != null) {
        val name = from.substringBefore("<").trim().trim('"')
        if (name.isNotEmpty() && "@" !in name) return name
    }
    val first = lines.firstOrNull {
        !it.startsWith("From:", true) && !it.startsWith("Subject:", true) &&
            itemOf(it, ReceiptKind.EMAIL) == null && !isSubtotal(it) && !isPaymentLine(it) &&
            !it.contains(REDACTED)
    }
    if (first != null && !first.contains("thank you", true) && first.length in 3..48 && first.any { it.isLetter() }) return first
    return null
}

private fun foodWordsLeft(line: String): String? {
    val words = line.replace(REDACTED, " ").split(Regex("""\s+""")).filter { word ->
        word.any { it.isLetter() } && word.lowercase(Locale.US) !in PAYMENT_WORDS
    }
    val name = words.joinToString(" ")
    return name.takeIf { it.isNotBlank() }
}

private fun orderNo(line: String): String? {
    val m = Regex("(?i)^order\\s*(?:number|#)\\s*:?\\s*#?\\s*([A-Za-z0-9-]{2,})").find(line) ?: return null
    return m.groupValues[1]
}

private fun labeled(kind: String, line: String): String? {
    val m = Regex("(?i)^$kind\\s*:\\s*(.+)$").find(line) ?: return null
    return m.groupValues[1].trim()
}

private fun printedTime(line: String): String? {
    val m = Regex("(?i)^(?:time|printed|date)\\s*:\\s*(.+)$").find(line)
    if (m != null) return m.groupValues[1].trim()
    if (Regex("""\d{1,2}/\d{1,2}/\d{2,4}""").containsMatchIn(line) && Regex("""\d{1,2}:\d{2}""").containsMatchIn(line)) {
        return line.trim()
    }
    return null
}

private val MONEY_LABELS = setOf(
    "tax", "sales tax", "total", "grand total", "total due", "subtotal",
    "tip", "change", "change due", "cash", "card", "balance", "balance due",
    "delivery fee", "service fee", "visa", "visa total", "amex", "mastercard", "debit",
)

private val PAYMENT_WORDS = setOf(
    "visa", "mastercard", "amex", "debit", "credit", "card", "cash", "tax", "tip", "total", "subtotal", "change",
)

private fun moneyName(line: String): String = line
    .replace(Regex("""\s+\(?\$?\d+(?:\.\d+)?%?\)?\s*$"""), "")
    .replace(Regex("""\s+\$?\d+\.\d{2}\s*$"""), "")
    .replace(Regex("""\s+[*•#xX]{2,}\s*$"""), "")
    .trim()
    .trimEnd(':')
    .lowercase(Locale.US)
    .replace(Regex("""\s+"""), " ")

private fun isSubtotal(line: String) = moneyName(line) == "subtotal"
private fun isTotal(line: String) = moneyName(line) == "total" || moneyName(line) == "grand total"

private fun isMoneyLabel(line: String): Boolean = moneyName(line) in MONEY_LABELS

private fun isPaymentLine(line: String): Boolean {
    if (isMoneyLabel(line)) return true
    val brand = Regex("""(?i)\b(visa|mastercard|american\s*express)\b""").containsMatchIn(line)
    val secret = Regex("""\d{4}|[xX*#•]{2,}""").containsMatchIn(line)
    if (brand && secret) return true
    if (Regex("""(?i)^(visa|mastercard|amex|mc|debit)\b""").containsMatchIn(line) && secret) return true
    return false
}

private fun isSkipLabel(line: String): Boolean {
    val l = line.lowercase(Locale.US)
    return isPaymentLine(line) || l.startsWith("from:") || l.startsWith("subject:") || l.startsWith("date:") || l.startsWith("time:")
}

private fun trailingMoney(line: String): Int? = Regex("""(\d+\.\d{2})\s*$""").find(line)?.groupValues?.get(1)?.let { moneyCents(it) }

private fun priceLabel(cents: Int): String = "%d.%02d".format(cents / 100, cents % 100)

private fun moneyCents(token: String): Int? {
    val m = Regex("""(\d+)\.(\d{2})""").matchEntire(token) ?: return null
    return m.groupValues[1].toInt() * 100 + m.groupValues[2].toInt()
}

fun norm(s: String) = s.lowercase(Locale.US).replace(Regex("""\s+"""), " ").trim()

fun sha256Hex(text: String): String {
    val dig = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
    return dig.joinToString("") { "%02x".format(it) }
}

data class GroupPick(val id: String, val label: String)

fun groupsOf(read: ReceiptRead): List<GroupPick> {
    val out = mutableListOf<GroupPick>()
    for (line in read.lines) {
        val id = groupId(line)
        if (out.none { it.id == id }) {
            val mods = if (line.modifiers.isEmpty()) "" else " (" + line.modifiers.joinToString(", ") + ")"
            out += GroupPick(id, line.name + mods)
        }
    }
    return out
}

fun toggleGroup(selected: Set<String>, id: String, all: List<GroupPick>): Set<String> {
    if (id == "both-all") return all.map { it.id }.toSet()
    return if (id in selected) selected - id else selected + id
}

/** What is kept so a later run can score agreement. shownAt is null when the estimate was not shown. */
data class EstimateRecord(
    val receiptId: String,
    val claimKey: String,
    val estimate: Int?,
    val nutritionTableVersion: String,
    val shownAt: Long?,
    val userGrams: Int?,
    val savedAt: Long?,
    val mode: String,
    val shownPreDose: Boolean = false,
)

class EstimateSession(private val showBeforeDose: Boolean = false) {
    var receiptId: String = ""
        private set
    var selected: Set<String> = emptySet()
        private set
    private var savedClaim: String? = null
    private var savedReceipt: String? = null
    private var entered: Boolean = false
    var record: EstimateRecord? = null
        private set

    fun claimKey(): String = selected.toList().sorted().joinToString(",")

    fun open(id: String, groups: Set<String>, estimate: Int?, version: String) {
        if (id != receiptId) {
            receiptId = id
            selected = emptySet()
            savedClaim = null
            savedReceipt = null
            entered = false
        }
        selected = groups
        record = EstimateRecord(id, claimKey(), estimate, version, shownAt = null, userGrams = record?.userGrams, savedAt = record?.savedAt, mode = modeName(), shownPreDose = showBeforeDose)
        if (showBeforeDose) record = record?.copy(shownAt = 1L)
    }

    fun changeGroups(groups: Set<String>, estimate: Int?, version: String) {
        selected = groups
        if (savedReceipt != receiptId || savedClaim != claimKey()) entered = false
        record = EstimateRecord(receiptId, claimKey(), estimate, version, if (visible()) record?.shownAt ?: 1L else null, record?.userGrams, record?.savedAt, modeName(), shownPreDose = showBeforeDose)
    }

    fun saveGrams(grams: Int, atMs: Long, version: String, estimate: Int?) {
        savedClaim = claimKey()
        savedReceipt = receiptId
        record = EstimateRecord(receiptId, claimKey(), estimate, version, if (showBeforeDose) atMs else null, grams, atMs, modeName(), shownPreDose = showBeforeDose)
    }

    /** The user confirmed they typed the carbs in AAPS. */
    fun confirmDose(atMs: Long) {
        if (savedReceipt != receiptId || savedClaim != claimKey()) return
        entered = true
        val current = record ?: return
        record = current.copy(shownAt = if (visible()) atMs else null)
    }

    fun visible(): Boolean {
        if (showBeforeDose) return record?.estimate != null
        if (!entered) return false
        return savedReceipt == receiptId && savedClaim == claimKey() && record?.estimate != null
    }

    fun visibleText(): String? {
        val grams = record?.estimate ?: return null
        return if (visible()) estimateLine(grams) else null
    }

    fun restore(saved: EstimateRecord?) {
        record = saved
        if (saved == null) return
        receiptId = saved.receiptId
        if (saved.shownAt != null && !saved.shownPreDose) {
            entered = true
            savedReceipt = saved.receiptId
            savedClaim = saved.claimKey
        }
    }

    private fun modeName() = if (showBeforeDose) "before_dose" else "after_dose"
}

fun confirmPrompt(grams: Int) = "You entered $grams g. Save this?"

fun crossCheck(typed: Int, nightscoutGrams: Int?): String? = when (nightscoutGrams) {
    null -> null
    typed -> "Nightscout also shows $typed g."
    else -> "Nightscout shows $nightscoutGrams g for this time. You typed $typed g."
}

private val CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
private val SAVED_WHEN = DateTimeFormatter.ofPattern("EEE MMM d, h:mm a", Locale.US)

fun encodeEstimate(record: EstimateRecord): String = listOf(
    record.receiptId,
    record.claimKey,
    record.estimate?.toString() ?: "",
    record.nutritionTableVersion,
    record.shownAt?.toString() ?: "",
    record.userGrams?.toString() ?: "",
    record.savedAt?.toString() ?: "",
    record.mode,
    record.shownPreDose.toString(),
).joinToString("\t")

fun decodeEstimate(text: String?): EstimateRecord? {
    if (text.isNullOrBlank()) return null
    val p = text.split('\t')
    if (p.size < 8) return null
    return try {
        EstimateRecord(
            p[0],
            p[1],
            p[2].toIntOrNull(),
            p[3],
            p[4].toLongOrNull(),
            p[5].toIntOrNull(),
            p[6].toLongOrNull(),
            p[7],
            p.getOrNull(8)?.toBoolean() ?: false,
        )
    } catch (_: Exception) {
        null
    }
}

fun alreadySavedLine(grams: Int, at: ZonedDateTime): String =
    "Already saved for this receipt: $grams g at ${SAVED_WHEN.format(at)}. Check AAPS before entering anything again."
private val LAST = DateTimeFormatter.ofPattern("EEE MMM d, h:mm a", Locale.US)

fun lastTimeLine(grams: Int, at: ZonedDateTime): String {
    val label = LAST.format(at)
    return "Last time you entered $grams g ($label). Your own number, not a recommendation."
}

data class LearnedMeal(
    val fingerprint: String,
    val grams: Int,
    val at: ZonedDateTime,
    val receiptId: String,
    val itemKey: String = "",
    val merchant: String = "",
)

fun earlierMeal(meals: List<LearnedMeal>, merchant: String, itemKey: String, receiptId: String): LearnedMeal? {
    if (itemKey.isBlank() || merchant.isBlank()) return null
    return meals.filter {
        it.itemKey == itemKey && it.receiptId != receiptId && norm(it.merchant) == norm(merchant)
    }.maxByOrNull { it.at.toInstant() }
}

fun encodeMeals(meals: List<LearnedMeal>): String = meals.joinToString("\n") {
    listOf(it.fingerprint, it.grams.toString(), it.at.toString(), it.receiptId, it.itemKey, it.merchant).joinToString("\t")
}

fun decodeMeals(text: String): List<LearnedMeal> = text.lines().mapNotNull { line ->
    if (line.isBlank()) return@mapNotNull null
    val p = line.split('\t')
    if (p.size < 4) return@mapNotNull null
    val grams = p[1].toIntOrNull() ?: return@mapNotNull null
    val at = try {
        ZonedDateTime.parse(p[2])
    } catch (_: Exception) {
        return@mapNotNull null
    }
    LearnedMeal(p[0], grams, at, p[3], p.getOrElse(4) { "" }, p.getOrElse(5) { "" })
}

class LearnedBook {
    private val meals = mutableListOf<LearnedMeal>()
    fun all(): List<LearnedMeal> = meals.toList()

    fun save(meal: LearnedMeal): String? {
        val prior = meals.firstOrNull { it.fingerprint == meal.fingerprint }
        if (prior != null) {
            return alreadySavedLine(prior.grams, prior.at)
        }
        meals += meal
        return null
    }
}

data class CurveOutcome(val ok: Boolean, val excluded: List<String>, val error: String?)

data class CurveRequest(
    val receiptMs: Long?,
    val carbTreatmentMs: Long?,
    val bolusMs: Long?,
    val readings: List<Pair<Long, Int>>,
    val overlap: Boolean,
    val correctionBolus: Boolean,
    val treatedLow: Boolean,
    val tempTarget: Boolean,
    val expectedSamples: Int = 48,
)

/** Carb treatment time, else bolus time, else the time printed on the receipt. Save time is not an input. */
fun anchorT0(request: CurveRequest): Long? = request.carbTreatmentMs ?: request.bolusMs ?: request.receiptMs

fun judgeCurve(request: CurveRequest): CurveOutcome {
    val t0 = anchorT0(request) ?: return CurveOutcome(false, listOf("no-anchor"), null)
    val window = request.readings.filter { (t, _) -> t in t0..(t0 + 4L * 60L * 60L * 1000L) }
    val excluded = mutableListOf<String>()
    if (request.overlap) excluded += "overlap"
    if (request.correctionBolus) excluded += "correction-bolus"
    if (request.treatedLow || window.any { it.second < 70 }) excluded += "low"
    val start = window.minByOrNull { it.first }?.second
    if (start == null || start !in 70..180) excluded += "start-range"
    if (request.tempTarget) excluded += "temp-target"
    val missing = if (request.expectedSamples <= 0) 1.0 else 1.0 - window.size.toDouble() / request.expectedSamples
    if (missing > 0.30) excluded += "cgm-gap"
    return CurveOutcome(excluded.isEmpty(), excluded, null)
}

class GlucoseLog {
    private val lines = mutableListOf<String>()
    fun record(error: Throwable) {
        lines += (error.message ?: error.javaClass.simpleName)
    }
    fun entries(): List<String> = lines.toList()
}

fun runCurveOffUi(work: () -> CurveOutcome, log: GlucoseLog, done: (CurveOutcome) -> Unit) {
    Thread {
        try {
            done(work())
        } catch (error: Exception) {
            log.record(error)
            done(CurveOutcome(false, emptyList(), error.message ?: "failed"))
        }
    }.apply { name = "cairn-glucose"; isDaemon = true }.start()
}

fun runCurveOffUi(request: CurveRequest, log: GlucoseLog, done: (CurveOutcome) -> Unit) {
    runCurveOffUi({ judgeCurve(request) }, log, done)
}

/** Text that is safe to put in a saved instance bundle. */
fun persistedReceipt(raw: String): String = redact(raw)
