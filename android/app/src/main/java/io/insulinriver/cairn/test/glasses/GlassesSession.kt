package io.insulinriver.cairn.test.glasses

import io.insulinriver.cairn.test.net.NightscoutTransport

class GlassesSession(
    private val transport: NightscoutTransport,
    private val ports: SessionPorts,
) {
    private var generation = 0

    fun onLaunch() {
        val gen = ++generation
        try {
            val now = ports.nowMillis()
            val status = if (ports.readUnits()) {
                GlassesFetch.pullWithStatus(transport, ports.origin(), ports.token(), now)
            } else {
                null
            }
            val pull = if (status != null) {
                PullResult(status.entries, status.device, status.treatments, status.urls)
            } else {
                GlassesFetch.pull(transport, ports.origin(), ports.token(), now)
            }
            val unitIsMgdl = if (status != null) status.unitIsMgdl else ports.unitIsMgdl()
            val low = if (status != null && !unitIsMgdl) 3.9 else ports.rangeLow()
            val high = if (status != null && !unitIsMgdl) 10.0 else ports.rangeHigh()
            val card = GlassesEngine.card(
                pull.entries,
                pull.device,
                pull.treatments,
                now,
                unitIsMgdl,
                low,
                high,
                ports.tieDyeEnabled(),
            )
            val spoken = if (status != null && status.statusOk) spokenWithUnit(card.spoken, unitIsMgdl) else card.spoken
            if (spoken.isNotEmpty()) ports.speak(spoken)
            ports.sendCard(CardPainter.png(card))
            ports.sendSuccess()
            ports.schedule(20_000L, Runnable {
                if (gen != generation) return@Runnable
                ports.clear()
                ports.removeDisplay()
                ports.stopSession()
            })
        } catch (_: Exception) {
            ports.sendFailure()
        }
    }

}

fun spokenWithUnit(spoken: String, unitIsMgdl: Boolean): String {
    if (!spoken.startsWith(GlassesStrings.GLUCOSE)) return spoken
    val unit = if (unitIsMgdl) GlassesStrings.MGDL else GlassesStrings.MMOL
    val head = spoken.substringBefore(GlassesStrings.PERIOD_SPACE)
    val rest = spoken.substring(head.length)
    val after = head.substring(GlassesStrings.GLUCOSE.length)
    val number = after.substringBefore(GlassesStrings.COMMA_SPACE)
    val tail = after.substring(number.length)
    return GlassesStrings.GLUCOSE + number + GlassesStrings.SPACE + unit + tail + rest
}
