package io.insulinriver.cairn.test.watchcore

/**
 * Colours and geometry quoted from the Longboard v8 / aod-v5 scripts and spec v2.
 * Chart ruby is mg/dL < 54. Urgent low on the hero is a product rule, strictly < 55.
 */
data class Rgb(val r: Int, val g: Int, val b: Int) {
    fun dim(factor: Double): Rgb {
        if (factor >= 0.999) return this
        return Rgb(
            kotlin.math.round(r * factor).toInt().coerceIn(0, 255),
            kotlin.math.round(g * factor).toInt().coerceIn(0, 255),
            kotlin.math.round(b * factor).toInt().coerceIn(0, 255),
        )
    }

    fun hex(): String = "#%02X%02X%02X".format(r, g, b)

    fun packed(alpha: Int = 255): Int =
        (alpha.coerceIn(0, 255) shl 24) or (r shl 16) or (g shl 8) or b
}

object Palette {
    val NIGHT = Rgb(0x1C, 0x19, 0x51)
    val SKY = Rgb(0xF8, 0xEA, 0xB0)
    val IN_RANGE = Rgb(0x3E, 0xE8, 0xC8)
    val LOW = Rgb(0xFF, 0x6B, 0x6B)
    val HIGH = Rgb(0xF8, 0xEA, 0xB0)
    val STALE = HIGH
    val RUBY = Rgb(0xD0, 0x23, 0x4D)
    val ROSE = Rgb(0xEB, 0x5A, 0x71)
    val RIVER_TEAL = Rgb(0x1F, 0x92, 0xB1)
    val AMBER_GOLD = Rgb(0xFA, 0xA8, 0x26)
    val DEEP_RIVER = Rgb(0x0E, 0x3C, 0x61)
    val CREAM = Rgb(0xB8, 0xAD, 0x82)
    val AOD_AQUA = Rgb(0x6E, 0xA4, 0xAA)
    val BLACK = Rgb(0, 0, 0)
    val DIGIT = Rgb(0xFF, 0xF4, 0xF7)
    val CANDY_LIT = Rgb(0xE0, 0x14, 0x2E)
    val CANDY_MID = Rgb(0xC8, 0x10, 0x2E)
    val CANDY_EDGE = Rgb(0x8E, 0x0B, 0x20)
    val WELL = Rgb(0x8E, 0x0B, 0x20)
    val WELL_MID = Rgb(0x7A, 0x0A, 0x1C)
    val WELL_SHADE = Rgb(0x6A, 0x09, 0x18)
    val SILVER_LIGHT = Rgb(0xF5, 0xF7, 0xFA)
    val SILVER_DARK = Rgb(0xA8, 0xAE, 0xBA)

    const val URGENT_BELOW = 55.0
    const val DIM_AGE_MIN = 10.0
    const val STALE_DASH_MIN = 15.0
    const val DIM_FACTOR = 0.62
    const val DIM_FRAME = 1.0
    const val PLOT_RUBY_BELOW = 54.0

    val TIEDYE_TRENDS = setOf(
        "DoubleUp", "SingleUp", "FortyFiveUp", "Flat", "FortyFiveDown",
    )
    val ARROW_STEMS = setOf(
        "DoubleUp", "SingleUp", "FortyFiveUp", "Flat",
        "FortyFiveDown", "SingleDown", "DoubleDown",
    )
    val NONE_DIRECTIONS = setOf(
        "NONE", "NOT COMPUTABLE", "RATE OUT OF RANGE", "TripleUp", "TripleDown",
    )
}

/**
 * Colour of the glucose trace core, drawn on top of a thinner night edge.
 * In range is teal #3EE8C8, above 180 is sky #F8EAB0, 55–69 is LOW #FF6B6B,
 * and under 55 is the hot-rod candy red.
 */
fun traceCoreColor(mgdl: Double): Rgb = when {
    mgdl < 55.0 -> Palette.CANDY_LIT
    mgdl < 70.0 -> Palette.LOW
    mgdl <= 180.0 -> Palette.IN_RANGE
    else -> Palette.SKY
}

fun plotStrokeColor(mgdl: Double): Rgb = when {
    mgdl < Palette.PLOT_RUBY_BELOW -> Palette.RUBY
    mgdl < 70.0 -> Palette.ROSE
    mgdl < 180.0 -> Palette.RIVER_TEAL
    else -> Palette.AMBER_GOLD
}

fun relativeLuminance(rgb: Rgb): Double {
    fun lin(c: Int): Double {
        val s = c / 255.0
        return if (s <= 0.04045) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
    }
    return 0.2126 * lin(rgb.r) + 0.7152 * lin(rgb.g) + 0.0722 * lin(rgb.b)
}

fun contrastRatio(a: Rgb, b: Rgb): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    val hi = maxOf(la, lb)
    val lo = minOf(la, lb)
    return (hi + 0.05) / (lo + 0.05)
}

object Layout {
    const val FACE = 450
    const val CENTER_X = 225.0
    const val HZ = 282
    const val SUN_X = 302.0
    const val SUN_Y = 282.0
    const val SUN_R = 31.0
    const val Y_TIME = 55
    const val Y_NUM = 119
    const val Y_UNIT = 167
    const val Y_LABEL = 419
    const val TIME_PX = 62
    const val NUM_PX = 78
    const val UNIT_PX = 21
    const val AGE_PX = 14
    const val CHIP_R = 33
    const val CHART_L = 56.0
    const val CHART_T = 180.0
    const val CHART_R = 394.0
    const val CHART_B = 256.0
    const val INSET = 14.0
    const val INSET_L = 40.0
    const val YLO = 60.0
    const val YHI = 195.0
    const val BAND_LO = 70.0
    const val BAND_HI = 180.0
    /** Hour-label row under the chart. Kept put so IOB's air under the pills stays put. */
    const val HOUR_LABEL_CY = 258.85185185185185
    val AGE_PILL = doubleArrayOf(262.25, 158.68, 309.0, 175.32)
    const val AGE_CLEARANCE = 28.0
    const val LABEL_INK_X = 225.46
    val CHIP_BPM = intArrayOf(80, 132)
    val CHIP_STEPS = intArrayOf(370, 132)
    val CHIP_IOB = intArrayOf(225, 308)
    val HOTROD_PLATE = doubleArrayOf(171.5, 87.42, 278.5, 150.57)
    val HOTROD_OUTER = doubleArrayOf(166.0, 81.92, 284.0, 156.07)
    val HOTROD_LOW_PLATE = doubleArrayOf(132.75, 86.92, 317.25, 151.07)
    const val HOTROD_W = 5.5
    const val HOTROD_C = 11.0
    const val CIRCLE_PIXELS = 157648
    const val AOD_LIT_PIXELS = 19267
    const val AOD_LIT_PERCENT = 12.22
}

object InkWidths {
    private val widths = mapOf(
        "8am" to 28.00, "9am" to 28.00, "10am" to 34.25, "11am" to 30.75,
        "12am" to 33.50, "12pm" to 34.25, "1am" to 25.25, "9pm" to 28.75,
        "10pm" to 35.00, "11pm" to 31.25, "2am" to 28.00, "3am" to 28.25,
        "4am" to 28.25, "5am" to 28.00, "6am" to 28.00, "7am" to 27.50,
        "1pm" to 25.75, "2pm" to 28.50, "3pm" to 28.75, "4pm" to 28.75,
        "5pm" to 28.50, "6pm" to 28.50, "7pm" to 28.00, "8pm" to 28.50,
        "00" to 17.75, "08" to 17.25, "09" to 17.25, "10" to 14.25,
        "11" to 10.25, "12" to 13.25, "13" to 13.75, "22" to 16.00, "23" to 16.50,
    )

    fun width(label: String): Double = widths[label] ?: (label.length * 8.5)

    fun height(label: String): Double = if (label.any { it == 'p' || it == 'g' || it == 'y' }) 13.25 else 10.50
}
