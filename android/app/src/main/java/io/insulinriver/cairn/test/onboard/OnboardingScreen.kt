package io.insulinriver.cairn.test.onboard

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.R
import io.insulinriver.cairn.test.ui.CairnSans
import io.insulinriver.cairn.test.ui.theme.LongboardColors

private val sky = LongboardColors.PaleSky
private val dusk = LongboardColors.Dusk
private val mist = LongboardColors.Mist
private val night = LongboardColors.NightIndigo
private val edge = sky.copy(alpha = 0.5f)
private val unlit = sky.copy(alpha = 0.28f)

@Composable
fun OnboardingScreen(
    board: OnboardingBoard,
    live: ConnectionLive,
    onChange: (OnboardingBoard) -> Unit,
    onConnectHealth: () -> Unit,
    onConnectGmail: () -> Unit,
    onConnectGlasses: () -> Unit,
    onSaveNightscout: (String, String) -> Unit,
) {
    val current = rememberUpdatedState(board)
    val canStepBack = board.stepBack(live) != null
    BackHandler(enabled = canStepBack) {
        current.value.stepBack(live)?.let(onChange)
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(night)
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.navigationBars).union(WindowInsets.displayCutout))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        if (board.step != OnboardingStep.Ready) {
            ProgressHeader(stepNumber(board.step), showBack = canStepBack) {
                board.stepBack(live)?.let(onChange)
            }
            Spacer(Modifier.height(16.dp))
        }
        when (board.step) {
            OnboardingStep.Health -> HealthStep(board, onChange, onConnectHealth)
            OnboardingStep.Aaps -> AapsStep(board, live, onChange, onSaveNightscout)
            OnboardingStep.Gmail -> GmailStep(board, onChange, onConnectGmail)
            OnboardingStep.Glasses -> GlassesStep(board, onChange, onConnectGlasses)
            OnboardingStep.Ready -> ReadyStep(board, live, onChange)
        }
    }
}

@Composable
private fun ProgressHeader(number: Int, showBack: Boolean, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (showBack) {
            Box(
                Modifier.size(48.dp).clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Text("‹", color = sky, fontSize = 32.sp, fontWeight = FontWeight.Bold, fontFamily = CairnSans)
            }
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(4) { index ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(6.dp)
                        .background(if (index < number) sky else unlit, RoundedCornerShape(3.dp)),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text("$number of 4", color = sky, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    }
}

@Composable
private fun HealthStep(board: OnboardingBoard, onChange: (OnboardingBoard) -> Unit, onConnect: () -> Unit) {
    Hero(R.drawable.ic_service_generic, "Health Connect")
    Spacer(Modifier.height(16.dp))
    Title("Health Connect")
    Subtitle("Reads glucose and activity.")
    ErrorLine(board.error)
    Spacer(Modifier.height(20.dp))
    PrimaryButton("Connect", onConnect)
    Spacer(Modifier.height(12.dp))
    SecondaryButton("Skip for now") { onChange(board.skip()) }
}

@Composable
private fun AapsStep(
    board: OnboardingBoard,
    live: ConnectionLive,
    onChange: (OnboardingBoard) -> Unit,
    onSaveNightscout: (String, String) -> Unit,
) {
    Title("Connect AAPS")
    Subtitle("Pick how Longboard reads your loop.")
    Spacer(Modifier.height(16.dp))
    if (board.nightscoutOpen) {
        NightscoutForm(board.error, onCancel = { onChange(board.cancelNightscout()) }, onSave = onSaveNightscout)
    } else {
        ChoiceCard(
            icon = R.drawable.ic_service_generic,
            iconLabel = "xDrip+",
            title = "On this phone",
            subtitle = if (live.aapsDirect) "Already receiving" else "Via xDrip+ plugin",
            trailing = { Pill("Direct") },
        ) { onChange(board.chooseDirect()) }
        Spacer(Modifier.height(16.dp))
        ChoiceCard(
            icon = R.drawable.ic_service_generic,
            iconLabel = "Nightscout",
            title = "Nightscout",
            subtitle = "Use your site URL",
            trailing = { Text(">", color = sky, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = CairnSans) },
        ) { onChange(board.openNightscout()) }
        ErrorLine(board.error)
        Spacer(Modifier.height(20.dp))
        SecondaryButton("Skip for now") { onChange(board.skip()) }
    }
}

@Composable
private fun GmailStep(board: OnboardingBoard, onChange: (OnboardingBoard) -> Unit, onConnect: () -> Unit) {
    Hero(R.drawable.ic_brand_gmail, "Gmail")
    Spacer(Modifier.height(16.dp))
    Title("Gmail receipts")
    Subtitle("Reads food receipts only.")
    Subtitle("Never sends mail.")
    ErrorLine(board.error)
    Spacer(Modifier.height(20.dp))
    PrimaryButton("Connect Gmail", onConnect)
    Spacer(Modifier.height(12.dp))
    SecondaryButton("Skip for now") { onChange(board.skip()) }
}

@Composable
private fun GlassesStep(board: OnboardingBoard, onChange: (OnboardingBoard) -> Unit, onConnect: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.5.dp, edge, RoundedCornerShape(24.dp))
            .background(dusk, RoundedCornerShape(24.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(96.dp).background(Color.White, RoundedCornerShape(22.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text("👓", fontSize = 48.sp)
        }
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier.background(night, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            Text("Optional", color = mist, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        Spacer(Modifier.height(8.dp))
        Title("Meta glasses")
        Subtitle("Glance at glucose on your HUD.")
    }
    ErrorLine(board.error)
    Spacer(Modifier.height(20.dp))
    PrimaryButton("Connect glasses", onConnect)
    Spacer(Modifier.height(12.dp))
    SecondaryButton("Skip for now") { onChange(board.skip()) }
}

@Composable
private fun ReadyStep(board: OnboardingBoard, live: ConnectionLive, onChange: (OnboardingBoard) -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(72.dp).background(sky, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("✓", color = night, fontSize = 36.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        Text("You're ready", color = sky, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 36.sp)
    }
    Spacer(Modifier.height(16.dp))
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.5.dp, edge, RoundedCornerShape(24.dp))
            .background(dusk, RoundedCornerShape(24.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SummaryRow(R.drawable.ic_service_generic, "Health Connect", "Health Connect", summaryMark(live.healthOn), live.healthOn)
        val aapsIcon = R.drawable.ic_service_generic
        val aapsName = if (live.nightscoutOn && !live.aapsDirect) "Nightscout" else "xDrip+"
        SummaryRow(aapsIcon, "AAPS", aapsName, summaryMark(live.aapsOn), live.aapsOn)
        SummaryRow(R.drawable.ic_brand_gmail, "Gmail", "Gmail", summaryMark(live.gmailOn), live.gmailOn)
        SummaryEmoji("Meta glasses", summaryMark(live.glassesOn), live.glassesOn)
    }
    Spacer(Modifier.height(12.dp))
    Text(
        "Change any of these in Settings.",
        color = mist,
        fontFamily = CairnSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(20.dp))
    PrimaryButton("Go to Today") { onChange(board.finish()) }
}

@Composable
private fun SummaryRow(icon: Int, title: String, iconLabel: String, mark: String, on: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        BrandTile(icon, iconLabel, 38.dp, 10.dp)
        Spacer(Modifier.width(12.dp))
        Text(title, color = sky, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
        Text(mark, color = if (on) sky else mist, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

@Composable
private fun SummaryEmoji(title: String, mark: String, on: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(38.dp).background(Color.White, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) { Text("👓", fontSize = 18.sp) }
        Spacer(Modifier.width(12.dp))
        Text(title, color = sky, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
        Text(mark, color = if (on) sky else mist, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

@Composable
private fun NightscoutForm(error: String?, onCancel: () -> Unit, onSave: (String, String) -> Unit) {
    var url by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    Text("Nightscout address", color = mist, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
    Spacer(Modifier.height(8.dp))
    PaleField(url, "https://yoursite.example") { url = it }
    Spacer(Modifier.height(12.dp))
    Text("Read token, optional", color = mist, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
    Spacer(Modifier.height(8.dp))
    PaleField(token, "name and 16 digits") { token = it }
    ErrorLine(error)
    Spacer(Modifier.height(16.dp))
    PrimaryButton("Save") { onSave(url, token) }
    Spacer(Modifier.height(12.dp))
    SecondaryButton("Cancel", onCancel)
}

@Composable
private fun PaleField(value: String, hint: String, onValue: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = onValue,
        textStyle = androidx.compose.ui.text.TextStyle(color = night, fontFamily = CairnSans, fontSize = 22.sp, fontWeight = FontWeight.SemiBold),
        cursorBrush = SolidColor(night),
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .background(sky, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        decorationBox = { inner ->
            if (value.isEmpty()) Text(hint, color = night.copy(alpha = 0.45f), fontFamily = CairnSans, fontSize = 18.sp)
            inner()
        },
    )
}

@Composable
private fun Hero(icon: Int, label: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.5.dp, edge, RoundedCornerShape(24.dp))
            .background(dusk, RoundedCornerShape(24.dp))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BrandTile(icon, label, 96.dp, 22.dp)
    }
}

@Composable
private fun ChoiceCard(
    icon: Int,
    iconLabel: String,
    title: String,
    subtitle: String,
    trailing: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(124.dp)
            .border(1.5.dp, edge, RoundedCornerShape(22.dp))
            .background(dusk, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BrandTile(icon, iconLabel, 60.dp, 14.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = sky, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 26.sp)
            Text(subtitle, color = mist, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        }
        trailing()
    }
}

@Composable
private fun BrandTile(icon: Int, label: String, tile: Dp, radius: Dp) {
    Box(
        Modifier
            .size(tile)
            .clip(RoundedCornerShape(radius))
            .background(Color.White)
            .padding(6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painterResource(icon),
            contentDescription = label,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun Pill(text: String) {
    Box(Modifier.background(sky, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 4.dp)) {
        Text(text, color = night, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun Title(text: String) {
    Text(text, color = sky, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 34.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun Subtitle(text: String) {
    Text(text, color = mist, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun ErrorLine(error: String?) {
    if (error == null) return
    Spacer(Modifier.height(10.dp))
    Text(error, color = mist, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun PrimaryButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(72.dp)
            .background(sky, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = night, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 26.sp)
    }
}

@Composable
private fun SecondaryButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(72.dp)
            .border(2.dp, sky, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = sky, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 26.sp)
    }
}

@Composable
fun GmailDisconnectedHero(onConnect: () -> Unit) {
    val orange = io.insulinriver.cairn.test.ui.theme.LongboardColors.UncountedOrange
    Column(
        Modifier
            .fillMaxWidth()
            .border(2.dp, orange, RoundedCornerShape(24.dp))
            .background(dusk, RoundedCornerShape(24.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            BrandTile(R.drawable.ic_brand_gmail, "Gmail", 96.dp, 22.dp)
            Box(
                Modifier
                    .size(28.dp)
                    .background(dusk, CircleShape)
                    .padding(3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.fillMaxSize().background(orange, CircleShape), contentAlignment = Alignment.Center) {
                    Text("!", color = sky, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Gmail isn't connected", color = sky, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 30.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text("Connect Gmail to read food receipts.", color = mist, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(14.dp))
        PrimaryButton("Connect Gmail", onConnect)
    }
}

@Composable
fun FinishSetupRow(count: Int, onClick: () -> Unit) {
    val label = optionalSetupLabel(count) ?: return
    Row(
        Modifier
            .fillMaxWidth()
            .height(76.dp)
            .border(1.5.dp, edge, RoundedCornerShape(22.dp))
            .background(dusk, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Finish setup", color = sky, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 22.sp)
            Text(label, color = mist, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        }
        Text(">", color = sky, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 26.sp)
    }
}
