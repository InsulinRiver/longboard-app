package io.insulinriver.cairn.test

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import io.insulinriver.cairn.test.model.parseFixture
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.shadow.ShowGrams
import io.insulinriver.cairn.test.shadow.gramBreakdown
import io.insulinriver.cairn.test.shadow.lineText
import io.insulinriver.cairn.test.ui.MealScreen
import io.insulinriver.cairn.test.ui.OverviewScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import java.time.ZoneId
import kotlin.math.abs

/**
 * Clinical blockers B1–B5. These describe the required behavior.
 * They are not edits to a frozen test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClinicalFixTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun fourteenMinutesStaysANormalReading() {
        val shown = reading(14)
        show(shown)
        assertEquals(0, rule.onAllNodesWithText("No recent reading").fetchSemanticsNodes().size)
        rule.onNodeWithText(shown.glucose.value).assertIsDisplayed()
        assertEquals("14m ago", shown.glucose.caption)
    }

    @Test fun fifteenMinutesIsSmallerWithTheAgeBesideTheNumber() {
        val quarter = reading(15)
        show(quarter)
        val node = rule.onNodeWithText(quarter.glucose.value).fetchSemanticsNode()
        assertTrue("15 min number stays full size ${node.size.height}", node.size.height < 160)
        val age = rule.onNodeWithText(quarter.glucose.caption!!, substring = true).fetchSemanticsNode().boundsInRoot
        assertTrue("15 min age is below the number", age.top < node.boundsInRoot.bottom)
        assertEquals(0, rule.onAllNodesWithText("No recent reading").fetchSemanticsNodes().size)
    }

    @Test fun fiftyNineMinutesIsStillDeEmphasized() {
        val almost = reading(59)
        show(almost)
        val node = rule.onNodeWithText(almost.glucose.value).fetchSemanticsNode()
        assertTrue("59 min number stays full size ${node.size.height}", node.size.height < 160)
        assertEquals(0, rule.onAllNodesWithText("No recent reading").fetchSemanticsNodes().size)
    }

    @Test fun sixtyMinutesSaysThereIsNoRecentReading() {
        val hour = reading(60)
        show(hour)
        rule.onNodeWithText("No recent reading", substring = true).assertIsDisplayed()
        rule.onNodeWithText(hour.glucose.value, substring = true).assertIsDisplayed()
    }

    @Test fun sixtyMinutesShowsTheLocalClock() {
        val hour = reading(60)
        show(hour)
        rule.onNodeWithText(localTime(60), substring = true).assertIsDisplayed()
    }

    @Test fun threeHoursSaysThereIsNoRecentReading() {
        val three = reading(180)
        show(three)
        rule.onNodeWithText("No recent reading", substring = true).assertIsDisplayed()
        rule.onNodeWithText(three.glucose.value, substring = true).assertIsDisplayed()
    }

    @Test fun threeHoursShowsTheLocalClock() {
        val three = reading(180)
        show(three)
        rule.onNodeWithText(localTime(180), substring = true).assertIsDisplayed()
    }

    @Test fun anAnsweredCountReplacesTheReceiptQuantityOnTheLine() {
        val lines = listOf(FoodLine("McDouble", 2, "main", 64.0, "McDonald's", null))
        rule.setContent {
            MealScreen(
                row = DecisionRow(
                    id = "b2",
                    recordedAt = "2026-11-20T19:14:00Z",
                    messageId = "b2",
                    outcome = "INFO",
                    shownAs = "INFO",
                    rule = "multiple_of_one_main",
                    reason = "Example only.",
                    question = "How many of the 2 McDouble were yours?",
                    answer = "0=1",
                    grams = 32,
                    sources = "McDonald's",
                    handoff = "allowed",
                    detail = "{}",
                ),
                lines = lines,
                choices = emptyList(),
                onChoice = {},
                onOpenAaps = {},
                onSaveUsual = {},
                onBack = {},
            )
        }
        assertTrue(rule.onAllNodesWithText("32 g").fetchSemanticsNodes().isNotEmpty())
        assertEquals(0, rule.onAllNodesWithText("64 g").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithText("2 x 32", substring = true).fetchSemanticsNodes().size)
    }

    @Test fun breakdownUsesPerUnitGramsAndTheLinesAddUp() {
        val two = ShowGrams.view(listOf(FoodLine("McDouble", 2, "main", 64.0, "McDonald's", null)), mapOf("0" to 2))
        assertEquals(64, two.total)
        assertEquals("McDouble 2 × 32 g", gramBreakdown(two.lines.single()))
        assertEquals(two.total, productOf(gramBreakdown(two.lines.single())))
        val one = ShowGrams.view(listOf(FoodLine("McDouble", 2, "main", 64.0, "McDonald's", null)), mapOf("0" to 1))
        assertEquals(32, one.total)
        assertEquals(one.total, productOf(gramBreakdown(one.lines.single())))
    }

    @Test fun aDietDrinkIsWithheldLikeAnUnknownDrink() {
        val lines = listOf(
            FoodLine("McDouble", 1, "main", 32.0, "McDonald's", null),
            FoodLine("Diet Coke", 1, "drink", null, null, "zero_sugar_drink"),
        )
        val view = ShowGrams.view(lines, mapOf("0" to 1))
        assertNull(view.total)
        assertTrue(view.lines.none { it.grams == 0 && it.name == "Diet Coke" })
        assertEquals("Diet Coke: No official number yet", lineText(lines[1]))
    }

    @Test fun eightUnitsWarn() {
        assertTrue(warns("8 U"))
    }

    @Test fun tenUnitsWarn() {
        assertTrue(warns("10 U"))
    }

    @Test fun elevenUnitsDoNotWarn() {
        assertTrue(!warns("11 U"))
    }

    @Test fun fiftyPlusIsNeverALowReservoir() {
        assertTrue("50+ U should not warn", !warns("50+ U"))
    }

    @Test fun anUnreadableReservoirIsNotShownAsNormal() {
        showReservoir("nope")
        rule.onNodeWithText("Reservoir unknown").performScrollTo().assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithText("nope").fetchSemanticsNodes().size)
    }

    @Test fun aDashReservoirIsNotShownAsNormal() {
        showReservoir("\u2014")
        rule.onNodeWithText("Reservoir unknown").performScrollTo().assertIsDisplayed()
    }

    private fun reading(minutesAgo: Long) = run {
        val json = (javaClass.classLoader?.getResourceAsStream("example/preview.json")
            ?: rule.activity.assets.open("example/preview.json")).bufferedReader().use { it.readText() }
        val fixture = parseFixture(json)
        val glucose = checkNotNull(fixture.snapshot.glucose)
        val at = fixture.now.minus(Duration.ofMinutes(minutesAgo))
        val snapshot = fixture.snapshot.copy(glucose = glucose.copy(at = at))
        present(snapshot, fixture.now, example = true, banner = null, zone = ZoneId.of("America/Boise")) to at
    }.let { it.first }

    private fun localTime(minutesAgo: Long): String {
        val json = (javaClass.classLoader?.getResourceAsStream("example/preview.json")
            ?: rule.activity.assets.open("example/preview.json")).bufferedReader().use { it.readText() }
        val fixture = parseFixture(json)
        val at = fixture.now.minus(Duration.ofMinutes(minutesAgo))
        return java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.US)
            .withZone(ZoneId.of("America/Boise"))
            .format(at)
    }

    private fun show(shown: io.insulinriver.cairn.test.model.Presented) {
        rule.setContent {
            Box(Modifier.requiredSize(412.dp, 915.dp)) {
                OverviewScreen(shown, {}, {}, {}, useSafeArea = false)
            }
        }
        rule.waitForIdle()
    }

    private fun warns(value: String): Boolean {
        showReservoir(value)
        rule.onNodeWithText(value).performScrollTo()
        val node = rule.onNodeWithText(value).fetchSemanticsNode()
        val bounds = node.boundsInRoot
        val bitmap = draw()
        val left = bounds.left.toInt().coerceIn(0, bitmap.width - 1)
        val top = bounds.top.toInt().coerceIn(0, bitmap.height - 1)
        val right = bounds.right.toInt().coerceIn(left + 1, bitmap.width)
        val bottom = bounds.bottom.toInt().coerceIn(top + 1, bitmap.height)
        val plum = Color.rgb(0x70, 0x1B, 0x53)
        var y = top
        while (y < bottom) {
            var x = left
            while (x < right) {
                if (near(bitmap.getPixel(x, y), plum)) return true
                x += 1
            }
            y += 1
        }
        return false
    }

    private fun showReservoir(value: String) {
        val json = (javaClass.classLoader?.getResourceAsStream("example/preview.json")
            ?: rule.activity.assets.open("example/preview.json")).bufferedReader().use { it.readText() }
        val fixture = parseFixture(json)
        val shown = present(fixture.snapshot, fixture.now, example = false, banner = null, zone = ZoneId.of("America/Boise"))
        show(shown.copy(reservoir = shown.reservoir.copy(value = value, stale = false), site = shown.site.copy(stale = false), sensor = shown.sensor.copy(stale = false)))
    }

    private fun draw(): Bitmap {
        val density = rule.activity.resources.displayMetrics.density
        val width = (412 * density).toInt()
        val height = (915 * density).toInt()
        val root = rule.activity.window.decorView
        val compose = findCompose(root) ?: root
        compose.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        compose.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        compose.draw(Canvas(bitmap))
        return bitmap
    }

    private fun findCompose(view: View): View? {
        if (view is ComposeView) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = findCompose(view.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    private fun near(pixel: Int, target: Int): Boolean {
        return abs(Color.red(pixel) - Color.red(target)) +
            abs(Color.green(pixel) - Color.green(target)) +
            abs(Color.blue(pixel) - Color.blue(target)) < 48
    }

    private fun productOf(text: String): Int {
        val match = Regex("""(\d+) × (\d+) g""").find(text) ?: return -1
        return match.groupValues[1].toInt() * match.groupValues[2].toInt()
    }
}
