package io.insulinriver.cairn.test.ui.r25

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import io.insulinriver.cairn.test.model.parseFixture
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.openAapsNotice
import io.insulinriver.cairn.test.ui.Night
import io.insulinriver.cairn.test.ui.OverviewScreen
import io.insulinriver.cairn.test.ui.Paper
import io.insulinriver.cairn.test.ui.ShadowScaffold
import io.insulinriver.cairn.test.ui.WhyScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.ZoneId

/** EXAMPLE fixture renders for the r25 screenshots. Numbers come from example/preview.json. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 1f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R25FixtureShotsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun clock() {
        rule.mainClock.autoAdvance = true
    }

    @Test fun hostedOverviewLight() = hostedOverview("hosted-overview-light")

    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi")
    fun hostedOverviewDark() = hostedOverview("hosted-overview-dark")

    @Test fun whyLight() = why("why-light")

    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi")
    fun whyDark() = why("why-dark")

    @Test fun noticeLight() = notice("notice-icon-b-light", Paper)

    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi")
    fun noticeDark() = notice("notice-icon-b-dark", Night)

    private fun hostedOverview(name: String) {
        val shown = exampleOverview()
        rule.setContent {
            ShadowScaffold(tab = "Loop", onTab = {}) {
                OverviewScreen(
                    presented = shown,
                    onOpenAaps = {},
                    onSettings = {},
                    onOtherTab = {},
                    useSafeArea = false,
                    showDock = false,
                )
            }
        }
        settle()
        listOf("Today", "AAPS", "Why", "Settings").forEach { label ->
            assertEquals(label, 1, rule.onAllNodesWithText(label).fetchSemanticsNodes().size)
        }
        assertEquals(0, rule.onAllNodesWithText("Loop").fetchSemanticsNodes().size)
        rule.onNodeWithText("Open AAPS").assertExists()
        save(name)
    }

    private fun why(name: String) {
        val reason = "The order had more than one of the same main item, so Longboard asks how many were the user's instead of guessing."
        rule.setContent {
            ShadowScaffold(tab = "Why", onTab = {}) {
                WhyScreen(
                    listOf(
                        DecisionRow(
                            id = "example-why",
                            recordedAt = "2026-10-24T18:23:00Z",
                            messageId = "example-why",
                            outcome = "ASK",
                            shownAs = "ASK",
                            rule = "multiple_of_one_main",
                            reason = reason,
                            question = "How many of the Example Sandwich were yours?",
                            answer = null,
                            grams = null,
                            sources = "",
                            handoff = "open",
                            detail = """{"from":"Example Cafe","dateUtc":"2026-10-24T18:23:00Z","body":"EXAMPLE","proposedAt":1}""",
                        ),
                    ),
                )
            }
        }
        settle()
        rule.onNodeWithText("AAPS").assertExists()
        rule.onNodeWithText("instead of guessing", substring = true).assertExists()
        assertEquals(0, rule.onAllNodesWithText("Loop").fetchSemanticsNodes().size)
        save(name)
    }

    private fun notice(name: String, ground: androidx.compose.ui.graphics.Color) {
        val copy = openAapsNotice(32, "EXAMPLE fixture, not an official chain value", true, "Example Sandwich").text
        rule.setContent {
            Column(Modifier.fillMaxSize().background(ground)) {
                IconBNoticeRow(copy)
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Open AAPS to log them.", substring = true).assertExists()
        val bitmap = save(name)
        val icon = rule.onNode(
            androidx.compose.ui.test.hasContentDescription("Longboard notification icon"),
            useUnmergedTree = true,
        ).fetchSemanticsNode().boundsInRoot
        var ink = 0
        val left = icon.left.toInt().coerceAtLeast(0)
        val top = icon.top.toInt().coerceAtLeast(0)
        val right = icon.right.toInt().coerceAtMost(bitmap.width - 1)
        val bottom = icon.bottom.toInt().coerceAtMost(bitmap.height - 1)
        for (y in top until bottom step 2) {
            for (x in left until right step 2) {
                if (android.graphics.Color.alpha(bitmap.getPixel(x, y)) > 200 &&
                    android.graphics.Color.red(bitmap.getPixel(x, y)) > 220
                ) ink++
            }
        }
        assertTrue("pintail pixels in $name: $ink", ink > 8)
    }

    private fun exampleOverview() = run {
        val json = rule.activity.assets.open("example/preview.json").bufferedReader().use { it.readText() }
        val fixture = parseFixture(json)
        present(fixture.snapshot, fixture.now, true, null, ZoneId.of("America/Boise"))
    }

    private fun settle() {
        dispatchStatusBar(rule.activity, (24 * rule.activity.resources.displayMetrics.density).toInt())
        rule.waitForIdle()
    }

    private fun save(name: String): Bitmap {
        val bitmap = drawDecor(rule.activity)
        val dir = File("build/r25-shots")
        dir.mkdirs()
        val file = File(dir, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.path, file.length() > 1000)
        return bitmap
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 1f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R25BadgeShotTest {
    @get:Rule
    val rule = createAndroidComposeRule<io.insulinriver.cairn.test.ExampleShadowActivity>()

    @Before fun clock() {
        rule.mainClock.autoAdvance = true
    }

    @Test fun badgeLight() = shot("example-ask-badge-light")

    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi")
    fun badgeDark() = shot("example-ask-badge-dark")

    private fun shot(name: String) {
        val statusPx = (24 * rule.activity.resources.displayMetrics.density).toInt()
        rule.waitForIdle()
        dispatchStatusBar(rule.activity, statusPx)
        rule.waitForIdle()
        val top = rule.onNodeWithText("EXAMPLE DATA").fetchSemanticsNode().boundsInRoot.top
        assertTrue("$name badge top $top vs $statusPx", top >= statusPx)
        val bitmap = drawDecor(rule.activity)
        val dir = File("build/r25-shots")
        dir.mkdirs()
        val file = File(dir, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 1000)
    }
}
