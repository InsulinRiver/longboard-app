package io.insulinriver.cairn.test.glasses

/** Stops, angle, band, and gate. A reorder touches only this object. */
object TieDyeConfig {
    const val TIEDYE_ENABLED = true
    const val TIEDYE_ANGLE_DEG = 110.0
    const val TIEDYE_MIN_MGDL = 75
    const val TIEDYE_MAX_MGDL = 105
    const val TIEDYE_MIN_MMOL = 4.2
    const val TIEDYE_MAX_MMOL = 5.8

    @JvmField
    val TIEDYE_STOPS: List<TieStop> = listOf(
        TieStop(0x8DD2DA, 10.0),
        TieStop(0xC0E0CB, 30.0),
        TieStop(0xF8EAB0, 50.0),
        TieStop(0xFAA826, 70.0),
        TieStop(0xF3A3BC, 90.0),
    )

    @JvmField
    val TIEDYE_TRENDS: Set<NsTrend> = setOf(
        NsTrend.DOUBLE_UP,
        NsTrend.SINGLE_UP,
        NsTrend.FORTY_FIVE_UP,
        NsTrend.FLAT,
        NsTrend.FORTY_FIVE_DOWN,
    )
}
