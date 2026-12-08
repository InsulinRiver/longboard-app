package io.insulinriver.cairn.test.watchcore

/**
 * First-match hero for the Longboard face. Urgent low is strictly under 55 mg/dL.
 * The art module does not encode that cutoff; this gate does.
 * Age is minutes from the reading's own date, not from fetch time.
 */
enum class FaceState {
    NO_DATA,
    PHONE_DISCONNECTED,
    WARMUP,
    DASHED,
    URGENT_DIM,
    STALE_DIM,
    HIGH_WORD,
    LOW_WORD,
    URGENT,
    NUMERIC,
}

enum class NumberStyle { NEUTRAL, STALE, URGENT, LOW, HIGH, TIEDYE, IN_RANGE }

data class FaceInput(
    val hasReading: Boolean,
    val phoneConnected: Boolean,
    val warmup: Boolean,
    val nowMillis: Long,
    val dateMillis: Long? = null,
    val mgdl: Double? = null,
    val sensorWord: String? = null,
    val direction: String? = null,
    val sensorMin: Double? = null,
    val sensorMax: Double? = null,
    val sensorLowLimit: Double? = null,
    val iob: Double? = null,
)

data class FaceDecision(
    val state: FaceState,
    val hero: String,
    val plate: Boolean,
    val plateDim: Double,
    val frameDim: Double,
    val style: NumberStyle,
    val arrow: String?,
    val ageLabel: String?,
    val unit: String,
    val limitCaption: String?,
    val status: String?,
    val iobText: String,
    val ageMinutes: Double?,
)

fun ageMinutes(dateMillis: Long, nowMillis: Long): Double =
    (nowMillis - dateMillis) / 60_000.0

/**
 * Product urgent-low check. False for a missing value, a future date, age at or
 * after 15 minutes, a value that is not strictly below 55, or a value outside
 * the sensor's own range when that range was provided.
 */
fun urgentAllowed(
    value: Double?,
    ageMin: Double?,
    sensorMin: Double? = null,
    sensorMax: Double? = null,
): Boolean {
    if (value == null || ageMin == null) return false
    if (ageMin < 0.0 || ageMin >= Palette.STALE_DASH_MIN) return false
    if (value >= Palette.URGENT_BELOW) return false
    if (sensorMin != null && value < sensorMin) return false
    if (sensorMax != null && value > sensorMax) return false
    return true
}

fun badgeDim(ageMin: Double?): Double =
    if (ageMin != null && ageMin >= Palette.DIM_AGE_MIN && ageMin < Palette.STALE_DASH_MIN) {
        Palette.DIM_FACTOR
    } else {
        1.0
    }

fun formatMgdl(value: Double): String {
    val towardZero = if (value >= 0) kotlin.math.floor(value).toInt() else kotlin.math.ceil(value).toInt()
    return towardZero.toString()
}

fun formatIob(value: Double?): String {
    if (value == null || value.isNaN()) return "--"
    val tenths = kotlin.math.round(value * 10.0) / 10.0
    return "%.1f U".format(tenths)
}

fun lowLimitCaption(sensorLowLimit: Double?): String? {
    if (sensorLowLimit == null || sensorLowLimit.isNaN()) return null
    val text = if (sensorLowLimit == kotlin.math.floor(sensorLowLimit)) {
        sensorLowLimit.toInt().toString()
    } else {
        sensorLowLimit.toString()
    }
    return "below $text"
}

private fun numberStyle(mgdl: Double, direction: String?): NumberStyle = when {
    mgdl < 70.0 -> NumberStyle.LOW
    mgdl > 180.0 -> NumberStyle.HIGH
    direction in Palette.TIEDYE_TRENDS && mgdl in 75.0..105.0 -> NumberStyle.TIEDYE
    else -> NumberStyle.IN_RANGE
}

private fun arrowFor(direction: String?, show: Boolean, numericCurrent: Boolean): String? {
    if (!show) return null
    if (direction != null && direction in Palette.ARROW_STEMS) return direction
    if (numericCurrent) return "NONE"
    return null
}

private fun ageText(ageMin: Double, dashed: Boolean): String {
    val minutes = kotlin.math.floor(ageMin).toInt().coerceAtLeast(0)
    return if (dashed) "$minutes min ago" else "$minutes min"
}

fun decide(input: FaceInput): FaceDecision {
    val noAge = FaceDecision(
        state = FaceState.NO_DATA,
        hero = "---",
        plate = false,
        plateDim = 1.0,
        frameDim = Palette.DIM_FRAME,
        style = NumberStyle.NEUTRAL,
        arrow = null,
        ageLabel = null,
        unit = "mg/dL",
        limitCaption = null,
        status = "No data",
        iobText = "--",
        ageMinutes = null,
    )
    val word = when (input.sensorWord) {
        "LOW", "HIGH" -> input.sensorWord
        else -> null
    }
    val outside = when {
        word != null -> word
        input.mgdl != null && input.sensorMin != null && input.mgdl < input.sensorMin -> "LOW"
        input.mgdl != null && input.sensorMax != null && input.mgdl > input.sensorMax -> "HIGH"
        else -> null
    }
    val numeric = if (outside == null) input.mgdl else null
    val usable = input.hasReading && input.dateMillis != null && (numeric != null || outside != null)

    if (input.warmup && !usable) {
        return noAge.copy(state = FaceState.WARMUP, status = "Warmup")
    }
    if (!input.phoneConnected && !usable) {
        return noAge.copy(state = FaceState.PHONE_DISCONNECTED, status = "Phone")
    }
    if (!usable) return noAge

    val date = input.dateMillis ?: return noAge
    val age = ageMinutes(date, input.nowMillis)
    val future = age < 0.0
    val iobText = formatIob(input.iob)
    if (future || age >= Palette.STALE_DASH_MIN) {
        return FaceDecision(
            state = FaceState.DASHED,
            hero = "---",
            plate = false,
            plateDim = 1.0,
            frameDim = Palette.DIM_FRAME,
            style = NumberStyle.NEUTRAL,
            arrow = null,
            ageLabel = if (future) null else ageText(age, dashed = true),
            unit = "mg/dL",
            limitCaption = null,
            status = null,
            iobText = iobText,
            ageMinutes = if (future) null else age,
        )
    }
    val lowWord = outside == "LOW"
    val highWord = outside == "HIGH"
    val urgentNumber = numeric != null && urgentAllowed(numeric, age, input.sensorMin, input.sensorMax)
    val plateKind = lowWord || urgentNumber
    val dimming = age >= Palette.DIM_AGE_MIN
    val hero = when {
        lowWord -> "LOW"
        highWord -> "HIGH"
        numeric != null -> formatMgdl(numeric)
        else -> "---"
    }
    val showArrow = !dimming && !lowWord && !highWord && numeric != null
    val arrow = arrowFor(input.direction, showArrow, numericCurrent = numeric != null && !dimming)
    val caption = if (lowWord) lowLimitCaption(input.sensorLowLimit) else null
    return when {
        plateKind && dimming -> FaceDecision(
            state = FaceState.URGENT_DIM,
            hero = hero,
            plate = true,
            plateDim = Palette.DIM_FACTOR,
            frameDim = Palette.DIM_FRAME,
            style = NumberStyle.URGENT,
            arrow = null,
            ageLabel = ageText(age, dashed = false),
            unit = "mg/dL",
            limitCaption = caption,
            status = null,
            iobText = iobText,
            ageMinutes = age,
        )
        dimming -> FaceDecision(
            state = FaceState.STALE_DIM,
            hero = hero,
            plate = false,
            plateDim = 1.0,
            frameDim = Palette.DIM_FRAME,
            style = NumberStyle.STALE,
            arrow = null,
            ageLabel = ageText(age, dashed = false),
            unit = "mg/dL",
            limitCaption = null,
            status = null,
            iobText = iobText,
            ageMinutes = age,
        )
        highWord -> FaceDecision(
            state = FaceState.HIGH_WORD,
            hero = "HIGH",
            plate = false,
            plateDim = 1.0,
            frameDim = Palette.DIM_FRAME,
            style = NumberStyle.HIGH,
            arrow = null,
            ageLabel = ageText(age, dashed = false),
            unit = "mg/dL",
            limitCaption = null,
            status = null,
            iobText = iobText,
            ageMinutes = age,
        )
        lowWord -> FaceDecision(
            state = FaceState.LOW_WORD,
            hero = "LOW",
            plate = true,
            plateDim = 1.0,
            frameDim = Palette.DIM_FRAME,
            style = NumberStyle.URGENT,
            arrow = null,
            ageLabel = ageText(age, dashed = false),
            unit = "mg/dL",
            limitCaption = caption,
            status = null,
            iobText = iobText,
            ageMinutes = age,
        )
        urgentNumber -> FaceDecision(
            state = FaceState.URGENT,
            hero = hero,
            plate = true,
            plateDim = 1.0,
            frameDim = Palette.DIM_FRAME,
            style = NumberStyle.URGENT,
            arrow = arrow,
            ageLabel = ageText(age, dashed = false),
            unit = "mg/dL",
            limitCaption = null,
            status = null,
            iobText = iobText,
            ageMinutes = age,
        )
        else -> FaceDecision(
            state = FaceState.NUMERIC,
            hero = hero,
            plate = false,
            plateDim = 1.0,
            frameDim = Palette.DIM_FRAME,
            style = numeric?.let { numberStyle(it, input.direction) } ?: NumberStyle.NEUTRAL,
            arrow = arrow,
            ageLabel = ageText(age, dashed = false),
            unit = "mg/dL",
            limitCaption = null,
            status = null,
            iobText = iobText,
            ageMinutes = age,
        )
    }
}

/**
 * Ink for the hero digits. A value under 55 is the hot-rod light digit, never LOW red.
 * 55–69 stays LOW #FF6B6B.
 */
fun heroInk(hero: String, style: NumberStyle, ambient: Boolean): Rgb {
    val value = hero.toDoubleOrNull()
    if (value != null && value < Palette.URGENT_BELOW) {
        return if (ambient) Palette.SILVER_LIGHT else Palette.DIGIT
    }
    if (ambient) {
        return if (style == NumberStyle.URGENT) Palette.SILVER_LIGHT else Palette.CREAM
    }
    return when (style) {
        NumberStyle.URGENT -> Palette.DIGIT
        NumberStyle.LOW -> Palette.LOW
        NumberStyle.HIGH, NumberStyle.STALE -> Palette.HIGH
        NumberStyle.IN_RANGE, NumberStyle.TIEDYE -> Palette.IN_RANGE
        NumberStyle.NEUTRAL -> Palette.SKY
    }
}

fun styleColor(style: NumberStyle): Rgb? = when (style) {
    NumberStyle.IN_RANGE -> Palette.IN_RANGE
    NumberStyle.LOW -> Palette.LOW
    NumberStyle.HIGH -> Palette.HIGH
    NumberStyle.STALE -> Palette.STALE
    NumberStyle.URGENT -> Palette.DIGIT
    NumberStyle.TIEDYE -> null
    NumberStyle.NEUTRAL -> Palette.SKY
}

/** Future transitions the complication timeline can pre-announce. Not a poll. */
fun futureTransitions(dateMillis: Long, nowMillis: Long): List<Long> {
    val at10 = dateMillis + 10L * 60_000L
    val at15 = dateMillis + 15L * 60_000L
    return listOf(at10, at15).filter { it > nowMillis }
}

/**
 * Allows a complication update on a new reading, a state-bucket change, or a
 * civil-hour change. Refuses a repeat inside five minutes when nothing changed.
 */
class UpdateBudget(private val minIntervalMillis: Long = 300_000L) {
    private var lastAt = Long.MIN_VALUE
    private var lastKey: String? = null

    fun allow(nowMillis: Long, key: String): Boolean {
        val changed = key != lastKey
        if (!changed && nowMillis - lastAt < minIntervalMillis) return false
        lastKey = key
        lastAt = nowMillis
        return true
    }
}
