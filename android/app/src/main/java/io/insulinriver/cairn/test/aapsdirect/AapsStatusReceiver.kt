package io.insulinriver.cairn.test.aapsdirect

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import io.insulinriver.cairn.test.gmail.DiagLog

/**
 * Reads AAPS External Companion Apps (`info.nightscout.androidaps.status`).
 * The sender package can be spoofed: [BroadcastReceiver.getSentFromPackage] exists only on API 34+,
 * and even then another app can send this action. Values are DISPLAY ONLY. They are never used
 * for a calculation, a carb send, a bolus, a Nightscout write, or any other decision.
 * `high` and `low` are overview range marks, not a loop target, so Target stays blank.
 *
 * Keys and types are from AAPS master TizenPlugin.kt (bgStatus, iobCob, basalStatus, pumpStatus):
 * glucoseMgdl Double, glucoseTimeStamp Long, slopeArrow String, deltaMgdl Double,
 * iob Double, cob Double (-1 = none), pumpReservoir Double, profile String.
 */
class AapsStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != AapsBroadcastParser.ACTION_STATUS) return
        val app = context.applicationContext
        val nowMs = System.currentTimeMillis()
        if (!AapsBroadcastReceiver.allowBroadcast(nowMs)) {
            DiagLog.record("aaps_status flood")
            return
        }
        if (Build.VERSION.SDK_INT >= 34) {
            val sender = runCatching { sentFromPackage }.getOrNull() ?: "unknown"
            DiagLog.record("aaps_status sender=$sender")
        }
        val extras = intent.extras ?: return
        val status = AapsBroadcastParser.companionFromNumbers(
            glucoseMgDl = doubleExtra(extras, "glucoseMgdl"),
            glucoseAtMillis = longExtra(extras, "glucoseTimeStamp"),
            slopeArrow = stringExtra(extras, "slopeArrow"),
            deltaMgDl = doubleExtra(extras, "deltaMgdl"),
            receivedAtMillis = nowMs,
            iob = doubleExtra(extras, "iob"),
            cob = doubleExtra(extras, "cob"),
            reservoirUnits = doubleExtra(extras, "pumpReservoir"),
            profile = stringExtra(extras, "profile"),
        )
        try {
            AapsDirectStore(app).ingestCompanion(status, nowMs)
        } catch (_: Exception) {
            // A bad payload is ignored.
        }
    }

    companion object {
        /** Wrong types and missing keys are ignored. Int is not accepted as a Double. */
        fun doubleExtra(extras: Bundle, key: String): Double? {
            if (!extras.containsKey(key)) return null
            return when (val raw = extras.get(key)) {
                is Double -> raw.takeIf { it.isFinite() }
                is Float -> raw.toDouble().takeIf { it.isFinite() }
                else -> null
            }
        }

        fun longExtra(extras: Bundle, key: String): Long? {
            if (!extras.containsKey(key)) return null
            return when (val raw = extras.get(key)) {
                is Long -> raw
                else -> null
            }
        }

        fun stringExtra(extras: Bundle, key: String): String? {
            if (!extras.containsKey(key)) return null
            return (extras.get(key) as? String)?.take(120)
        }

    }
}
