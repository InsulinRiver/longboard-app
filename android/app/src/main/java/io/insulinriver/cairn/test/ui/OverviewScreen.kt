package io.insulinriver.cairn.test.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.model.Field
import io.insulinriver.cairn.test.model.LoopKind
import io.insulinriver.cairn.test.model.Presented
import io.insulinriver.cairn.test.model.iobChipLabel
import io.insulinriver.cairn.test.model.RangeBand
import io.insulinriver.cairn.test.model.Trend
import io.insulinriver.cairn.test.ui.theme.ExampleDataLabel
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import io.insulinriver.cairn.test.R
import io.insulinriver.cairn.test.ui.theme.LandscapeHeader
import io.insulinriver.cairn.test.ui.theme.LandscapeKind
import io.insulinriver.cairn.test.ui.theme.LongboardDock
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import io.insulinriver.cairn.test.ui.theme.boardInk
import io.insulinriver.cairn.test.ui.theme.boardMuted
import io.insulinriver.cairn.test.ui.theme.boardPaper
import io.insulinriver.cairn.test.ui.theme.longboardDark
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Status bar, gesture bar, and display cutout. Android 15+ draws under all of them. */
@Composable
private fun Modifier.cairnSafeArea(): Modifier = windowInsetsPadding(
    WindowInsets.statusBars.union(WindowInsets.navigationBars).union(WindowInsets.displayCutout),
)

@Composable
private fun cairnVersionName(): String {
    val context = LocalContext.current
    return try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "Longboard"
    } catch (_: Exception) {
        "Longboard"
    }
}

@Composable
fun OverviewScreen(
    presented: Presented,
    onOpenAaps: () -> Unit,
    onSettings: (() -> Unit)?,
    onOtherTab: (String) -> Unit,
    useSafeArea: Boolean = true,
    note: String? = null,
    onMenu: (() -> Unit)? = null,
    onAbout: (() -> Unit)? = null,
    onNav: (String) -> Unit = {},
    onGlasses: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    showDock: Boolean = true,
) {
    if (useSafeArea) ApplyCairnSystemBars(darkStatusBackdrop = longboardDark())
    onOtherTab.let { }
    UnbrokenText {
    Column(
        modifier
            .fillMaxSize()
            .background(boardPaper())
            .then(if (useSafeArea) Modifier.cairnSafeArea() else Modifier),
    ) {
        Box(Modifier.fillMaxWidth().height(300.dp).clipToBounds()) {
            LandscapeHeader(Modifier.fillMaxSize(), LandscapeKind.Hero)
            val wideType = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.7f
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = if (wideType) 0.dp else 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .height(38.dp)
                            .width(15.5.dp)
                            .clickable(enabled = onMenu != null, onClick = { onMenu?.let { menu -> menu() } })
                            .semantics { contentDescription = "Menu" },
                    ) {
                        Image(
                            painterResource(R.drawable.lb_board_mark),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.app_name),
                        color = LongboardColors.PaleSky,
                        fontFamily = CairnSans,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                    )
                    Spacer(Modifier.weight(1f))
                    if (!wideType && presented.example) ExampleDataLabel()
                    GearMenu(onSettings, onAbout)
                }
                Row(
                    Modifier.align(Alignment.End),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (wideType && presented.example) ExampleDataLabel()
                    Text(
                        cairnVersionName(),
                        color = LongboardColors.PaleSky,
                        fontFamily = CairnSans,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .background(LongboardColors.NightIndigo, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                GlucosePlate(presented, Modifier.offset(y = if (wideType) (-4).dp else 0.dp))
            }
        }
        if (onGlasses != null) {
            GlassesLabelButton("Glasses view", onGlasses, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        if (presented.banner != null) {
            NoticePlate(presented.banner, warning = true)
        }
        if (note != null) {
            NoticePlate(note, warning = true)
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
        ) {
            OverviewBody(presented, onOpenAaps)
        }
        if (showDock) {
            LongboardDock(
                selected = "AAPS",
                onToday = {},
                onUsual = { onNav("Usual") },
                onWhy = { onNav("Why") },
                onSettings = { onSettings?.let { open -> open() } ?: onNav("Settings") },
                onNav = onNav,
                onOpenAaps = onOpenAaps,
            )
        } else {
            OpenAapsBar(onOpenAaps)
        }
    }
    }
}

/** One Open AAPS action when the overview dock is hidden by the host tab bar. */
@Composable
private fun OpenAapsBar(onOpenAaps: () -> Unit) {
    val dark = longboardDark()
    val fill = if (dark) LongboardColors.PaleSky else LongboardColors.NightIndigo
    val ink = if (dark) LongboardColors.NightIndigo else LongboardColors.PaleSky
    Box(
        Modifier
            .fillMaxWidth()
            .background(boardPaper())
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(fill)
                .clickable(onClick = onOpenAaps)
                .semantics { contentDescription = "Open AAPS" },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "Open AAPS",
                color = ink,
                fontFamily = CairnSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
            )
        }
    }
}

@Composable
fun NotBuiltScreen(name: String, onOverview: () -> Unit, onSettings: (() -> Unit)?) {
    ApplyCairnSystemBars(darkStatusBackdrop = true)
    Column(Modifier.fillMaxSize().background(riverOverviewBrush()).cairnSafeArea()) {
        TopBar(onSettings, onAbout = null, onMenu = null, version = cairnVersionName())
        Text(
            "$name isn't in this build. This phone app shows your loop from AAPS or Nightscout.",
            color = AapsText,
            fontFamily = CairnSans,
            fontSize = 16.sp,
            modifier = Modifier.padding(24.dp),
        )
    }
}

@Composable
private fun TopBar(onSettings: (() -> Unit)?, onAbout: (() -> Unit)?, onMenu: (() -> Unit)?, version: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(40.dp)
                    .clickable(enabled = onMenu != null, onClick = { onMenu?.let { menu -> menu() } })
                    .semantics { contentDescription = "Menu" },
                contentAlignment = Alignment.Center,
            ) {
                HamburgerIcon()
            }
            CairnMark()
            Spacer(Modifier.width(4.dp))
            Box(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(AapsCardHigh)
                    .semantics { contentDescription = "Search isn't in this build" }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text("Search", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontSize = 15.sp)
            }
            GearMenu(onSettings, onAbout)
        }
        Text(
            version,
            color = boardMuted(),
            fontFamily = CairnSans,
            fontSize = 11.sp,
            modifier = Modifier.align(Alignment.End).padding(end = 8.dp, top = 2.dp),
        )
    }
}

@Composable
internal fun UnbrokenText(content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.material3.LocalTextStyle provides androidx.compose.ui.text.TextStyle(
            hyphens = androidx.compose.ui.text.style.Hyphens.None,
            lineBreak = androidx.compose.ui.text.style.LineBreak.Simple,
        ),
        content = content,
    )
}

@Composable
private fun GearMenu(onSettings: (() -> Unit)?, onAbout: (() -> Unit)?) {
    var open by remember { mutableStateOf(false) }
    val enabled = onSettings != null || onAbout != null
    Box {
        Box(
            Modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .then(if (enabled) Modifier.clickable { open = true } else Modifier)
                .semantics { contentDescription = "Settings" },
            contentAlignment = Alignment.Center,
        ) {
            GearIcon(AapsText)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (onSettings != null) {
                DropdownMenuItem(
                    text = { Text("Settings", fontFamily = CairnSans) },
                    onClick = {
                        open = false
                        onSettings()
                    },
                )
            }
            if (onAbout != null) {
                DropdownMenuItem(
                    text = { Text("About", fontFamily = CairnSans) },
                    onClick = {
                        open = false
                        onAbout()
                    },
                )
            }
        }
    }
}

@Composable
private fun AapsBottomNav(onNav: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        listOf("Treatments", "Manage", "Log", "Why").forEach { name ->
            Text(
                name,
                color = boardInk(),
                fontFamily = CairnSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clickable { onNav(name) }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .semantics { contentDescription = name },
            )
        }
    }
}

@Composable
private fun OverviewBody(presented: Presented, onOpenAaps: () -> Unit) {
    val status = when (presented.range) {
        io.insulinriver.cairn.test.model.RangeBand.Low -> "Low"
        io.insulinriver.cairn.test.model.RangeBand.High -> "High"
        io.insulinriver.cairn.test.model.RangeBand.InRange -> "In range"
        else -> null
    }
    val dark = longboardDark()
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (dark) LongboardColors.Dusk else LongboardColors.Paper)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        if (status != null) {
            Text(
                status,
                color = if (dark) LongboardColors.Mist else LongboardColors.NightIndigo,
                fontFamily = CairnSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                modifier = Modifier
                    .background(if (dark) LongboardColors.NightIndigo else LongboardColors.PaleSky, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(6.dp))
        }
        Text(
            "Read only · Dosing stays in AAPS",
            color = if (dark) LongboardColors.Mist75 else LongboardColors.NightIndigo,
            fontFamily = CairnSans,
            fontSize = 12.sp,
        )
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusColumn(presented, onOpenAaps, Modifier.weight(1f))
    }
    ChartStack(presented)
}

internal fun glucoseNumberDecision(displayed: String, mmol: Boolean, trend: io.insulinriver.cairn.test.model.Trend): io.insulinriver.cairn.test.glasses.RangeColor? {
    if (displayed.isBlank() || displayed == "\u2014") return null
    val number = displayed.toBigDecimalOrNull() ?: return null
    return io.insulinriver.cairn.test.glasses.GlassesEngine.colorForDisplayed(number, !mmol, trend.toNs())
}

private fun io.insulinriver.cairn.test.model.Trend.toNs(): io.insulinriver.cairn.test.glasses.NsTrend? = when (this) {
    io.insulinriver.cairn.test.model.Trend.DoubleUp -> io.insulinriver.cairn.test.glasses.NsTrend.DOUBLE_UP
    io.insulinriver.cairn.test.model.Trend.SingleUp -> io.insulinriver.cairn.test.glasses.NsTrend.SINGLE_UP
    io.insulinriver.cairn.test.model.Trend.FortyFiveUp -> io.insulinriver.cairn.test.glasses.NsTrend.FORTY_FIVE_UP
    io.insulinriver.cairn.test.model.Trend.Flat -> io.insulinriver.cairn.test.glasses.NsTrend.FLAT
    io.insulinriver.cairn.test.model.Trend.FortyFiveDown -> io.insulinriver.cairn.test.glasses.NsTrend.FORTY_FIVE_DOWN
    io.insulinriver.cairn.test.model.Trend.SingleDown -> io.insulinriver.cairn.test.glasses.NsTrend.SINGLE_DOWN
    io.insulinriver.cairn.test.model.Trend.DoubleDown -> io.insulinriver.cairn.test.glasses.NsTrend.DOUBLE_DOWN
    io.insulinriver.cairn.test.model.Trend.Unknown -> null
}

private object TieDyeNumberBrush : ShaderBrush() {
    override fun createShader(size: androidx.compose.ui.geometry.Size): android.graphics.Shader {
        val w = size.width.toInt().coerceAtLeast(1)
        val h = size.height.toInt().coerceAtLeast(1)
        val pixels = IntArray(w * h)
        val rad = Math.toRadians(io.insulinriver.cairn.test.glasses.TieDyeConfig.TIEDYE_ANGLE_DEG)
        val dx = kotlin.math.sin(rad)
        val dy = -kotlin.math.cos(rad)
        val cx = (w - 1) / 2.0
        val cy = (h - 1) / 2.0
        val half = kotlin.math.abs(w / 2.0 * dx) + kotlin.math.abs(h / 2.0 * dy)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val t = if (half == 0.0) 0.5 else ((x - cx) * dx + (y - cy) * dy) / (2.0 * half) + 0.5
                val rgb = io.insulinriver.cairn.test.glasses.TieDyeMath.colorAt(t.coerceIn(0.0, 1.0))
                pixels[y * w + x] = (0xFF shl 24) or (rgb and 0xFFFFFF)
            }
        }
        val bitmap = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
        return android.graphics.BitmapShader(bitmap, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
    }
}

@Composable
private fun GlucosePlate(presented: Presented, modifier: Modifier = Modifier) {
    val age = presented.glucose.caption
    val minutes = glucoseAgeMinutes(age)
    val stage = when {
        minutes == null -> if (presented.glucose.stale) GlucoseStage.NoRecent else GlucoseStage.Normal
        minutes < STALE_DEEMPHASIZE_MIN -> GlucoseStage.Normal
        minutes < NO_RECENT_READING_MIN -> GlucoseStage.Faded
        else -> GlucoseStage.NoRecent
    }
    val stale = presented.glucose.stale || stage != GlucoseStage.Normal
    val plate = LongboardColors.Dusk
    val color = if (stale) LongboardColors.PaleSky else LongboardColors.Mist
    Column(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(plate)
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .semantics {
                contentDescription = "Glucose ${presented.glucose.value}" +
                    (presented.glucose.caption?.let { ", $it" } ?: "") +
                    (presented.rangeLabel?.let { ", $it" } ?: "")
            },
    ) {
        val wideType = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.7f
        if (stage == GlucoseStage.NoRecent) {
            Text(
                "No recent reading",
                color = color,
                fontFamily = CairnSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
                modifier = Modifier.semantics { contentDescription = if (stale) "age warning" else "age current" },
            )
            val clock = age?.removePrefix("No recent reading")?.removePrefix(" · ").orEmpty()
            val unit = presented.unitsLabel ?: "mg/dL"
            Text(
                "Last: ${presented.glucose.value} $unit at $clock",
                color = color,
                fontFamily = CairnSans,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                modifier = Modifier.semantics { contentDescription = if (stale) "glucose stale" else "glucose current" },
            )
        } else if (stage == GlucoseStage.Faded) {
            if (wideType) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        presented.glucose.value,
                        fontFamily = CairnSans,
                        fontWeight = FontWeight.Medium,
                        fontSize = 32.sp,
                        color = color,
                        modifier = Modifier.semantics { contentDescription = if (stale) "glucose stale" else "glucose current" },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(presented.unitsLabel ?: "mg/dL", color = color, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        presented.glucose.value,
                        fontFamily = CairnSans,
                        fontWeight = FontWeight.Medium,
                        fontSize = 32.sp,
                        color = color,
                        modifier = Modifier.semantics { contentDescription = if (stale) "glucose stale" else "glucose current" },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(presented.unitsLabel ?: "mg/dL", color = color, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    if (!age.isNullOrBlank()) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            age,
                            color = color,
                            fontFamily = CairnSans,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                            modifier = Modifier.semantics { contentDescription = "age warning" },
                        )
                    }
                }
            }
            if (wideType && !age.isNullOrBlank()) {
                Text(
                    age,
                    color = color,
                    fontFamily = CairnSans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    modifier = Modifier.semantics { contentDescription = "age warning" },
                )
            }
        } else {
            val decision = if (stale) null else glucoseNumberDecision(
                presented.glucose.value,
                presented.unitsLabel?.startsWith("mmol") == true,
                presented.trend,
            )
            val dyed = decision == io.insulinriver.cairn.test.glasses.RangeColor.TIE_DYE
            val numberInk = when {
                stale -> LongboardColors.PaleSky
                presented.range == io.insulinriver.cairn.test.model.RangeBand.Low -> AapsLow
                presented.range == io.insulinriver.cairn.test.model.RangeBand.High -> LongboardColors.PaleSky
                presented.range == io.insulinriver.cairn.test.model.RangeBand.InRange -> AapsGreen
                else -> color
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (dyed) {
                    Text(
                        presented.glucose.value,
                        style = androidx.compose.ui.text.TextStyle(
                            brush = TieDyeNumberBrush,
                            fontFamily = CairnSans,
                            fontWeight = FontWeight.Bold,
                            fontSize = 64.sp,
                            letterSpacing = (-1).sp,
                        ),
                        modifier = Modifier.semantics { contentDescription = "glucose current" },
                    )
                } else {
                    Text(
                        presented.glucose.value,
                        fontFamily = CairnSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 64.sp,
                        color = numberInk,
                        letterSpacing = (-1).sp,
                        modifier = Modifier.semantics { contentDescription = if (stale) "glucose stale" else "glucose current" },
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(presented.unitsLabel ?: "mg/dL", color = color, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TrendArrow(presented.trend, color)
                        val words = trendWords(presented.trend)
                        if (words.isNotEmpty()) {
                            Spacer(Modifier.width(4.dp))
                            Text(words, color = color, fontFamily = CairnSans, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                        }
                    }
                }
            }
            Text(
                presented.delta,
                color = color,
                fontFamily = CairnSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp,
                modifier = Modifier.semantics { contentDescription = "delta ${presented.delta}" },
            )
            val whenLine = listOfNotNull(age, presented.rangeLabel).joinToString(" · ")
            if (whenLine.isNotBlank()) {
                Text(
                    whenLine,
                    color = color,
                    fontFamily = CairnSans,
                    fontSize = 12.sp,
                    modifier = Modifier.semantics { contentDescription = if (stale) "age warning" else "age current" },
                )
            }
        }
    }
}

private fun trendWords(trend: Trend): String = when (trend) {
    Trend.DoubleUp -> "Rising fast"
    Trend.SingleUp -> "Rising"
    Trend.FortyFiveUp -> "Rising slowly"
    Trend.Flat -> "Steady"
    Trend.FortyFiveDown -> "Falling slowly"
    Trend.SingleDown -> "Falling"
    Trend.DoubleDown -> "Falling fast"
    Trend.Unknown -> ""
}

@Composable
private fun NoticePlate(text: String, warning: Boolean) {
    val dark = longboardDark()
    val fill = if (warning) {
        if (dark) LongboardColors.Plum else LongboardColors.Blush
    } else {
        if (dark) LongboardColors.DeepRiver else LongboardColors.Mint
    }
    val ink = if (dark) LongboardColors.PaleSky else LongboardColors.NightIndigo
    Text(
        text,
        color = ink,
        fontFamily = CairnSans,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .background(fill, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

@Composable
private fun GlucoseRing(presented: Presented, modifier: Modifier = Modifier) {
    val color = glucoseColor(presented)
    val age = presented.glucose.caption
    Box(
        modifier.semantics {
            contentDescription = "Glucose ${presented.glucose.value}" +
                (presented.glucose.caption?.let { ", $it" } ?: "") +
                (presented.rangeLabel?.let { ", $it" } ?: "")
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 11.dp.toPx()
            val inset = stroke / 2f + 4.dp.toPx()
            val diameter = size.minDimension - inset * 2f
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            val arcSize = androidx.compose.ui.geometry.Size(diameter, diameter)
            // Near-full ring with a notch at the bottom for the trend triangle.
            drawArc(
                color = AapsCardHigh,
                startAngle = 130f,
                sweepAngle = 280f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = color,
                startAngle = 130f,
                sweepAngle = 280f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
            if (presented.trend != Trend.Unknown && presented.glucose.value != "\u2014") {
                val cx = size.width / 2f
                val cy = topLeft.y + diameter + 2.dp.toPx()
                val s = 8.dp.toPx()
                val path = Path().apply {
                    moveTo(cx, cy + s)
                    lineTo(cx - s, cy - s * 0.35f)
                    lineTo(cx + s, cy - s * 0.35f)
                    close()
                }
                drawPath(path, color)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                presented.delta,
                color = if (presented.glucose.stale) AapsMute else color,
                fontFamily = CairnSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
            )
            Text(
                presented.glucose.value,
                fontFamily = CairnSans,
                fontWeight = FontWeight.Bold,
                fontSize = 52.sp,
                color = color,
                letterSpacing = (-1).sp,
            )
            if (age != null) {
                Text(
                    age,
                    color = if (presented.glucose.stale) AapsLow else color,
                    fontFamily = CairnSans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun StatusColumn(presented: Presented, onOpenAaps: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val cobText = if (presented.cob.value == "\u2014") presented.cob.value else "${presented.cob.value} g"
        val iobText = iobChipLabel(presented.iob)
        val iobSentence = presented.iob.value == io.insulinriver.cairn.test.glasses.GlassesStrings.CANT_CONFIRM ||
            presented.iob.value == io.insulinriver.cairn.test.glasses.GlassesStrings.IOB_UPDATING
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            DuskMetric(
                label = "IOB",
                value = iobText,
                description = "IOB $iobText",
                badge = LongboardColors.Lavender,
                stale = presented.iob.stale && !iobSentence,
                maxLines = if (iobSentence) 4 else 2,
                showBadge = !iobSentence,
                modifier = Modifier.weight(1f),
            ) { Syringe(LongboardColors.NightIndigo) }
            DuskMetric(
                label = "COB",
                value = cobText,
                description = "COB ${presented.cob.value} ${presented.cob.caption ?: ""} ${presented.carbsReq ?: ""}",
                badge = LongboardColors.SoftRose,
                stale = presented.cob.stale,
                modifier = Modifier.weight(1f),
            ) { Wheat(LongboardColors.NightIndigo) }
        }
        DuskMetric(
            label = "PROFILE",
            value = presented.profile?.takeIf { it.isNotBlank() } ?: if (presented.loop == LoopKind.Offline) "Offline" else "Loop",
            description = "Profile ${presented.profile ?: ""}",
            badge = LongboardColors.SkyMist,
            valueSize = 13,
        ) { ProfileIcon(LongboardColors.NightIndigo) }
        DuskMetric(
            label = "Target",
            value = presented.target ?: "\u2014",
            description = "Target ${presented.target ?: ""}",
            badge = LongboardColors.WarmApricot,
            stale = presented.glucose.stale,
            valueSize = 18,
        ) { TempBasalIcon(LongboardColors.NightIndigo) }
        AutosensRow(presented)
        StatusCard(presented, onOpenAaps, plain = true)
    }
}

@Composable
private fun DuskMetric(
    label: String,
    value: String,
    description: String,
    badge: Color,
    stale: Boolean = false,
    valueSize: Int = 16,
    maxLines: Int = 1,
    showBadge: Boolean = true,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
) {
    val dark = longboardDark()
    val valueColor = if (stale) {
        if (dark) LongboardColors.AmberGold else LongboardColors.Plum
    } else if (dark) LongboardColors.Mist else LongboardColors.NightIndigo
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(if (dark) LongboardColors.Dusk else LongboardColors.Paper)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .semantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showBadge) {
            Box(
                Modifier.size(32.dp).background(badge, CircleShape),
                contentAlignment = Alignment.Center,
            ) { icon() }
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(label, color = if (dark) LongboardColors.Mist75 else LongboardColors.NightIndigo, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
            Text(
                value,
                color = valueColor,
                fontFamily = CairnSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = valueSize.sp,
                maxLines = maxLines,
            )
        }
    }
}

@Composable
private fun AutosensRow(presented: Presented) {
    val ratio = presented.autosens.value
    if (ratio == "\u2014" && presented.variableSens == null) return
    val down = ratio.endsWith("%") && (ratio.removeSuffix("%").toIntOrNull() ?: 100) > 100
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.semantics {
            contentDescription = "Autosens $ratio ${presented.variableSens ?: ""}"
        },
    ) {
        TrendArrow(
            if (down) Trend.FortyFiveDown else Trend.FortyFiveUp,
            if (presented.autosens.stale) staleWarn() else AapsGreen,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            ratio,
            color = if (presented.autosens.stale) staleWarn() else boardInk(),
            fontFamily = CairnSans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            maxLines = 1,
        )
        if (presented.variableSens != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                presented.variableSens,
                color = if (presented.autosens.stale) staleWarn() else boardInk(),
                fontFamily = CairnSans,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StatusCard(presented: Presented, onOpenAaps: () -> Unit, plain: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    val site = presented.site.value.takeIf { it != "\u2014" }
    val reservoir = presented.reservoir.value.takeIf { it.isNotBlank() }
    val sensor = presented.sensor.value.takeIf { it != "\u2014" }
    if (site == null && reservoir == null && sensor == null) return
    val stale = presented.site.stale || presented.reservoir.stale || presented.sensor.stale
    val ink = if (plain) boardInk() else AapsText
    Column(
        Modifier
            .then(if (plain) Modifier.padding(top = 8.dp) else Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            .fillMaxWidth()
            .then(if (plain) Modifier else Modifier.clip(RoundedCornerShape(16.dp)).background(AapsCard))
            .clickable { open = !open }
            .padding(horizontal = if (plain) 0.dp else 12.dp, vertical = if (plain) 0.dp else 10.dp)
            .semantics { contentDescription = "Pump status ${site ?: ""} ${reservoir ?: ""} ${sensor ?: ""}" },
    ) {
        var stackUnknown by remember(reservoir) { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            if (site != null) StripItem({ CannulaIcon(ink) }, site, stale, Modifier.weight(1f), ink, plain)
            if (reservoir != null && !stackUnknown) {
                val cue = reservoirCue(reservoir)
                val label = if (cue == ReservoirCue.Unknown) "Reservoir unknown" else reservoir
                val reservoirInk = when {
                    stale -> ink
                    cue == ReservoirCue.Low && plain -> lowReservoir()
                    cue == ReservoirCue.Low -> AapsReservoirWarn
                    cue == ReservoirCue.Unknown && plain -> staleWarn()
                    cue == ReservoirCue.Unknown -> AapsMute
                    else -> ink
                }
                StripItem(
                    { ReservoirIcon(ink) },
                    label,
                    stale,
                    Modifier.weight(1f),
                    reservoirInk,
                    plain,
                    bold = cue == ReservoirCue.Low && !stale,
                    onLayout = { result ->
                        if (cue == ReservoirCue.Unknown && (result.lineCount > 1 || result.hasVisualOverflow || result.didOverflowWidth)) {
                            stackUnknown = true
                        }
                    },
                )
            }
            if (sensor != null) StripItem({ PumpIcon(ink) }, sensor, stale, Modifier.weight(1f), ink, plain)
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { ChevronIcon(open, ink) }
        }
        if (stackUnknown) {
            Text(
                "Reservoir unknown",
                color = if (stale) ink else if (plain) staleWarn() else AapsMute,
                fontFamily = CairnSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                softWrap = false,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
        if (open) {
            Text(
                "Opens AAPS. Longboard does not change the pump.",
                color = if (plain) boardMuted() else AapsMute,
                fontFamily = CairnSans,
                fontSize = 12.sp,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .clickable(onClick = onOpenAaps),
            )
        }
    }
}

/** A reading this old is shown smaller, with its age beside the number. */
const val STALE_DEEMPHASIZE_MIN = 15

/**
 * A product recommendation, not a cited standard.
 */
const val NO_RECENT_READING_MIN = 60

/**
 * Unverified default. Omnipod's low-reservoir alert is user-settable
 * and was not checked against the current user guide.
 */
const val LOW_RESERVOIR_WARN_U = 10.0

private enum class GlucoseStage { Normal, Faded, NoRecent }

internal enum class ReservoirCue { Normal, Low, Unknown }

internal fun glucoseAgeMinutes(caption: String?): Long? {
    if (caption.isNullOrBlank()) return null
    val body = caption.removePrefix("stale · ").trim()
    Regex("""^(\d+)m ago$""").find(body)?.let { return it.groupValues[1].toLong() }
    Regex("""^(\d+)h ago$""").find(body)?.let { return it.groupValues[1].toLong() * 60 }
    Regex("""^(\d+)d ago$""").find(body)?.let { return it.groupValues[1].toLong() * 24 * 60 }
    if (body == "now") return 0
    return null
}

internal fun reservoirCue(value: String): ReservoirCue {
    val bare = value.removeSuffix(" U").removeSuffix("U").trim()
    if (bare == "50+" || bare == "50 +") return ReservoirCue.Normal
    val number = bare.toDoubleOrNull()
    if (number == null || !number.isFinite() || number < 0.0) return ReservoirCue.Unknown
    return if (number <= LOW_RESERVOIR_WARN_U) ReservoirCue.Low else ReservoirCue.Normal
}

@Composable
private fun staleWarn(): Color = if (longboardDark()) LongboardColors.Blush else LongboardColors.VioletRidge

@Composable
private fun lowReservoir(): Color = if (longboardDark()) LongboardColors.AmberGold else LongboardColors.Plum

@Composable
private fun StripItem(
    icon: @Composable () -> Unit,
    value: String,
    stale: Boolean,
    modifier: Modifier,
    color: Color = AapsText,
    wrap: Boolean = false,
    bold: Boolean = false,
    onLayout: (androidx.compose.ui.text.TextLayoutResult) -> Unit = {},
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        icon()
        Spacer(Modifier.width(6.dp))
        Text(
            value,
            color = if (stale) {
                if (wrap) staleWarn() else LongboardColors.PaleSky
            } else {
                color
            },
            fontFamily = CairnSans,
            fontWeight = if (bold && !stale) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = 14.sp,
            maxLines = if (wrap) Int.MAX_VALUE else 1,
            overflow = if (wrap) TextOverflow.Clip else TextOverflow.Ellipsis,
            onTextLayout = onLayout,
        )
    }
}

@Composable
private fun ChartStack(presented: Presented) {
    Column(
        Modifier
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val units = presented.unitsLabel ?: "mg/dL"
        val caption = if (units.lowercase().startsWith("mmol")) "mmol/L · 3.9–10.0" else "mg/dL · 70–180"
        GraphFrame("Glucose, last 6 hours", caption, "6 hour glucose chart") {
            GlucoseChart(
                presented.chart,
                showEmptyCopy = presented.banner == null,
                modifier = Modifier.fillMaxWidth().height(200.dp).semantics {
                    contentDescription = if (presented.example) "6 hour glucose chart, example data" else "6 hour glucose chart"
                },
            )
        }
        if (showIobChart(presented.chart)) {
            GraphFrame("IOB", "U", "6 hour insulin on board and basal chart") {
                IobBasalChart(
                    presented.chart,
                    modifier = Modifier.fillMaxWidth().height(110.dp),
                )
            }
        }
        GraphFrame("COB", "g", "6 hour carbs on board chart") {
            CobChart(
                presented.chart,
                modifier = Modifier.fillMaxWidth().height(100.dp),
            )
        }
        if (presented.example) {
            Text(
                "EXAMPLE DATA",
                color = if (longboardDark()) LongboardColors.Coral else LongboardColors.Plum,
                fontFamily = CairnSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 1.6.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun GraphFrame(title: String, caption: String, description: String, chart: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(boardPaper())
            .padding(10.dp)
            .semantics { contentDescription = description },
    ) {
        val titleInk = if (longboardDark()) LongboardColors.PaleSky else LongboardColors.NightIndigo
        Row(Modifier.background(if (longboardDark()) LongboardColors.NightIndigo else LongboardColors.Paper).padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = titleInk, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text(caption, color = titleInk, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
        chart()
    }
}

internal fun glucoseColor(presented: Presented): Color {
    if (presented.glucose.stale || presented.glucose.value == "\u2014") return Mute
    return when (presented.range) {
        // Same safety colors as the chart dots.
        RangeBand.High -> AapsHighDot
        RangeBand.Low -> AapsLow
        RangeBand.InRange -> AapsGreen
        RangeBand.Unknown -> Ink
    }
}

@Composable
private fun CairnMark() {
    Canvas(Modifier.size(16.dp)) {
        val w = size.width
        drawRoundRect(Cream, androidx.compose.ui.geometry.Offset(w * 0.12f, w * 0.68f), androidx.compose.ui.geometry.Size(w * 0.76f, w * 0.16f), androidx.compose.ui.geometry.CornerRadius(2f, 2f))
        drawRoundRect(Cream, androidx.compose.ui.geometry.Offset(w * 0.22f, w * 0.46f), androidx.compose.ui.geometry.Size(w * 0.56f, w * 0.16f), androidx.compose.ui.geometry.CornerRadius(2f, 2f))
        drawRoundRect(Cream, androidx.compose.ui.geometry.Offset(w * 0.34f, w * 0.24f), androidx.compose.ui.geometry.Size(w * 0.32f, w * 0.16f), androidx.compose.ui.geometry.CornerRadius(2f, 2f))
    }
}

@Composable
private fun TrendArrow(trend: Trend, color: Color) {
    Canvas(Modifier.size(width = 36.dp, height = 16.dp)) {
        val doubles = trend == Trend.DoubleUp || trend == Trend.DoubleDown
        val angle = when (trend) {
            Trend.DoubleUp, Trend.SingleUp -> -90.0
            Trend.FortyFiveUp -> -40.0
            Trend.Flat -> 0.0
            Trend.FortyFiveDown -> 40.0
            Trend.DoubleDown, Trend.SingleDown -> 90.0
            Trend.Unknown -> 0.0
        }
        fun drawOne(cx: Float) {
            val rad = angle * PI / 180.0
            val dx = cos(rad).toFloat()
            val dy = sin(rad).toFloat()
            val len = 11.dp.toPx()
            val start = Offset(cx - dx * len / 2f, size.height / 2f - dy * len / 2f)
            val end = Offset(cx + dx * len / 2f, size.height / 2f + dy * len / 2f)
            drawLine(color, start, end, strokeWidth = 2.4.dp.toPx(), cap = StrokeCap.Round)
            val back = Offset(end.x - dx * 6.dp.toPx(), end.y - dy * 6.dp.toPx())
            val px = -dy
            val py = dx
            val wing = 4.dp.toPx()
            val path = Path().apply {
                moveTo(end.x, end.y)
                lineTo(back.x + px * wing, back.y + py * wing)
                moveTo(end.x, end.y)
                lineTo(back.x - px * wing, back.y - py * wing)
            }
            drawPath(path, color, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round))
        }
        if (doubles) {
            drawOne(size.width * 0.38f)
            drawOne(size.width * 0.68f)
        } else drawOne(size.width / 2f)
    }
}

@Composable
private fun LoopRing(kind: LoopKind) {
    val color = when (kind) {
        LoopKind.Working -> AapsGreen
        LoopKind.Offline -> AapsLow
        LoopKind.Stale, LoopKind.Unknown -> LongboardColors.Coral
    }
    Canvas(Modifier.size(32.dp)) {
        drawCircle(LongboardColors.MauveHaze, style = Stroke(2.dp.toPx()))
        drawArc(color, startAngle = -40f, sweepAngle = 120f, useCenter = false, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round))
        drawArc(color, startAngle = 140f, sweepAngle = 120f, useCenter = false, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
private fun Syringe(color: Color = Night) {
    Canvas(Modifier.size(18.dp)) {
        val p = Path().apply {
            moveTo(size.width * 0.35f, size.height * 0.15f)
            lineTo(size.width * 0.55f, size.height * 0.15f)
            lineTo(size.width * 0.55f, size.height * 0.32f)
            lineTo(size.width * 0.62f, size.height * 0.32f)
            lineTo(size.width * 0.62f, size.height * 0.72f)
            lineTo(size.width * 0.28f, size.height * 0.72f)
            lineTo(size.width * 0.28f, size.height * 0.32f)
            lineTo(size.width * 0.35f, size.height * 0.32f)
            close()
        }
        drawPath(p, color, style = Stroke(1.6.dp.toPx()))
        drawLine(color, Offset(size.width * 0.45f, size.height * 0.72f), Offset(size.width * 0.45f, size.height * 0.92f), 1.6.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
private fun Wheat(color: Color = Night) {
    Canvas(Modifier.size(18.dp)) {
        drawLine(color, Offset(size.width / 2f, size.height * 0.15f), Offset(size.width / 2f, size.height * 0.9f), 1.6.dp.toPx(), StrokeCap.Round)
        drawCircle(color, 2.2.dp.toPx(), Offset(size.width * 0.32f, size.height * 0.35f))
        drawCircle(color, 2.2.dp.toPx(), Offset(size.width * 0.68f, size.height * 0.35f))
        drawCircle(color, 2.2.dp.toPx(), Offset(size.width * 0.32f, size.height * 0.55f))
        drawCircle(color, 2.2.dp.toPx(), Offset(size.width * 0.68f, size.height * 0.55f))
    }
}

@Composable
private fun Calculator() {
    Canvas(Modifier.size(18.dp)) {
        drawRoundRect(Night, Offset(size.width * 0.18f, size.height * 0.1f), androidx.compose.ui.geometry.Size(size.width * 0.64f, size.height * 0.8f), androidx.compose.ui.geometry.CornerRadius(3f, 3f), style = Stroke(1.6.dp.toPx()))
        drawCircle(Night, 1.3.dp.toPx(), Offset(size.width * 0.38f, size.height * 0.55f))
        drawCircle(Night, 1.3.dp.toPx(), Offset(size.width * 0.62f, size.height * 0.55f))
        drawCircle(Night, 1.3.dp.toPx(), Offset(size.width * 0.38f, size.height * 0.72f))
        drawCircle(Night, 1.3.dp.toPx(), Offset(size.width * 0.62f, size.height * 0.72f))
    }
}

@Composable
private fun Drops() {
    Canvas(Modifier.size(18.dp)) {
        val path = Path().apply {
            moveTo(size.width * 0.5f, size.height * 0.12f)
            lineTo(size.width * 0.32f, size.height * 0.55f)
            quadraticTo(size.width * 0.32f, size.height * 0.85f, size.width * 0.5f, size.height * 0.85f)
            quadraticTo(size.width * 0.68f, size.height * 0.85f, size.width * 0.68f, size.height * 0.55f)
            close()
        }
        drawPath(path, Night, style = Stroke(1.5.dp.toPx()))
    }
}


@Composable
private fun HamburgerIcon() {
    Canvas(Modifier.size(22.dp)) {
        val y = listOf(0.25f, 0.5f, 0.75f)
        y.forEach { f ->
            drawLine(AapsText, Offset(size.width * 0.1f, size.height * f), Offset(size.width * 0.9f, size.height * f), 2.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
private fun GearIcon(color: Color, sizeDp: androidx.compose.ui.unit.Dp = 20.dp) {
    Canvas(Modifier.size(sizeDp)) {
        val r = size.minDimension / 2f
        drawCircle(color, r * 0.28f, style = Stroke(1.8.dp.toPx()))
        val teeth = 8
        for (i in 0 until teeth) {
            val a = (i * 2.0 * PI / teeth) - PI / 2
            val inner = r * 0.55f
            val outer = r * 0.92f
            val x1 = size.width / 2f + (cos(a) * inner).toFloat()
            val y1 = size.height / 2f + (sin(a) * inner).toFloat()
            val x2 = size.width / 2f + (cos(a) * outer).toFloat()
            val y2 = size.height / 2f + (sin(a) * outer).toFloat()
            drawLine(color, Offset(x1, y1), Offset(x2, y2), 2.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
private fun ChevronIcon(open: Boolean, color: Color = AapsMute) {
    Canvas(Modifier.size(16.dp)) {
        val mid = size.width / 2f
        val top = if (open) size.height * 0.65f else size.height * 0.35f
        val bot = if (open) size.height * 0.35f else size.height * 0.65f
        val path = Path().apply {
            moveTo(size.width * 0.15f, top)
            lineTo(mid, bot)
            lineTo(size.width * 0.85f, top)
        }
        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
private fun StarIcon() {
    Canvas(Modifier.size(14.dp)) {
        val path = Path().apply {
            moveTo(size.width / 2f, size.height * 0.08f)
            lineTo(size.width * 0.62f, size.height * 0.38f)
            lineTo(size.width * 0.95f, size.height * 0.42f)
            lineTo(size.width * 0.7f, size.height * 0.64f)
            lineTo(size.width * 0.78f, size.height * 0.95f)
            lineTo(size.width / 2f, size.height * 0.78f)
            lineTo(size.width * 0.22f, size.height * 0.95f)
            lineTo(size.width * 0.3f, size.height * 0.64f)
            lineTo(size.width * 0.05f, size.height * 0.42f)
            lineTo(size.width * 0.38f, size.height * 0.38f)
            close()
        }
        drawPath(path, AapsHighDot)
    }
}

@Composable
private fun ProfileIcon(color: Color = AapsText) {
    Canvas(Modifier.size(20.dp)) {
        drawLine(color, Offset(size.width * 0.18f, size.height * 0.75f), Offset(size.width * 0.18f, size.height * 0.4f), 2.dp.toPx(), StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.18f, size.height * 0.4f), Offset(size.width * 0.78f, size.height * 0.4f), 2.dp.toPx(), StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.5f, size.height * 0.4f), Offset(size.width * 0.5f, size.height * 0.18f), 2.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
private fun CannulaIcon(color: Color = AapsText) {
    Canvas(Modifier.size(16.dp)) {
        drawCircle(color, 3.dp.toPx(), Offset(size.width * 0.35f, size.height * 0.35f), style = Stroke(1.6.dp.toPx()))
        drawLine(color, Offset(size.width * 0.5f, size.height * 0.5f), Offset(size.width * 0.82f, size.height * 0.82f), 1.8.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
private fun ReservoirIcon(color: Color = AapsText) {
    Canvas(Modifier.size(16.dp)) {
        drawRoundRect(
            color,
            Offset(size.width * 0.28f, size.height * 0.12f),
            androidx.compose.ui.geometry.Size(size.width * 0.44f, size.height * 0.76f),
            androidx.compose.ui.geometry.CornerRadius(4f, 4f),
            style = Stroke(1.6.dp.toPx()),
        )
    }
}

@Composable
private fun PumpIcon(color: Color = AapsText) {
    Canvas(Modifier.size(16.dp)) {
        drawCircle(color, size.minDimension * 0.28f, style = Stroke(1.6.dp.toPx()))
        drawCircle(color, 1.6.dp.toPx())
    }
}

@Composable
private fun PencilIcon() {
    Canvas(Modifier.size(12.dp)) {
        drawLine(AapsMute, Offset(size.width * 0.2f, size.height * 0.8f), Offset(size.width * 0.75f, size.height * 0.25f), 1.4.dp.toPx(), StrokeCap.Round)
        drawLine(AapsMute, Offset(size.width * 0.7f, size.height * 0.18f), Offset(size.width * 0.84f, size.height * 0.32f), 1.4.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
private fun TempBasalIcon(color: Color = AapsText) {
    Canvas(Modifier.size(22.dp)) {
        drawLine(color, Offset(size.width * 0.2f, size.height * 0.75f), Offset(size.width * 0.2f, size.height * 0.45f), 2.dp.toPx(), StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.2f, size.height * 0.45f), Offset(size.width * 0.72f, size.height * 0.45f), 2.dp.toPx(), StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.72f, size.height * 0.45f), Offset(size.width * 0.72f, size.height * 0.2f), 2.dp.toPx(), StrokeCap.Round)
        val path = Path().apply {
            moveTo(size.width * 0.72f, size.height * 0.08f)
            lineTo(size.width * 0.86f, size.height * 0.28f)
            lineTo(size.width * 0.58f, size.height * 0.28f)
            close()
        }
        drawPath(path, color)
    }
}
