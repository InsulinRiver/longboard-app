package io.insulinriver.cairn.test.shadow

import kotlin.math.round

/**
 * Port of cairn/engine.py with learning left off.
 * A repeat usual meal is still asked. The engine never asks the user for grams.
 */
data class EngineConfig(
    val modifierThresholdG: Double = 10.0,
    val skipBelowG: Double = 5.0,
    val askOnMixedMains: Boolean = true,
)

private val CHAIN_NAMES = mapOf(
    "mcdonalds" to "McDonald's",
    "wendys" to "Wendy's",
    "chick_fil_a" to "Chick-fil-A",
    "burger_king" to "Burger King",
    "sonic" to "Sonic",
    "starbucks" to "Starbucks",
)

private val ZERO_SUGAR = Regex("""\b(diet|zero sugar|coke zero)\b""", RegexOption.IGNORE_CASE)
private val FRUIT_ADDON = Regex("""\b(lime|lemon)s?\b.*\b(fruit|wedges?|slices?)\b""", RegexOption.IGNORE_CASE)
private val SUGAR_FREE_FLAVOR = Regex("""\b(diet|sugar[- ]?free|zero sugar)\b.*\b(flavou?r|add-in|syrup|shot)\b""", RegexOption.IGNORE_CASE)

val RULES = mapOf(
    "zero_sugar_drink" to "A plain diet or zero-sugar drink with no official number is counted as 0 g by rule, not by a nutrition value.",
    "zero_sugar_drink_addon" to "The user's rule: a lime wedge or fruit, or a sugar-free (diet) flavor, in a diet or zero-sugar drink is counted as 0 g and never asked about.",
    "official_addon" to "A sugared add-on is counted with the chain's own official number for it.",
    "unknown_not_counted" to "There is no official number for this item, so Longboard says its carbs are unknown and counts nothing for it instead of asking the user for grams.",
    "multiple_of_one_main" to "The order had more than one of the same main item, so Longboard asks how many were the user's instead of guessing.",
    "mixed_mains" to "The order had two or more different main items, so Longboard asks which were the user's instead of guessing.",
    "all_official" to "Longboard shows a total only when every item is answered and has an official number.",
    "inform_with_unknown" to "Longboard counted nothing it could not back with an official number, so it shows no total and names what it could not count.",
    "under_skip_floor" to "Every item had an official number (or a named zero-carb rule) and the total was under the skip floor, so Longboard sends nothing.",
    "parse_incomplete" to "The item prices, tax, and total did not all add up to the cent, so Longboard asks instead of staying quiet.",
    "error_fixed_ask" to "The receipt had nothing Longboard could show, so it does not ask a yes or no.",
)

data class FoodLine(
    val name: String,
    val qty: Int,
    val role: String,
    val carbsG: Double?,
    val source: String?,
    val rule: String?,
    val review: String? = null,
    val parent: Int? = null,
    val disposition: String = "",
    val officialName: String? = null,
)

data class EngineDecision(
    val messageId: String,
    val decision: String,
    val estCarbsG: Double?,
    val knownCarbsG: Double,
    val questions: List<String>,
    val text: String,
    val notes: List<String>,
    val rule: String,
    val reason: String,
    val uncounted: List<String>,
    val lines: List<FoodLine>,
    val mainName: String? = null,
    val mainQty: Int = 0,
    val mains: List<Pair<String, Int>> = emptyList(),
)

fun engineDecide(
    order: Order,
    nutrition: Map<String, OfficialFood>,
    itemMap: Map<Pair<String, String>, ItemMapRow>,
    modMap: Map<Pair<String, String>, ModifierMapRow>,
    cfg: EngineConfig = EngineConfig(),
    catalog: OfficialCatalog? = null,
    key1: CatalogKey1 = UnavailableKey1,
): EngineDecision {
    if (catalog != null && catalog.rows.any { it.chainId == order.chain }) {
        return decideWithOfficialCatalog(order, catalog, cfg, key1)
    }
    val chain = CHAIN_NAMES[order.chain] ?: order.chain
    val whenText = displayWhen(order)
    val questions = mutableListOf<String>()
    var known = 0.0
    val mains = linkedMapOf<String, Int>()
    val notes = mutableListOf<String>()
    val uncounted = mutableListOf<String>()
    val parts = mutableListOf<String>()
    val lines = mutableListOf<FoodLine>()
    fun note(rule: String, text: String) {
        notes += "$rule: $text"
    }
    for (it in order.items) {
        val row = itemMap[order.chain to it.name]
        val key = row?.nutritionKey ?: "UNKNOWN"
        val role = row?.role ?: ""
        if (key == "MEAL") continue
        if (role == "main") mains[it.name] = (mains[it.name] ?: 0) + it.qty
        val zeroDrink = (role == "drink" || role.isEmpty()) && ZERO_SUGAR.containsMatchIn(it.name)
        val flavorKnown = it.modifiers.any { m ->
            val mrow = modMap[order.chain to m.text]
            mrow != null && mrow.cls == "known" && mrow.nutritionKey != null && mrow.nutritionKey in nutrition
        }
        val parentIndex = lines.size
        if (key == "FLAVOR_CHOICE" && flavorKnown) {
            // carbs come from the flavor line
        } else if ((key == "UNKNOWN" || key == "FLAVOR_CHOICE" || key !in nutrition) && zeroDrink) {
            parts += "${it.qty}x ${it.name} (zero-sugar drink rule)"
            note("zero_sugar_drink", "\"${it.name}\" has no official $chain number; counted as no carbs by RULE, not by a nutrition value")
            lines += FoodLine(it.name, it.qty, if (role.isEmpty()) "drink" else role, null, null, "zero_sugar_drink", reviewNote(row?.status))
        } else if (key == "UNKNOWN" || key == "FLAVOR_CHOICE" || key !in nutrition) {
            uncounted += unknownLine("\"${it.name}\"")
            note("unknown_not_counted", "\"${it.name}\" has no official $chain number; nothing counted for it")
            lines += FoodLine(it.name, it.qty, role, null, null, "unknown_not_counted", reviewNote(row?.status))
        } else {
            val food = nutrition.getValue(key)
            known += food.carbsG * it.qty
            parts += "${it.qty}x ${it.name}"
            lines += FoodLine(it.name, it.qty, role, food.carbsG * it.qty, food.source, null, reviewNote(row?.status))
        }
        val parent = if (lines.size > parentIndex) parentIndex else null
        for (m in it.modifiers) {
            if (zeroDrink && (FRUIT_ADDON.containsMatchIn(m.text) || SUGAR_FREE_FLAVOR.containsMatchIn(m.text))) {
                note("zero_sugar_drink_addon", "\"${m.text}\" on \"${it.name}\" counted as 0 g by the user's rule (not a nutrition value)")
                lines += FoodLine(m.text, m.count * it.qty, "addon", null, null, "zero_sugar_drink_addon", reviewNote(modMap[order.chain to m.text]?.status), parent = parent)
                continue
            }
            val mrow = modMap[order.chain to m.text]
            val cls = mrow?.cls ?: "unknown_could_matter"
            if (cls == "known" && mrow?.nutritionKey != null && mrow.nutritionKey in nutrition) {
                val food = nutrition.getValue(mrow.nutritionKey)
                val g = food.carbsG * m.count * it.qty
                known += g
                parts += "${m.count * it.qty}x ${m.text}"
                lines += FoodLine(m.text, m.count * it.qty, "addon", g, food.source, null, reviewNote(mrow?.status), parent = parent)
                if (m.action == "add" && role == "drink") {
                    note("official_addon", "\"${m.text}\" counted at ${trimNum(g)} g from official $chain nutrition (${mrow.nutritionKey})")
                }
            } else if (cls == "unknown_could_matter") {
                val bound = if (mrow?.nutritionKey != null) nutrition[mrow.nutritionKey] else null
                if (bound == null || bound.carbsG * m.count * it.qty >= cfg.modifierThresholdG) {
                    uncounted += unknownLine("\"${m.text}\" on \"${it.name}\"")
                    note("unknown_not_counted", "\"${m.text}\" on \"${it.name}\": no official number for it as ordered; nothing counted")
                    lines += FoodLine(m.text, m.count * it.qty, "addon", null, null, "unknown_not_counted", reviewNote(mrow?.status), parent = parent)
                }
            }
        }
    }
    val totalMains = mains.values.sum()
    var rule: String? = null
    var mainName: String? = null
    var mainQty = 0
    if (mains.size == 1 && totalMains > 1) {
        val (name, n) = mains.entries.first()
        mainName = name
        mainQty = n
        questions.add(0, "Your order had ${n}x $name. How many were yours?")
        rule = "multiple_of_one_main"
    } else if (mains.size > 1 && cfg.askOnMixedMains) {
        val listed = mains.entries.joinToString(" and ") { (name, n) -> "${n}x $name" }
        questions.add(0, "Your order had $listed ($totalMains main items). How many were yours, and which?")
        rule = "mixed_mains"
    }
    val est = if (uncounted.isEmpty()) round1(known) else null
    val tail = uncounted.joinToString("") { "\nNot counted: $it" }
    val mainPairs = mains.entries.map { it.key to it.value }
    fun pack(decision: String, estCarbs: Double?, qs: List<String>, text: String, ruleName: String): EngineDecision =
        EngineDecision(
            messageId = order.messageId,
            decision = decision,
            estCarbsG = estCarbs,
            knownCarbsG = round1(known),
            questions = qs,
            text = text,
            notes = notes,
            rule = ruleName,
            reason = RULES.getValue(ruleName),
            uncounted = uncounted,
            lines = lines,
            mainName = mainName,
            mainQty = mainQty,
            mains = mainPairs,
        )
    if (questions.isNotEmpty()) {
        val body = questions.mapIndexed { i, q -> "${i + 1}. $q" }.joinToString("\n")
        val plural = if (questions.size > 1) "s" else ""
        val text = "$chain, $whenText: quick question$plural.\n$body$tail"
        return pack("ASK", est, questions, text, rule!!)
    }
    if (est != null && est < cfg.skipBelowG) {
        return pack(
            "SKIP",
            est,
            emptyList(),
            "(no message: $chain order at $whenText is about ${trimNum(est)} g carbs, under ${trimNum(cfg.skipBelowG)} g)",
            "under_skip_floor",
        )
    }
    val counted = if (parts.isEmpty()) "nothing on this order" else parts.joinToString(", ")
    val text = if (uncounted.isNotEmpty()) {
        "$chain, $whenText: $counted is about ${trimNum(round1(known))} g carbs, per official $chain nutrition info. Tell me if any of it wasn't yours.$tail"
    } else {
        "$chain, $whenText: $counted is about ${trimNum(est ?: 0.0)} g carbs, per official $chain nutrition info. Tell me if any of it wasn't yours."
    }
    val ruleName = if (uncounted.isNotEmpty() || lines.any { it.rule == "zero_sugar_drink" || it.rule == "zero_sugar_drink_addon" }) "inform_with_unknown" else "all_official"
    return pack("INFORM", est, emptyList(), text, ruleName)
}

private fun unknownLine(what: String) = "$what: carbs unknown, nothing was counted for it."

fun round1(n: Double): Double = round(n * 10.0) / 10.0

fun trimNum(n: Double): String = if (n % 1.0 == 0.0) n.toInt().toString() else n.toString()

private fun displayWhen(order: Order): String {
    val t = order.localTime
    val hour = t.hour % 12
    val h = if (hour == 0) 12 else hour
    val am = if (t.hour < 12) "AM" else "PM"
    return "${t.monthValue}/${t.dayOfMonth} $h:${t.minute.toString().padStart(2, '0')} $am"
}

fun wholeGrams(value: Double): Int? {
    if (value.isNaN() || value <= 0 || value > 1000) return null
    val nearest = round(value).toInt()
    if (kotlin.math.abs(value - nearest) > 0.001) return null
    return nearest
}
