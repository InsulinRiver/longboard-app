package io.insulinriver.cairn.test.ui.theme

import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.ui.CairnSans

enum class BoardButtonKind { Primary, Secondary, Destructive, Disabled }

@Composable
fun BoardButton(
    label: String,
    kind: BoardButtonKind,
    modifier: Modifier = Modifier,
    fontSize: androidx.compose.ui.unit.TextUnit = 16.sp,
    fontWeight: FontWeight = FontWeight.SemiBold,
    onClick: () -> Unit = {},
) {
    val dark = longboardDark()
    val shape = RoundedCornerShape(14.dp)
    val fill: Color
    val ink: Color
    val stroke: Color?
    val dashed: Boolean
    when (kind) {
        BoardButtonKind.Primary -> {
            fill = if (dark) LongboardColors.PaleSky else LongboardColors.NightIndigo
            ink = if (dark) LongboardColors.NightIndigo else LongboardColors.PaleSky
            stroke = null
            dashed = false
        }
        BoardButtonKind.Secondary -> {
            fill = if (dark) LongboardColors.NightIndigo else LongboardColors.Paper
            ink = if (dark) LongboardColors.PaleSky else LongboardColors.NightIndigo
            stroke = ink
            dashed = false
        }
        BoardButtonKind.Destructive -> {
            fill = LongboardColors.Crimson
            ink = LongboardColors.PaleSky
            stroke = null
            dashed = false
        }
        BoardButtonKind.Disabled -> {
            fill = if (dark) LongboardColors.DisabledFillDark else LongboardColors.DisabledFill
            ink = if (dark) LongboardColors.PaleSky else LongboardColors.NightIndigo
            stroke = ink
            dashed = true
        }
    }
    if (kind == BoardButtonKind.Secondary && stroke != null) {
        Text(
            label,
            color = ink,
            fontFamily = CairnSans,
            fontWeight = fontWeight,
            fontSize = fontSize,
            textAlign = TextAlign.Center,
            modifier = modifier
                .fillMaxWidth()
                .border(BorderStroke(1.5.dp, stroke), shape)
                .clickable(onClick = onClick)
                .padding(vertical = 14.dp),
        )
        return
    }
    val clickable = kind != BoardButtonKind.Disabled
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .drawBehind { drawRect(fill) }
            .then(
                if (stroke != null && dashed) {
                    Modifier.drawBehind {
                        drawRoundRect(
                            color = stroke,
                            cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                            style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
                        )
                    }
                } else if (stroke != null) {
                    Modifier.border(BorderStroke(1.5.dp, stroke), shape)
                } else {
                    Modifier
                },
            )
            .then(if (clickable) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = ink, fontFamily = CairnSans, fontWeight = fontWeight, fontSize = fontSize)
    }
}
