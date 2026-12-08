package io.insulinriver.cairn.test.ui.r33

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import io.insulinriver.cairn.test.aaps.aapsLaunchIntent
import io.insulinriver.cairn.test.gmail.LogoCache
import io.insulinriver.cairn.test.gmail.LogoGetTransport
import io.insulinriver.cairn.test.gmail.cacheLogoBytes
import io.insulinriver.cairn.test.gmail.logoBytesForTest
import io.insulinriver.cairn.test.model.STOCK_AAPS_PACKAGE
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.shadow.TestEmail
import io.insulinriver.cairn.test.shadow.loadItemMap
import io.insulinriver.cairn.test.shadow.loadModifierMap
import io.insulinriver.cairn.test.shadow.loadNutrition
import io.insulinriver.cairn.test.shadow.testEmailRow
import io.insulinriver.cairn.test.ui.AAPS_QUIET_MISS
import io.insulinriver.cairn.test.ui.MealScreen
import io.insulinriver.cairn.test.ui.emojiFamilyForTest
import io.insulinriver.cairn.test.ui.mealMark
import io.insulinriver.cairn.test.ui.mealTiles
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Meal screen layout. EXAMPLE TEST mail only. The logo bytes come back
 * through LogoGetTransport.get, then the same cache real mail uses.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-night", fontScale = 1f)
class R33ReceiptMealTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun colorEmoji() {
        val font = File("/usr/share/fonts/truetype/noto/NotoColorEmoji.ttf")
        assertTrue(font.isFile)
        emojiFamilyForTest = FontFamily(Font(font))
    }

    @After fun resetStubs() {
        emojiFamilyForTest = null
        logoBytesForTest = null
    }


    @Test fun marksDoNotInventNutrition() {
        assertEquals("🥤" to "drink", mealMark("Large Caramel Frappé"))
        assertEquals("☕" to "coffee", mealMark("ADD (2) Espresso Shot"))
        assertEquals("🍦" to "ice cream", mealMark("Vanilla Cone"))
        assertEquals("🍽️" to "food", mealMark("Example Soup"))
        val tiles = mealTiles(
            listOf(FoodLine("Example Soup", 1, "main", null, null, "unknown_not_counted")),
            emptyMap(),
        )
        assertEquals("🍽️", tiles.single().emoji)
        assertNull(tiles.single().grams)
        assertEquals("Example Soup, not counted", tiles.single().description)
    }

    @Test fun everyOfficialLineOmitsTheUncountedCluster() {
        val tiles = mealTiles(
            listOf(FoodLine("Lunch", 1, "main", 45.0, "Example", null)),
            emptyMap(),
        )
        assertEquals(45, tiles.single().grams)
        rule.setContent {
            MealScreen(row("all", 45), tilesToLines(), emptyList(), {}, {}, {}, {})
        }
        assertTrue(rule.onAllNodesWithText("45 g").fetchSemanticsNodes().size >= 1)
        rule.onNodeWithText("Open AAPS?").assertIsDisplayed()
        rule.onNodeWithText("Count", substring = true).assertDoesNotExist()
        assertEquals(0, rule.onAllNodesWithText("+", substring = true).fetchSemanticsNodes().size)
    }

    @Test fun testFixtureShowsGramsTilesAndTalkBackNames() {
        showFixture()
        rule.onNodeWithText("TEST").assertIsDisplayed()
        rule.onNodeWithText("94 g").assertIsDisplayed()
        rule.onNodeWithText("33 g").assertIsDisplayed()
        rule.onNodeWithText("L").assertIsDisplayed()
        assertTrue(rule.onAllNodesWithText("?").fetchSemanticsNodes().size >= 2)
        rule.onNodeWithText("127 g").assertIsDisplayed()
        rule.onNodeWithText("Count ☕ yourself").assertIsDisplayed()
        rule.onNodeWithText("Open AAPS?").assertIsDisplayed()
        rule.onNodeWithText("No").assertIsDisplayed()
        rule.onNodeWithText("Yes").assertIsDisplayed()
        rule.onNodeWithText("Official so far", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Were the", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Large Caramel Frappé", substring = false).assertIsDisplayed()
        described("Large Caramel Frappé, 94 grams")
        described("ADD (2) Espresso Shot, not counted")
        described("Vanilla Cone, 33 grams")
        described("127 grams plus uncounted coffee")
        described("Count coffee yourself")
        val shot = draw()
        val dir = File("build/test-results/r33")
        dir.mkdirs()
        val file = File(dir, "receipt-meal-dark.png")
        file.outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val artifacts = File("/opt/cursor/artifacts")
        if (artifacts.isDirectory) file.copyTo(File(artifacts, "receipt-meal-dark.png"), overwrite = true)
        val pixels = shot.asImageBitmap().toPixelMap()
        var orange = 0
        var gold = 0
        var emoji = 0
        for (y in 0 until pixels.height step 2) {
            for (x in 0 until pixels.width step 2) {
                val color = pixels[x, y]
                val r = (color.red * 255).toInt()
                val g = (color.green * 255).toInt()
                val b = (color.blue * 255).toInt()
                if (r in 210..255 && g in 80..150 && b < 80) orange += 1
                if (r > 230 && g in 170..230 && b < 90) gold += 1
                val chroma = maxOf(r, g, b) - minOf(r, g, b)
                if (chroma > 50 && !palette(r, g, b)) emoji += 1
            }
        }
        assertTrue("orange border or ? missing ($orange)", orange > 8)
        assertTrue("cached logo missing ($gold)", gold > 8)
        assertTrue("color emoji missing ($emoji)", emoji > 20)
    }

    @Test fun yesLogsThenLaunchesStockAapsWithNoExtras() {
        install(STOCK_AAPS_PACKAGE)
        val taps = mutableListOf<String>()
        showFixture(onChoice = { taps += it })
        rule.onNodeWithText("Yes").performClick()
        rule.waitForIdle()
        assertEquals(listOf("yes"), taps)
        val started = shadowOf(rule.activity).nextStartedActivity
        assertNotNull(started)
        assertEquals(Intent.ACTION_MAIN, started.action)
        assertTrue(started.categories?.contains(Intent.CATEGORY_LAUNCHER) == true)
        assertEquals(STOCK_AAPS_PACKAGE, started.component?.packageName)
        assertTrue(started.extras == null || started.extras!!.isEmpty())
        assertNull(started.data)
        rule.onNodeWithText("Couldn't open AAPS. Pick the app in Settings.").assertDoesNotExist()
    }

    @Test fun missingPackageStillLogsAndDoesNotOpenSettings() {
        val taps = mutableListOf<String>()
        showFixture(onChoice = { taps += it })
        rule.onNodeWithText("Yes").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Yes").performClick()
        rule.waitForIdle()
        assertEquals(listOf("yes", "yes"), taps)
        assertNull(shadowOf(rule.activity).nextStartedActivity)
        rule.onNodeWithText(AAPS_QUIET_MISS).assertIsDisplayed()
        assertEquals(1, rule.onAllNodesWithText(AAPS_QUIET_MISS).fetchSemanticsNodes().size)
        rule.onNodeWithText("Settings", substring = true).assertDoesNotExist()
        rule.onNodeWithText("127 g").assertIsDisplayed()
    }

    @Test fun noDoesNotLogOrLaunch() {
        install(STOCK_AAPS_PACKAGE)
        val taps = mutableListOf<String>()
        showFixture(onChoice = { taps += it })
        rule.onNodeWithText("No").performClick()
        rule.waitForIdle()
        assertEquals(listOf("no"), taps)
        assertNull(shadowOf(rule.activity).nextStartedActivity)
        rule.onNodeWithText(AAPS_QUIET_MISS).assertDoesNotExist()
    }

    @Test fun savedPackageIsTheLaunchTarget() {
        val saved = "org.example.loop"
        install(saved)
        val intent = aapsLaunchIntent(rule.activity, saved)
        assertNotNull(intent)
        assertEquals(saved, intent!!.component?.packageName)
        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertTrue(intent.categories?.contains(Intent.CATEGORY_LAUNCHER) == true)
        assertTrue(intent.extras == null || intent.extras!!.isEmpty())
        assertNull(intent.data)
    }

    @Test fun unmappedNameUsesThePlateEmoji() {
        rule.setContent {
            MealScreen(
                row("soup", null),
                listOf(FoodLine("Example Soup", 1, "main", null, null, "unknown_not_counted")),
                emptyList(),
                {},
                {},
                {},
                {},
            )
        }
        rule.onNodeWithText("Count 🍽️ yourself").assertIsDisplayed()
        described("Example Soup, not counted")
        rule.onNodeWithText("Count 🍽️ yourself").assertIsDisplayed()
    }

    private fun tilesToLines() = listOf(FoodLine("Lunch", 1, "main", 45.0, "Example", null))

    private fun showFixture(onChoice: (String) -> Unit = {}) {
        val result = TestEmail.run(asset(TestEmail.ASSET), nutrition(), items(), mods(), null)
        val logo = result.logo
        assertNotNull(logo)
        var fetched = false
        logoBytesForTest = {
            fetched = true
            goldMark()
        }
        val bytes = LogoGetTransport().get(logo!!.src).bytes
        assertTrue(fetched)
        assertNotNull(bytes)
        val cache = LogoCache(rule.activity.cacheDir)
        cacheLogoBytes(cache, TestEmail.MESSAGE_ID, logo.src, bytes)
        val row = testEmailRow(result)
        rule.setContent {
            MealScreen(
                row = row,
                lines = result.assessed.lines,
                choices = result.assessed.choices.map { it.id to it.label },
                onChoice = onChoice,
                onOpenAaps = {},
                onSaveUsual = {},
                onBack = {},
                showTestPill = true,
                logoRefresh = 1,
            )
        }
        rule.waitForIdle()
    }

    private fun described(fragment: String) {
        val matcher = SemanticsMatcher(fragment) { node ->
            val described = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            described.any { fragment in it }
        }
        assertTrue(fragment, rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty())
    }

    private fun install(pkg: String) {
        val info = ActivityInfo().apply {
            packageName = pkg
            name = "$pkg.MainActivity"
            exported = true
        }
        val resolve = ResolveInfo().apply { activityInfo = info }
        val probe = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
        shadowOf(rule.activity.packageManager).addResolveInfoForIntent(probe, resolve)
    }

    private fun draw(): Bitmap {
        val metrics = rule.activity.resources.displayMetrics
        val width = metrics.widthPixels.coerceAtLeast(1)
        val height = metrics.heightPixels.coerceAtLeast(1)
        val view = rule.activity.window.decorView
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        (findCompose(view) ?: view).draw(Canvas(bitmap))
        return bitmap
    }

    private fun findCompose(view: View): View? {
        if (view.javaClass.simpleName == "AndroidComposeView") return view
        val group = view as? android.view.ViewGroup ?: return null
        for (i in 0 until group.childCount) {
            findCompose(group.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun palette(r: Int, g: Int, b: Int): Boolean {
        if (near(r, g, b, 28, 25, 81)) return true
        if (near(r, g, b, 39, 35, 97)) return true
        if (near(r, g, b, 248, 234, 176)) return true
        if (near(r, g, b, 233, 244, 250)) return true
        if (near(r, g, b, 240, 112, 42)) return true
        if (near(r, g, b, 255, 199, 44)) return true
        if (r < 30 && g < 30 && b < 30) return true
        return false
    }

    private fun near(r: Int, g: Int, b: Int, tr: Int, tg: Int, tb: Int): Boolean {
        val d = (r - tr) * (r - tr) + (g - tg) * (g - tg) + (b - tb) * (b - tb)
        return d < 2500
    }

    private fun goldMark(): ByteArray {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = android.graphics.Paint().apply { color = android.graphics.Color.parseColor("#FFC72C") }
        canvas.drawCircle(32f, 32f, 28f, paint)
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        return stream.toByteArray()
    }

    private fun row(id: String, grams: Int?) = DecisionRow(
        id = id,
        recordedAt = "2026-11-28T19:49:57Z",
        messageId = id,
        outcome = "ASK",
        shownAs = "ASK",
        rule = "all_official",
        reason = "Example only.",
        question = "Was this yours?",
        answer = null,
        grams = grams,
        sources = "Example",
        handoff = "open",
        detail = """{"from":"Example"}""",
    )

    private fun nutrition() = loadNutrition(asset("nutrition/nutrition.json"), asset("nutrition/manifest.json"))
    private fun items() = loadItemMap(asset("nutrition/item_map.csv"))
    private fun mods() = loadModifierMap(asset("nutrition/modifier_map.csv"))
    private fun asset(path: String) = File("src/main/assets").resolve(path).readText()
}
