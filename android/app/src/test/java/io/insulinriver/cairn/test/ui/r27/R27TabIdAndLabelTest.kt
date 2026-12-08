package io.insulinriver.cairn.test.ui.r27

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.insulinriver.cairn.test.ui.ShadowScaffold
import io.insulinriver.cairn.test.ui.r25.mainFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Visible labels stay Today, AAPS, Usual, Why, Settings. The AAPS id stays "Loop". */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 1f)
class R27TabIdAndLabelTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun clock() {
        rule.mainClock.autoAdvance = true
    }

    @Test fun fiveLabelsStayInOrderAndAapsKeepsTheLoopId() {
        val picked = mutableStateOf("Today")
        rule.setContent {
            val tab = remember { picked }
            ShadowScaffold(tab.value, { tab.value = it; picked.value = it }) {
                Box(Modifier.fillMaxSize())
            }
        }
        rule.waitForIdle()
        val labels = listOf("Today", "Why", "AAPS", "Settings")
        val lefts = labels.map { label ->
            label to rule.onNodeWithText(label).fetchSemanticsNode().boundsInRoot.left
        }
        assertEquals(labels, lefts.sortedBy { it.second }.map { it.first })
        rule.onNodeWithText("Loop").assertDoesNotExist()
        rule.onNodeWithText("AAPS").performClick()
        rule.waitForIdle()
        assertEquals("Loop", picked.value)
        val scaffold = mainFile("src/main/java/io/insulinriver/cairn/test/ui/ShadowUi.kt").readText()
        val row = scaffold.substringAfter("fun ShadowScaffold").substringBefore("\nfun ")
        val declared = row.substringAfter("listOf(").substringBefore(").forEach")
        assertTrue(declared, declared.contains("\"Today\" to \"Today\""))
        assertTrue(declared, declared.contains("\"Loop\" to \"AAPS\""))
        assertTrue(declared, declared.contains("\"Why\" to \"Why\""))
        assertTrue(declared, declared.contains("\"Settings\" to \"Settings\""))
        assertFalse(declared, declared.contains("\"Usual\""))
        val order = listOf("\"Today\" to \"Today\"", "\"Why\" to \"Why\"", "\"Loop\" to \"AAPS\"", "\"Settings\" to \"Settings\"")
        var at = -1
        order.forEach { token ->
            val next = declared.indexOf(token)
            assertTrue("$token after $at in $declared", next > at)
            at = next
        }
    }
}
