package io.insulinriver.cairn.test.shadow

import org.json.JSONArray
import org.json.JSONObject

/**
 * Receipts waiting for an on-device read.
 * Cap 40: the oldest entry is dropped when a new one arrives past the cap.
 * Age 7 days: older entries are dropped and not read.
 * The queue stores message ids and the time they were queued. The redacted
 * receipt text already lives on the decision row. Nothing is uploaded.
 */
const val READ_QUEUE_CAP = 40
const val READ_QUEUE_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
const val READ_DRAIN_BUDGET_MS = 45_000L
const val READ_BUSY_BACKOFF_MS = 30_000L

const val READ_QUEUE_KEY = "read_queue"
const val READ_BUSY_UNTIL_KEY = "read_busy_until"

data class QueuedRead(val messageId: String, val queuedAtMs: Long)

fun parseReadQueue(raw: String?): List<QueuedRead> {
    if (raw.isNullOrBlank()) return emptyList()
    return try {
        val array = JSONArray(raw)
        val out = ArrayList<QueuedRead>(array.length())
        for (index in 0 until array.length()) {
            val row = array.optJSONObject(index) ?: continue
            val id = row.optString("messageId", "")
            if (id.isBlank()) continue
            out += QueuedRead(id, row.optLong("queuedAtMs", 0L))
        }
        out
    } catch (_: Exception) {
        emptyList()
    }
}

fun encodeReadQueue(rows: List<QueuedRead>): String {
    val array = JSONArray()
    for (row in rows) {
        array.put(JSONObject().put("messageId", row.messageId).put("queuedAtMs", row.queuedAtMs))
    }
    return array.toString()
}

/** Drops aged rows, then keeps the newest [READ_QUEUE_CAP]. */
fun pruneReadQueue(rows: List<QueuedRead>, nowMs: Long): List<QueuedRead> {
    val fresh = rows.filter { nowMs - it.queuedAtMs <= READ_QUEUE_MAX_AGE_MS }
    if (fresh.size <= READ_QUEUE_CAP) return fresh
    return fresh.takeLast(READ_QUEUE_CAP)
}

/**
 * One entry per message id. A repeat id keeps the original queue time.
 * Past the cap, the oldest entry is dropped.
 */
fun enqueueRead(rows: List<QueuedRead>, messageId: String, nowMs: Long): List<QueuedRead> {
    if (messageId.isBlank()) return pruneReadQueue(rows, nowMs)
    val pruned = pruneReadQueue(rows, nowMs).filterNot { it.messageId == messageId }
    val next = pruned + QueuedRead(messageId, nowMs)
    return pruneReadQueue(next, nowMs)
}

enum class ReadPlace { BACKGROUND, FOREGROUND }
