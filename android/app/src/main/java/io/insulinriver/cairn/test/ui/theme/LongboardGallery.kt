package io.insulinriver.cairn.test.ui.theme

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.R
import io.insulinriver.cairn.test.ui.CairnSans

/** Demo of the four button kinds. Not a navigation destination. */
@Composable
fun ButtonGallery() {
    Column(
        Modifier
            .fillMaxSize()
            .background(boardPaper())
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ExampleDataLabel()
        Text(stringResource(R.string.app_name), color = boardInk(), fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 22.sp)
        Text("Dock and buttons", color = boardInk(), fontFamily = CairnSans, fontSize = 16.sp)
        BoardButton("Confirm", BoardButtonKind.Primary)
        BoardButton("Cancel", BoardButtonKind.Secondary)
        BoardButton("Delete...", BoardButtonKind.Destructive)
        BoardButton("Not available", BoardButtonKind.Disabled)
    }
}

/** Demo of the launcher mark on Night Indigo. The drawable itself is unchanged. */
@Composable
fun IconGallery() {
    Column(
        Modifier
            .fillMaxSize()
            .background(boardPaper())
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ExampleDataLabel(Modifier.align(Alignment.Start))
        Spacer(Modifier.height(12.dp))
        Text("App icon", color = boardInk(), fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 22.sp)
        Spacer(Modifier.height(16.dp))
        Image(
            painter = painterResource(R.mipmap.lb_icon_fg),
            contentDescription = "Launcher icon",
            modifier = Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(LongboardColors.NightIndigo),
        )
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.app_name), color = boardInk(), fontFamily = CairnSans, fontSize = 14.sp)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(48, 72, 96).forEach { dp ->
                Image(
                    painter = painterResource(R.mipmap.lb_icon_fg),
                    contentDescription = "$dp dp",
                    modifier = Modifier.size(dp.dp).clip(RoundedCornerShape((dp / 5).dp)),
                )
            }
        }
    }
}

@Composable
fun ExampleDataLabel(modifier: Modifier = Modifier) {
    val dark = longboardDark()
    val ink = if (dark) LongboardColors.Coral else LongboardColors.Plum
    val plate = if (dark) LongboardColors.NightIndigo else LongboardColors.Paper
    Text(
        "EXAMPLE DATA",
        color = ink,
        fontFamily = CairnSans,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        letterSpacing = 0.8.sp,
        maxLines = 1,
        modifier = modifier
            .background(plate, RoundedCornerShape(4.dp))
            .border(1.dp, ink, RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}
