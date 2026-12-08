package io.insulinriver.cairn.test

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.ExampleData
import io.insulinriver.cairn.test.shadow.Segment
import io.insulinriver.cairn.test.shadow.Baseline
import io.insulinriver.cairn.test.shadow.parseProfiles
import io.insulinriver.cairn.test.shadow.weeklyPicture
import io.insulinriver.cairn.test.ui.CairnSans
import io.insulinriver.cairn.test.ui.MealScreen
import io.insulinriver.cairn.test.ui.Night
import io.insulinriver.cairn.test.ui.Paper
import io.insulinriver.cairn.test.ui.WeeklyScreen

/** Synthetic screens. The numbers are an EXAMPLE fixture, not an official chain value. */
class ExampleShadowActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyCairnBars()
        val assessed = ExampleData.assessed()
        val confirmed = ExampleData.confirmTwo()
        val ask = DecisionRow(
            "example-1",
            ExampleData.proposedAt.toString(),
            "example-1",
            assessed.outcome,
            assessed.shownAs,
            assessed.rule,
            assessed.reason,
            assessed.question.orEmpty(),
            null,
            null,
            "",
            "open",
            "",
        )
        val done = ask.copy(answer = "2", grams = confirmed.grams, sources = confirmed.source ?: "", handoff = "allowed")
        val weekly = weeklyPicture(
            Baseline(listOf(Segment("00:00", 50.0)), listOf(Segment("00:00", 10.0)), listOf(Segment("00:00", 0.8))),
            parseProfiles(
                """{"defaultProfile":"EXAMPLE","store":{"EXAMPLE":{"sens":[{"time":"00:00","value":55}],"carbratio":[{"time":"00:00","value":11}],"basal":[{"time":"00:00","value":0.9}],"autotune":{"isf":99}}}}""",
            ),
            emptyList(),
        )
        setContent {
            var page by remember { mutableStateOf(intent?.getStringExtra("page") ?: "ask") }
            var message by remember { mutableStateOf<String?>(null) }
            Column(
                Modifier
                    .fillMaxSize()
                    .background(Paper)
                    .windowInsetsPadding(
                        WindowInsets.statusBars
                            .union(WindowInsets.displayCutout)
                            .union(WindowInsets.navigationBars),
                    ),
            ) {
                Text(
                    ExampleData.BADGE,
                    color = Night,
                    fontFamily = CairnSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(16.dp),
                )
                when (page) {
                    "weekly" -> WeeklyScreen(weekly, "EXAMPLE portal mail is not a real message.", {}, {}, { page = "ask" }, message)
                    "shadow" -> MealScreen(done, assessed.lines, emptyList(), {}, {
                        message = "Example only. Nothing was opened."
                    }, {}, { page = "ask" }, message)
                    else -> MealScreen(ask, assessed.lines, assessed.choices.map { it.id to it.label }, { page = "shadow" }, {}, {}, { finish() }, message)
                }
            }
        }
    }
}
