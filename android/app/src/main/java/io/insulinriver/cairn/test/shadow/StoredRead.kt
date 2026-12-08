package io.insulinriver.cairn.test.shadow

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneOffset

const val RESOLVED_KEY = "resolved"

fun awaitingRead(assessed: Assessed): Boolean =
    assessed.engine?.notes?.any { it == "key1_awaiting" } == true

fun withResolved(detail: String, assessed: Assessed): String {
    val obj = try {
        if (detail.isBlank()) JSONObject() else JSONObject(detail)
    } catch (_: Exception) {
        JSONObject()
    }
    obj.put(RESOLVED_KEY, encodeAssessed(assessed))
    return obj.toString()
}

fun assessedFromStored(detail: String, receipt: Receipt): Assessed? {
    val raw = try {
        JSONObject(detail).optJSONObject(RESOLVED_KEY)
    } catch (_: Exception) {
        null
    } ?: return null
    return decodeAssessed(raw, receipt)
}

/** No stored resolution. The tap path shows no number and does not call a reader. */
fun failClosedAssessed(receipt: Receipt): Assessed = Assessed(
    outcome = "INFORM",
    shownAs = "INFORM",
    rule = "inform_with_unknown",
    reason = RULES.getValue("inform_with_unknown"),
    question = null,
    engine = null,
    order = null,
    lines = emptyList(),
    choices = emptyList(),
)

private fun encodeAssessed(assessed: Assessed): JSONObject {
    val lines = JSONArray()
    for (line in assessed.lines) lines.put(encodeLine(line))
    val choices = JSONArray()
    for (choice in assessed.choices) {
        choices.put(JSONObject().put("id", choice.id).put("label", choice.label))
    }
    val mains = JSONArray()
    val pairs = assessed.engine?.mains.orEmpty()
    for ((name, qty) in pairs) mains.put(JSONObject().put("name", name).put("qty", qty))
    return JSONObject()
        .put("outcome", assessed.outcome)
        .put("shownAs", assessed.shownAs)
        .put("rule", assessed.rule)
        .put("reason", assessed.reason)
        .put("question", assessed.question ?: "")
        .put("mainName", assessed.engine?.mainName ?: "")
        .put("mainQty", assessed.engine?.mainQty ?: 0)
        .put("orderEpoch", assessed.order?.localTime?.toInstant()?.toEpochMilli() ?: -1L)
        .put("chain", assessed.order?.chain ?: "")
        .put("lines", lines)
        .put("choices", choices)
        .put("mains", mains)
        .put("notes", JSONArray(assessed.engine?.notes.orEmpty()))
}

private fun encodeLine(line: FoodLine): JSONObject = JSONObject()
    .put("name", line.name)
    .put("qty", line.qty)
    .put("role", line.role)
    .put("carbs", if (line.carbsG == null) JSONObject.NULL else line.carbsG)
    .put("source", line.source ?: "")
    .put("rule", line.rule ?: "")
    .put("review", line.review ?: "")
    .put("parent", if (line.parent == null) JSONObject.NULL else line.parent)
    .put("disposition", line.disposition)
    .apply { if (!line.officialName.isNullOrBlank()) put("official", line.officialName) }

private fun decodeAssessed(raw: JSONObject, receipt: Receipt): Assessed? {
    val lineArray = raw.optJSONArray("lines") ?: return null
    val lines = ArrayList<FoodLine>(lineArray.length())
    for (index in 0 until lineArray.length()) {
        val row = lineArray.optJSONObject(index) ?: return null
        lines += decodeLine(row)
    }
    val choiceArray = raw.optJSONArray("choices") ?: JSONArray()
    val choices = ArrayList<MealChoice>(choiceArray.length())
    for (index in 0 until choiceArray.length()) {
        val row = choiceArray.optJSONObject(index) ?: continue
        choices += MealChoice(row.optString("id"), row.optString("label"))
    }
    val mainArray = raw.optJSONArray("mains") ?: JSONArray()
    val mains = ArrayList<Pair<String, Int>>()
    for (index in 0 until mainArray.length()) {
        val row = mainArray.optJSONObject(index) ?: continue
        mains += row.optString("name") to row.optInt("qty")
    }
    val noteArray = raw.optJSONArray("notes") ?: JSONArray()
    val notes = ArrayList<String>()
    for (index in 0 until noteArray.length()) notes += noteArray.optString(index)
    val epoch = raw.optLong("orderEpoch", -1L)
    val chain = raw.optString("chain").ifBlank { chainOf(receipt.from) ?: "other" }
    val order = if (epoch < 0) {
        null
    } else {
        Order(
            messageId = receipt.messageId,
            chain = chain,
            store = "",
            localTime = Instant.ofEpochMilli(epoch).atZone(ZoneOffset.UTC),
            timeSource = "stored",
            orderNumber = null,
            items = lines.map { Item(it.name, it.qty) },
        )
    }
    val mainName = raw.optString("mainName").ifBlank { null }
    val engine = EngineDecision(
        messageId = receipt.messageId,
        decision = raw.optString("outcome", "INFORM"),
        estCarbsG = null,
        knownCarbsG = 0.0,
        questions = emptyList(),
        text = "",
        notes = notes,
        rule = raw.optString("rule"),
        reason = raw.optString("reason"),
        uncounted = emptyList(),
        lines = lines,
        mainName = mainName,
        mainQty = raw.optInt("mainQty"),
        mains = mains,
    )
    return Assessed(
        outcome = raw.optString("outcome"),
        shownAs = raw.optString("shownAs"),
        rule = raw.optString("rule"),
        reason = raw.optString("reason"),
        question = raw.optString("question").ifBlank { null },
        engine = engine,
        order = order,
        lines = lines,
        choices = choices,
    )
}

private fun decodeLine(row: JSONObject): FoodLine {
    val carbs = if (!row.has("carbs") || row.isNull("carbs")) null else row.optDouble("carbs")
    val parent = if (!row.has("parent") || row.isNull("parent")) null else row.optInt("parent")
    return FoodLine(
        name = row.optString("name"),
        qty = row.optInt("qty"),
        role = row.optString("role"),
        carbsG = carbs,
        source = row.optString("source").ifBlank { null },
        rule = row.optString("rule").ifBlank { null },
        review = row.optString("review").ifBlank { null },
        parent = parent,
        disposition = row.optString("disposition"),
        officialName = row.optString("official").ifBlank { null },
    )
}
