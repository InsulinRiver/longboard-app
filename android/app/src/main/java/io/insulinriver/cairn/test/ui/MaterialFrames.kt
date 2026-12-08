package io.insulinriver.cairn.test.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.ui.theme.LongboardColors

/**
 * Look-back frames from design/material-v1. Numbers are EXAMPLE.
 * Tidepool connect (P12–P18) and backup/export (P6–P9) are not here.
 */
@Composable
fun PastMealFrame(verdict: String, sentence: String, tone: String) {
    val edge = when (tone) {
        "high" -> LongboardColors.WarmApricot
        "low" -> LongboardColors.Crimson
        else -> LongboardColors.PaleSky
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(LongboardColors.NightIndigo)
            .padding(20.dp),
    ) {
        Text("Past meal", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 28.sp)
        Text("EXAMPLE · You entered 60 g", color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 20.sp, modifier = Modifier.padding(top = 8.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = 16.dp)
                .border(2.dp, edge, RoundedCornerShape(28.dp))
                .background(LongboardColors.Dusk, RoundedCornerShape(28.dp))
                .padding(16.dp),
        ) {
            Text(verdict, color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 26.sp)
            Text(sentence, color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 18.sp, modifier = Modifier.padding(top = 8.dp))
        }
        Text("Glucose after the meal", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, modifier = Modifier.padding(top = 16.dp))
        Text("mg/dL · EXAMPLE. Lines at 70 and 180. Red line at 54.", color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 16.sp)
        Text("Lowest reading 96 mg/dL · Highest reading 168 mg/dL · 48 of 48 readings", color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 18.sp, modifier = Modifier.padding(top = 12.dp))
        Text("WHAT WAS CHECKED", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 16.dp))
        Text("Checked: other carbs you logged. Not checked: what your loop did.", color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 18.sp)
        Spacer(Modifier.height(16.dp))
        Text("Research software. Not FDA-cleared or approved. Longboard doesn't dose insulin. Check every number before you use it.", color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 16.sp)
        Text("Looks back at past meals. Not advice for your next meal.", color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
fun QuestionFrame(title: String, shared: Boolean) {
    Column(
        Modifier.fillMaxSize().background(LongboardColors.NightIndigo).padding(20.dp),
    ) {
        Text("Question", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 28.sp)
        Text(title, color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 30.sp, modifier = Modifier.padding(top = 12.dp))
        Text(if (shared) "EXAMPLE · a shared meal" else "EXAMPLE · one receipt", color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 18.sp, modifier = Modifier.padding(top = 8.dp))
        listOf("No bun", "I had the bun", "I'll count it myself").forEach { label ->
            Text(
                label,
                color = LongboardColors.NightIndigo,
                fontFamily = CairnSans,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .background(LongboardColors.PaleSky, RoundedCornerShape(44.dp))
                    .padding(vertical = 18.dp, horizontal = 20.dp),
            )
        }
        Text("No total yet. Longboard shows a number only after you answer.", color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 18.sp, modifier = Modifier.padding(top = 16.dp))
    }
}
