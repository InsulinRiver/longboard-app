package io.insulinriver.cairn.test.shadow

import java.time.Instant

/**
 * One receipt becomes ASK, INFORM, SKIP, or ERROR.
 * ERROR is shown as the fixed ASK. A receipt that does not add up to the cent is ASK.
 * Official grams are the only grams that can reach the shadow card.
 */
data class Assessed(
    val outcome: String,
    val shownAs: String,
    val rule: String,
    val reason: String,
    val question: String?,
    val engine: EngineDecision?,
    val order: Order?,
    val lines: List<FoodLine>,
    val choices: List<MealChoice>,
)

data class MealChoice(val id: String, val label: String)

data class TapOutcome(
    val allowed: Boolean,
    val text: String,
    val grams: Int?,
    val source: String?,
    val openAaps: Boolean,
    val offerSaveUsual: Boolean,
    val shadow: String?,
    val copyLabel: String?,
    val copyEnabled: Boolean,
    val reason: String,
    val allOfficial: Boolean = false,
    val followUpName: String? = null,
    val followUpCount: Int = 0,
    val lineAnswers: String = "",
    val breakdown: String = "",
)

fun assess(
    rec: Receipt,
    nutrition: Map<String, OfficialFood>,
    itemMap: Map<Pair<String, String>, ItemMapRow>,
    modMap: Map<Pair<String, String>, ModifierMapRow>,
    lookup: OfficialLookup? = null,
    catalog: OfficialCatalog? = null,
    key1: CatalogKey1 = UnavailableKey1,
): Assessed {
    val order = try {
        parse(rec)
    } catch (_: ParseException) {
        return fixedAsk("ERROR", "error_fixed_ask", null, emptyList())
    }
    val enriched = enrichOfficial(order, nutrition, itemMap, modMap, lookup)
    val covered = catalog?.rows?.any { it.chainId == order.chain } == true
    val active = if (covered) catalog else null
    if (active == null && !addsUp(order)) {
        val engine = try {
            engineDecide(order, enriched.first, enriched.second, enriched.third, catalog = active, key1 = key1)
        } catch (_: Exception) {
            null
        }
        val shownItems = order.items.ifEmpty { engine?.lines?.map { Item(it.name, it.qty) }.orEmpty() }
        if (shownItems.isEmpty()) return unreadable(order)
        return Assessed(
            outcome = "ASK",
            shownAs = "ASK",
            rule = "parse_incomplete",
            reason = RULES.getValue("parse_incomplete"),
            question = questionBlock(order.copy(items = shownItems), "email"),
            engine = engine,
            order = order,
            lines = engine?.lines ?: emptyList(),
            choices = listOf(MealChoice("yes", "Yes"), MealChoice("no", "No")),
        )
    }
    val engine = try {
        engineDecide(order, enriched.first, enriched.second, enriched.third, catalog = active, key1 = key1)
    } catch (_: Exception) {
        return fixedAsk("ERROR", "error_fixed_ask", order, emptyList())
    }
    if (engine.rule.isBlank() || engine.reason.isBlank() || engine.decision !in setOf("ASK", "INFORM", "SKIP")) {
        return fixedAsk("ERROR", "error_fixed_ask", order, engine.lines)
    }
    val officialPartial = engine.lines.any { it.carbsG != null && it.source != null && it.rule == null }
    val uncountedLine = engine.lines.any { it.rule == "unknown_not_counted" }
    val choices = when {
        engine.rule == "multiple_of_one_main" -> (1..engine.mainQty).map { MealChoice(it.toString(), it.toString()) } + MealChoice("none", "None")
        engine.rule == "mixed_mains" -> mixedChoices(engine.mains)
        engine.decision == "INFORM" && officialPartial && uncountedLine -> listOf(MealChoice("yes", "Yes"), MealChoice("no", "No"))
        else -> emptyList()
    }
    val askPartial = engine.decision == "INFORM" && officialPartial && uncountedLine
    return Assessed(
        outcome = if (askPartial) "ASK" else engine.decision,
        shownAs = if (askPartial) "ASK" else engine.decision,
        rule = engine.rule,
        reason = engine.reason,
        question = when {
            askPartial -> questionBlock(order, "email")
            engine.questions.isEmpty() -> null
            engine.rule == "multiple_of_one_main" -> questionBlock(order, "email", engine.mainName)
            engine.rule == "mixed_mains" -> questionBlock(order, "email", mixed = true)
            else -> questionBlock(order, "email")
        },
        engine = engine,
        order = order,
        lines = engine.lines,
        choices = choices,
    )
}

private fun unreadable(order: Order?) = Assessed(
    outcome = "ERROR",
    shownAs = "INFORM",
    rule = "error_fixed_ask",
    reason = RULES.getValue("error_fixed_ask"),
    question = UNREADABLE,
    engine = null,
    order = order,
    lines = emptyList(),
    choices = emptyList(),
)

private fun fixedAsk(outcome: String, rule: String, order: Order?, lines: List<FoodLine>): Assessed {
    val items = order?.items.orEmpty().ifEmpty { lines.map { Item(it.name, it.qty) } }
    if (items.isEmpty()) return unreadable(order)
    val shown = order?.copy(items = items) ?: return unreadable(null)
    return Assessed(
        outcome = outcome,
        shownAs = "ASK",
        rule = rule,
        reason = RULES.getValue(rule),
        question = questionBlock(shown, "email"),
        engine = null,
        order = order,
        lines = lines,
        choices = listOf(MealChoice("yes", "Yes"), MealChoice("no", "No")),
    )
}

internal fun mixedChoices(mains: List<Pair<String, Int>>): List<MealChoice> {
    val only = mains.map { (name, _) -> MealChoice("only:$name", "Only $name") }
    return only + MealChoice("all", "All mine") + MealChoice("none", "None")
}

/** After "Only X" on a mixed order with N > 1, the buttons are the count. */
fun choicesFor(row: DecisionRow, looked: Assessed?): List<Pair<String, String>> {
    if (row.answer.isNullOrBlank()) {
        val sideCount = Regex("""×(\d+)\. How many were yours\?""").find(row.question)?.groupValues?.get(1)?.toIntOrNull()
        if (sideCount != null) return (0..sideCount).map { it.toString() to it.toString() }
        val count = Regex("""How many of the (\d+) .+ were yours\?""").find(row.question)?.groupValues?.get(1)?.toIntOrNull()
        if (count != null && count >= 1) {
            return (0..count).map { it.toString() to it.toString() }
        }
    }
    return looked?.choices?.map { it.id to it.label } ?: emptyList()
}

/** Buttons for an open ASK. If the re-parsed choice list is empty, Yes and No still show. */
fun visibleChoices(shownAs: String, answer: String?, choices: List<Pair<String, String>>): List<Pair<String, String>> {
    if (!shownAs.equals("ASK", ignoreCase = true) || !answer.isNullOrBlank()) return emptyList()
    if (choices.isNotEmpty()) return choices
    return listOf("yes" to "Yes", "no" to "No")
}

fun lineText(line: FoodLine, final: Boolean = true): String {
    if (line.role == "addon" && (line.source == null || line.carbsG == null) && line.rule != "zero_sugar_drink" && line.rule != "zero_sugar_drink_addon") return "${line.name}: uncounted"
    if (line.source != null && line.carbsG != null && line.qty > 0) {
        val each = line.carbsG / line.qty
        val body = "${line.name}: " + io.insulinriver.cairn.test.read.officialQtyLine(line.qty, each, final) + " · ${line.source}"
        return if (line.review.isNullOrBlank()) body else "$body · ${line.review}"
    }
    return if (line.rule == "zero_sugar_drink" || line.rule == "zero_sugar_drink_addon") "${line.name}: No official number yet" else io.insulinriver.cairn.test.read.OFFICIAL_UNKNOWN
}

data class Share(
    val grams: Int?,
    val source: String?,
    val includesAllOfficial: Boolean,
    val followUpName: String? = null,
    val followUpCount: Int = 0,
    val lines: List<String> = emptyList(),
    val askText: String? = null,
    val savedAnswers: Map<String, Int> = emptyMap(),
    val missing: String = "",
    val partialGrams: Int? = null,
    val partialNames: List<String> = emptyList(),
    val uncountedNames: List<String> = emptyList(),
)

/** Per-unit grams of this row. The divisor is this line's own quantity, never a total across lines. */
fun perUnitGrams(line: FoodLine): Double? {
    val grams = line.carbsG ?: return null
    if (line.qty <= 0) return null
    return grams / line.qty
}

private fun companions(lines: List<FoodLine>, mainName: String?): List<FoodLine> =
    lines.filter { it.name != mainName && (it.role == "side" || it.role == "drink" || it.role == "addon" || it.role.isEmpty()) }

/** Grams for the items the tap named. Each claimed line is its own per-unit grams times the count the user chose. */
fun shareFor(assessed: Assessed, choiceId: String, prior: Map<String, Int> = emptyMap()): Share {
    val lines = assessed.lines
    val saved = prior.toMutableMap()
    if (assessed.rule == "parse_incomplete" || assessed.rule == "error_fixed_ask") {
        return Share(null, null, false)
    }
    if (choiceId == "none" || choiceId == "no") return Share(null, null, false)
    val claims = mutableListOf<Pair<FoodLine, Int>>()
    if (choiceId.startsWith("count:")) {
        val parts = choiceId.split(":")
        val name = parts.getOrNull(1) ?: return Share(null, null, false)
        val n = parts.getOrNull(2)?.toIntOrNull() ?: return Share(null, null, false)
        val indexed = name.toIntOrNull()
        if (indexed != null && indexed in lines.indices) {
            saved[lineId(indexed)] = n.coerceIn(0, lines[indexed].qty)
        } else {
            saved += distribute(lines, name, n, othersZero = true)
        }
    } else if (assessed.rule == "multiple_of_one_main" && choiceId.toIntOrNull() != null) {
        val name = assessed.engine?.mainName ?: return Share(null, null, false)
        val cap = lines.filter { it.name == name && it.role == "main" }.sumOf { it.qty }.coerceAtLeast(0)
        saved += distribute(lines, name, choiceId.toInt().coerceIn(0, cap), othersZero = false)
    } else if (assessed.rule == "mixed_mains" && choiceId.startsWith("only:")) {
        val name = choiceId.removePrefix("only:")
        val n = lines.filter { it.name == name && it.role == "main" }.sumOf { it.qty }
        if (n > 1) return Share(null, null, false, followUpName = name, followUpCount = n)
        saved += distribute(lines, name, n, othersZero = true)
    } else if ((assessed.rule == "mixed_mains" && (choiceId == "all" || choiceId == "yes")) || choiceId == "all" || choiceId == "yes") {
        saved += mainClaim(lines)
        if (saved.isEmpty()) saved += nonMainClaim(lines)
    } else {
        return Share(null, null, false)
    }
    lines.forEachIndexed { index, line ->
        val count = countOf(line, index, saved) ?: return@forEachIndexed
        claims += line to count
    }
    if (saved.isEmpty()) return Share(null, null, false)
    val next = lines.withIndex().firstOrNull { (index, line) ->
        (line.role == "side" || line.role == "drink") && line.rule != "zero_sugar_drink" && countOf(line, index, saved) == null
    }
    if (next != null) {
        val (index, line) = next
        val text = sideQuestion(line)
        return Share(null, null, false, followUpName = lineId(index), followUpCount = line.qty, askText = text, savedAnswers = saved)
    }
    val dose = ShowGrams.view(lines, saved)
    val breakdown = if (dose.total == null) emptyList() else dose.lines.map { gramBreakdown(it) }
    val source = dose.lines.mapNotNull { it.source }.distinct().joinToString("; ").ifBlank { null }
    val official = dose.lines.filter { (it.grams ?: 0) > 0 }
    val partial = if (official.isEmpty()) null else official.sumOf { it.grams ?: 0 }
    return Share(
        dose.total,
        source,
        dose.total != null,
        lines = breakdown,
        savedAnswers = saved,
        missing = dose.missing.joinToString(". "),
        partialGrams = partial,
        partialNames = official.map { it.name },
        uncountedNames = uncountedNames(lines, saved),
    )
}

/** Yes on an order with no main still claims each drink and side. Add-ons follow their parent. */
private fun nonMainClaim(lines: List<FoodLine>): Map<String, Int> {
    val map = mutableMapOf<String, Int>()
    lines.forEachIndexed { index, line ->
        if (line.role != "addon" && line.role != "main") map[lineId(index)] = line.qty
    }
    return map
}

private fun uncountedNames(lines: List<FoodLine>, answers: Map<String, Int>): List<String> {
    val out = mutableListOf<String>()
    for ((index, line) in lines.withIndex()) {
        if (line.rule != "unknown_not_counted") continue
        if (line.role == "addon" && line.parent != null && line.parent in lines.indices) {
            val parentCount = countOf(lines[line.parent], line.parent, answers)
            if (parentCount == null || parentCount > 0) out += line.name
            continue
        }
        val count = countOf(line, index, answers)
        if (count == null || count > 0) out += line.name
    }
    return out.distinct()
}

internal fun joinNames(names: List<String>): String = when (names.size) {
    0 -> ""
    1 -> names[0]
    2 -> "${names[0]} and ${names[1]}"
    else -> names.dropLast(1).joinToString(", ") + ", and " + names.last()
}

/** Official partial plus the uncounted names, or the uncounted names alone. Never a complete total. */
fun partialOfficialText(partialGrams: Int?, partialNames: List<String>, uncounted: List<String>): String? {
    if (uncounted.isEmpty()) return null
    val left = joinNames(uncounted)
    if (partialGrams != null && partialNames.isNotEmpty()) {
        return "Official so far: $partialGrams g (${joinNames(partialNames)}). Count $left yourself in AAPS."
    }
    return "Count $left yourself in AAPS."
}

fun onTap(
    assessed: Assessed,
    choiceId: String,
    entryId: String,
    proposedAt: Instant,
    now: Instant,
    tapId: String,
    tapDevice: String,
    thisDevice: String,
    usedTapIds: Set<String>?,
    writtenEntryIds: Set<String>?,
    lineAnswers: Map<String, Int> = emptyMap(),
): TapOutcome {
    val refused = { reason: String ->
        TapOutcome(false, refusalText(reason), null, null, false, false, null, null, false, reason)
    }
    if (tapDevice.isBlank() || tapDevice != thisDevice) return refused("wrong_device")
    if (!questionOpen(proposedAt, now)) return refused("stale_tap")
    if (assessed.shownAs != "ASK") return refused("inform_never_writes")
    if (writtenEntryIds != null && entryId in writtenEntryIds) return refused("entry_already_written")
    val share = shareFor(assessed, choiceId, lineAnswers)
    if (share.followUpName != null) {
        val question = share.askText ?: "How many of the ${share.followUpCount} ${share.followUpName} were yours?"
        val reason = if (share.askText != null) "ask_side" else "ask_count"
        return TapOutcome(false, question, null, null, false, false, null, null, false, reason, followUpName = share.followUpName, followUpCount = share.followUpCount, lineAnswers = encodeLineAnswers(share.savedAnswers))
    }
    val grams = share.grams
    if (grams == null || !share.includesAllOfficial) {
        val closed = choiceId == "none" || choiceId == "no"
        val partialText = if (!closed && assessed.rule != "parse_incomplete" && assessed.rule != "error_fixed_ask") {
            partialOfficialText(share.partialGrams, share.partialNames, share.uncountedNames)
        } else {
            null
        }
        if (partialText != null) {
            return TapOutcome(
                allowed = false,
                text = partialText,
                grams = null,
                source = null,
                openAaps = true,
                offerSaveUsual = false,
                shadow = null,
                copyLabel = null,
                copyEnabled = false,
                reason = "count_yourself",
                allOfficial = false,
                lineAnswers = encodeLineAnswers(share.savedAnswers),
            )
        }
        val text = when {
            assessed.rule == "parse_incomplete" -> "The receipt did not add up to the cent. Nothing opened."
            assessed.rule == "error_fixed_ask" -> "Longboard could not read a carb total. Nothing opened."
            choiceId == "none" || choiceId == "no" -> "Marked as not yours. Nothing opened."
            share.missing.isNotBlank() -> "No total yet. ${share.missing}"
            else -> "No total yet."
        }
        return TapOutcome(false, text, null, null, false, false, null, null, false, if (closed) "no_grams" else "no_total", lineAnswers = encodeLineAnswers(share.savedAnswers))
    }
    val mealAt = assessed.order?.localTime?.toInstant() ?: return refused("unknown_entry_time")
    val verdict = decide(
        ProposedEntry(entryId, grams, mealAt, proposedAt),
        Tap(tapId, entryId, grams, mealAt, now, TAP_YES, SOURCE_USER),
        MODE_ASK,
        now,
        usedTapIds,
        writtenEntryIds,
    )
    if (verdict.decision != "ALLOW") return refused(verdict.reason)
    return TapOutcome(
        allowed = true,
        text = SHADOW_LABEL,
        grams = grams,
        source = share.source,
        openAaps = true,
        offerSaveUsual = true,
        shadow = SHADOW_LABEL,
        copyLabel = copyButtonLabel(grams),
        copyEnabled = COPY_GRAMS_ENABLED,
        reason = "ok",
        allOfficial = share.includesAllOfficial,
        lineAnswers = encodeLineAnswers(share.savedAnswers),
        breakdown = share.lines.joinToString("\n"),
    )
}

fun usualSignature(order: Order): String {
    val parts = order.items.map { "${it.qty}|${it.name.trim().lowercase()}" }.sorted()
    return order.chain + ":" + parts.joinToString(",")
}

fun quietUsualText(name: String): String = "Your usual $name. Still asking. $ANSWER_ON_PHONE"
