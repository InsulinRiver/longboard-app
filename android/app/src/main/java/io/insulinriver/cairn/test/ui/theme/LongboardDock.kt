package io.insulinriver.cairn.test.ui.theme

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import io.insulinriver.cairn.test.ui.CairnSans

/**
 * Today, AAPS, Why, Settings. Usual stays off the bar. The AAPS item keeps the
 * loop glyph. The visible label is AAPS; the icon key stays Loop.
 */
@Composable
fun LongboardDock(
    selected: String,
    onToday: () -> Unit,
    onUsual: () -> Unit,
    onWhy: () -> Unit,
    onSettings: () -> Unit,
    onNav: (String) -> Unit,
    onOpenAaps: () -> Unit,
    menuOpen: Boolean = false,
    showAaps: Boolean = true,
) {
    val darkBar = longboardDark()
    onUsual.let { }
    Column(Modifier.fillMaxWidth().background(if (darkBar) LongboardColors.NavSurface else LongboardColors.Paper)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(LongboardColors.PaleEdge25))
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (darkBar) LongboardColors.NavSurface else LongboardColors.Paper)
                .padding(horizontal = 6.dp, vertical = 0.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DockItem("Today", selected == "Today", onToday)
            if (showAaps) LoopItem(onOpenAaps, menuOpen, selected == "AAPS")
            DockItem("Why", selected == "Why", onWhy)
            DockItem("Settings", selected == "Settings", onSettings)
        }
    }
}

@Composable
private fun DockItem(label: String, selected: Boolean, onClick: () -> Unit, iconKey: String = label) {
    val dark = longboardDark()
    val ink = when {
        selected && !dark -> LongboardColors.NightIndigo
        selected -> LongboardColors.PaleSky
        else -> navRestInk(dark)
    }
    val widthDp = LocalConfiguration.current.screenWidthDp
    val density = LocalDensity.current
    val scale = density.fontScale
    val cap = when {
        widthDp <= 360 -> 18f
        widthDp <= 412 -> 20.8f
        else -> 32f
    }
    val size = if (11f * scale > cap) (cap / scale).sp else 11.sp
    val trackingPx = when {
        widthDp >= 412 -> -0.3f
        widthDp <= 360 -> -0.2f
        else -> 0f
    }
    val tracking = (trackingPx / (density.density * scale)).sp
    val side = if (widthDp >= 412) 0.dp else 2.dp
    Column(
        Modifier
            .then(if (selected) Modifier else Modifier.semantics { contentDescription = label })
            .testTag(if (selected) "dock-selected-$label" else "dock-item-$label")
            .clickable(onClick = onClick)
            .padding(horizontal = side, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .height(24.dp)
                .width(64.dp)
                .then(if (selected) Modifier.semantics { contentDescription = label } else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(Modifier.matchParentSize().background(navIndicator(dark), RoundedCornerShape(16.dp)))
            }
            DockIcon(iconKey, ink, selected)
        }
        Text(
            label,
            color = ink,
            fontFamily = CairnSans,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = size,
            lineHeight = 14.sp,
            letterSpacing = tracking,
            maxLines = 1,
        )
    }
}

@Composable
private fun LoopItem(onOpenAaps: () -> Unit, startOpen: Boolean, tabSelected: Boolean) {
    var open by remember { mutableStateOf(startOpen) }
    BackHandler(enabled = open) { open = false }
    val dark = longboardDark()
    val fill = if (dark) LongboardColors.NightIndigo else LongboardColors.Paper
    val ink = if (dark) LongboardColors.PaleSky else LongboardColors.NightIndigo
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        DockItem("AAPS", selected = tabSelected || open, onClick = { open = !open }, iconKey = "Loop")
        if (open) {
            Text(
                "Open AAPS",
                color = ink,
                fontFamily = CairnSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(fill)
                    .clickable {
                        open = false
                        onOpenAaps()
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .semantics { contentDescription = "Open AAPS" },
            )
        }
    }
}

@Composable
internal fun DockIcon(label: String, color: Color, selected: Boolean) {
    val knob = if (longboardDark()) LongboardColors.Dusk else LongboardColors.Paper
    Canvas(Modifier.size(22.dp)) {
        val stroke = Stroke(width = (if (selected) 2f else 1.7f).dp.toPx(), cap = StrokeCap.Round)
        val s = size.minDimension / 22f
        fun p(x: Float, y: Float) = Offset(x * s, y * s)
        when (label) {
            "Today" -> {
                drawLine(color, p(4.4f, 10.6f), p(11f, 4.8f), stroke.width)
                drawLine(color, p(11f, 4.8f), p(17.6f, 10.6f), stroke.width)
                drawLine(color, p(7f, 10.1f), p(7f, 17.2f), stroke.width)
                drawLine(color, p(15f, 10.1f), p(15f, 17.2f), stroke.width)
                drawLine(color, p(7f, 17.2f), p(15f, 17.2f), stroke.width)
            }
            "Loop" -> {
                drawArc(
                    color,
                    startAngle = 40f,
                    sweepAngle = 280f,
                    useCenter = false,
                    topLeft = p(6f, 6f),
                    size = androidx.compose.ui.geometry.Size(10.4f * s, 10.4f * s),
                    style = stroke,
                )
                drawLine(color, p(15.2f, 4.8f), p(15.2f, 8.8f), stroke.width)
                drawLine(color, p(15.2f, 8.8f), p(19.2f, 8.8f), stroke.width)
            }
            "Usual" -> {
                val star = Path().apply {
                    moveTo(11f * s, 3.4f * s)
                    lineTo(12.9f * s, 7.6f * s)
                    lineTo(17.5f * s, 8.1f * s)
                    lineTo(14.1f * s, 11.3f * s)
                    lineTo(15f * s, 15.8f * s)
                    lineTo(11f * s, 13.8f * s)
                    lineTo(6.9f * s, 15.8f * s)
                    lineTo(7.8f * s, 11.3f * s)
                    lineTo(4.4f * s, 8.1f * s)
                    lineTo(9f * s, 7.6f * s)
                    close()
                }
                drawPath(star, color, style = stroke)
            }
            "Why" -> {
                drawLine(color, p(5f, 6.5f), p(17f, 6.5f), stroke.width)
                drawLine(color, p(5f, 11f), p(17f, 11f), stroke.width)
                drawLine(color, p(5f, 15.5f), p(13f, 15.5f), stroke.width)
            }
            "Debug" -> {
                drawCircle(color, radius = 4.2f * s, center = p(11f, 13f), style = stroke)
                drawLine(color, p(8.4f, 9.2f), p(6.4f, 5.6f), stroke.width)
                drawLine(color, p(13.6f, 9.2f), p(15.6f, 5.6f), stroke.width)
                drawCircle(color, radius = 1.15f * s, center = p(6.4f, 5.6f))
                drawCircle(color, radius = 1.15f * s, center = p(15.6f, 5.6f))
            }
            else -> {
                drawLine(color, p(3.5f, 6.5f), p(18.5f, 6.5f), stroke.width)
                drawLine(color, p(3.5f, 11f), p(18.5f, 11f), stroke.width)
                drawLine(color, p(3.5f, 15.5f), p(18.5f, 15.5f), stroke.width)
                drawCircle(knob, 1.7f * s, p(8f, 6.5f))
                drawCircle(color, 1.7f * s, p(8f, 6.5f), style = stroke)
                drawCircle(knob, 1.7f * s, p(14f, 11f))
                drawCircle(color, 1.7f * s, p(14f, 11f), style = stroke)
                drawCircle(knob, 1.7f * s, p(9.5f, 15.5f))
                drawCircle(color, 1.7f * s, p(9.5f, 15.5f), style = stroke)
            }
        }
    }
}
