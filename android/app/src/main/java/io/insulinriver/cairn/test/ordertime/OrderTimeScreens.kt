package io.insulinriver.cairn.test.ordertime

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object OrderTimePalette {
    val Night = Color(0xFF1C1951)
    val Dusk = Color(0xFF272361)
    val PaleSky = Color(0xFFF8EAB0)
    val Mist = Color(0xFFE9F4FA)
    val Orange = Color(0xFFF0702A)
}

private val Sans = FontFamily.SansSerif

@Composable
fun OrderTimeDisclosure(onTurnOn: () -> Unit, onNotNow: () -> Unit) {
    OrderFrame {
        TextBlock(OrderTimeCopy.DISCLOSURE_TITLE, 40.sp, OrderTimePalette.PaleSky, FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        TextBlock(OrderTimeCopy.PURPOSE, 32.sp, OrderTimePalette.PaleSky, FontWeight.SemiBold)
        Spacer(Modifier.height(16.dp))
        listOf(
            OrderTimeCopy.ONLY_APPS,
            OrderTimeCopy.ON_PHONE,
            OrderTimeCopy.NO_PAYMENT,
            OrderTimeCopy.NEVER_TAPS,
            OrderTimeCopy.NOT_IN_AAPS,
        ).forEach { line ->
            TextBlock(line, 28.sp, OrderTimePalette.Mist, FontWeight.Normal)
            Spacer(Modifier.height(8.dp))
        }
        TextBlock(OrderTimeCopy.NEVER_DOSES, 28.sp, OrderTimePalette.PaleSky, FontWeight.Bold)
        Spacer(Modifier.height(20.dp))
        OrderButton(OrderTimeCopy.TURN_ON, "turn_on", true, 80.dp, 28.sp, onTurnOn)
        Spacer(Modifier.height(12.dp))
        OrderButton(OrderTimeCopy.NOT_NOW, "not_now", false, 80.dp, 28.sp, onNotNow)
    }
}

@Composable
fun OrderTimeSketch(onFind: () -> Unit) {
    OrderFrame {
        Box(
            Modifier
                .fillMaxWidth()
                .border(2.dp, OrderTimePalette.Orange, RoundedCornerShape(16.dp))
                .padding(16.dp),
        ) {
            TextBlock(OrderTimeCopy.SKETCH_LABEL, 22.sp, OrderTimePalette.PaleSky, FontWeight.SemiBold, TextAlign.Center)
        }
        Spacer(Modifier.height(20.dp))
        TextBlock(OrderTimeCopy.ACCESSIBILITY, 40.sp, OrderTimePalette.PaleSky, FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .border(2.dp, OrderTimePalette.PaleSky, RoundedCornerShape(16.dp))
                .padding(16.dp),
        ) {
            TextBlock(OrderTimeCopy.SEARCH_CUE, 28.sp, OrderTimePalette.PaleSky, FontWeight.Normal)
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .border(2.dp, OrderTimePalette.Orange, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InitialMark("L")
            Spacer(Modifier.width(12.dp))
            TextBlock(OrderTimeCopy.SEARCH_CUE, 28.sp, OrderTimePalette.PaleSky, FontWeight.Bold, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(20.dp))
        OrderButton(OrderTimeCopy.FIND_LONGBOARD, "find_longboard", true, 88.dp, 28.sp, onFind)
    }
}

@Composable
fun OrderTimeOn() {
    OrderFrame {
        TextBlock(OrderTimeCopy.ITS_ON, 40.sp, OrderTimePalette.PaleSky, FontWeight.Bold, TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        TextBlock(OrderTimeCopy.CAN_READ, 28.sp, OrderTimePalette.Mist, FontWeight.Normal, TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        TextBlock(OrderTimeCopy.TURN_OFF_LATER, 28.sp, OrderTimePalette.PaleSky, FontWeight.Bold)
        listOf("1" to OrderTimeCopy.SETTINGS, "2" to OrderTimeCopy.ACCESSIBILITY, "3" to OrderTimeCopy.SEARCH_CUE).forEach { (n, label) ->
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                InitialMark(n)
                Spacer(Modifier.width(12.dp))
                TextBlock(label, 28.sp, OrderTimePalette.Mist, FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun OrderTimeOff(onTurnOn: () -> Unit) {
    OrderFrame {
        TextBlock(OrderTimeCopy.ITS_OFF, 40.sp, OrderTimePalette.PaleSky, FontWeight.Bold, TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        TextBlock(OrderTimeCopy.CANNOT_READ, 28.sp, OrderTimePalette.Mist, FontWeight.Normal, TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        OrderButton(OrderTimeCopy.TURN_ON, "off_turn_on", true, 80.dp, 28.sp, onTurnOn)
    }
}

@Composable
fun OrderTimeFoodApps(
    enabled: Map<String, Boolean>,
    onToggle: (String, Boolean) -> Unit,
    onDone: () -> Unit,
    debug: Boolean? = null,
    onDebug: (Boolean) -> Unit = {},
) {
    OrderFrame {
        TextBlock(OrderTimeCopy.FOOD_APPS, 40.sp, OrderTimePalette.PaleSky, FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        TextBlock(OrderTimeCopy.ONLY_ON, 28.sp, OrderTimePalette.Mist, FontWeight.Normal)
        Spacer(Modifier.height(12.dp))
        OrderTimeAllowList.apps.forEach { app ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                InitialMark(app.initial)
                Spacer(Modifier.width(12.dp))
                TextBlock(app.displayName, 28.sp, OrderTimePalette.PaleSky, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Switch(
                    checked = enabled[app.packageName] == true,
                    onCheckedChange = { onToggle(app.packageName, it) },
                    modifier = Modifier.testTag("app_${app.packageName}"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = OrderTimePalette.Night,
                        checkedTrackColor = OrderTimePalette.PaleSky,
                        uncheckedThumbColor = OrderTimePalette.Mist,
                        uncheckedTrackColor = OrderTimePalette.Dusk,
                    ),
                )
            }
        }
        if (debug != null) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextBlock("Save this screen", 22.sp, OrderTimePalette.Mist, FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Switch(
                    checked = debug,
                    onCheckedChange = onDebug,
                    modifier = Modifier.testTag("debug_capture"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = OrderTimePalette.Night,
                        checkedTrackColor = OrderTimePalette.PaleSky,
                        uncheckedThumbColor = OrderTimePalette.Mist,
                        uncheckedTrackColor = OrderTimePalette.Dusk,
                    ),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        OrderButton(OrderTimeCopy.DONE, "food_done", true, 80.dp, 28.sp, onDone)
    }
}

@Composable
fun OrderTimePendingMeal(meal: OrderMeal, canEat: Boolean = true, onEat: () -> Unit = {}) {
    OrderFrame {
        InitialMark(OrderTimeAllowList.byPackage(meal.packageName)?.initial ?: meal.displayName.take(1))
        Spacer(Modifier.height(8.dp))
        TextBlock(meal.displayName, 40.sp, OrderTimePalette.PaleSky, FontWeight.Bold)
        meal.items.forEach { item ->
            TextBlock(if (item.qty > 1) "${item.name} × ${item.qty}" else item.name, 28.sp, OrderTimePalette.Mist, FontWeight.SemiBold)
        }
        Spacer(Modifier.height(12.dp))
        TextBlock(OrderTimeCopy.ASK_LATER, 28.sp, OrderTimePalette.Mist, FontWeight.Normal)
        if (canEat) {
            Spacer(Modifier.height(16.dp))
            OrderButton(OrderTimeCopy.EATING_NOW, "eating_now", true, 96.dp, 32.sp, onEat)
        }
    }
}

@Composable
fun OrderTimeNote(title: String, body: String) {
    OrderFrame {
        TextBlock(title, 40.sp, OrderTimePalette.PaleSky, FontWeight.Bold, TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        TextBlock(body, 28.sp, OrderTimePalette.Mist, FontWeight.Normal, TextAlign.Center)
    }
}

@Composable
fun OrderTimeHowMany(qty: Int, onCount: (Int) -> Unit) {
    OrderFrame {
        TextBlock(OrderTimeCopy.HOW_MANY, 40.sp, OrderTimePalette.PaleSky, FontWeight.Bold, TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (0..qty).forEach { count ->
                val label = if (count == 0) OrderTimeCopy.NONE else count.toString()
                Box(
                    Modifier
                        .weight(1f)
                        .height(120.dp)
                        .testTag("count_$count")
                        .clip(RoundedCornerShape(20.dp))
                        .background(OrderTimePalette.PaleSky)
                        .clickable { onCount(count) },
                    contentAlignment = Alignment.Center,
                ) {
                    TextBlock(label, 56.sp, OrderTimePalette.Night, FontWeight.Bold, TextAlign.Center)
                }
            }
        }
    }
}

@Composable
fun OrderTimeGrams(count: Int, grams: Int, provenance: String, onLooks: () -> Unit, onFix: () -> Unit) {
    OrderFrame {
        TextBlock(OrderTimeCopy.wereYours(count), 32.sp, OrderTimePalette.PaleSky, FontWeight.SemiBold, TextAlign.Center)
        TextBlock(OrderTimeCopy.ABOUT, 28.sp, OrderTimePalette.Mist, FontWeight.Normal, TextAlign.Center)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
            TextBlock(grams.toString(), 72.sp, OrderTimePalette.PaleSky, FontWeight.Bold, fill = false, modifier = Modifier.testTag("carb_number"))
            TextBlock("g", 44.sp, OrderTimePalette.PaleSky, FontWeight.Bold, fill = false, modifier = Modifier.testTag("carb_unit").padding(bottom = 8.dp, start = 4.dp))
        }
        TextBlock(OrderTimeCopy.CARBS, 28.sp, OrderTimePalette.Mist, FontWeight.Normal, TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        TextBlock(provenance, 22.sp, OrderTimePalette.Mist, FontWeight.SemiBold, TextAlign.Center, Modifier.testTag("provenance"))
        Spacer(Modifier.height(8.dp))
        TextBlock(OrderTimeCopy.WILL_NOT_SEND, 28.sp, OrderTimePalette.PaleSky, FontWeight.SemiBold, TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        OrderButton(OrderTimeCopy.LOOKS_RIGHT, "looks_right", true, 88.dp, 28.sp, onLooks)
        Spacer(Modifier.height(12.dp))
        OrderButton(OrderTimeCopy.FIX_IT, "fix_it", false, 88.dp, 28.sp, onFix)
    }
}

@Composable
fun OrderTimeNoOfficial(count: Int?) {
    OrderFrame {
        if (count != null) {
            TextBlock(OrderTimeCopy.wereYours(count), 32.sp, OrderTimePalette.PaleSky, FontWeight.SemiBold, TextAlign.Center)
            Spacer(Modifier.height(8.dp))
        }
        TextBlock(OrderTimeCopy.NO_OFFICIAL, 40.sp, OrderTimePalette.PaleSky, FontWeight.Bold, TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        TextBlock(OrderTimeCopy.NO_OFFICIAL_DETAIL, 28.sp, OrderTimePalette.Mist, FontWeight.Normal, TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        TextBlock(OrderTimeCopy.WILL_NOT_SEND, 28.sp, OrderTimePalette.PaleSky, FontWeight.SemiBold, TextAlign.Center)
    }
}

@Composable
fun OrderTimeFix(
    name: String,
    count: Int,
    max: Int,
    menu: List<String>,
    menuLabel: String,
    onCount: (Int) -> Unit,
    onNotMine: () -> Unit,
    onSwap: (String) -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(OrderTimePalette.Night)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
    ) {
        TextBlock(name, 28.sp, OrderTimePalette.Mist, FontWeight.SemiBold)
        TextBlock(OrderTimeCopy.HOW_MANY, 40.sp, OrderTimePalette.PaleSky, FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepButton("−", "step_down") { onCount((count - 1).coerceAtLeast(0)) }
            TextBlock(count.toString(), 56.sp, OrderTimePalette.PaleSky, FontWeight.Bold, TextAlign.Center, Modifier.weight(1f).testTag("step_count"), fill = false)
            StepButton("+", "step_up") { onCount((count + 1).coerceAtMost(max)) }
        }
        Spacer(Modifier.height(12.dp))
        OrderButton(OrderTimeCopy.NOT_MINE, "not_mine", false, 88.dp, 28.sp, onNotMine)
        Spacer(Modifier.height(16.dp))
        TextBlock(OrderTimeCopy.SWAP, 32.sp, OrderTimePalette.PaleSky, FontWeight.Bold)
        TextBlock(menuLabel, 22.sp, OrderTimePalette.Mist, FontWeight.Normal)
        menu.forEach { item ->
            Spacer(Modifier.height(8.dp))
            OrderButton(item, "swap_$item", false, 80.dp, 22.sp) { onSwap(item) }
        }
    }
}

@Composable
private fun OrderFrame(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(OrderTimePalette.Night)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        content()
    }
}

@Composable
private fun OrderButton(
    label: String,
    tag: String,
    filled: Boolean,
    height: Dp,
    fontSize: TextUnit,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .testTag(tag)
            .clip(shape)
            .background(if (filled) OrderTimePalette.PaleSky else Color.Transparent)
            .border(2.dp, OrderTimePalette.PaleSky, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        TextBlock(
            label,
            fontSize,
            if (filled) OrderTimePalette.Night else OrderTimePalette.PaleSky,
            FontWeight.Bold,
            TextAlign.Center,
        )
    }
}

@Composable
private fun InitialMark(letter: String) {
    Box(
        Modifier.size(56.dp).clip(CircleShape).background(OrderTimePalette.PaleSky),
        contentAlignment = Alignment.Center,
    ) {
        TextBlock(letter, 28.sp, OrderTimePalette.Night, FontWeight.Bold, TextAlign.Center)
    }
}

@Composable
private fun StepButton(label: String, tag: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(88.dp)
            .testTag(tag)
            .clip(RoundedCornerShape(20.dp))
            .background(OrderTimePalette.PaleSky)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.Text(
            text = label,
            color = OrderTimePalette.Night,
            fontFamily = Sans,
            fontWeight = FontWeight.Bold,
            fontSize = 40.sp,
        )
    }
}

@Composable
private fun TextBlock(
    text: String,
    size: TextUnit,
    color: Color,
    weight: FontWeight,
    align: TextAlign = TextAlign.Start,
    modifier: Modifier = Modifier,
    fill: Boolean = true,
) {
    androidx.compose.material3.Text(
        text = text,
        color = color,
        fontFamily = Sans,
        fontWeight = weight,
        fontSize = size,
        textAlign = align,
        modifier = if (fill) modifier.fillMaxWidth() else modifier,
    )
}
