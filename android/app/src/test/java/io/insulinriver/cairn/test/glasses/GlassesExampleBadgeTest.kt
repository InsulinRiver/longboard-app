package io.insulinriver.cairn.test.glasses

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.model.parseBodies
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.ui.OverviewScreen
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GlassesExampleBadgeTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun liveGlassesCardDoesNotShowExampleData() {
        assertFalse(examplePixels(paint(false)))
    }

    @Test fun exampleGlassesCardShowsExampleData() {
        assertTrue(examplePixels(paint(true)))
    }

    @Test fun livePhonePlateDoesNotShowExampleData() {
        show(false)
        rule.onNodeWithText("EXAMPLE DATA").assertDoesNotExist()
    }

    @Test fun examplePhonePlateShowsExampleData() {
        show(true)
        assertTrue(rule.onAllNodesWithText("EXAMPLE DATA").fetchSemanticsNodes().isNotEmpty())
    }

    private fun paint(example: Boolean): Bitmap {
        val card = GlassesCard(
            "Glucose 142, steady, 2 minutes ago.",
            "142 mg/dL, steady, 2 min ago",
            "IOB 1.2 U, 3 min ago",
            RangeColor.GREEN,
            RangeColor.NEUTRAL,
            null,
        )
        val field = card.javaClass.declaredFields.firstOrNull { it.name == "example" }
        if (field != null) {
            field.isAccessible = true
            field.set(card, example)
        }
        return checkNotNull(CardPainter.draw(card, rule.activity))
    }

    private fun examplePixels(bitmap: Bitmap): Boolean {
        var ink = 0
        for (y in 30 until 80) {
            for (x in 420 until 590) {
                val rgb = bitmap.getPixel(x, y) and 0xFFFFFF
                val r = (rgb shr 16) and 0xFF
                val g = (rgb shr 8) and 0xFF
                val b = rgb and 0xFF
                if (b > r + 20 && g > r && b > 40) ink += 1
            }
        }
        return ink > 20
    }

    private fun show(example: Boolean) {
        val now = Instant.parse("2026-11-24T18:00:00Z")
        val at = now.minusSeconds(120).toEpochMilli()
        val shown = present(
            parseBodies(
                """{"settings":{"units":"mg/dl"}}""",
                """[{"type":"sgv","sgv":142,"date":$at,"direction":"Flat"}]""",
                "[]",
                "[]",
            ),
            now,
            example,
            null,
            ZoneId.of("UTC"),
        )
        rule.setContent {
            OverviewScreen(shown, {}, {}, {}, useSafeArea = false, onMenu = {})
        }
    }
}
