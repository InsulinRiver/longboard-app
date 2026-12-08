package io.insulinriver.cairn.test.wear

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import io.insulinriver.cairn.test.watchcore.decodePacket
import io.insulinriver.cairn.test.watchcore.glucoseDataPath

/** Receives the phone's read-only packet. Does not open a network socket. */
class LongboardWearListenerService : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        try {
            for (event in events) {
                if (event.type != DataEvent.TYPE_CHANGED) continue
                val path = event.dataItem.uri.path ?: continue
                if (path != glucoseDataPath(packageName)) continue
                val encoded = DataMapItem.fromDataItem(event.dataItem).dataMap.getString("packet") ?: continue
                LongboardStore.note(this, decodePacket(encoded))
            }
        } finally {
            events.release()
        }
    }
}
