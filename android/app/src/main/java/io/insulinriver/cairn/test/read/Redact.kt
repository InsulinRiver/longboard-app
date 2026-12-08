package io.insulinriver.cairn.test.read

/**
 * Masks digit runs in place. Letters on either side of a digit stay.
 * A card-shaped run of 13-19 digits is masked anywhere. Within four lines of a payment cue, runs of 4 or more digits are masked too.
 */
const val REDACTED = "[redacted]"

private val OCR = mapOf('O' to '0', 'o' to '0', 'l' to '1', 'I' to '1', 'S' to '5', 's' to '5', 'B' to '8')

private val NAME_LABEL = Regex(
    """(?i)^(card\s*holder|cardholder|cashier|server|cardmember|signature|guest|customer|name)\s*(?::|\s+-\s+)\s*(\S.*?)\s*$""",
)

private val AUTH_LABEL = Regex(
    """(?i)^(appr(?:oval)?(?:\s+code)?|app\s+code|approved|auth(?:orization)?(?:\s+code)?|auth\s*#)\s*[#:.\-]*\s*([A-Z0-9]*\d[A-Z0-9\-]*|[A-Z0-9]{4,})\s*$""",
)

private val CARD_TAIL = Regex("""(?i)(card\s+ends?\s+(?:with|in)\s+|card\s+ending\s+with\s+)\d{3,4}""")

private val AUTH_INLINE = Regex("""(?i)\b(auth(?:orization)?(?:\s+code)?|auth)\s*[#:.\-]*\s*[A-Z0-9]{4,}""")

private val NAME_LINE = Regex("""^[A-Z][A-Za-z]*\.?(?:\s+[A-Z][A-Za-z]*\.?){0,3}$""")

private val FOOD_WORD = Regex(
    """(?i)\b(no|bun|combo|upgrade|chip|cookie|fries|burger|special|brand|favorite|fav|cola|chicken|bowl|muffin|sandwich|salad|soup|tea|new|server|milk|cheese|bacon|grilled|whole|add|extra|approach|hot|chocolate|sundae|prepaid|deal|shark|wild)\b""",
)

private val PRICE = Regex("""(?<![0-9.])\d{1,6}\.\d{2}(?!\d)""")

private val CHIP_CUE = Regex("""(?i)\b(?:chip\s+read|chip\s+card|emv\s+chip|chip\s+inserted)\b""")

private val AMEX_MASK = Regex("""(?i)[x*•#]{4}[ .\-]+[x*•#]{6}[ .\-]+[x*•#\d]{5}""")

fun redact(raw: String): String {
    val lines = raw.replace("\r\n", "\n").replace('\r', '\n').split("\n").toMutableList()
    for (i in lines.indices) lines[i] = redactLabels(lines[i])
    val cue = BooleanArray(lines.size) { isPaymentCue(lines[it]) }
    for (i in lines.indices) {
        lines[i] = maskCardRuns(lines[i])
        if (near(cue, i, 4)) lines[i] = maskDigitRuns(lines[i], 4)
        lines[i] = maskLoose(lines[i])
        lines[i] = AMEX_MASK.replace(lines[i]) { keepLetters(it.value) }
    }
    maskSplitCards(lines)
    val firstWords = lines.indexOfFirst { it.any { ch -> ch.isLetter() } }
    for (i in lines.indices) {
        val words = lines[i].trim().split(Regex("""\s+"""))
        if (i == firstWords && words.size < 3) continue
        if (nameBesideCard(cue, lines, i)) lines[i] = REDACTED
    }
    return lines.joinToString("\n")
}

private val CLOUD_EMAIL = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")
private val CLOUD_PHONE = Regex("""(?<!\d)(?:\+?1[\s.\-]?)?(?:\(\d{3}\)|\d{3})[\s.\-]\d{3}[\s.\-]\d{4}(?!\d)""")
private val CLOUD_PHONE_BARE = Regex("""(?<!\d)\d{10}(?!\d)""")
private val CLOUD_NAME_LINE = Regex("""(?i)^(Name:|Customer:|Hi |Hello |Thanks,\s*).*$""")
private val CLOUD_ADDRESS_LINE = Regex("""(?i)^\s*\d{1,6}\s+[A-Za-z0-9.\s]{2,50}\b(St|Ave|Rd|Blvd|Dr|Ln|Way|Pkwy|Hwy|Ct|Pl)\.?(?:\s.*)?$""")
private val CLOUD_DEAR = Regex("""(?i)\bDear\s+[A-Za-z][A-Za-z'’.-]*(?:\s+[A-Za-z][A-Za-z'’.-]*){0,3}""")
private val CLOUD_THANKS_ORDER = Regex(
    """(?i)\bThanks for your order,\s+[A-Za-z][A-Za-z'’.-]*(?:\s+[A-Za-z][A-Za-z'’.-]*){0,3}!?""",
)
private val CLOUD_DELIVERED_TO = Regex(
    """(?i)\bDelivered\s+to:?\s+[A-Za-z][A-Za-z'’.-]*(?:\s+[A-Za-z][A-Za-z'’.-]*){0,3}""",
)
private val CLOUD_SHIP_TO = Regex("""(?i)\b(Ship\s+to|Deliver\s+to)\s+\S.*""")
private val CLOUD_CITY_ZIP = Regex("""(?i)^[A-Za-z][A-Za-z .'-]{1,40},?\s+[A-Z]{2}\s+\d{5}(?:-\d{4})?\s*$""")
/** Order ids only. A menu line such as "Order Spicy Chicken Sandwich" is not an id. */
private val CLOUD_ORDER = Regex(
    """(?i)\b(?:Order\s*#|Transaction\s*#?|Check\s*#)\s*[:\-]?\s*[A-Za-z0-9\-]{3,}|\bOrder\s*[:#-]?\s*\d[A-Za-z0-9\-]{2,}""",
)
private val CLOUD_URL_QUERY = Regex("""(https?://[^/\s?]+)[^\s]*\?[^\s]*""")

/** Redacts PII before optional cloud model parsing while preserving item lines, quantities, sizes, and prices. */
fun redactForCloud(raw: String): String {
    val base = redact(raw)
    return base.split("\n").joinToString("\n") { line ->
        val trimmed = line.trim()
        when {
            CLOUD_NAME_LINE.matches(trimmed) -> {
                val cue = CLOUD_NAME_LINE.find(trimmed)?.groupValues?.get(1).orEmpty().trimEnd()
                "$cue [name]"
            }
            CLOUD_ADDRESS_LINE.matches(trimmed) -> "[address]"
            CLOUD_CITY_ZIP.matches(trimmed) -> "[address]"
            else -> line
                .replace(CLOUD_DEAR, "Dear [name]")
                .replace(CLOUD_THANKS_ORDER, "Thanks for your order, [name]")
                .replace(CLOUD_DELIVERED_TO) { match ->
                    if (match.value.contains(":")) "Delivered to: [name]" else "Delivered to [name]"
                }
                .replace(CLOUD_SHIP_TO) { "${it.groupValues[1]} [address]" }
                .replace(CLOUD_EMAIL, "[email]")
                .replace(CLOUD_PHONE, "[phone]")
                .replace(CLOUD_PHONE_BARE, "[phone]")
                .replace(CLOUD_ORDER, "[order]")
                .replace(CLOUD_URL_QUERY) { it.groupValues[1] }
        }
    }
}

fun looksLikeCard(line: String): Boolean = isPaymentCue(line)

private fun isPaymentCue(line: String): Boolean {
    val low = line.lowercase()
    if (CHIP_CUE.containsMatchIn(low)) return true
    val brand = Regex("""visa|mastercard|amex|american\s*express|v1sa|vi5a|mastercaro|amfx|\bmc\b""").containsMatchIn(low)
    val secret = Regex("""\d{4}|[xX*#•]{2,}""").containsMatchIn(line)
    if (brand && secret) return true
    if (Regex("""(?i)^(visa|mastercard|amex|mc|debit)$""").matches(line.trim())) return true
    if (Regex("""(?i)\b(acct|account|ending|last\s*4|cardmember|signature)\b""").containsMatchIn(low)) return true
    if (Regex("""(?i)^(auth|appr|approved|app\s+code|approval)\b""").containsMatchIn(line.trim()) && line.any { it.isDigit() }) return true
    if (Regex("""(?i)\bpaid\b|card\d|[xX]\d{4}""").containsMatchIn(line) && !Regex("""(?i)x2000""").containsMatchIn(line)) return true
    if (Regex("""[xX*#•]{4,}""").containsMatchIn(line) && line.any { it.isDigit() }) return true
    return false
}

private fun near(flags: BooleanArray, index: Int, reach: Int): Boolean {
    for (delta in -reach..reach) {
        val j = index + delta
        if (j in flags.indices && flags[j]) return true
    }
    return false
}

private fun nameBesideCard(cue: BooleanArray, lines: List<String>, index: Int): Boolean {
    val line = lines[index].trim()
    if (!isPersonName(line)) return false
    for (delta in -4..4) {
        if (delta == 0) continue
        val j = index + delta
        if (j in cue.indices && cue[j]) return true
    }
    return false
}

private fun isPersonName(line: String): Boolean {
    if (FOOD_WORD.containsMatchIn(line)) return false
    if (line.any { it.isDigit() }) return false
    return NAME_LINE.matches(line)
}

private fun redactLabels(line: String): String {
    val named = NAME_LABEL.replace(line) { match ->
        val gap = if (match.value.contains(" - ")) " - " else ": "
        match.groupValues[1] + gap + REDACTED
    }
    val tailed = CARD_TAIL.replace(named) { it.groupValues[1] + REDACTED }
    val coded = AUTH_INLINE.replace(tailed) { REDACTED }
    return AUTH_LABEL.replace(coded) { match ->
        match.groupValues[1] + " " + REDACTED
    }
}

private fun maskLoose(line: String): String {
    var out = Regex("""(?i)(?<![A-Za-z0-9])[xX](\d{4})(?!\d)""").replace(line) { match ->
        if (match.groupValues[1] == "2000") match.value else match.value.replace(match.groupValues[1], REDACTED)
    }
    out = Regex("""\.{2,}(\d{4})(?!\d)|…(\d{4})(?!\d)""").replace(out) { REDACTED }
    return out
}

private fun keepLetters(masked: String): String = REDACTED

private fun maskCardRuns(line: String): String {
    if (isGroceryUpc(line)) return line
    return maskGrouped(line, 13, 19)
}

private fun maskDigitRuns(line: String, minDigits: Int): String = maskGrouped(line, minDigits, Int.MAX_VALUE)

private fun isGroceryUpc(line: String): Boolean {
    val digits = Regex("""\d+""").findAll(line).map { it.value }.toList()
    return digits.any { it.length == 12 } && digits.any { it.length in 1..3 }
}

private fun maskGrouped(line: String, minDigits: Int, maxDigits: Int): String {
    val blanked = PRICE.replace(line) { " ".repeat(it.value.length) }.toCharArray()
    val kill = BooleanArray(blanked.size)
    var i = 0
    while (i < blanked.size) {
        if (asDigit(blanked, i) == null) {
            i++
            continue
        }
        val indexes = mutableListOf<Int>()
        while (i < blanked.size) {
            if (asDigit(blanked, i) != null) {
                indexes += i
                i++
            } else if (indexes.isNotEmpty() && blanked[i] in " .-") {
                var k = i
                while (k < blanked.size && blanked[k] in " .-") k++
                if (k < blanked.size && asDigit(blanked, k) != null) i++ else break
            } else {
                break
            }
        }
        if (indexes.size in minDigits..maxDigits) for (at in indexes) kill[at] = true
    }
    if (kill.none { it }) return line
    val original = line.toCharArray()
    return buildString {
        var open = false
        for (n in original.indices) {
            if (!kill[n]) {
                append(original[n])
                open = false
            } else if (!open) {
                append(REDACTED)
                open = true
            }
        }
    }
}

private fun maskSplitCards(lines: MutableList<String>) {
    fun take(index: Int) {
        lines[index] = maskDigitRuns(lines[index], 4)
    }
    var i = 0
    while (i < lines.size) {
        if (!mostlyDigits(lines[i])) {
            i++
            continue
        }
        var j = i
        var count = 0
        while (j < lines.size && mostlyDigits(lines[j])) {
            count += digitCount(lines[j])
            j++
        }
        if (count in 12..19) for (k in i until j) take(k)
        i = maxOf(j, i + 1)
    }
    for (i in lines.indices) {
        val partner = when {
            i + 1 < lines.size && cardHalves(lines[i], lines[i + 1]) -> i + 1
            i + 2 < lines.size && cardHalves(lines[i], lines[i + 2]) && lines[i + 1].none { it.isDigit() } -> i + 2
            else -> -1
        }
        if (partner >= 0) {
            take(i)
            take(partner)
        }
    }
}

private fun cardHalves(left: String, right: String): Boolean {
    if (!mostlyDigits(left) || !mostlyDigits(right)) return false
    val count = digitCount(left) + digitCount(right)
    return count in 12..19
}

private fun mostlyDigits(line: String): Boolean {
    val t = line.trim()
    if (t.isEmpty()) return false
    if (t.any { it.isLetter() && asDigit(t.toCharArray(), t.indexOf(it)) == null && OCR[it] == null }) return false
    return digitCount(t) >= 4 && t.all { it.isDigit() || it == ' ' || it == '.' || it == '-' || OCR[it] != null }
}

private fun digitCount(line: String): Int {
    val chars = line.toCharArray()
    return chars.indices.count { asDigit(chars, it) != null }
}

private fun asDigit(chars: CharArray, index: Int): Char? {
    val c = chars[index]
    if (c.isDigit()) return c
    val mapped = OCR[c] ?: return null
    val prev = if (index > 0) chars[index - 1] else ' '
    val next = if (index + 1 < chars.size) chars[index + 1] else ' '
    fun wordLetter(ch: Char) = ch.isLetter() && OCR[ch] == null
    if (wordLetter(prev) || wordLetter(next)) return null
    return mapped
}

fun luhn(digits: String): Boolean {
    if (digits.length !in 13..19 || digits.any { !it.isDigit() }) return false
    var sum = 0
    var alt = false
    for (ch in digits.reversed()) {
        var n = ch.digitToInt()
        if (alt) {
            n *= 2
            if (n > 9) n -= 9
        }
        sum += n
        alt = !alt
    }
    return sum % 10 == 0
}
