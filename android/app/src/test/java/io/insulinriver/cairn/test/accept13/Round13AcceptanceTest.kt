package io.insulinriver.cairn.test.accept13

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.BuildConfig
import io.insulinriver.cairn.test.aaps.aapsLaunchIntent
import io.insulinriver.cairn.test.model.parseFixture
import io.insulinriver.cairn.test.model.present
import io.insulinriver.cairn.test.notify.MealNotifier
import io.insulinriver.cairn.test.read.officialLabel
import io.insulinriver.cairn.test.shadow.AAPS_FAILED_ACTIONS
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.shadow.OPEN_AAPS_ACTIONS
import io.insulinriver.cairn.test.shadow.aapsFailedNotice
import io.insulinriver.cairn.test.shadow.choicesFor
import io.insulinriver.cairn.test.shadow.mealNotice
import io.insulinriver.cairn.test.shadow.openAapsNotice
import io.insulinriver.cairn.test.ui.AboutInfo
import io.insulinriver.cairn.test.ui.AboutScreen
import io.insulinriver.cairn.test.ui.BrandSplash
import io.insulinriver.cairn.test.ui.CairnSans
import io.insulinriver.cairn.test.ui.GlucoseChart
import io.insulinriver.cairn.test.ui.MealScreen
import io.insulinriver.cairn.test.ui.OverviewScreen
import io.insulinriver.cairn.test.ui.SettingsScreen
import io.insulinriver.cairn.test.ui.TodayScreen
import io.insulinriver.cairn.test.ui.theme.LongboardDock
import io.insulinriver.cairn.test.ui.theme.boardInk
import io.insulinriver.cairn.test.ui.theme.boardPaper
import org.junit.AfterClass
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.security.MessageDigest
import java.time.Duration
import java.time.ZoneId
import java.util.Collections

/**
 * Round 13 acceptance matrix. It fails on 0.4.22 until Phase B matches the v3.2 design.
 * Pixel 10 is w412dp-h915dp-xxhdpi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Round13AcceptanceTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 1.0f) fun light10() = matrix("light", "1.0")
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 1.3f) fun light13() = matrix("light", "1.3")
    @Test @Config(qualifiers = "w412dp-h915dp-xxhdpi", fontScale = 2.0f) fun light20() = matrix("light", "2.0")
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 1.0f) fun dark10() = matrix("dark", "1.0")
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 1.3f) fun dark13() = matrix("dark", "1.3")
    @Test @Config(qualifiers = "w412dp-h915dp-night-xxhdpi", fontScale = 2.0f) fun dark20() = matrix("dark", "2.0")

    @Test fun theDesignBoardDecodesWithInk() {
        val root = File(".").canonicalFile
        val source = File(designRoot(root), "assets/longboard-board-v2-1024.png")
        val bitmap = decodeDesignPng(source)
        val box = checkNotNull(alphaBBox(bitmap))
        val tall = (box.bottom - box.top).toInt()
        var opaque = 0
        for (y in box.top.toInt() until box.bottom.toInt()) {
            for (x in box.left.toInt() until box.right.toInt()) {
                if (android.graphics.Color.alpha(bitmap.getPixel(x, y)) > 16) opaque += 1
            }
        }
        assertTrue("ink height $tall opaque $opaque", tall in 1004..1016 && opaque > 1000)
        val measure = launcherMeasure(File(root, "src/main/res"), source)
        println("D7 measured mean error ${measure.meanError}")
        assertTrue("mean error ${measure.meanError}", measure.meanError < 20.0)
        assertTrue(launcherFailures(measure).none { it.startsWith("D7 foreground") || it.startsWith("D7 source") })
    }

    @Test fun aFlippedBoardFailsTheIconCheck() {
        val root = File(".").canonicalFile
        val source = decodeDesignPng(File(designRoot(root), "assets/longboard-board-v2-1024.png"))
        rejectIcon(root, "flipped", rgbaPng(flipVertical(source)))
    }

    @Test fun otherIconsFailTheDesignCheck() {
        val root = File(".").canonicalFile
        val board = decodeDesignPng(File(designRoot(root), "assets/longboard-board-v2-1024.png"))
        rejectIcon(root, "rotated", rgbaPng(rotateQuarter(board)))
        rejectIcon(root, "circle", File(designRoot(root), "assets/longboard-circle-83-1024.png").readBytes())
        rejectIcon(root, "silhouette", rgbaPng(silhouette(board, 0xFF272361.toInt())))
        rejectIcon(root, "navy", rgbaPng(solid(64, 64, 0xFF1C1951.toInt())))
        rejectIcon(root, "black", rgbaPng(solid(64, 64, 0xFF000000.toInt())))
        rejectIcon(root, "blank-foreground", File(designRoot(root), "assets/longboard-board-v2-1024.png").readBytes(), Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888))
        rejectIcon(root, "blank-source", rgbaPng(Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)))
        rejectIcon(root, "undecodable", "not a png".toByteArray())
    }

    private fun matrix(theme: String, scale: String) {
        val which = mutableStateOf(0)
        val forceStale = mutableStateOf(false)
        val example = mutableStateOf(true)
        val live = overview(false, true)
        val plain = overview(false, false)
        val aged = overview(true, true)
        val empty = emptyOverview()
        val opens = mutableStateOf(0)
        val backs = mutableStateOf(0)
        val others = mutableStateOf(0)
        rule.setContent {
            val shown = if (forceStale.value) live.copy(
                glucose = live.glucose.copy(stale = true),
                iob = live.iob.copy(stale = true),
                cob = live.cob.copy(stale = true),
            ) else if (example.value) live else plain
            Box(Modifier.fillMaxSize()) {
                when (which.value) {
                    0 -> OverviewScreen(shown, { opens.value += 1 }, {}, {}, useSafeArea = false, onMenu = {})
                    1 -> OverviewScreen(aged, {}, {}, {}, useSafeArea = false, onMenu = {})
                    2 -> OverviewScreen(plain, {}, {}, {}, useSafeArea = false, onMenu = {})
                    3 -> GlucoseChart(live.chart, false, Modifier.fillMaxSize())
                    4 -> TodayScreen(listOf(legacyRow()), null, {}, {}, {}, {}, example = true, onWeekly = {})
                    5 -> MealScreen(questionRow(), emptyList(), choicesFor(questionRow(), null), { others.value += 1 }, { others.value += 1 }, { others.value += 1 }, { others.value += 1 })
                    6 -> MealScreen(confirmRow(), listOf(FoodLine("Lunch", 1, "main", 45.0, "Example", null)), emptyList(), { others.value += 1 }, { opens.value += 1 }, { others.value += 1 }, { backs.value += 1 })
                    7 -> SettingsScreen("https://ns.example.test", true, false, null, "Loop", { _, _ -> }, {}, {}, {}, {}, {}, about(), true)
                    8 -> AboutScreen({}, about())
                    9 -> BrandSplash {}
                    10 -> LongboardDock("Today", {}, {}, {}, {}, {}, {})
                    11 -> CaptureDemo()
                    12 -> OverviewScreen(empty, {}, {}, {}, useSafeArea = false, onMenu = {})
                    13 -> MealScreen(errorRow(), emptyList(), emptyList(), {}, {}, {}, {})
                    else -> NoticeDemo()
                }
            }
        }
        val names = listOf(
            "overview", "stale", "live", "chart", "today", "question", "carbs",
            "settings", "about", "splash", "dock", "capture", "empty", "error", "notification",
        )
        val pipeline = ScreenPipeline(rule)
        val dir = File("src/test/snapshots/round13")
        dir.mkdirs()
        val dark = theme == "dark"
        val mine = ArrayList<String>()
        names.forEachIndexed { index, name ->
            forceStale.value = false
            example.value = name != "live"
            which.value = index
            rule.waitForIdle()
            val id = "$name-$theme-$scale"
            val problems = ArrayList<String>()
            if (name == "overview") problems += pipeline.staleDistinct(forceStale)
            which.value = index
            example.value = name != "live"
            rule.waitForIdle()
            val (shot, found) = pipeline.review()
            problems += found
            problems += design(name, id, shot, dark, pipeline, opens, backs, others, live.profile ?: "Loop")
            File(dir, "$id.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val lines = problems.map { place(id, it) }
            if (lines.isEmpty()) summaries += "SUMMARY $id OK" else {
                summaries += "SUMMARY $id FAIL"
                lines.forEach {
                    failures += it
                    mine += it
                }
            }
        }
        if (theme == "light" && scale == "1.0") {
            val once = sourceChecks()
            val id = "source-light-1.0"
            if (once.isEmpty()) summaries += "SUMMARY $id OK" else {
                summaries += "SUMMARY $id FAIL"
                once.forEach {
                    val line = place(id, it)
                    failures += line
                    mine += line
                }
            }
        }
        assertTrue(mine.joinToString("\n"), mine.isEmpty())
    }

    private fun design(
        name: String,
        id: String,
        shot: Bitmap,
        dark: Boolean,
        pipeline: ScreenPipeline,
        opens: androidx.compose.runtime.MutableState<Int>,
        backs: androidx.compose.runtime.MutableState<Int>,
        others: androidx.compose.runtime.MutableState<Int>,
        profile: String,
    ): List<String> {
        val texts = pipeline.texts()
        val out = ArrayList<String>()
        out += nameFailures(texts)
        val meal = name == "question" || name == "carbs" || name == "error"
        out += if (name == "chart") chartSurfaceFailures(shot, dark) else backgroundFailures(shot, if (meal) true else dark)
        when (name) {
            "overview", "live" -> {
                out += appBarFailures(texts)
                pipeline.scrollToStart()
                out += tileUnitFailures(tileText("IOB"), tileText("COB"), tileText("PROFILE"), profile)
                val ink = pipeline.nodeBounds(if (name == "overview") "glucose current" else "glucose current")?.let { box ->
                    medianInk(shot.asImageBitmap().toPixelMap(), box)
                }
                if (name == "overview") out += glucoseInkFailures(ink)
                out += exampleBadgeFailures(texts, name == "overview", "hero")
            }
            "today" -> {
                out += exampleBadgeFailures(texts, true, "today card")
                out += exampleGramFailures(texts, true)
            }
            "carbs" -> {
                if (texts.none { it == "45 g" }) out += "D4 total: missing vs 45 g"
                if (texts.any { it.startsWith("Count ") }) out += "D4 count line: present vs absent when every line is official"
                if (texts.none { it == "Open AAPS?" }) out += "D4 heading: missing vs Open AAPS?"
                if (texts.none { it == "Yes" } || texts.none { it == "No" }) out += "D4 buttons: missing vs No and Yes"
                val before = others.value
                rule.onNode(hasText("Yes")).performClick()
                rule.waitForIdle()
                if (others.value != before + 1) {
                    out += "D4 Yes click: others ${others.value - before} vs onChoice once"
                }
            }
            "about", "splash" -> {
                out += lockupFailures(texts, name)
                out += taglineFailures(texts)
                out += boardLogoOnScreen(texts)
            }
            "dock" -> {
                val order = listOf("Today", "AAPS", "Why", "Settings").filter { label -> texts.any { it == label } }
                val node = rule.onAllNodes(anything, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { line -> line == "Today" } == true
                }
                val fill = node?.let {
                    val b = it.boundsInRoot
                    val pixels = shot.asImageBitmap().toPixelMap()
                    val x = (b.left + b.width * 0.12f).toInt().coerceIn(0, pixels.width - 1)
                    val y = b.center.y.toInt().coerceIn(0, pixels.height - 1)
                    pixels[x, y]
                }
                out += dockFailures(order, fill, dark)
            }
            "notification" -> out += postedNotifications()
        }
        return out
    }

    private fun postedNotifications(): List<String> {
        val ctx = rule.activity
        val nm = ctx.getSystemService(NotificationManager::class.java)
        MealNotifier.show(ctx, "r13-carb", openAapsNotice(45, "Wendy's (example)", true, "item 1 × 32 g"), OPEN_AAPS_ACTIONS, "dev")
        MealNotifier.show(ctx, "r13-fail", aapsFailedNotice(), AAPS_FAILED_ACTIONS, "dev")
        MealNotifier.showFound(ctx, "r13-found", "Cairn", "A matching mail was found.")
        val question = mealNotice("Cairn", "Was the Wendy's order yours?", null)
        MealNotifier.show(ctx, "r13-question", question, question.actions, "dev")
        val shadow = shadowOf(nm)
        val out = ArrayList<String>()
        fun check(id: String, kind: String) {
            val notice = shadow.getNotification(id.hashCode() and 0x7fffffff)
            if (notice == null) {
                out += "D3 $kind: missing vs posted"
                return
            }
            out += notificationFailures(notice, kind)
            val pending = notice.contentIntent
            if (pending == null) {
                out += "D3 $kind contentIntent: missing vs entry"
            } else {
                val intent = shadowOf(pending).savedIntent
                out += contentIntentFailures(
                    intent.component?.className,
                    intent.getStringExtra(MealNotifier.EXTRA_OPEN),
                    intent.component?.packageName,
                    ctx.packageName,
                )
            }
        }
        check("r13-carb", "open-aaps")
        check("r13-fail", "aaps-failed")
        check("r13-found", "show-found")
        val questionNotice = shadow.getNotification("r13-question".hashCode() and 0x7fffffff)
        notes += questionButtonReport(questionNotice?.actions?.size ?: 0)
        return out
    }

    private fun sourceChecks(): List<String> {
        val out = ArrayList<String>()
        val module = File(".").canonicalFile
        val palette = paletteRgbs(File(module, "src/test/resources/round13/palette.json"))
        val ui = File(module, "src/main/java/io/insulinriver/cairn/test/ui")
        out += taglineSourceFailures(File(module, "src/main/java"))
        out += uiIntentSourceFailures(ui)
        out += uiNetworkFailures(ui)
        val themeFiles = listOf(
            ui,
            File(module, "src/main/res/values/colors.xml"),
            File(module, "src/main/res/values-night/colors.xml"),
            File(module, "src/main/res/values/themes.xml"),
        )
        out += paletteSourceFailures(themeFiles, palette)
        out += versionFailures(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME)
        val circle = File(designRoot(module), "assets/longboard-board-v2-1024.png")
        out += launcherFailures(launcherMeasure(File(module, "src/main/res"), circle))
        val uiFiles = ui.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val notifier = File(module, "src/main/java/io/insulinriver/cairn/test/notify/MealNotifier.kt")
        out += cairnLiteralFailures(uiFiles + notifier)
        out += runtimeAaps()
        return out
    }

    private fun boardLogoOnScreen(texts: List<String>): List<String> {
        val module = File(".").canonicalFile
        val design = designRoot(module)
        val resource = File(module, "src/main/res/drawable-nodpi/lb_board_mark.png")
        return boardLogoFailures(
            texts,
            resource.isFile,
            if (resource.isFile) sha256(resource) else "",
            sha256(File(design, "assets/longboard-board-v2-mark.png")),
            sha256(File(design, "assets/longboard-board-v2-1024.png")),
        )
    }

    private fun tileText(owner: String): String {
        val nodes = rule.onAllNodes(anything, useUnmergedTree = true).fetchSemanticsNodes()
        fun textOf(node: androidx.compose.ui.semantics.SemanticsNode) =
            node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
        if (owner == "PROFILE") {
            val label = nodes.firstOrNull { textOf(it) == "PROFILE" } ?: return ""
            return label.parent?.children?.map { textOf(it) }?.firstOrNull { it.isNotBlank() && it != "PROFILE" }.orEmpty()
        }
        val host = nodes.filter { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.startsWith(owner) } == true
        }.maxByOrNull { it.size.width.toLong() * it.size.height } ?: return ""
        val inside = nodes.mapNotNull { node ->
            if (node.id != host.id && !node.isDescendantOf(host)) return@mapNotNull null
            textOf(node).takeIf { it.isNotBlank() }
        }
        return inside.firstOrNull {
            it.endsWith(" U") || it.endsWith(" g") || it == "—" || it == "–" ||
                it.contains(" U · ") ||
                it == "Can't confirm IOB. Check AAPS." ||
                it == "IOB updating. Check AAPS."
        }.orEmpty()
    }

    private fun openAapsNode(): androidx.compose.ui.semantics.SemanticsNode? =
        rule.onAllNodes(anything, useUnmergedTree = true).fetchSemanticsNodes().filter { node ->
            val text = node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Open AAPS" } == true
            text && node.config.contains(SemanticsActions.OnClick)
        }.maxByOrNull { it.size.width.toLong() * it.size.height }

    private fun openAapsFillDelta(shot: Bitmap): Double {
        val node = openAapsNode() ?: return 100.0
        val box = node.boundsInRoot
        val pixels = shot.asImageBitmap().toPixelMap()
        return interiorFillDelta(pixels, box.left, box.top, box.right, box.bottom, rule.activity.resources.displayMetrics.density)
    }

    private fun openAapsBorderInked(shot: Bitmap): Boolean {
        val node = openAapsNode() ?: return false
        val box = node.boundsInRoot
        val pixels = shot.asImageBitmap().toPixelMap()
        val bg = backgroundNear(pixels, Box("Open AAPS", box.left, box.top, box.right, box.bottom))
        var hits = 0
        val y = box.top.toInt().coerceIn(0, pixels.height - 1)
        var x = box.left.toInt().coerceIn(0, pixels.width - 1)
        val end = box.right.toInt().coerceIn(0, pixels.width - 1)
        while (x <= end) {
            if (channelDistance2(pixels[x, y], bg) > 800) hits += 1
            x += 1
        }
        return hits >= 4
    }

    private fun runtimeAaps(): List<String> {
        val ctx = rule.activity
        val pm = shadowOf(ctx.packageManager)
        val info = ActivityInfo().apply {
            packageName = "info.nightscout.androidaps"
            name = "info.nightscout.androidaps.MainActivity"
            exported = true
        }
        val resolve = ResolveInfo().apply { activityInfo = info }
        val probe = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage("info.nightscout.androidaps")
        pm.addResolveInfoForIntent(probe, resolve)
        val intent = aapsLaunchIntent(ctx)
            ?: return listOf("D5 aapsLaunchIntent: null vs MAIN/LAUNCHER")
        return intentShapeFailures(
            IntentShape(
                action = intent.action,
                categories = intent.categories ?: emptySet(),
                extraCount = intent.extras?.size() ?: 0,
                data = intent.dataString,
                componentPackage = intent.component?.packageName,
            ),
        )
    }

    private fun place(id: String, body: String): String {
        val rule = body.substringBefore(' ')
        val rest = body.substringAfter(' ')
        return "$rule $id $rest"
    }

    private fun overview(stale: Boolean, example: Boolean) = run {
        val json = rule.activity.assets.open("example/preview.json").bufferedReader().use { it.readText() }
        val fixture = parseFixture(json)
        val now = if (stale) fixture.now.plus(Duration.ofHours(3)) else fixture.now
        present(fixture.snapshot, now, example, null, ZoneId.of("America/Boise"))
    }

    private fun emptyOverview() = run {
        val json = rule.activity.assets.open("example/empty.json").bufferedReader().use { it.readText() }
        val fixture = parseFixture(json)
        present(fixture.snapshot, fixture.now, true, null, ZoneId.of("America/Boise"))
    }

    private fun about() = AboutInfo("0.4.22-shadow", 29, "example", 0L, "debug", "00:00:00:00")
    private fun legacyRow() = DecisionRow(
        "legacy",
        "2026-11-20T19:14:00Z",
        "legacy",
        "INFORM",
        "INFORM",
        "inform_with_unknown",
        "Cairn could not count the items on this Maple Cafe receipt.",
        "Cairn could not count the items on this Maple Cafe receipt.",
        null,
        null,
        "",
        "open",
        """{"from":"Maple Cafe","dateUtc":"2026-11-20T19:14:00Z","body":"","proposedAt":1,"usual":""}""",
    )
    private fun confirmRow() = DecisionRow("c", "2026-11-20T19:14:00Z", "c", "ALLOW", "ASK", "all_official", "Example only.", "Was this yours?", "yes", 45, "Example", "allowed", """{"from":"Example","dateUtc":"2026-11-20T19:14:00Z","body":"","proposedAt":1,"usual":""}""")
    private fun questionRow() = DecisionRow("q", "2026-11-20T19:14:00Z", "q", "ASK", "ASK", "multiple_of_one_main", "Example only.", "Large Fries ×2. How many were yours?", null, null, "", "open", """{"from":"McDonald's","dateUtc":"2026-11-20T19:14:00Z","body":"","proposedAt":1,"usual":""}""")
    private fun errorRow() = DecisionRow("e", "2026-11-20T19:14:00Z", "e", "ERROR", "INFORM", "error_fixed_ask", "Asked.", "I couldn't read this receipt. Count it in AAPS yourself.", null, null, "", "open", """{"from":"Pine Kettle","dateUtc":"2026-11-20T19:14:00Z","body":"not a receipt","proposedAt":1,"usual":""}""")

    @Composable private fun NoticeDemo() {
        val notice = openAapsNotice(32, "McDonald's", true, "McDouble 1 × 32 g")
        Column(Modifier.fillMaxSize().background(boardPaper()).padding(16.dp)) {
            Text(notice.title, color = boardInk(), fontFamily = CairnSans, fontSize = 16.sp)
            Text(notice.text, color = boardInk(), fontFamily = CairnSans, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }

    @Composable private fun CaptureDemo() {
        Column(Modifier.fillMaxSize().background(boardPaper()).padding(16.dp)) {
            Text(receiptCaptureText("photograph a receipt"), color = boardInk(), fontFamily = CairnSans, fontSize = 16.sp)
            Text(receiptCaptureText("text = \"Capture\""), color = boardInk(), fontFamily = CairnSans, fontSize = 16.sp, modifier = Modifier.padding(top = 12.dp))
        }
    }

    /** The denial sentence and the capture label live as literals in ReceiptCapture.kt. */
    private fun receiptCaptureText(marker: String): String {
        val direct = File("src/main/java/io/insulinriver/cairn/test/read/ReceiptCapture.kt")
        val file = if (direct.isFile) direct else File("app/src/main/java/io/insulinriver/cairn/test/read/ReceiptCapture.kt")
        val line = file.readLines().first { marker in it }
        return Regex(""""([^"]*)"""").find(line)!!.groupValues[1]
    }

    companion object {
        private val failures = Collections.synchronizedList(mutableListOf<String>())
        private val summaries = Collections.synchronizedList(mutableListOf<String>())
        private val notes = Collections.synchronizedList(mutableListOf<String>())

        @BeforeClass @JvmStatic fun reset() {
            failures.clear()
            summaries.clear()
            notes.clear()
        }

        @AfterClass @JvmStatic fun writeResults() {
            val dir = File("src/test/snapshots/round13")
            dir.mkdirs()
            val text = buildString {
                failures.forEach { appendLine(it) }
                notes.distinct().forEach { appendLine(it) }
                appendLine()
                summaries.sorted().forEach { appendLine(it) }
            }
            File(dir, "ACCEPT13-RESULTS.txt").writeText(text)
        }
    }
}

private val anything = SemanticsMatcher("any") { true }

private fun androidx.compose.ui.semantics.SemanticsNode.isDescendantOf(ancestor: androidx.compose.ui.semantics.SemanticsNode): Boolean {
    var current = parent
    while (current != null) {
        if (current.id == ancestor.id) return true
        current = current.parent
    }
    return false
}

private fun designRoot(start: File): File {
    var dir: File? = start
    while (dir != null) {
        val candidate = File(dir, "design/longboard-v3.2")
        if (candidate.isDirectory) return candidate
        dir = dir.parentFile
    }
    return File(start, "../../design/longboard-v3.2")
}

private fun channelDistance2(color: androidx.compose.ui.graphics.Color, packed: Int): Int {
    val dr = (color.red * 255).toInt() - android.graphics.Color.red(packed)
    val dg = (color.green * 255).toInt() - android.graphics.Color.green(packed)
    val db = (color.blue * 255).toInt() - android.graphics.Color.blue(packed)
    return dr * dr + dg * dg + db * db
}

private fun rejectIcon(root: File, label: String, png: ByteArray, foreground: Bitmap? = null) {
    val file = File.createTempFile("d7-$label", ".png")
    file.writeBytes(png)
    try {
        val measure = launcherMeasure(File(root, "src/main/res"), file, foreground)
        println("D7 $label mean error ${measure.meanError}")
        val hits = launcherFailures(measure)
        assertTrue("$label ${measure.meanError} $hits", measure.meanError >= 20.0 && hits.any { it.startsWith("D7") })
    } finally {
        file.delete()
    }
}

private fun rotateQuarter(bitmap: Bitmap): Bitmap {
    val width = bitmap.width
    val height = bitmap.height
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    val turned = IntArray(pixels.size)
    for (y in 0 until height) {
        for (x in 0 until width) {
            turned[x * height + (height - 1 - y)] = pixels[y * width + x]
        }
    }
    val out = Bitmap.createBitmap(height, width, Bitmap.Config.ARGB_8888)
    out.setPixels(turned, 0, height, 0, 0, height, width)
    return out
}

private fun silhouette(bitmap: Bitmap, color: Int): Bitmap {
    val width = bitmap.width
    val height = bitmap.height
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    for (i in pixels.indices) {
        pixels[i] = if (android.graphics.Color.alpha(pixels[i]) > 16) color else 0
    }
    val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    out.setPixels(pixels, 0, width, 0, 0, width, height)
    return out
}

private fun solid(width: Int, height: Int, color: Int): Bitmap {
    val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val pixels = IntArray(width * height) { color }
    out.setPixels(pixels, 0, width, 0, 0, width, height)
    return out
}

private fun flipVertical(bitmap: Bitmap): Bitmap {
    val width = bitmap.width
    val height = bitmap.height
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    val flipped = IntArray(pixels.size)
    for (y in 0 until height) {
        System.arraycopy(pixels, y * width, flipped, (height - 1 - y) * width, width)
    }
    val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    out.setPixels(flipped, 0, width, 0, 0, width, height)
    return out
}

private fun rgbaPng(bitmap: Bitmap): ByteArray {
    val width = bitmap.width
    val height = bitmap.height
    val raw = java.io.ByteArrayOutputStream()
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    for (y in 0 until height) {
        raw.write(0)
        for (x in 0 until width) {
            val pixel = pixels[y * width + x]
            raw.write((pixel shr 16) and 0xff)
            raw.write((pixel shr 8) and 0xff)
            raw.write(pixel and 0xff)
            raw.write((pixel ushr 24) and 0xff)
        }
    }
    val deflater = java.util.zip.Deflater()
    deflater.setInput(raw.toByteArray())
    deflater.finish()
    val compressed = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (!deflater.finished()) {
        val count = deflater.deflate(buffer)
        compressed.write(buffer, 0, count)
    }
    deflater.end()
    val png = java.io.ByteArrayOutputStream()
    png.write(byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a))
    val header = ByteArray(13)
    writeBeInt(header, 0, width)
    writeBeInt(header, 4, height)
    header[8] = 8
    header[9] = 6
    pngChunk(png, "IHDR", header)
    pngChunk(png, "IDAT", compressed.toByteArray())
    pngChunk(png, "IEND", ByteArray(0))
    return png.toByteArray()
}

private fun pngChunk(out: java.io.ByteArrayOutputStream, type: String, data: ByteArray) {
    val header = ByteArray(4)
    writeBeInt(header, 0, data.size)
    out.write(header)
    val name = type.toByteArray(Charsets.US_ASCII)
    out.write(name)
    out.write(data)
    val crc = java.util.zip.CRC32()
    crc.update(name)
    crc.update(data)
    writeBeInt(header, 0, crc.value.toInt())
    out.write(header)
}

private fun writeBeInt(data: ByteArray, at: Int, value: Int) {
    data[at] = (value ushr 24).toByte()
    data[at + 1] = (value ushr 16).toByte()
    data[at + 2] = (value ushr 8).toByte()
    data[at + 3] = value.toByte()
}

private fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buf = ByteArray(8192)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            digest.update(buf, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
