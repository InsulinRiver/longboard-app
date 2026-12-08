package io.insulinriver.cairn.test.glasses

import org.junit.Assert.assertEquals
import org.junit.Test

class GlassesAxisLabelTest {
    @Test fun eachLabelEqualsTheLineItSitsOn() {
        assertEquals(
            listOf(400.0 to "400", 180.0 to "180", 70.0 to "70"),
            CardPainter.axisMarks(mmol = false),
        )
        assertEquals(
            listOf(22.2 to "22.2", 10.0 to "10.0", 3.9 to "3.9"),
            CardPainter.axisMarks(mmol = true),
        )
    }
}
