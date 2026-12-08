package io.insulinriver.cairn.test.ordertime

import android.content.Context
import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.shadow.chainOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant

class OrderTimeFileStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "ordertime/meals.json")

    fun load(): List<OrderMeal> {
        if (!file.isFile) return emptyList()
        val text = try {
            file.readText()
        } catch (_: Exception) {
            return emptyList()
        }
        val arr = try {
            JSONArray(text)
        } catch (_: Exception) {
            return emptyList()
        }
        val out = ArrayList<OrderMeal>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            out += fromJson(obj)
        }
        return out
    }

    fun save(meals: List<OrderMeal>) {
        file.parentFile?.mkdirs()
        val arr = JSONArray()
        meals.forEach { arr.put(toJson(it)) }
        file.writeText(arr.toString())
    }

    fun clear() {
        file.parentFile?.deleteRecursively()
    }
}

private fun toJson(meal: OrderMeal): JSONObject {
    val items = JSONArray()
    meal.items.forEach { item ->
        val mods = JSONArray()
        item.modifiers.forEach { mods.put(it) }
        items.put(JSONObject().put("name", item.name).put("qty", item.qty).put("modifiers", mods))
    }
    val claimed = JSONArray()
    meal.claimed.forEach { claimed.put(it) }
    return JSONObject()
        .put("id", meal.id)
        .put("chainId", meal.chainId)
        .put("displayName", meal.displayName)
        .put("packageName", meal.packageName)
        .put("orderId", meal.orderId ?: "")
        .put("fingerprint", meal.fingerprint)
        .put("orderTime", meal.orderTime.toString())
        .put("phase", meal.phase.name)
        .put("items", items)
        .put("claimed", claimed)
        .put("confirmedAt", meal.confirmedAt?.toString() ?: "")
        .put("grams", meal.grams ?: JSONObject.NULL)
        .put("provenance", meal.provenance ?: "")
        .put("alert", meal.alert ?: "")
        .put("warning", meal.warning ?: "")
        .put("noOfficial", meal.noOfficial)
        .put("passedOrdered", meal.passedOrdered)
}

private fun fromJson(obj: JSONObject): OrderMeal {
    val items = ArrayList<OrderItem>()
    val itemArr = obj.optJSONArray("items") ?: JSONArray()
    for (i in 0 until itemArr.length()) {
        val row = itemArr.optJSONObject(i) ?: continue
        val mods = ArrayList<String>()
        val modArr = row.optJSONArray("modifiers")
        if (modArr != null) {
            for (m in 0 until modArr.length()) mods += modArr.optString(m)
        }
        items += OrderItem(row.optString("name"), row.optInt("qty", 1), mods)
    }
    val claimed = ArrayList<Int>()
    val claimedArr = obj.optJSONArray("claimed") ?: JSONArray()
    for (i in 0 until claimedArr.length()) claimed += claimedArr.optInt(i, -1)
    val grams = if (obj.isNull("grams")) null else obj.optDouble("grams").takeUnless { it.isNaN() }
    return OrderMeal(
        id = obj.optString("id"),
        chainId = obj.optString("chainId"),
        displayName = obj.optString("displayName"),
        packageName = obj.optString("packageName"),
        orderId = obj.optString("orderId").takeIf { it.isNotBlank() },
        fingerprint = obj.optString("fingerprint"),
        orderTime = Instant.parse(obj.optString("orderTime")),
        phase = OrderPhase.valueOf(obj.optString("phase", OrderPhase.PENDING.name)),
        items = items,
        claimed = if (claimed.size == items.size) claimed else List(items.size) { -1 },
        confirmedAt = obj.optString("confirmedAt").takeIf { it.isNotBlank() }?.let { Instant.parse(it) },
        grams = grams,
        provenance = obj.optString("provenance").takeIf { it.isNotBlank() },
        alert = obj.optString("alert").takeIf { it.isNotBlank() },
        warning = obj.optString("warning").takeIf { it.isNotBlank() },
        noOfficial = obj.optBoolean("noOfficial", false),
        passedOrdered = obj.optBoolean("passedOrdered", false),
    )
}

object OrderTimeReceiptGate {
    /** A later receipt for the same order must not stage another meal, and it is not a pickup. */
    fun alreadyCovered(context: Context, receipt: Receipt): Boolean {
        return try {
            val chain = chainOf(receipt.from) ?: return false
            val meals = OrderTimeFileStore(context).load()
            meals.any { meal ->
                meal.chainId == chain && !meal.orderId.isNullOrBlank() && receipt.body.contains(meal.orderId)
            }
        } catch (_: Exception) {
            false
        }
    }
}

object OrderTimeFiles {
    fun erase(context: Context) {
        val app = context.applicationContext
        app.getSharedPreferences(OrderTimePrefs.FILE, Context.MODE_PRIVATE).edit().clear().apply()
        OrderTimeFileStore(app).clear()
        File(app.filesDir, "ordertime-captures").deleteRecursively()
    }
}
