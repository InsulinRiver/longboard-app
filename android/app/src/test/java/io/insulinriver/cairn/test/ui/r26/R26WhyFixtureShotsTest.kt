package io.insulinriver.cairn.test.ui.r26

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.insulinriver.cairn.test.ui.ShadowScaffold
import io.insulinriver.cairn.test.ui.WhyScreen
import io.insulinriver.cairn.test.ui.r25.dispatchStatusBar
import io.insulinriver.cairn.test.ui.r25.drawDecor
import io.insulinriver.cairn.test.ui.r25.moduleDir
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** EXAMPLE Why renders for the r26 screenshots. Not a sign-in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 1f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R26WhyFixtureShotsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun clock() {
        rule.mainClock.autoAdvance = true
    }

    @Test fun mixedLight() = mixed("why-mixed-light")

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-xxhdpi")
    fun mixedDark() = mixed("why-mixed-dark")

    @Test fun stackLight() = stack("why-stack-light", expand = false)

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-xxhdpi")
    fun stackDark() = stack("why-stack-dark", expand = false)

    @Test fun stackExpandedLight() = stack("why-stack-expanded-light", expand = true)

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-xxhdpi")
    fun stackExpandedDark() = stack("why-stack-expanded-dark", expand = true)

    private fun mixed(name: String) {
        rule.setContent {
            ShadowScaffold(tab = "Why", onTab = {}) {
                WhyScreen(
                    listOf(
                        askRow(),
                        unreadableRow("quiet", "Example Cafe", "2026-11-27T18:00:00Z"),
                    ),
                )
            }
        }
        settle()
        rule.onNodeWithText("AAPS").assertExists()
        rule.onNodeWithText("Loop").assertDoesNotExist()
        rule.onNodeWithText("Asked").assertExists()
        rule.onNodeWithText("Stayed quiet").assertExists()
        rule.onNodeWithText("Not answered yet").assertExists()
        rule.onNodeWithText("No question asked").assertExists()
        assertNoRawWhyIds(visibleTexts(rule))
        save(name)
    }

    private fun stack(name: String, expand: Boolean) {
        rule.setContent {
            ShadowScaffold(tab = "Why", onTab = {}) {
                WhyScreen(stackedWhyRows())
            }
        }
        settle()
        rule.onNodeWithText("AAPS").assertExists()
        rule.onNodeWithText("3 receipts").assertExists()
        rule.onNodeWithText("Example Cafe", substring = true).assertExists()
        val texts = visibleTexts(rule)
        assertTrue(texts.any { it == "Stayed quiet" })
        assertNoRawWhyIds(texts)
        if (expand) {
            rule.onNodeWithText("Show the 3 receipts").performClick()
            rule.waitForIdle()
            rule.onNodeWithText("Example Grill", substring = true).assertExists()
        }
        save(name)
    }

    private fun settle() {
        dispatchStatusBar(rule.activity, (24 * rule.activity.resources.displayMetrics.density).toInt())
        rule.waitForIdle()
    }

    private fun save(name: String) {
        val bitmap = drawDecor(rule.activity)
        val dir = File(moduleDir(), "build/r26-shots")
        dir.mkdirs()
        val file = File(dir, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.path, file.length() > 1000)
    }
}
