package io.insulinriver.cairn.test.health

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.ui.CairnSans
import io.insulinriver.cairn.test.ui.theme.boardInk
import io.insulinriver.cairn.test.ui.theme.boardMuted

@Composable
fun ActivityContextCard(view: ActivityContext, onRequest: () -> Unit, showAction: Boolean = true) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(view.title, color = boardInk(), fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        view.rows.forEach { row ->
            Text(row, color = boardInk(), fontFamily = CairnSans, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        }
        Text(view.debug, color = boardMuted(), fontFamily = CairnSans, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        if (showAction && view.requestAgain) {
            Text(
                "Allow Health Connect",
                color = boardInk(),
                fontFamily = CairnSans,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                modifier = Modifier.padding(top = 8.dp).clickable(onClick = onRequest),
            )
        }
    }
}
