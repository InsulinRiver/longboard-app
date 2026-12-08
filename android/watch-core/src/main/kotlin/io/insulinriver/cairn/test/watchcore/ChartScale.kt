package io.insulinriver.cairn.test.watchcore

/**
 * Y-axis for the visible 3-hour window.
 *
 * In-range readings keep an axis of about 60–190, so the 70 and 180
 * rails sit inside the chart box (180 near the top, 70 near the bottom).
 * yLo = min(60, lowest reading − 10), never below 39.
 * yHi = max(190, highest reading + 10), never above 410.
 * A 50→400 spike opens the axis to 40–410 and uses a tighter inset so both
 * ends land near the box edges.
 *
 * CGM sentinels — values below 40 or above 400 — are not numbers. They do not
 * move the axis and they are not plotted at an invented mg/dL.
 */
const val TARGET_LO = 60.0
const val TARGET_HI = 190.0
const val AXIS_PAD = 10.0
const val AXIS_FLOOR = 39.0
const val AXIS_CEILING = 410.0
const val SENTINEL_LOW_BELOW = 40.0
const val SENTINEL_HIGH_ABOVE = 400.0
/** Inset for the everyday 60–190 axis. Matches the mock's 70/180 rail positions. */
const val CHART_VERTICAL_INSET = 10.0

/** Wide spikes use this so a 50 and a 400 still land within 6 px of the box edges. */
const val CHART_SPIKE_INSET = 4.0

/** A gap longer than this splits the trace. Five-minute readings stay one line. */
const val CHART_GAP_MILLIS = 15L * 60L * 1000L

enum class Sentinel { LOW, HIGH }

enum class PlotMark { READING, LOW_SENTINEL, HIGH_SENTINEL }

fun sentinelOf(mgdl: Double): Sentinel? = when {
    !mgdl.isFinite() -> null
    mgdl < SENTINEL_LOW_BELOW -> Sentinel.LOW
    mgdl > SENTINEL_HIGH_ABOVE -> Sentinel.HIGH
    else -> null
}

data class ChartScale(val yLo: Double, val yHi: Double) {
    fun covers(mgdl: Double): Boolean = mgdl.isFinite() && mgdl in yLo..yHi

    /**
     * Maps a mg/dL value into the chart box.
     * Values inside [yLo, yHi] land strictly inside the box.
     * Anything outside — a sentinel passed through by mistake — stops on the
     * same edge instead of painting past the box.
     */
    fun pixelY(mgdl: Double): Double {
        val h = Layout.CHART_B - Layout.CHART_T
        val span = (yHi - yLo).takeIf { it > 1e-9 } ?: 1.0
        val inset = if (yHi - yLo <= 160.0) CHART_VERTICAL_INSET else CHART_SPIKE_INSET
        val t = ((mgdl - yLo) / span).coerceIn(0.0, 1.0)
        return (Layout.CHART_B - inset) - t * (h - 2.0 * inset)
    }

    fun edgeY(sentinel: Sentinel): Double = when (sentinel) {
        Sentinel.LOW -> pixelY(yLo)
        Sentinel.HIGH -> pixelY(yHi)
    }
}

fun chartScale(readings: List<Double>): ChartScale {
    val numeric = readings.filter { it.isFinite() && sentinelOf(it) == null }
    if (numeric.isEmpty()) return ChartScale(TARGET_LO, TARGET_HI)
    val lo = minOf(TARGET_LO, numeric.min() - AXIS_PAD).coerceAtLeast(AXIS_FLOOR)
    val hi = maxOf(TARGET_HI, numeric.max() + AXIS_PAD).coerceAtMost(AXIS_CEILING)
    if (hi - lo < 1.0) return ChartScale(TARGET_LO, TARGET_HI)
    return ChartScale(lo, hi)
}
