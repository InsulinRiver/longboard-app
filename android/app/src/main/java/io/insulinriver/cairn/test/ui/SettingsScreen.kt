package io.insulinriver.cairn.test.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.R
import io.insulinriver.cairn.test.ui.theme.BoardButton
import io.insulinriver.cairn.test.ui.theme.BoardButtonKind
import io.insulinriver.cairn.test.ui.theme.ExampleDataLabel
import io.insulinriver.cairn.test.ui.theme.LandscapeHeader
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import io.insulinriver.cairn.test.ui.theme.boardInk
import io.insulinriver.cairn.test.ui.theme.boardMuted
import io.insulinriver.cairn.test.ui.theme.boardPaper
import io.insulinriver.cairn.test.ui.theme.longboardDark
import io.insulinriver.cairn.test.ui.theme.settingsLabelColor

@Composable
fun SettingsScreen(
    site: String,
    hasToken: Boolean,
    busy: Boolean,
    message: String?,
    aapsChoice: String,
    onSave: (String, String) -> Unit,
    onClear: () -> Unit,
    onPreview: () -> Unit,
    onChooseAaps: () -> Unit,
    onUseStandardAaps: () -> Unit,
    onClose: (() -> Unit)?,
    about: AboutInfo? = null,
    showExampleLabel: Boolean = false,
    activityContext: io.insulinriver.cairn.test.health.ActivityContext? = null,
    onRequestHealth: () -> Unit = {},
    onRefreshHealth: () -> Unit = {},
    onInstallHealth: () -> Unit = {},
    onConnectSource: () -> Unit = {},
    onRunTestEmail: () -> Unit = {},
    aapsDirectStatus: String = io.insulinriver.cairn.test.aapsdirect.AapsDirectStore.LISTENING,
) {
    var url by remember { mutableStateOf(site) }
    var token by remember { mutableStateOf("") }
    var nightscoutOpen by remember { mutableStateOf(false) }
    var healthOpen by remember { mutableStateOf(false) }
    var aapsOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val aboutInfo = about ?: remember { aboutInfoFromBuild(context) }
    val dark = longboardDark()
    val cardFill = if (dark) LongboardColors.NightIndigo else LongboardColors.Paper
    val cardEdge = if (dark) LongboardColors.MauveHaze else LongboardColors.NightIndigo
    ApplyCairnSystemBars(darkStatusBackdrop = true)
    Column(
        Modifier
            .fillMaxSize()
            .background(boardPaper())
            .windowInsetsPadding(
                WindowInsets.statusBars
                    .union(WindowInsets.navigationBars)
                    .union(WindowInsets.displayCutout)
                    .union(WindowInsets.ime),
            )
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
    ) {
        SettingsHeader()
        if (showExampleLabel) {
            Spacer(Modifier.height(8.dp))
            ExampleDataLabel()
        }
        Spacer(Modifier.height(12.dp))
        SettingsCard(cardFill, cardEdge) {
            CardHeading("CONNECTIONS", settingsLabelColor("Connections", dark))
            SettingsRow("Gmail", "read only", "Receipt mail, read only")
            SettingsRow("Nightscout", if (hasToken) "On" else "Set up", "Glucose, IOB and COB, read only", divider = true) { nightscoutOpen = !nightscoutOpen }
            if (nightscoutOpen) {
                FieldLabel("Nightscout address")
                CairnField(url, "https://yoursite.example", secret = false) { url = it }
                Spacer(Modifier.height(8.dp))
                FieldLabel(if (hasToken) "Replace read token" else "Read token")
                CairnField(token, if (hasToken) "A token is already saved" else "name and 16 digits", secret = true) { token = it }
                Spacer(Modifier.height(8.dp))
                ActionButton(if (busy) "Checking…" else "Save", enabled = !busy) {
                    onSave(url, token)
                    token = ""
                }
                if (message != null && message != "This phone couldn't store that choice." && message != "Using the standard AAPS app.") {
                    Spacer(Modifier.height(8.dp))
                    MessagePlate(message, success = message.startsWith("Saved"))
                }
                if (hasToken) {
                    Spacer(Modifier.height(8.dp))
                    ActionButton("Remove saved token", enabled = !busy, destructive = true) { confirmClear = true }
                }
            }
            SettingsRow(
                "AAPS direct (on-phone)",
                if (aapsDirectStatus.startsWith("Connected")) "Connected" else "Listening",
                aapsDirectStatus,
                divider = true,
            )
            HealthConnectEntry(activityContext, healthOpen, { healthOpen = !healthOpen }, onRequestHealth, onRefreshHealth, onInstallHealth, onConnectSource)
            SettingsRow("AAPS", aapsChoice, "Opens the Loop profile to enter carbs", divider = true) { aapsOpen = !aapsOpen }
            if (aapsOpen) {
                ActionButton("Choose installed app", enabled = true, filled = false, onClick = onChooseAaps)
                Spacer(Modifier.height(8.dp))
                ActionButton("Use the standard AAPS app", enabled = true, filled = false, onClick = onUseStandardAaps)
            }
        }
        Spacer(Modifier.height(12.dp))
        SettingsCard(cardFill, cardEdge) {
            CardHeading("AAPS", settingsLabelColor("AAPS", dark))
            SettingsRow("Profile", aapsChoice, "Dosing stays in AAPS. Longboard never sends a bolus.")
            if (message == "Saved on this phone." || message == "This phone couldn't store that choice." || message == "Using the standard AAPS app.") {
                MessagePlate(message, success = message.startsWith("Saved") || message.startsWith("Using"), modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        SettingsCard(cardFill, cardEdge) {
            CardHeading("NOTIFICATIONS", settingsLabelColor("Notifications", dark))
            SettingsRow("Only when a decision is needed", "On", "No status, \"all good,\" or glucose-rising alerts. Lows and highs stay with AAPS and the CGM app.")
        }
        Spacer(Modifier.height(12.dp))
        SettingsCard(cardFill, cardEdge) {
            CardHeading("ABOUT", settingsLabelColor("About", dark))
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Image(
                    painterResource(R.drawable.lb_board_mark),
                    contentDescription = "Longboard board logo",
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    modifier = Modifier.height(84.dp).align(androidx.compose.ui.Alignment.CenterHorizontally),
                )
                Text(stringResource(R.string.full_name), color = boardInk(), fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
                Text(
                    "Longboard reads your Nightscout site and shows it here. It does not write to Nightscout. AAPS stays the dosing app. Longboard sends no bolus and writes no carbs. Research software. Not FDA-cleared or approved. Longboard doesn't dose insulin. Check every number before you use it.",
                    color = boardInk(),
                    fontFamily = CairnSans,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Text(
                    "The address and the read token stay on this phone, in encrypted storage. Longboard saves a token only when a read works and Nightscout says the token cannot create treatments.",
                    color = boardMuted(),
                    fontFamily = CairnSans,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Spacer(Modifier.height(16.dp))
                AboutSection(aboutInfo, showHeading = false)
            }
        }
        Spacer(Modifier.height(12.dp))
        ActionButton("Preview with example data", enabled = true, filled = false, onClick = onPreview)
        Spacer(Modifier.height(8.dp))
        ActionButton("Run test email", enabled = true, filled = false, onClick = onRunTestEmail)
        if (onClose != null) {
            Spacer(Modifier.height(8.dp))
            ActionButton("Back to Overview", enabled = true, filled = false, onClick = onClose)
        }
        if (confirmClear) {
            AlertDialog(
                onDismissRequest = { confirmClear = false },
                title = { Text("Remove saved token", fontFamily = CairnSans, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) },
                text = { Text("This deletes the read token stored on this phone.", fontFamily = CairnSans, fontSize = 16.sp) },
                confirmButton = {
                    Text("Remove", color = LongboardColors.Crimson, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 19.sp, modifier = Modifier.clickable {
                        confirmClear = false
                        onClear()
                    }.padding(8.dp))
                },
                dismissButton = {
                    Text("Cancel", color = boardInk(), fontFamily = CairnSans, fontSize = 16.sp, modifier = Modifier.clickable { confirmClear = false }.padding(8.dp))
                },
            )
        }
    }
}

@Composable
fun BrandSplash(onContinue: () -> Unit) {
    val ink = if (longboardDark()) LongboardColors.PaleSky else LongboardColors.NightIndigo
    Column(
        Modifier
            .fillMaxSize()
            .background(boardPaper())
            .windowInsetsPadding(
                WindowInsets.statusBars.union(WindowInsets.navigationBars).union(WindowInsets.displayCutout),
            )
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
    ) {
        Image(painterResource(R.drawable.lb_board_mark), contentDescription = "Longboard board logo", contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.height(120.dp))
        Text(stringResource(R.string.full_name), style = BrandStyle.copy(color = ink), modifier = Modifier.padding(top = 12.dp))
        Text(stringResource(R.string.guardrail), color = ink, fontFamily = CairnSans, fontSize = 16.sp, modifier = Modifier.padding(top = 16.dp))
        Spacer(Modifier.height(20.dp))
        ActionButton("Continue", enabled = true, onClick = onContinue)
    }
}

@Composable
fun AboutScreen(onClose: () -> Unit, info: AboutInfo? = null) {
    val context = LocalContext.current
    val about = info ?: remember { aboutInfoFromBuild(context) }
    val ink = if (longboardDark()) LongboardColors.PaleSky else LongboardColors.NightIndigo
    ApplyCairnSystemBars(darkStatusBackdrop = longboardDark())
    Column(
        Modifier
            .fillMaxSize()
            .background(boardPaper())
            .windowInsetsPadding(
                WindowInsets.statusBars
                    .union(WindowInsets.navigationBars)
                    .union(WindowInsets.displayCutout),
            )
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
    ) {
        Image(painterResource(R.drawable.lb_board_mark), contentDescription = "Longboard board logo", contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.height(120.dp))
        Text(stringResource(R.string.full_name), style = BrandStyle.copy(color = ink), modifier = Modifier.padding(top = 8.dp))
        Text(stringResource(R.string.guardrail), color = ink, fontFamily = CairnSans, fontSize = 15.sp, modifier = Modifier.padding(top = 10.dp))
        Spacer(Modifier.height(16.dp))
        AboutSection(about, onDarkPage = longboardDark())
        Spacer(Modifier.height(18.dp))
        ActionButton("Back", enabled = true, onClick = onClose)
    }
}

@Composable
fun AboutSection(info: AboutInfo, modifier: Modifier = Modifier, onDarkPage: Boolean = false, showHeading: Boolean = true) {
    val heading = if (onDarkPage) LongboardColors.PaleSky else settingsLabelColor("About", longboardDark())
    val note = if (onDarkPage || longboardDark()) LongboardColors.Mint else LongboardColors.DeepRiver
    Column(modifier.fillMaxWidth()) {
        if (showHeading) {
            Text("About", color = heading, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
        }
        Column(
            Modifier
                .fillMaxWidth()
                .background(if (longboardDark() || onDarkPage) LongboardColors.NightIndigo else LongboardColors.Paper, RoundedCornerShape(12.dp))
                .padding(14.dp),
        ) {
            AboutRow("Version", AboutFormat.version(info.versionName, info.versionCode))
            AboutRow("Commit", info.gitCommit)
            AboutRow("Built", AboutFormat.buildDate(info.buildTimeUtcMillis))
            AboutRow("Build type", info.buildType)
            AboutRow("Signing SHA-1", info.signingSha1, last = true)
        }
        MailLogBlock(onDark = onDarkPage || longboardDark())
        Spacer(Modifier.height(8.dp))
        Text(
            "The signing SHA-1 must match the Android OAuth client in Google Cloud, or Gmail sign-in will fail.",
            color = note,
            fontFamily = CairnSans,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun AboutRow(label: String, value: String, last: Boolean = false) {
    val rowLabel = if (longboardDark()) LongboardColors.PaleSky else LongboardColors.NightIndigo
    val rowValue = if (longboardDark()) LongboardColors.Mint else LongboardColors.DeepRiver
    Text(label, color = rowLabel, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
    Spacer(Modifier.height(2.dp))
    Text(value, color = rowValue, fontFamily = CairnSans, fontSize = 14.sp)
    if (!last) Spacer(Modifier.height(10.dp))
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, color = boardInk(), fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun CairnField(value: String, hint: String, secret: Boolean, onChange: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        textStyle = androidx.compose.ui.text.TextStyle(color = if (longboardDark()) LongboardColors.PaleSky else LongboardColors.NightIndigo, fontFamily = CairnSans, fontSize = 16.sp),
        singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else KeyboardType.Uri, autoCorrect = false),
        cursorBrush = SolidColor(Cream),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, if (longboardDark()) LongboardColors.MauveHaze else LongboardColors.NightIndigo, RoundedCornerShape(12.dp))
            .background(if (longboardDark()) LongboardColors.Dusk else LongboardColors.Paper, RoundedCornerShape(12.dp))
            .padding(14.dp),
        decorationBox = { inner ->
            if (value.isEmpty()) Text(hint, color = if (longboardDark()) LongboardColors.Mint else LongboardColors.DeepRiver, fontFamily = CairnSans, fontSize = 16.sp)
            inner()
        },
    )
}

@Composable
fun AapsPickerScreen(
    choices: List<Pair<String, String>>,
    onPick: (String) -> Unit,
    onBack: () -> Unit,
) {
    ApplyCairnSystemBars(darkStatusBackdrop = true)
    Column(
        Modifier
            .fillMaxSize()
            .background(Night)
            .windowInsetsPadding(
                WindowInsets.statusBars
                    .union(WindowInsets.navigationBars)
                    .union(WindowInsets.displayCutout),
            )
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
    ) {
        Text("Choose AAPS", style = BrandStyle)
        Spacer(Modifier.height(8.dp))
        Text(
            "These are the apps with a home-screen icon. Longboard will open the one you pick, on its main screen only.",
            color = Mute,
            fontFamily = CairnSans,
            fontSize = 14.sp,
        )
        Spacer(Modifier.height(16.dp))
        if (choices.isEmpty()) {
            Text(
                "No other home-screen apps were visible.",
                color = Ink,
                fontFamily = CairnSans,
                fontSize = 15.sp,
            )
        }
        choices.forEach { (label, packageName) ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .background(Navy, RoundedCornerShape(12.dp))
                    .clickable { onPick(packageName) }
                    .padding(14.dp),
            ) {
                Text(label, color = Ink, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text(packageName, color = Mute, fontFamily = CairnSans, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        ActionButton("Back", enabled = true, onClick = onBack)
    }
}

@Composable
private fun SettingsCard(fill: androidx.compose.ui.graphics.Color, edge: androidx.compose.ui.graphics.Color, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.5.dp, edge, RoundedCornerShape(16.dp))
            .background(fill, RoundedCornerShape(16.dp))
            .padding(vertical = 8.dp),
    ) { content() }
}

@Composable
private fun CardHeading(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(
        text,
        color = color,
        fontFamily = CairnSans,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

@Composable
private fun SettingsRow(title: String, value: String, help: String, divider: Boolean = false, onClick: (() -> Unit)? = null) {
    if (divider) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .height(1.dp)
                .background(LongboardColors.MauveHaze.copy(alpha = 0.15f)),
        )
    }
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(title, color = boardInk(), fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(value, color = boardInk(), fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        Text(help, color = boardMuted(), fontFamily = CairnSans, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun HealthConnectEntry(
    view: io.insulinriver.cairn.test.health.ActivityContext?,
    open: Boolean,
    onOpen: () -> Unit,
    onRequest: () -> Unit,
    onRefresh: () -> Unit,
    onInstall: () -> Unit,
    onSource: () -> Unit,
) {
    val action = view?.action ?: "Checking"
    val hasData = view?.rows?.any { row ->
        row.startsWith("Steps today") || row.startsWith("Sleep,") || row.startsWith("Active calories today") ||
            row.startsWith("Last heart rate") || row.contains(", started ")
    } == true
    val showingData = action == "Refresh" && hasData
    val help = if (action == "Connect a source") {
        "No app is sending activity to Health Connect yet. Open Google Health and turn on Health Connect sync."
    } else {
        "Activity, sleep, steps, heart rate, read only"
    }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .height(1.dp)
            .background(LongboardColors.MauveHaze.copy(alpha = 0.15f)),
    )
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
        androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(
                "Health Connect",
                color = boardInk(),
                fontFamily = CairnSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                modifier = Modifier.weight(1f).clickable(onClick = onOpen),
            )
            if (showingData) {
                Text("On", color = boardInk(), fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
        if (!showingData) {
            Text(
                action,
                color = boardInk(),
                fontFamily = CairnSans,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                modifier = Modifier.padding(top = 8.dp).clickable {
                    when (action) {
                        "Allow Health Connect" -> onRequest()
                        "Install Health Connect" -> onInstall()
                        "Connect a source" -> onSource()
                        "Refresh" -> onRefresh()
                    }
                },
            )
        }
        Text(help, color = boardMuted(), fontFamily = CairnSans, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
    }
    if (open && view != null) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
            view.sources.forEach { source ->
                Text(source, color = boardInk(), fontFamily = CairnSans, fontSize = 14.sp, modifier = Modifier.padding(bottom = 4.dp))
            }
            io.insulinriver.cairn.test.health.ActivityContextCard(view, onRequest, showAction = false)
            if (showingData) {
                Text(
                    "Refresh",
                    color = boardInk(),
                    fontFamily = CairnSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(vertical = 8.dp).clickable(onClick = onRefresh),
                )
            }
        }
    }
}

@Composable
private fun MessagePlate(text: String, success: Boolean, modifier: Modifier = Modifier) {
    val dark = longboardDark()
    val fill = if (success) {
        if (dark) LongboardColors.DeepRiver else LongboardColors.Mint
    } else {
        if (dark) LongboardColors.Plum else LongboardColors.Blush
    }
    val ink = if (dark) LongboardColors.PaleSky else LongboardColors.NightIndigo
    Text(
        text,
        color = ink,
        fontFamily = CairnSans,
        fontSize = 14.sp,
        modifier = modifier.background(fill, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

@Composable
private fun SettingsHeader() {
    Box(Modifier.fillMaxWidth().height(112.dp)) {
        Box(Modifier.fillMaxSize().clipToBounds()) {
            LandscapeHeader(Modifier.fillMaxSize(), io.insulinriver.cairn.test.ui.theme.LandscapeKind.Thin)
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            0f to LongboardColors.NightIndigo.copy(alpha = 0.15f),
                            1f to LongboardColors.NightIndigo.copy(alpha = 0.74f),
                        ),
                    ),
            )
        }
        androidx.compose.foundation.layout.Row(
            Modifier.align(androidx.compose.ui.Alignment.BottomStart).padding(12.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Image(
                painterResource(R.drawable.lb_board_mark),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                modifier = Modifier.height(38.dp).width(15.5.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column {
                Text(stringResource(R.string.app_name), color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.background(LongboardColors.NightIndigo, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp))
                Text("Settings", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, modifier = Modifier.padding(top = 4.dp).background(LongboardColors.NightIndigo, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp))
            }
        }
    }
}

@Composable
private fun ActionButton(label: String, enabled: Boolean, destructive: Boolean = false, filled: Boolean = true, onClick: () -> Unit) {
    val kind = when {
        !enabled -> BoardButtonKind.Disabled
        destructive -> BoardButtonKind.Destructive
        filled -> BoardButtonKind.Primary
        else -> BoardButtonKind.Secondary
    }
    BoardButton(
        label,
        kind,
        fontSize = if (destructive) 19.sp else 16.sp,
        fontWeight = if (destructive) FontWeight.Bold else FontWeight.SemiBold,
        onClick = onClick,
    )
}
