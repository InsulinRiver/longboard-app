package io.insulinriver.cairn.test

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import io.insulinriver.cairn.test.model.parseFixture
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.ui.AboutInfo
import io.insulinriver.cairn.test.ui.MealScreen
import io.insulinriver.cairn.test.ui.OverviewScreen
import io.insulinriver.cairn.test.ui.SettingsScreen
import io.insulinriver.cairn.test.shadow.choicesFor
import io.insulinriver.cairn.test.ui.theme.ButtonGallery
import io.insulinriver.cairn.test.ui.theme.LongboardDock
import io.insulinriver.cairn.test.ui.theme.ExampleDataLabel
import io.insulinriver.cairn.test.ui.theme.IconGallery
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import java.time.ZoneId

fun shotDir(): File {
    val override = System.getProperty("cairn.shots.dir")
    if (!override.isNullOrBlank()) return File(override)
    return File("build/outputs/roborazzi")
}

/**
 * Renders the five demo screens in light and dark. Numbers are the made-up fixture, never a real reading.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BoardShotsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi") fun overviewLight() { val shown = exampleOverview(); one("overview-light.png") { OverviewScreen(shown, {}, {}, {}, useSafeArea = false, onMenu = {}) } }
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi") fun overviewStale() { val shown = staleOverview(); one("overview-stale.png") { OverviewScreen(shown, {}, {}, {}, useSafeArea = false, onMenu = {}) } }
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi") fun overviewDark() { val shown = exampleOverview(); one("overview-dark.png") { OverviewScreen(shown, {}, {}, {}, useSafeArea = false, onMenu = {}) } }
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi") fun confirmLight() = one("confirm-light.png") { ConfirmDemo() }
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi") fun confirmDark() = one("confirm-dark.png") { ConfirmDemo() }
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi") fun buttonsLight() = one("buttons-light.png") { ButtonGallery() }
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi") fun buttonsDark() = one("buttons-dark.png") { ButtonGallery() }
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi") fun settingsLight() = one("settings-light.png") { SettingsDemo() }
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi") fun settingsDark() = one("settings-dark.png") { SettingsDemo() }
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi") fun iconLight() = one("icon-light.png") { IconGallery() }
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi") fun iconDark() = one("icon-dark.png") { IconGallery() }
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi") fun confirmTotalLight() = one("confirm-total-light.png") { ConfirmDemo() }
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi") fun confirmTotalDark() = one("confirm-total-dark.png") { ConfirmDemo() }
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi") fun loopLight() = one("loop-light.png") { LoopDemo() }
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi") fun loopDark() = one("loop-dark.png") { LoopDemo() }
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi") fun sideLight() = one("side-light.png") { SideDemo() }
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi") fun sideDark() = one("side-dark.png") { SideDemo() }

    private fun exampleOverview() = run {
        val json = (javaClass.classLoader?.getResourceAsStream("example/preview.json")
            ?: rule.activity.assets.open("example/preview.json")).bufferedReader().use { it.readText() }
        val fixture = parseFixture(json)
        present(fixture.snapshot, fixture.now, example = true, banner = null, zone = ZoneId.of("America/Boise"))
    }

    private fun staleOverview() = run {
        val json = (javaClass.classLoader?.getResourceAsStream("example/preview.json")
            ?: rule.activity.assets.open("example/preview.json")).bufferedReader().use { it.readText() }
        val fixture = parseFixture(json)
        present(fixture.snapshot, fixture.now.plus(Duration.ofHours(3)), example = true, banner = null, zone = ZoneId.of("America/Boise"))
    }

    private fun one(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        shotDir().mkdirs()
        capture(name, content)
    }

    private fun capture(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.setContent {
            Box(Modifier.requiredSize(412.dp, 915.dp)) { content() }
        }
        rule.waitForIdle()
        val file = File(shotDir(), name)
        rule.onRoot().captureRoboImage(file.absolutePath)
        if (!file.isFile || file.length() < 1000) writeBitmap(file)
        check(file.isFile && file.length() > 1000) { "missing ${file.path}" }
    }

    @androidx.compose.runtime.Composable
    private fun ConfirmDemo() {
        Column {
            ExampleDataLabel()
            MealScreen(
                row = DecisionRow(
                    id = "example-confirm",
                    recordedAt = "2026-11-20T19:14:00Z",
                    messageId = "example-confirm",
                    outcome = "ALLOW",
                    shownAs = "ASK",
                    rule = "all_official",
                    reason = "Example only.",
                    question = "Was this yours?",
                    answer = "yes",
                    grams = 45,
                    sources = "Example",
                    handoff = "allowed",
                    detail = "",
                ),
                lines = listOf(FoodLine("Lunch", 1, "main", 45.0, "Example", null)),
                choices = emptyList(),
                onChoice = {},
                onOpenAaps = {},
                onSaveUsual = {},
                onBack = {},
            )
        }
    }

    @androidx.compose.runtime.Composable
    private fun SettingsDemo() {
        SettingsScreen(
            site = "https://ns.example.test",
            hasToken = true,
            busy = false,
            message = null,
            aapsChoice = "Loop",
            onSave = { _, _ -> },
            onClear = {},
            onPreview = {},
            onChooseAaps = {},
            onUseStandardAaps = {},
            onClose = {},
            about = AboutInfo("0.4.20-shadow", 26, "example", 0L, "debug", "00:00:00:00"),
            showExampleLabel = true,
        )
    }

    @androidx.compose.runtime.Composable
    private fun LoopDemo() {
        LongboardDock("Today", {}, {}, {}, {}, {}, {}, menuOpen = true)
    }

    @androidx.compose.runtime.Composable
    private fun SideDemo() {
        val row = DecisionRow(
            id = "side",
            recordedAt = "2026-11-20T19:14:00Z",
            messageId = "side",
            outcome = "ASK",
            shownAs = "ASK",
            rule = "multiple_of_one_main",
            reason = "Example only.",
            question = "Large Fries ×2. How many were yours?",
            answer = null,
            grams = null,
            sources = "",
            handoff = "open",
            detail = """{"from":"McDonald's","dateUtc":"2026-11-20T19:14:00Z","body":"example","proposedAt":1,"usual":""}""",
        )
        Column {
            ExampleDataLabel()
            MealScreen(row, emptyList(), choicesFor(row, null), {}, {}, {}, {})
        }
    }

    private fun writeBitmap(file: File) {
        val density = rule.activity.resources.displayMetrics.density
        val widthPx = (412 * density).toInt()
        val heightPx = (915 * density).toInt()
        val view = rule.activity.window.decorView
        view.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, widthPx, heightPx)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
