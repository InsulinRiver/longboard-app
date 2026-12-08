package io.insulinriver.cairn.test.wear

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import io.insulinriver.cairn.test.model.Snapshot
import io.insulinriver.cairn.test.model.Trend
import io.insulinriver.cairn.test.watchcore.GLUCOSE_CAPABILITY
import io.insulinriver.cairn.test.watchcore.encode
import io.insulinriver.cairn.test.watchcore.glucoseDataPath
import io.insulinriver.cairn.test.watchcore.packetFromNightscout
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Forwards the latest read-only glucose/IOB fields to the watch off the main thread.
 * A repeat of the same reading inside five minutes is not sent again.
 */
object WearGlucoseForwarder {
    private val lock = Any()
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "longboard-wear-fwd").apply { isDaemon = true }
    }
    private var lastKey: String? = null
    private var lastSentAt = 0L

    fun publishSnapshot(context: Context, snapshot: Snapshot, phoneConnected: Boolean) {
        val glucose = snapshot.glucose
        val entries = if (glucose?.at == null) {
            null
        } else {
            val direction = snapshot.trend.takeIf { it != Trend.Unknown }?.let { ""","direction":"${it.name}"""" } ?: ""
            val history = snapshot.history.joinToString(",") { point ->
                """{"type":"sgv","sgv":${point.value},"date":${point.at.toEpochMilli()}}"""
            }
            val latest = """{"type":"sgv","sgv":${glucose.value},"date":${glucose.at.toEpochMilli()}$direction}"""
            if (history.isEmpty()) "[$latest]" else "[$history,$latest]"
        }
        val iob = snapshot.iob
        val device = if (iob == null) null else """[{"openaps":{"iob":{"iob":${iob.value}}}}]"""
        publish(context, entries, device, phoneConnected)
    }

    fun publish(context: Context, entriesJson: String?, deviceJson: String?, phoneConnected: Boolean) {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        val packet = try {
            packetFromNightscout(entriesJson, deviceJson, phoneConnected, now)
        } catch (_: Exception) {
            return
        }
        val key = packet.contentKey()
        synchronized(lock) {
            if (key == lastKey && now - lastSentAt < 300_000L) return
        }
        executor.execute {
            try {
                if (!watchInstalled(app)) return@execute
                val request = PutDataMapRequest.create(glucoseDataPath(app.packageName)).apply {
                    dataMap.putString("packet", packet.encode())
                    dataMap.putLong("sentAt", now)
                }.asPutDataRequest().setUrgent()
                Tasks.await(Wearable.getDataClient(app).putDataItem(request), 5, TimeUnit.SECONDS)
                synchronized(lock) {
                    lastKey = key
                    lastSentAt = now
                }
            } catch (_: Exception) {
                Unit
            }
        }
    }

    private fun watchInstalled(context: Context): Boolean {
        val info = Tasks.await(
            Wearable.getCapabilityClient(context).getCapability(
                GLUCOSE_CAPABILITY,
                CapabilityClient.FILTER_ALL,
            ),
            3,
            TimeUnit.SECONDS,
        )
        return info.nodes.isNotEmpty()
    }
}
