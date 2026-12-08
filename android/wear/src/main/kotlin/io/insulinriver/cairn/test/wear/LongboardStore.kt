package io.insulinriver.cairn.test.wear

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import io.insulinriver.cairn.test.watchcore.UpdateBudget
import io.insulinriver.cairn.test.watchcore.WearPacket
import io.insulinriver.cairn.test.watchcore.decodePacket
import io.insulinriver.cairn.test.watchcore.encode
import io.insulinriver.cairn.test.watchcore.glucoseDataPath
import io.insulinriver.cairn.test.watchcore.reducePacket
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Last packet from the phone. Persisted across process restarts; the watch does not fetch glucose itself. */
object LongboardStore {
    private const val PREFS = "longboard_wear_store"
    private const val KEY_PACKET = "packet"

    private val complicationServices = arrayOf(
        GlucoseComplicationService::class.java,
        TrendComplicationService::class.java,
        ChartComplicationService::class.java,
        IobComplicationService::class.java,
    )
    private val budget = UpdateBudget()
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var packet: WearPacket? = null
    @Volatile private var loadedPrefs = false
    @Volatile private var syncStarted = false
    private var armed = false

    fun current(): WearPacket? = packet

    fun current(context: Context): WearPacket? {
        val held = packet
        if (held != null) return held
        val app = context.applicationContext
        if (!loadedPrefs) {
            loadedPrefs = true
            val raw = runCatching {
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PACKET, null)
            }.getOrNull()
            if (!raw.isNullOrBlank()) {
                runCatching { decodePacket(raw) }.getOrNull()?.let { restored ->
                    packet = reducePacket(packet, restored)
                }
            }
        }
        if (packet == null && !syncStarted) {
            syncStarted = true
            syncFromDataLayer(app)
        }
        return packet
    }

    fun update(incoming: WearPacket) {
        packet = reducePacket(packet, incoming)
    }

    fun note(context: Context, incoming: WearPacket) {
        val app = context.applicationContext
        update(incoming)
        val stored = packet ?: incoming
        runCatching {
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_PACKET, stored.encode())
                .apply()
        }
        val key = incoming.contentKey()
        val now = System.currentTimeMillis()
        if (budget.allow(now, key)) {
            requestComplicationUpdates(app)
        }
        armHour(app, now)
    }

    fun syncFromDataLayer(context: Context, onSynced: (() -> Unit)? = null) {
        val app = context.applicationContext
        val uri = Uri.parse("wear://*${glucoseDataPath(app.packageName)}")
        runCatching {
            Wearable.getDataClient(app).getDataItems(uri).addOnSuccessListener { buffer ->
                try {
                    var updated = false
                    for (item in buffer) {
                        val encoded = DataMapItem.fromDataItem(item).dataMap.getString("packet") ?: continue
                        val decoded = runCatching { decodePacket(encoded) }.getOrNull() ?: continue
                        note(app, decoded)
                        updated = true
                    }
                    if (!updated) requestComplicationUpdates(app)
                    onSynced?.invoke()
                } finally {
                    buffer.release()
                }
            }
        }
    }

    private fun armHour(context: Context, now: Long) {
        if (armed) return
        armed = true
        val app = context.applicationContext
        val zone = ZoneId.systemDefault()
        val next = Instant.ofEpochMilli(now).atZone(zone).truncatedTo(ChronoUnit.HOURS).plusHours(1)
        val delay = java.time.Duration.between(Instant.ofEpochMilli(now), next.toInstant()).toMillis().coerceAtLeast(1_000L)
        handler.postDelayed({
            armed = false
            val hour = Instant.ofEpochMilli(System.currentTimeMillis()).atZone(zone).hour
            if (budget.allow(System.currentTimeMillis(), "hour-$hour")) {
                requestComplicationUpdates(app)
            }
            armHour(app, System.currentTimeMillis())
        }, delay)
    }

    fun requestComplicationUpdates(context: Context) {
        val app = context.applicationContext
        for (service in complicationServices) {
            ComplicationDataSourceUpdateRequester
                .create(app, ComponentName(app, service))
                .requestUpdateAll()
        }
    }
}
