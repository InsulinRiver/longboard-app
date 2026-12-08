package io.insulinriver.cairn.test.aapsdirect

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import io.insulinriver.cairn.test.gmail.DiagLog

/**
 * Receives the three read-only xDrip-sync broadcasts and stores them on this phone.
 * It does not reply, open a screen, or contact Nightscout.
 * Broadcast data never triggers a carb send, unblocks a duplicate, or changes a cap.
 * Onboarding skip does not drop a broadcast. The AAPS tab stays visible either way.
 */
class AapsBroadcastReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val key = extraKey(action) ?: return
        val app = context.applicationContext
        val nowMs = System.currentTimeMillis()
        if (!allowBroadcast(nowMs)) {
            DiagLog.record("aaps_bcast flood")
            return
        }
        val json = intent.getStringExtra(key) ?: return
        if (json.toByteArray(Charsets.UTF_8).size > MAX_EXTRA_BYTES) return
        if (Build.VERSION.SDK_INT >= 34) {
            val sender = runCatching { sentFromPackage }.getOrNull() ?: "unknown"
            DiagLog.record("aaps_bcast sender=$sender")
        }
        try {
            AapsDirectStore(app).ingest(action, json, nowMs)
        } catch (_: Exception) {
            // A bad payload is ignored.
        }
    }

    companion object {
        const val MAX_EXTRA_BYTES = 256 * 1024
        const val RATE_WINDOW_MS = 60_000L
        const val RATE_LIMIT = 120

        private val lock = Any()
        private val timestamps = ArrayDeque<Long>()
        private var blockedUntilMs = 0L

        fun resetRateLimitForTest() = synchronized(lock) {
            timestamps.clear()
            blockedUntilMs = 0L
        }

        fun allowBroadcast(nowMs: Long): Boolean = synchronized(lock) {
            if (nowMs < blockedUntilMs) return false
            while (timestamps.isNotEmpty() && nowMs - timestamps.first() > RATE_WINDOW_MS) {
                timestamps.removeFirst()
            }
            if (timestamps.size >= RATE_LIMIT) {
                blockedUntilMs = nowMs + RATE_WINDOW_MS
                return false
            }
            timestamps.addLast(nowMs)
            true
        }

        fun extraKey(action: String): String? = when (action) {
            AapsBroadcastParser.ACTION_FOOD -> AapsBroadcastParser.EXTRA_FOOD
            AapsBroadcastParser.ACTION_SGV -> AapsBroadcastParser.EXTRA_SGV
            AapsBroadcastParser.ACTION_DEVICE -> AapsBroadcastParser.EXTRA_DEVICE
            else -> null
        }
    }
}
