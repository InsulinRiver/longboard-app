package io.insulinriver.cairn.test.ui.v2

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.insulinriver.cairn.test.ui.ShadowScaffold
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import io.insulinriver.cairn.test.ui.theme.LongboardDock
import io.insulinriver.cairn.test.ui.theme.dockPill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp", fontScale = 1f)
class UiV2DockTest {
    @get:Rule
    val rule = idleComposeRule()

    @Test fun shadowHostLabelsAreTodayAapsUsualWhySettings() {
        val picked = mutableStateOf("Today")
        rule.setContent {
            val tab = remember { picked }
            ShadowScaffold(tab.value, { tab.value = it; picked.value = it }) {
                Box(Modifier.fillMaxSize())
            }
        }
        val labels = listOf("Today", "AAPS", "Why", "Settings")
        labels.forEach { rule.onNodeWithText(it).assertExists() }
        rule.onNodeWithText("Loop").assertDoesNotExist()
        rule.onNodeWithText("Usual").assertDoesNotExist()
        rule.onNodeWithText("AAPS").performClick()
        assertEquals("Loop", picked.value)
        rule.onNodeWithText("Settings").assertExists()
        rule.onNodeWithText("Set").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
    fun settingsIsNeverShortenedAt360() {
        rule.setContent { ShadowScaffold("Settings", {}) { Box(Modifier.fillMaxSize()) } }
        rule.onNodeWithText("Settings").assertExists()
    }

    @Test @Config(qualifiers = "w412dp-h915dp", fontScale = 1.3f)
    fun settingsIsNeverShortenedAt412() {
        rule.setContent { ShadowScaffold("Today", {}) { Box(Modifier.fillMaxSize()) } }
        rule.onNodeWithText("Settings").assertExists()
    }

    @Test fun selectedPillIsMintInBothThemes() {
        assertEquals(LongboardColors.Mint, dockPill(false))
        assertEquals(LongboardColors.Mint, dockPill(true))
        val dock = mainFile("src/main/java/io/insulinriver/cairn/test/ui/theme/LongboardDock.kt").readText()
        assertFalse(dock.contains("selected && dark -> LongboardColors.DeepRiver"))
        assertEquals(Color(0xFFC0E0CB), LongboardColors.Mint)
    }

    @Test fun overviewDockSaysAaps() {
        rule.setContent { LongboardDock("Today", {}, {}, {}, {}, {}, {}) }
        rule.onNodeWithText("AAPS").assertExists()
        rule.onNodeWithText("Loop").assertDoesNotExist()
        rule.onNodeWithText("Open AAPS").assertDoesNotExist()
        assertTrue(mainFile("src/main/java/io/insulinriver/cairn/test/ui/theme/LongboardDock.kt").readText().contains("\"Loop\""))
    }
}
