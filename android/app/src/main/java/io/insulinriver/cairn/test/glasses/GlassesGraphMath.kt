package io.insulinriver.cairn.test.glasses

object GlassesGraphMath {
    private const val WINDOW_MS = 3L * 60L * 60L * 1000L
    private const val CONNECT_MS = 15L * 60L * 1000L

    fun model(times: LongArray, mgdl: DoubleArray, pins: IntArray, nowMillis: Long, mmol: Boolean): GraphModel {
        val yMin = if (mmol) 2.2 else 40.0
        val yMax = if (mmol) 22.2 else 400.0
        val xStart = nowMillis - WINDOW_MS
        val kept = ArrayList<GraphPoint>()
        val order = times.indices.sortedWith(compareBy({ times[it] }, { it }))
        for (index in order) {
            val at = times[index]
            if (at > nowMillis || at < xStart) continue
            if (kept.isNotEmpty() && kept.last().at == at) continue
            val pin = if (index < pins.size) pins[index] else 0
            val y = when (pin) {
                1 -> yMax
                2 -> yMin
                else -> if (mmol) mgdl[index] / 18.0 else mgdl[index]
            }
            kept += GraphPoint(at, y, pin)
        }
        val segments = ArrayList<GraphSegment>()
        for (i in 0 until kept.size - 1) {
            if (kept[i + 1].at - kept[i].at <= CONNECT_MS) segments += GraphSegment(i, i + 1)
        }
        return GraphModel(yMin, yMax, xStart, nowMillis, kept, segments)
    }
}
