package io.insulinriver.cairn.test.shadow

/**
 * The only pre-dose total. The card and the notification both call this.
 * Answers are keyed by line id only. An add-on counts only with its parent line.
 * A missing answer, a missing citation, or an unknown line yields no total.
 */
object ShowGrams {
    fun preDoseTotal(lines: List<FoodLine>, answers: Map<String, Int>): Int? = view(lines, answers).total

    fun view(lines: List<FoodLine>, answers: Map<String, Int>): PreDose {
        val claimed = ArrayList<Pair<FoodLine, Int>>()
        val missing = ArrayList<String>()
        for ((index, line) in lines.withIndex()) {
            if (priceOnly(line)) {
                missing += "${line.name} is not a food line"
                continue
            }
            if (line.rule == "unknown_not_counted" || line.rule == "zero_sugar_drink" || line.rule == "zero_sugar_drink_addon") {
                missing += "${line.name} has no official number"
                continue
            }
            if (line.role == "addon" && line.parent != null && line.parent in lines.indices) {
                val parentCount = countOf(lines[line.parent], line.parent, answers)
                if (parentCount == null) {
                    missing += "${line.name} is waiting on ${lines[line.parent].name}"
                } else {
                    val parentQty = lines[line.parent].qty.coerceAtLeast(1)
                    claimed += line to (line.qty * parentCount / parentQty).coerceIn(0, line.qty)
                }
                continue
            }
            val count = countOf(line, index, answers)
            if (count == null) missing += "${line.name} is unanswered" else claimed += line to count
        }
        val shown = claimed.map { (line, count) ->
            val unit = perUnitGrams(line)
            val grams = when {
                line.source == null || unit == null -> null
                count == 0 -> 0
                else -> wholeGrams(unit * count)
            }
            GramLine(line.name, count, grams, line.source)
        }
        if (shown.any { it.grams == null }) missing += "A line has no official number"
        val blocked = missing.isNotEmpty() || shown.isEmpty()
        val total = if (blocked) null else shown.sumOf { it.grams ?: 0 }
        return PreDose(shown, total, missing.isNotEmpty(), missing)
    }

    /** True when a non-null total has every line answered or excluded, and none are unknown. */
    fun settled(lines: List<FoodLine>, answers: Map<String, Int>): Boolean {
        if (preDoseTotal(lines, answers) == null) return false
        if (lines.any {
                it.rule == "unknown_not_counted" || it.rule == "zero_sugar_drink" ||
                    it.rule == "zero_sugar_drink_addon" || priceOnly(it)
            }
        ) return false
        return lines.withIndex().all { (index, line) ->
            val excluded = line.role == "addon" && line.parent != null
            excluded || countOf(line, index, answers) != null
        }
    }
}

data class GramLine(val name: String, val count: Int, val grams: Int?, val source: String?)

data class PreDose(val lines: List<GramLine>, val total: Int?, val waiting: Boolean, val missing: List<String> = emptyList())

fun lineId(index: Int) = index.toString()

fun countOf(line: FoodLine, index: Int, answers: Map<String, Int>): Int? {
    val raw = answers[lineId(index)] ?: return null
    return raw.coerceIn(0, line.qty.coerceAtLeast(0))
}

fun priceOnly(line: FoodLine) = line.name.matches(Regex("""\d+\.\d{2}"""))

fun sideQuestion(line: FoodLine): String {
    val ask = "${line.name} ×${line.qty}. How many were yours?"
    return if (line.role == "drink" && line.source == null) "$ask\nNo official carbs for this drink." else ask
}

fun gramBreakdown(line: GramLine): String {
    val each = if (line.count > 0 && line.grams != null) line.grams / line.count else line.grams
    return "${line.name} ${line.count} × ${each} g"
}

fun encodeLineAnswers(answers: Map<String, Int>): String =
    answers.entries.filter { it.key.toIntOrNull() != null }.sortedBy { it.key.toInt() }.joinToString(",") { "${it.key}=${it.value}" }

fun decodeLineAnswers(raw: String?): Map<String, Int> {
    if (raw.isNullOrBlank() || "=" !in raw) return emptyMap()
    return raw.split(",").mapNotNull { part ->
        val bits = part.split("=")
        val n = bits.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
        if (bits[0].toIntOrNull() == null) return@mapNotNull null
        bits[0] to n
    }.toMap()
}

/** All mine and Yes claim every main at its own receipt quantity, by line id. */
fun mainClaim(lines: List<FoodLine>): Map<String, Int> {
    val map = mutableMapOf<String, Int>()
    lines.forEachIndexed { index, line ->
        if (line.role == "main") map[lineId(index)] = line.qty
    }
    return map
}

fun mealAnswers(row: DecisionRow, lines: List<FoodLine>): Map<String, Int> {
    val stored = try {
        decodeLineAnswers(org.json.JSONObject(row.detail).optString("lines", ""))
    } catch (_: Exception) {
        emptyMap()
    }
    val choice = row.answer
    if (choice == "all" || choice == "yes") return mainClaim(lines) + stored
    if (choice != null && "=" in choice) return decodeLineAnswers(choice)
    if (choice == null && stored.isNotEmpty()) return stored
    if (choice == null) return emptyMap()
    if (choice.startsWith("only:")) {
        val name = choice.removePrefix("only:")
        val map = mutableMapOf<String, Int>()
        lines.forEachIndexed { index, line ->
            if (line.role == "main") map[lineId(index)] = if (line.name == name) line.qty else 0
        }
        return map
    }
    if (choice.startsWith("count:")) {
        val parts = choice.split(":")
        val key = parts.getOrNull(1) ?: return stored
        val n = parts.getOrNull(2)?.toIntOrNull() ?: return stored
        val indexed = key.toIntOrNull()
        if (indexed != null && indexed in lines.indices) return stored + (lineId(indexed) to n.coerceIn(0, lines[indexed].qty))
        return stored + distribute(lines, key, n, othersZero = true)
    }
    val n = choice.toIntOrNull() ?: return stored
    val main = lines.firstOrNull { it.role == "main" } ?: return stored
    return distribute(lines, main.name, n, othersZero = false)
}

fun distribute(lines: List<FoodLine>, name: String, count: Int, othersZero: Boolean): Map<String, Int> {
    val map = mutableMapOf<String, Int>()
    var left = count.coerceAtLeast(0)
    lines.forEachIndexed { index, line ->
        if (line.role == "main" && line.name == name) {
            val give = left.coerceAtMost(line.qty.coerceAtLeast(0))
            map[lineId(index)] = give
            left -= give
        } else if (othersZero && line.role == "main") {
            map[lineId(index)] = 0
        }
    }
    return map
}
