package io.insulinriver.cairn.test.accept13

import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The fill check must reject a Secondary button that actually paints a fill.
 * An outline button, the shipped shape, stays under the same deltaE of 5.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 1.0f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OpenAapsFillProbeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun filledSecondaryFailsTheSameFillCheck() {
        rule.setContent {
            Column(Modifier.fillMaxSize().background(Color.White).padding(24.dp)) {
                probeButton("Outline", filled = false)
                probeButton("Filled", filled = true)
            }
        }
        rule.waitForIdle()
        val shot = ScreenPipeline(rule).draw()
        val pixels = shot.asImageBitmap().toPixelMap()
        val density = rule.activity.resources.displayMetrics.density
        val outline = delta(pixels, density, "Outline")
        val filled = delta(pixels, density, "Filled")
        assertTrue("outline deltaE $outline", openAapsNeutralFailures(outline, borderInked = true).none { it.contains("fill") })
        val flagged = openAapsNeutralFailures(filled, borderInked = true)
        assertTrue("filled deltaE $filled flags $flagged", flagged.any { it.contains("fill") })
    }

    @androidx.compose.runtime.Composable
    private fun probeButton(label: String, filled: Boolean) {
        Text(
            label,
            color = Color.Black,
            fontSize = 16.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(top = 16.dp)
                .fillMaxWidth()
                .then(if (filled) Modifier.drawBehind { drawRect(Color(0xFFEB5A71)) } else Modifier)
                .border(BorderStroke(1.5.dp, Color.Black), RoundedCornerShape(14.dp))
                .clickable {}
                .padding(vertical = 14.dp),
        )
    }

    private fun delta(pixels: androidx.compose.ui.graphics.PixelMap, density: Float, label: String): Double {
        val node = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher(label) { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true &&
                node.config.contains(SemanticsActions.OnClick)
        }, useUnmergedTree = true).fetchSemanticsNodes().first()
        val box = node.boundsInRoot
        return interiorFillDelta(pixels, box.left, box.top, box.right, box.bottom, density)
    }
}
