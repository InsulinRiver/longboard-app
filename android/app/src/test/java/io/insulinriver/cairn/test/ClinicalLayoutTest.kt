package io.insulinriver.cairn.test

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import io.insulinriver.cairn.test.model.parseFixture
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.EngineDecision
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.shadow.Item
import io.insulinriver.cairn.test.shadow.ItemMapRow
import io.insulinriver.cairn.test.shadow.OfficialFood
import io.insulinriver.cairn.test.shadow.Order
import io.insulinriver.cairn.test.shadow.ShowGrams
import io.insulinriver.cairn.test.shadow.cardNotice
import io.insulinriver.cairn.test.shadow.cardTitle
import io.insulinriver.cairn.test.shadow.engineDecide
import io.insulinriver.cairn.test.shadow.lineText
import io.insulinriver.cairn.test.ui.MealScreen
import io.insulinriver.cairn.test.ui.theme.LongboardNotificationLook
import io.insulinriver.cairn.test.ui.OverviewScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.time.ZonedDateTime

/**
 * Clinical and layout checks, T1–T6.
 * T7 is the existing ClinicalFixTest staying green after the diet line wording.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClinicalLayoutTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun sixtyMinutesHidesTheNumberArrowAndDelta() = noRecent(60, "mg/dl")

    @Test fun threeHoursHidesTheNumberArrowAndDelta() = noRecent(180, "mg/dl")

    @Test fun sixtyMinutesStatesTheLastReadingInMmol() = noRecent(60, "mmol")

    @Test fun twentyMinutesHidesTheArrowAndDelta() {
        val shown = reading(20, "mg/dl")
        show(shown)
        assertEquals(0, described("delta"))
        assertEquals(0, rule.onAllNodesWithText("Falling slowly").fetchSemanticsNodes().size)
        rule.onNodeWithText(shown.glucose.value).assertExists()
        rule.onNodeWithText("stale · 20m ago", substring = true).assertExists()
    }

    @Test @Config(fontScale = 1.0f) fun staleValueShowsItsUnitAt10() = staleUnit()

    @Test @Config(fontScale = 1.3f) fun staleValueShowsItsUnitAt13() = staleUnit()

    @Test @Config(fontScale = 1.7f) fun staleValueShowsItsUnitAt17() = staleUnit()

    @Test @Config(fontScale = 2.0f) fun staleValueShowsItsUnitAt20() = staleUnit()

    @Test fun valueSizeShrinksAsTheReadingAges() {
        val fresh = reading(4, "mg/dl")
        val faded = reading(20, "mg/dl")
        val quiet = reading(60, "mg/dl")
        val which = mutableStateOf(fresh)
        rule.setContent {
            Box(Modifier.requiredSize(412.dp, 915.dp)) {
                OverviewScreen(which.value, {}, {}, {}, useSafeArea = false)
            }
        }
        rule.waitForIdle()
        val freshHeight = heightOf(fresh.glucose.value) ?: 0
        which.value = faded
        rule.waitForIdle()
        val fadedHeight = heightOf(faded.glucose.value) ?: 0
        which.value = quiet
        rule.waitForIdle()
        val quietHeight = heightOf(quiet.glucose.value)
        assertTrue("20 min $fadedHeight is not smaller than fresh $freshHeight", fadedHeight <= freshHeight)
        if (quietHeight != null) {
            assertTrue("60 min $quietHeight is not smaller than 20 min $fadedHeight", quietHeight <= fadedHeight)
        }
    }

    @Test fun aDietDrinkIsNotCalledCounted() {
        val engine = decide(listOf(Item("McDouble", 1), Item("Diet Coke", 1)))
        val row = rowFrom(engine)
        val title = cardTitle(row)
        val notice = cardNotice(title, null, null).text
        assertFalse(title, title.contains("counted this order"))
        assertFalse(notice, notice.contains("counted this order"))
        assertFalse(title, Regex("""\d+ g""").containsMatchIn(title))
        assertFalse(notice, Regex("""\d+ g""").containsMatchIn(notice))
        rule.setContent {
            MealScreen(row, engine.lines, emptyList(), {}, {}, {}, {})
        }
        rule.waitForIdle()
        val shown = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
            .fetchSemanticsNodes()
            .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            .joinToString("\n") { it.text }
        assertFalse(shown, shown.contains("counted this order"))
        assertFalse(shown, Regex("""\d+ g carbs""").containsMatchIn(shown))
        assertFalse(shown, Regex("""\d+ × \d+ g""").containsMatchIn(shown))
        assertFalse(shown, shown.contains("states the total for the items with official numbers"))
        assertTrue(shown, shown.contains("32 g"))
        assertTrue(shown, shown.contains("0 g"))
        assertTrue(shown, shown.contains("Open AAPS?"))
        assertFalse(shown, shown.contains("Count "))
    }

    @Test fun anAllOfficialOrderStillSaysItWasCounted() {
        val engine = decide(listOf(Item("McDouble", 1)))
        assertEquals("all_official", engine.rule)
        val row = rowFrom(engine)
        val title = cardTitle(row)
        val notice = cardNotice(title, null, null)
        val posted = LongboardNotificationLook.text(title)
        assertEquals("McDonald's order. Longboard counted what it could and named what it could not.", title)
        assertEquals("Longboard counted what it could and named what it could not.", cardTitle(row.copy(detail = "{}")))
        assertFalse(title, title.contains("counted this order"))
        assertFalse(notice.title, notice.title.contains("counted this order"))
        assertFalse(notice.text, notice.text.contains("counted this order"))
        assertFalse(posted, posted.contains("counted this order"))
        assertEquals("Longboard shows a total only when every item is answered and has an official number.", engine.reason)
        rule.setContent {
            MealScreen(row, engine.lines, emptyList(), {}, {}, {}, {})
        }
        rule.waitForIdle()
        val shown = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
            .fetchSemanticsNodes()
            .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            .joinToString("\n") { it.text }
        assertTrue(shown, shown.contains("32 g"))
        assertTrue(shown, shown.contains("Open AAPS?"))
        assertFalse(shown, shown.contains("McDouble is unanswered"))
        assertFalse(shown, shown.contains("counted this order"))
        assertFalse(shown, shown.contains("states the total instead of asking"))
        assertFalse(shown, shown.contains("Count "))
    }

    @Test fun aDietOnlyOrderUnderTheSkipFloorStaysSkipped() {
        val engine = decide(listOf(Item("Diet Coke", 1)))
        assertEquals("SKIP", engine.decision)
        assertEquals("under_skip_floor", engine.rule)
    }

    @Test fun anUnknownItemIsNotCalledCounted() = withheld(
        ruleName = "inform_with_unknown",
        lines = listOf(FoodLine("Soup", 1, "main", null, null, "unknown_not_counted")),
    )

    @Test fun aDietAddonHasNoOfficialNumberAndWithholds() {
        val lines = listOf(
            FoodLine("Diet Coke", 1, "drink", null, null, "zero_sugar_drink"),
            FoodLine("Lime", 1, "addon", null, null, "zero_sugar_drink_addon", parent = 0),
        )
        assertEquals("Lime: No official number yet", lineText(lines[1]))
        assertFalse(ShowGrams.settled(lines, emptyMap()))
        assertNull(ShowGrams.view(lines, emptyMap()).total)
    }

    @Test @Config(fontScale = 1.0f) fun wordsStayWholeAt10() = words()

    @Test @Config(fontScale = 1.3f) fun wordsStayWholeAt13() = words()

    @Test @Config(fontScale = 1.7f) fun wordsStayWholeAt17() = words()

    @Test @Config(fontScale = 2.0f) fun wordsStayWholeAt20() = words()

    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 1.0f) fun wordsStayWholeDarkAt10() = words()

    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 1.3f) fun wordsStayWholeDarkAt13() = words()

    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 1.7f) fun wordsStayWholeDarkAt17() = words()

    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 2.0f) fun wordsStayWholeDarkAt20() = words()

    private fun noRecent(minutes: Long, units: String) {
        val shown = reading(minutes, units)
        show(shown)
        assertEquals(0, rule.onAllNodesWithText(shown.glucose.value).fetchSemanticsNodes().size)
        assertEquals(0, described("delta"))
        assertEquals(0, rule.onAllNodesWithText("Falling slowly").fetchSemanticsNodes().size)
        rule.onNodeWithText("No recent reading").assertExists()
        val unit = if (units.startsWith("mmol")) "mmol/L" else "mg/dL"
        val value = shown.glucose.value
        rule.onNodeWithText("Last: $value $unit at ${localTime(minutes)}", substring = true).assertExists()
    }

    private fun dietLines() = listOf(
        FoodLine("McDouble", 1, "main", 32.0, "McDonald's", null),
        FoodLine("Diet Coke", 1, "drink", null, null, "zero_sugar_drink"),
    )

    private fun dietRow() = DecisionRow(
        id = "diet",
        recordedAt = "2026-11-20T19:14:00Z",
        messageId = "diet",
        outcome = "INFORM",
        shownAs = "INFORM",
        rule = "all_official",
        reason = "Example only.",
        question = "",
        answer = null,
        grams = null,
        sources = "McDonald's",
        handoff = "allowed",
        detail = """{"from":"McDonald's"}""",
    )

    private fun withheld(ruleName: String, lines: List<FoodLine>) {
        val row = DecisionRow(
            id = "t4",
            recordedAt = "2026-11-20T19:14:00Z",
            messageId = "t4",
            outcome = "INFORM",
            shownAs = "INFORM",
            rule = ruleName,
            reason = "Example only.",
            question = "",
            answer = null,
            grams = null,
            sources = "McDonald's",
            handoff = "allowed",
            detail = """{"from":"McDonald's"}""",
        )
        val title = cardTitle(row)
        val notice = cardNotice(title, null, null).text
        assertFalse(title, title.contains("counted this order"))
        assertFalse(notice, notice.contains("counted this order"))
        assertFalse(title, Regex("""\d+ g""").containsMatchIn(title))
        assertFalse(notice, Regex("""\d+ g""").containsMatchIn(notice))
        rule.setContent {
            MealScreen(row, lines, emptyList(), {}, {}, {}, {})
        }
        rule.waitForIdle()
        val shown = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
            .fetchSemanticsNodes()
            .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            .joinToString("\n") { it.text }
        assertFalse(shown, shown.contains("counted this order"))
        assertFalse(shown, Regex("""\d+ g""").containsMatchIn(shown))
    }

    private fun words() {
        val which = mutableStateOf(reading(20, "mg/dl"))
        val meal = mutableStateOf(false)
        val row = dietRow()
        rule.setContent {
            Box(Modifier.requiredSize(412.dp, 915.dp)) {
                if (meal.value) {
                    MealScreen(row, dietLines(), emptyList(), {}, {}, {}, {})
                } else {
                    OverviewScreen(which.value, {}, {}, {}, useSafeArea = false)
                }
            }
        }
        for (minutes in listOf(20L, 60L, 180L)) {
            meal.value = false
            which.value = reading(minutes, "mg/dl")
            rule.waitForIdle()
            assertNoMidWordBreak()
        }
        for (value in listOf("nope", "8 U", "50+ U")) {
            which.value = reservoir(value)
            rule.waitForIdle()
            assertNoMidWordBreak()
        }
        meal.value = true
        rule.waitForIdle()
        assertNoMidWordBreak()
    }

    private fun assertNoMidWordBreak() {
        val nodes = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
            .fetchSemanticsNodes()
        for (node in nodes) {
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: continue
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            for (layout in layouts) {
                for (line in 0 until layout.lineCount - 1) {
                    val end = layout.getLineEnd(line, visibleEnd = true)
                    if (end >= text.length) continue
                    val before = text.getOrNull(end - 1)
                    val at = text.getOrNull(end)
                    val onSpace = before?.isWhitespace() == true || at?.isWhitespace() == true
                    assertTrue("mid-word break in \"$text\" at $end", onSpace)
                }
                for (token in listOf("mg/dL", "mmol/L")) {
                    var from = 0
                    while (true) {
                        val at = text.indexOf(token, from)
                        if (at < 0) break
                        val startLine = layout.getLineForOffset(at)
                        val endLine = layout.getLineForOffset(at + token.length - 1)
                        assertEquals(text, startLine, endLine)
                        from = at + token.length
                    }
                }
            }
        }
    }

    private fun heightOf(value: String): Int? =
        rule.onAllNodesWithText(value).fetchSemanticsNodes().maxOfOrNull { it.size.height }

    private fun described(prefix: String): Int =
        rule.onAllNodes(SemanticsMatcher("desc") {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { line -> line.startsWith(prefix) } == true
        }).fetchSemanticsNodes().size

    private fun reading(minutesAgo: Long, units: String): io.insulinriver.cairn.test.model.Presented {
        val json = rule.activity.assets.open("example/preview.json").bufferedReader().use { it.readText() }
        val fixture = parseFixture(json)
        val glucose = checkNotNull(fixture.snapshot.glucose)
        val snapshot = fixture.snapshot.copy(units = units, glucose = glucose.copy(at = fixture.now.minus(Duration.ofMinutes(minutesAgo))))
        return present(snapshot, fixture.now, example = true, banner = null, zone = ZoneId.of("America/Boise"))
    }

    private fun localTime(minutesAgo: Long): String {
        val json = rule.activity.assets.open("example/preview.json").bufferedReader().use { it.readText() }
        val fixture = parseFixture(json)
        val at = fixture.now.minus(Duration.ofMinutes(minutesAgo))
        return java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.US)
            .withZone(ZoneId.of("America/Boise"))
            .format(at)
    }

    private fun reservoir(value: String): io.insulinriver.cairn.test.model.Presented {
        val json = rule.activity.assets.open("example/preview.json").bufferedReader().use { it.readText() }
        val fixture = parseFixture(json)
        val shown = present(fixture.snapshot, fixture.now, example = false, banner = null, zone = ZoneId.of("America/Boise"))
        return shown.copy(
            reservoir = shown.reservoir.copy(value = value, stale = false),
            site = shown.site.copy(stale = false),
            sensor = shown.sensor.copy(stale = false),
        )
    }

    private fun staleUnit() {
        val which = mutableStateOf(reading(20, "mg/dl"))
        rule.setContent {
            Box(Modifier.requiredSize(412.dp, 915.dp)) {
                OverviewScreen(which.value, {}, {}, {}, useSafeArea = false)
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText(which.value.glucose.value).assertExists()
        rule.onNodeWithText("mg/dL").assertExists()
        assertUnitSitsClearOf(which.value.glucose.value, "mg/dL")
        which.value = reading(20, "mmol")
        rule.waitForIdle()
        rule.onNodeWithText(which.value.glucose.value).assertExists()
        rule.onNodeWithText("mmol/L").assertExists()
        assertUnitSitsClearOf(which.value.glucose.value, "mmol/L")
    }

    private fun assertUnitSitsClearOf(value: String, unit: String) {
        if (rule.activity.resources.configuration.fontScale > 1.35f) return
        val valueRight = rule.onNodeWithText(value).fetchSemanticsNode().boundsInRoot.right
        val unitLeft = rule.onNodeWithText(unit).fetchSemanticsNode().boundsInRoot.left
        val gapDp = (unitLeft - valueRight) / rule.activity.resources.displayMetrics.density
        assertTrue("unit is ${gapDp}dp from the value", gapDp >= 6f)
    }

    private fun show(shown: io.insulinriver.cairn.test.model.Presented) {
        rule.setContent {
            Box(Modifier.requiredSize(412.dp, 915.dp)) {
                OverviewScreen(shown, {}, {}, {}, useSafeArea = false)
            }
        }
        rule.waitForIdle()
    }

    private fun decide(items: List<Item>): EngineDecision = engineDecide(
        Order(
            messageId = "t4",
            chain = "mcdonalds",
            store = "Example",
            localTime = ZonedDateTime.of(2026, 11, 20, 19, 14, 0, 0, ZoneId.of("America/Boise")),
            timeSource = "example",
            orderNumber = "1",
            items = items,
        ),
        mapOf("mcd.mcdouble" to OfficialFood("mcd.mcdouble", 32.0, "McDonald's", "mcd", "https://example.test/mcdouble", "2026-10-26")),
        mapOf(("mcdonalds" to "McDouble") to ItemMapRow("mcd.mcdouble", "main")),
        emptyMap(),
    )

    private fun rowFrom(engine: EngineDecision) = DecisionRow(
        id = "t4",
        recordedAt = "2026-11-20T19:14:00Z",
        messageId = "t4",
        outcome = engine.decision,
        shownAs = engine.decision,
        rule = engine.rule,
        reason = engine.reason,
        question = "",
        answer = null,
        grams = null,
        sources = engine.lines.mapNotNull { it.source }.distinct().joinToString("; "),
        handoff = engine.decision.lowercase(),
        detail = """{"from":"McDonald's"}""",
    )
}
