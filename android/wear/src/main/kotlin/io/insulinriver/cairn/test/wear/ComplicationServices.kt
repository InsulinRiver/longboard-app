package io.insulinriver.cairn.test.wear

import android.os.RemoteException
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.SmallImage
import androidx.wear.watchface.complications.data.SmallImageComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.TimeInterval
import androidx.wear.watchface.complications.datasource.TimelineEntry
import io.insulinriver.cairn.test.watchcore.FaceInput
import io.insulinriver.cairn.test.watchcore.FaceState
import io.insulinriver.cairn.test.watchcore.decide
import io.insulinriver.cairn.test.watchcore.slotCopy
import java.time.Instant

private fun phoneNode(): Boolean = true

private fun describe(text: String) = PlainComplicationText.Builder(text).build()

private fun shortText(
    value: String,
    title: androidx.wear.watchface.complications.data.ComplicationText?,
    description: String,
    plate: SmallImage? = null,
): ShortTextComplicationData {
    val builder = ShortTextComplicationData.Builder(ComplicationImages.text(value.take(6)), describe(description))
        .setTapAction(null)
    if (title != null) builder.setTitle(title)
    if (plate != null) builder.setSmallImage(plate)
    return builder.build()
}

private fun timeline(
    current: ComplicationData,
    dateMillis: Long?,
    now: Long,
    frame: (at: Long) -> ComplicationData,
): ComplicationDataTimeline {
    val entries = ArrayList<TimelineEntry>()
    val marks = ComplicationImages.transitions(dateMillis, now)
    if (marks.size == 2) {
        entries += TimelineEntry(TimeInterval(Instant.ofEpochMilli(marks[0]), Instant.ofEpochMilli(marks[1])), frame(marks[0]))
        entries += TimelineEntry(
            TimeInterval(Instant.ofEpochMilli(marks[1]), Instant.ofEpochMilli(marks[1] + 6L * 60L * 60L * 1000L)),
            frame(marks[1]),
        )
    } else if (marks.size == 1) {
        entries += TimelineEntry(
            TimeInterval(Instant.ofEpochMilli(marks[0]), Instant.ofEpochMilli(marks[0] + 6L * 60L * 60L * 1000L)),
            frame(marks[0]),
        )
    }
    return ComplicationDataTimeline(current, entries)
}

class GlucoseComplicationService : ComplicationDataSourceService() {
    override fun onComplicationRequest(request: ComplicationRequest, listener: ComplicationRequestListener) {
        val now = System.currentTimeMillis()
        val packet = LongboardStore.current(this)
        val face = ComplicationImages.decision(packet, now, phoneNode())
        val text = slotCopy(packet, now, phoneNode()).getValue("glucose").text
        val current = shortText(text, face.ageLabel?.let { ComplicationImages.text(it) }, text, ComplicationImages.glucoseImage(this, face))
        val planned = timeline(current, packet?.readingDateMillis, now) { at ->
            val later = ComplicationImages.decision(packet, at + 1_000L, phoneNode())
            shortText(
                later.hero,
                later.ageLabel?.let { ComplicationImages.text(it) },
                later.hero,
                ComplicationImages.glucoseImage(this, later),
            )
        }
        try {
            listener.onComplicationDataTimeline(planned)
        } catch (_: RemoteException) {
            listener.onComplicationData(current)
        }
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData {
        val now = System.currentTimeMillis()
        val face = decide(
            FaceInput(
                hasReading = true,
                phoneConnected = true,
                warmup = false,
                nowMillis = now,
                dateMillis = now - 3 * 60_000L,
                mgdl = 151.0,
                direction = "Flat",
                iob = 9.1,
            ),
        )
        return shortText("151", ComplicationImages.text("3 min"), "151", ComplicationImages.glucoseImage(this, face))
    }
}

class TrendComplicationService : ComplicationDataSourceService() {
    override fun onComplicationRequest(request: ComplicationRequest, listener: ComplicationRequestListener) {
        val now = System.currentTimeMillis()
        val packet = LongboardStore.current(this)
        val face = ComplicationImages.decision(packet, now, phoneNode())
        val label = slotCopy(packet, now, phoneNode()).getValue("trend").text
        val image = if (face.arrow == null) {
            ComplicationImages.dashIcon()
        } else {
            ComplicationImages.arrowIcon(this, face.arrow, face.hero, face.plate, face.style)
        }
        val data = SmallImageComplicationData.Builder(image, describe(label)).setTapAction(null).build()
        listener.onComplicationData(data)
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData =
        SmallImageComplicationData.Builder(
            ComplicationImages.arrowIcon(this, "Flat"),
            describe("Flat"),
        ).setTapAction(null).build()
}

class ChartComplicationService : ComplicationDataSourceService() {
    override fun onComplicationRequest(request: ComplicationRequest, listener: ComplicationRequestListener) {
        val now = System.currentTimeMillis()
        val packet = LongboardStore.current(this)
        val face = ComplicationImages.decision(packet, now, phoneNode())
        val label = slotCopy(packet, now, phoneNode()).getValue("chart").text
        val neutral = face.state == FaceState.DASHED || face.state == FaceState.STALE_DIM || face.state == FaceState.NO_DATA
        val mode24 = android.text.format.DateFormat.is24HourFormat(this)
        val image = ComplicationImages.chartIcons(this, packet, now, neutral || !face.state.letsCurve(), mode24)
        val data = SmallImageComplicationData.Builder(image, describe(label)).setTapAction(null).build()
        listener.onComplicationData(data)
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData {
        val image = ComplicationImages.chartIcons(this, null, System.currentTimeMillis(), true)
        return SmallImageComplicationData.Builder(image, describe("chart")).setTapAction(null).build()
    }
}

class IobComplicationService : ComplicationDataSourceService() {
    override fun onComplicationRequest(request: ComplicationRequest, listener: ComplicationRequestListener) {
        val now = System.currentTimeMillis()
        val packet = LongboardStore.current(this)
        val text = slotCopy(packet, now, phoneNode()).getValue("iob").text
        listener.onComplicationData(shortText(text.take(6), ComplicationImages.text("IOB"), text))
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData =
        shortText("9.1", ComplicationImages.text("IOB"), "9.1 U")
}

private fun FaceState.letsCurve(): Boolean = this != FaceState.NO_DATA &&
    this != FaceState.PHONE_DISCONNECTED &&
    this != FaceState.WARMUP
