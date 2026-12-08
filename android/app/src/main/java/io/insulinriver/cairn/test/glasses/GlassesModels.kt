package io.insulinriver.cairn.test.glasses

enum class RangeColor {
    ROSE,
    GREEN,
    AMBER,
    NEUTRAL,
    TIE_DYE,
}

enum class NsTrend {
    DOUBLE_UP,
    SINGLE_UP,
    FORTY_FIVE_UP,
    FLAT,
    FORTY_FIVE_DOWN,
    SINGLE_DOWN,
    DOUBLE_DOWN,
}

data class TieStop(val rgb: Int, val atPercent: Double)

data class GraphPoint(val at: Long, val y: Double, val pin: Int)

data class GraphSegment(val from: Int, val to: Int)

data class GraphModel(
    val yMin: Double,
    val yMax: Double,
    val xStart: Long,
    val xEnd: Long,
    val points: List<GraphPoint>,
    val segments: List<GraphSegment>,
)

data class GlassesCard(
    val spoken: String,
    val glucoseLine: String,
    val iobLine: String,
    val colorToken: RangeColor,
    val iobColorToken: RangeColor,
    val graph: GraphModel?,
    var example: Boolean = false,
)

data class PullResult(
    val entries: String?,
    val device: String?,
    val treatments: String?,
    val urls: List<String>,
    val entryResult: io.insulinriver.cairn.test.net.GetResult? = null,
    val deviceResult: io.insulinriver.cairn.test.net.GetResult? = null,
    val treatmentResult: io.insulinriver.cairn.test.net.GetResult? = null,
)

data class StatusPull(
    val entries: String?,
    val device: String?,
    val treatments: String?,
    val urls: List<String>,
    val statusOk: Boolean,
    val unitIsMgdl: Boolean,
    val report: String,
)

/** The one in-range green. Every green number uses this value. */
const val IN_RANGE_GREEN = 0x4CC38A
