package io.insulinriver.cairn.test.watchcore

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Digits + 12 px gap + arrow, centred as one group on x = 225.
 * The clock stays at 225. The digits are never scaled. Chips stay at
 * (80, 132) and (370, 132) unless the equal gap would fall under 6 px.
 */
const val GROUP_CENTER_X = 225.0
const val ARROW_GAP = 12.0
const val ARROW_LENGTH = 40.0
const val ARROW_WIDTH = 6.8
const val ARROW_Y_NUDGE = 4.0
const val MIN_CHIP_GAP = 6.0
const val RING_AIR = 6.0
const val HOTROD_FRAME_INSET = 12.0

/** Slot that holds the number image and the arrow image, in face pixels. */
object HeroWindow {
    const val X = 90
    const val Y = 68
    const val W = 290
    const val H = 110
}

fun directionAngle(direction: String?): Double = when (direction) {
    "DoubleUp", "SingleUp" -> -90.0
    "FortyFiveUp" -> -45.0
    "FortyFiveDown" -> 45.0
    "SingleDown", "DoubleDown" -> 90.0
    else -> 0.0
}

/** Hot-rod key overhang (pad 5 + frame 5.5 + keyline 1.5). Plain numbers use 0. */
fun frameInsetFor(hero: String, urgentPlate: Boolean): Double {
    val value = hero.toIntOrNull() ?: return 0.0
    return if (urgentPlate && value < Palette.URGENT_BELOW) HOTROD_FRAME_INSET else 0.0
}

data class GroupLayout(
    val inkWidth: Double,
    val arrowDx: Double,
    val groupWidth: Double,
    val blockLeft: Double,
    val blockRight: Double,
    val frameInset: Double,
    val digitsLeft: Double,
    val digitsCx: Double,
    val originX: Double,
    val originY: Double,
    val tipX: Double,
    val tipY: Double,
    val midY: Double,
    val gapLeft: Double,
    val gapRight: Double,
    val clearanceToSteps: Double,
    val hrX: Double,
    val hrY: Double,
    val stepsX: Double,
    val stepsY: Double,
    val chipShift: Double,
    val arrowLength: Double,
    val arrowWidth: Double,
    val intraGap: Double,
    val shortened: Boolean,
)

fun placeGroup(
    inkWidth: Double,
    angleDeg: Double,
    frameInset: Double = 0.0,
    hrX: Double = Layout.CHIP_BPM[0].toDouble(),
    hrY: Double = Layout.CHIP_BPM[1].toDouble(),
    stepsX: Double = Layout.CHIP_STEPS[0].toDouble(),
    stepsY: Double = Layout.CHIP_STEPS[1].toDouble(),
    chipR: Double = Layout.CHIP_R.toDouble(),
    inkMidY: Double = Layout.Y_NUM.toDouble(),
    reserveArrow: Boolean = true,
): GroupLayout {
    val gap = if (reserveArrow) ARROW_GAP else 0.0
    var length = if (reserveArrow) ARROW_LENGTH else 0.0
    var width = if (reserveArrow) ARROW_WIDTH else 0.0
    var hr = hrX
    var steps = stepsX
    var shortened = false

    fun layout(len: Double, stepX: Double, heartX: Double, stroke: Double): GroupLayout {
        val ang = Math.toRadians(angleDeg)
        val arrowDx = cos(ang) * len
        val blockW = inkWidth + 2.0 * frameInset
        val groupW = blockW + gap + arrowDx
        val blockLeft = GROUP_CENTER_X - groupW / 2.0
        val digitsLeft = blockLeft + frameInset
        val digitsCx = digitsLeft + inkWidth / 2.0
        val midY = inkMidY + ARROW_Y_NUDGE
        val uy = sin(ang)
        val originX = digitsLeft + inkWidth + frameInset + gap
        val originY = midY - uy * len / 2.0
        val tipX = originX + cos(ang) * len
        val tipY = midY + uy * len / 2.0
        val gapLeft = blockLeft - (heartX + chipR)
        val gapRight = (stepX - chipR) - tipX
        val clearance = arrowClearance(originX, originY, len, angleDeg, stroke, stepX, stepsY, chipR)
        return GroupLayout(
            inkWidth = inkWidth,
            arrowDx = arrowDx,
            groupWidth = groupW,
            blockLeft = blockLeft,
            blockRight = blockLeft + blockW,
            frameInset = frameInset,
            digitsLeft = digitsLeft,
            digitsCx = digitsCx,
            originX = originX,
            originY = originY,
            tipX = tipX,
            tipY = tipY,
            midY = midY,
            gapLeft = gapLeft,
            gapRight = gapRight,
            clearanceToSteps = clearance,
            hrX = heartX,
            hrY = hrY,
            stepsX = stepX,
            stepsY = stepsY,
            chipShift = stepX - stepsX,
            arrowLength = len,
            arrowWidth = stroke,
            intraGap = gap,
            shortened = false,
        )
    }

    fun ok(candidate: GroupLayout): Boolean =
        candidate.gapLeft >= MIN_CHIP_GAP - 1e-6 &&
            candidate.gapRight >= MIN_CHIP_GAP - 1e-6 &&
            candidate.clearanceToSteps >= MIN_CHIP_GAP - 1e-6

    var lay = layout(length, steps, hr, width)
    if (!ok(lay)) {
        val (ringL, ringR) = innerRingEdges(stepsY)
        val maxSteps = ringR - chipR - RING_AIR
        val minHr = ringL + chipR + RING_AIR
        val maxShift = min((maxSteps - stepsX).coerceAtLeast(0.0), (hrX - minHr).coerceAtLeast(0.0))
        val shift = if (ok(layout(length, stepsX + maxShift, hrX - maxShift, width))) {
            var lo = 0.0
            var hi = maxShift
            repeat(16) {
                val mid = (lo + hi) / 2.0
                if (ok(layout(length, stepsX + mid, hrX - mid, width))) hi = mid else lo = mid
            }
            hi
        } else {
            maxShift
        }
        steps = stepsX + shift
        hr = hrX - shift
        lay = layout(length, steps, hr, width)
    }
    if (!ok(lay)) {
        shortened = true
        var lo = 16.0
        var hi = length
        repeat(18) {
            val mid = (lo + hi) / 2.0
            val stroke = ARROW_WIDTH * (mid / ARROW_LENGTH)
            if (ok(layout(mid, steps, hr, stroke))) lo = mid else hi = mid
        }
        length = lo
        width = ARROW_WIDTH * (length / ARROW_LENGTH)
        lay = layout(length, steps, hr, width)
    }
    return lay.copy(shortened = shortened && kotlin.math.abs(length - ARROW_LENGTH) > 0.05)
}

/** Min air from the night under-stroke to the steps circle. */
fun arrowClearance(
    originX: Double,
    originY: Double,
    length: Double,
    angleDeg: Double,
    width: Double,
    chipX: Double,
    chipY: Double,
    chipR: Double,
): Double {
    val ang = Math.toRadians(angleDeg)
    val ux = cos(ang)
    val uy = sin(ang)
    val px = -uy
    val py = ux
    val hw = width * 1.55 * 0.55
    var best = Double.POSITIVE_INFINITY
    val steps = 28
    for (i in 0..steps) {
        val t = i / steps.toDouble()
        val x = originX + ux * length * t
        val y = originY + uy * length * t
        val pts = arrayOf(
            x to y,
            x + px * hw to y + py * hw,
            x - px * hw to y - py * hw,
        )
        for ((sx, sy) in pts) {
            val air = hypot(sx - chipX, sy - chipY) - chipR
            if (air < best) best = air
        }
    }
    return best
}

fun innerRingEdges(cy: Double): Pair<Double, Double> {
    val rIn = Layout.FACE / 2.0 * 0.952
    val dy = cy - Layout.FACE / 2.0
    if (kotlin.math.abs(dy) >= rIn) return Layout.CENTER_X to Layout.CENTER_X
    val half = sqrt(rIn * rIn - dy * dy)
    return (Layout.CENTER_X - half) to (Layout.CENTER_X + half)
}
