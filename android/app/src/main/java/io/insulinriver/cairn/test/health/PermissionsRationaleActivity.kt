package io.insulinriver.cairn.test.health

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import io.insulinriver.cairn.test.applyCairnBars
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.ui.CairnSans
import io.insulinriver.cairn.test.ui.theme.boardInk
import io.insulinriver.cairn.test.ui.theme.boardPaper
import androidx.compose.foundation.background

/**
 * Display only. Health Connect opens this for the privacy policy link.
 * It reads no extras, opens no network, and stores no token.
 */
class PermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyCairnBars()
        setContent {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(boardPaper())
                    .windowInsetsPadding(
                        WindowInsets.statusBars.union(WindowInsets.navigationBars).union(WindowInsets.displayCutout),
                    )
                    .padding(20.dp),
            ) {
                Text(
                    "Longboard reads exercise, sleep, steps, heart rate, and active calories from Health Connect on this phone only, for the last 24 hours. It shows Activity context. Longboard writes nothing to Health Connect, Nightscout, or AAPS. It does not send this data off the phone. It does not use it to change meal questions, count carbs, or suggest a dose. You can revoke this in Health Connect or Android settings.",
                    color = boardInk(),
                    fontFamily = CairnSans,
                    fontSize = 16.sp,
                )
            }
        }
    }
}
