package io.insulinriver.cairn.test.watchcore

/**
 * Text the complication data sources publish.
 * A missing reading is an honest placeholder, never a made-up glucose number
 * and never EMPTY or NO_DATA (those hide the watch-face slot).
 */
const val NO_GLUCOSE_TEXT = "---"
const val NO_VALUE_TEXT = "--"

/** Watch-face applicationId that matches a wear install package. */
fun watchFacePackage(installPackage: String): String = "$installPackage.watchface"

data class SlotCopy(val type: String, val text: String)

fun slotCopy(packet: WearPacket?, nowMillis: Long, phoneNode: Boolean): Map<String, SlotCopy> {
    val face = decide(faceInputOf(packet, nowMillis, phoneNode))
    val chartSamples = packet?.samples?.any { it.mgdl != null } == true
    return mapOf(
        "glucose" to SlotCopy("SHORT_TEXT", face.hero.ifBlank { NO_GLUCOSE_TEXT }),
        "trend" to SlotCopy("SMALL_IMAGE", face.arrow ?: NO_VALUE_TEXT),
        "chart" to SlotCopy("SMALL_IMAGE", if (chartSamples) "chart" else NO_VALUE_TEXT),
        "iob" to SlotCopy("SHORT_TEXT", face.iobText.ifBlank { NO_VALUE_TEXT }),
    )
}

/** Short cream dash so a trend slot with no arrow is still visibly wired. */
fun noDataDash(size: Int = 48): IntArray {
    val pixels = IntArray(size * size)
    val color = Palette.CREAM.packed()
    val thickness = (size / 16).coerceAtLeast(2)
    val y = size / 2
    val x0 = size / 5
    val x1 = size - size / 5
    for (x in x0 until x1) {
        for (dy in 0 until thickness) {
            val yy = y - thickness / 2 + dy
            if (yy in 0 until size) pixels[yy * size + x] = color
        }
    }
    return pixels
}
