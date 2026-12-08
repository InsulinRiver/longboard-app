package io.insulinriver.cairn.test.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.R
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import io.insulinriver.cairn.test.ui.theme.boardInk
import io.insulinriver.cairn.test.ui.theme.boardPaper
import io.insulinriver.cairn.test.ui.theme.longboardDark

/** Last Google sign-in diagnostic. Today never prints it. About & safety prints it only in Debug mode. */
object SignInDiagnostic {
    var technical: String? = null
    const val RETRY = "Google sign-in didn't finish. Tap Connect Gmail to try again."

    fun note(detail: String) {
        technical = detail
    }

    fun todayCopy(message: String?): String? {
        if (message.isNullOrBlank()) return message
        if (message.contains("SHA-1") || message.contains("Package ")) {
            technical = message
            return RETRY
        }
        return message
    }
}

/** Opt-in developer logs. Off until someone turns it on in About & safety. */
object DebugMode {
    private const val PREFS = "cairn"
    private const val KEY = "debugModeEnabled"

    fun enabled(context: android.content.Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .getBoolean(KEY, false)

    fun setEnabled(context: android.content.Context, on: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY, on)
            .apply()
    }
}

fun healthContextOn(context: io.insulinriver.cairn.test.health.ActivityContext?): Boolean {
    if (context == null) return false
    return context.action != "Allow Health Connect" && context.action != "Install Health Connect"
}

fun healthSettingsSubtitle(on: Boolean): String = if (on) "Activity context · On" else "Activity context · Off"

fun mailChecksSubtitle(automatic: Boolean, instant: Boolean): String {
    val cadence = if (automatic) "Every 15 min" else "Automatic checks off"
    val wake = if (instant) "Instant wake on" else "Instant wake off"
    return "$cadence · $wake"
}

private val pale16 = LongboardColors.PaleEdge16
private val pale25 = LongboardColors.PaleEdge25
private val pale40 = LongboardColors.PaleEdge40
private val mist75 = LongboardColors.Mist75

@Composable
fun SlimFacetRibbon() {
    Image(
        painterResource(R.drawable.facet_field_120),
        contentDescription = null,
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clipToBounds()
            .testTag("facet-field"),
        contentScale = ContentScale.Crop,
        alignment = Alignment.BottomCenter,
    )
}

@Composable
fun PrimaryPill(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(LongboardColors.PaleSky)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = LongboardColors.NightIndigo, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 22.sp)
    }
}

@Composable
fun TodayHeader() {
    val title = if (longboardDark()) LongboardColors.PaleSky else LongboardColors.NightIndigo
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            painterResource(R.drawable.lb_board_mark),
            contentDescription = "Longboard board logo",
            modifier = Modifier.height(42.dp),
            contentScale = ContentScale.Fit,
        )
        Spacer(Modifier.width(10.dp))
        Text("Today", color = title, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 30.sp)
    }
}

@Composable
fun GmailHero(onConnect: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .border(2.dp, LongboardColors.Attention, RoundedCornerShape(28.dp))
            .background(LongboardColors.Dusk, RoundedCornerShape(28.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Box(
                Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painterResource(R.drawable.ic_brand_gmail),
                    contentDescription = "Gmail",
                    modifier = Modifier.size(64.dp),
                    contentScale = ContentScale.Fit,
                )
            }
            Box(
                Modifier
                    .size(28.dp)
                    .background(LongboardColors.Dusk, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(22.dp).background(LongboardColors.Attention, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("!", color = LongboardColors.NightIndigo, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Gmail isn't connected", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 28.sp)
        Spacer(Modifier.height(14.dp))
        PrimaryPill("Connect Gmail", onConnect)
    }
}

@Composable
fun WatchingHero(onCheckMail: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, pale16, RoundedCornerShape(28.dp))
            .background(LongboardColors.Dusk, RoundedCornerShape(28.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(76.dp).background(LongboardColors.PaleSky, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("✓", color = LongboardColors.NightIndigo, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 28.sp)
        }
        Spacer(Modifier.height(12.dp))
        Text("Watching for receipts", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 26.sp)
        Text("No new meals right now", color = mist75, fontFamily = CairnSans, fontSize = 17.sp)
        Spacer(Modifier.height(14.dp))
        PrimaryPill("Check mail", onCheckMail)
    }
}

@Composable
fun FinishSetupCard(count: Int, onClick: () -> Unit) {
    val label = io.insulinriver.cairn.test.onboard.optionalSetupLabel(count) ?: return
    Row(
        Modifier
            .fillMaxWidth()
            .height(76.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(LongboardColors.Dusk)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PastelBadge(LongboardColors.WarmApricot, "✓")
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Finish setup", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 20.sp, maxLines = 1)
            Text(label, color = mist75, fontFamily = CairnSans, fontSize = 15.sp, maxLines = 1)
        }
        Text("›", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 22.sp)
    }
}

private data class SettingCard(val title: String, val subtitle: String, val page: String, val badge: @Composable () -> Unit)

@Composable
fun MaterialSettings(
    gmailOn: Boolean,
    needsReconnect: Boolean,
    onGmail: () -> Unit,
    onDisconnect: () -> Unit,
    onNightscout: () -> Unit,
    onOverview: () -> Unit,
    onExample: () -> Unit,
    onErase: () -> Unit,
    mailCheckOn: Boolean,
    onMailCheck: (Boolean) -> Unit,
    portal: String,
    onPortal: (String) -> Unit,
    isf: String,
    cr: String,
    basal: String,
    onIsf: (String) -> Unit,
    onCr: (String) -> Unit,
    onBasal: (String) -> Unit,
    onSaveBaseline: () -> Unit,
    page: String,
    onPage: (String) -> Unit,
    onBack: () -> Unit = { onPage("root") },
    activity: io.insulinriver.cairn.test.health.ActivityContext?,
    onRequestHealth: () -> Unit,
    onGlasses: () -> Unit,
    aapsDirect: String,
    onShowDebug: () -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val instant = io.insulinriver.cairn.test.mail.notificationAccessOn(context)
    when (page) {
        "gmail" -> SubScreen("Gmail", onBack) {
            var logTick by remember { mutableStateOf(0) }
            Text(if (gmailOn) "Connected · Food receipts" else "Not connected · Food receipts", color = subtitleInk(), fontFamily = CairnSans, fontSize = 15.sp)
            Spacer(Modifier.height(12.dp))
            PrimaryPill(io.insulinriver.cairn.test.gmail.gmailButtonLabel(needsReconnect, gmailOn), onGmail)
            Spacer(Modifier.height(8.dp))
            TextButton("Disconnect Gmail") {
                onDisconnect()
                logTick += 1
            }
            Spacer(Modifier.height(8.dp))
            Text("Longboard only reads receipts. It never sends mail.", color = subtitleInk(), fontFamily = CairnSans, fontSize = 15.sp)
            if (DebugMode.enabled(context)) {
                Spacer(Modifier.height(12.dp))
                GmailSignInLogCard(logTick)
            }
        }
        "aaps" -> SubScreen("AAPS & Nightscout", onBack) {
            Text("Nightscout · Read-only", color = subtitleInk(), fontFamily = CairnSans, fontSize = 15.sp)
            TextButton("Nightscout read token", onNightscout)
            TextButton("Nightscout overview", onOverview)
            Text("Modified AAPS on this phone stays read-only. Longboard sends no bolus.", color = subtitleInk(), fontFamily = CairnSans, fontSize = 15.sp)
            if (aapsDirect.isNotBlank()) Text(aapsDirect, color = subtitleInk(), fontFamily = CairnSans, fontSize = 15.sp, maxLines = 1)
            Text("Endo baseline", color = titleInk(), fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, modifier = Modifier.padding(top = 8.dp))
            Text(ENDO_BASELINE_LINE, color = subtitleInk(), fontFamily = CairnSans, fontSize = 16.sp)
            Text("ISF", color = titleInk(), fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            LightField(isf, onIsf)
            Text("Carb ratio", color = titleInk(), fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            LightField(cr, onCr)
            Text("Basal", color = titleInk(), fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            LightField(basal, onBasal)
            TextButton("Save baseline", onSaveBaseline)
            ClinicMailField(portal, onPortal)
        }
        "health" -> SubScreen("Health Connect", onBack) {
            Text(healthSettingsSubtitle(healthContextOn(activity)), color = titleInk(), fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
            Text("Activity only. Longboard does not read glucose here.", color = subtitleInk(), fontFamily = CairnSans, fontSize = 15.sp)
            if (activity != null) {
                Spacer(Modifier.height(8.dp))
                io.insulinriver.cairn.test.health.ActivityContextCard(activity, onRequestHealth)
            } else {
                Spacer(Modifier.height(8.dp))
                PrimaryPill("Allow Health Connect", onRequestHealth)
            }
        }
        "aaps-phone" -> SubScreen("AAPS on this phone", onBack) {
            Text(io.insulinriver.cairn.test.AapsPhoneCopy.SETUP, color = titleInk(), fontFamily = CairnSans, fontSize = 18.sp)
            Text(if (aapsDirect.isBlank()) "Listening" else aapsDirect, color = subtitleInk(), fontFamily = CairnSans, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
        }
        "profile" -> SubScreen("Profile", onBack) {
            Text("Dosing stays in AAPS. Longboard never sends a bolus.", color = titleInk(), fontFamily = CairnSans, fontSize = 18.sp)
            Text("Standard AAPS", color = subtitleInk(), fontFamily = CairnSans, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
        }
        "backup" -> SubScreen("Back up and export", onBack) {
            Text("Off for now. You can still export.", color = titleInk(), fontFamily = CairnSans, fontSize = 18.sp)
        }
        "glasses" -> SubScreen("Meta glasses", onBack) {
            Text("HUD display · Optional", color = subtitleInk(), fontFamily = CairnSans, fontSize = 15.sp)
            Spacer(Modifier.height(12.dp))
            PrimaryPill("Glasses view", onGlasses)
        }
        "mail" -> MailChecksPage(mailCheckOn, onMailCheck, instant, onPage, onBack)
        "maillog" -> SubScreen("Mail log", onBack) { MailLogBlock(onDark = longboardDark()) }
        "about" -> AboutSafetyPage(onBack = onBack, onErase = onErase, onPastReceipts = { onPage("past") })
        "past" -> io.insulinriver.cairn.test.ui.PastReceiptsPage(
            onBack = { onPage("about") },
            onInspected = {
                DebugReceiptHold.show(it)
                onShowDebug()
            },
            onReconnectGmail = onGmail,
        )
        else -> SettingsRoot(
            gmailOn = gmailOn,
            healthOn = healthContextOn(activity),
            automatic = mailCheckOn,
            instant = instant,
            aapsDirect = aapsDirect,
            onOpen = { page ->
                if (page == "orders") {
                    io.insulinriver.cairn.test.ordertime.OrderTimeEntry.open(context)
                } else {
                    onPage(page)
                }
            },
            onExample = onExample,
            notifyOn = mailCheckOn,
            onNotify = onMailCheck,
        )
    }
}

@Composable
private fun SettingsRoot(
    gmailOn: Boolean,
    healthOn: Boolean,
    automatic: Boolean,
    instant: Boolean,
    aapsDirect: String,
    onOpen: (String) -> Unit,
    onExample: () -> Unit,
    notifyOn: Boolean,
    onNotify: (Boolean) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val aapsSub = if (aapsDirect.startsWith("Connected")) "On this phone · xDrip+" else "Glucose, IOB and COB, read only"
    val phoneSub = if (aapsDirect.startsWith("Connected")) aapsDirect else io.insulinriver.cairn.test.AapsPhoneCopy.ROW
    val rows = listOf(
        SettingCard("Gmail", if (gmailOn) "Receipt mail, read only · Connected" else "Receipt mail, read only · Not connected", "gmail") { BrandBadge(R.drawable.ic_brand_gmail, "Gmail") },
        SettingCard("AAPS & Nightscout", aapsSub, "aaps") { BrandBadge(R.drawable.ic_service_generic, "xDrip+") },
        SettingCard("AAPS on this phone", phoneSub, "aaps-phone") { PastelBadge(LongboardColors.SkyMist, "↻") },
        SettingCard("Health Connect", healthSettingsSubtitle(healthOn), "health") { BrandBadge(R.drawable.ic_service_generic, "Health Connect") },
        SettingCard("Meta glasses", "HUD display · Optional", "glasses") { PastelBadge(LongboardColors.Lavender, "◉") },
        SettingCard("Profile", "Dosing stays in AAPS. Longboard never sends a bolus. · Standard AAPS", "profile") { PastelBadge(LongboardColors.Mist, "P") },
        SettingCard("Mail checks", mailChecksSubtitle(automatic, instant), "mail") { PastelBadge(LongboardColors.SoftRose, "!") },
        SettingCard("Back up and export", "Off for now. You can still export.", "backup") { PastelBadge(LongboardColors.SkyMist, "↓") },
        SettingCard("About & safety", "Research software", "about") { PastelBadge(LongboardColors.WarmApricot, "▣") },
        SettingCard("Food orders", "Read an order when you buy food", "orders") { PastelBadge(LongboardColors.WarmApricot, "M") },
        SettingCard("Example meals", "Test receipts & preview", "example") { PastelBadge(LongboardColors.SkyMist, "≡") },
    )
    val shown = rows.filter { query.isBlank() || it.title.contains(query, true) || it.subtitle.contains(query, true) }
    Column(
        Modifier
            .fillMaxSize()
            .background(boardPaper())
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        SearchSettings(query) { query = it }
        Spacer(Modifier.height(14.dp))
        val groups = listOf(
            "Connections" to shown.filter { it.page in setOf("gmail", "aaps", "aaps-phone", "health", "glasses") },
            "AAPS" to shown.filter { it.page == "profile" },
            "Notifications" to shown.filter { it.page == "mail" },
            "Backup & export" to shown.filter { it.page == "backup" },
            "About" to shown.filter { it.page == "about" },
            "More" to shown.filter { it.page in setOf("orders", "example") },
        )
        groups.forEach { (heading, group) ->
            if (group.isEmpty() && !(heading == "Notifications" && query.isBlank())) return@forEach
            Text(heading, color = titleInk(), fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.padding(bottom = 8.dp))
            if (heading == "Notifications" && query.isBlank()) {
                DecisionNotifyRow(notifyOn, onNotify)
                Spacer(Modifier.height(8.dp))
            }
            group.forEachIndexed { index, entry ->
                if (index > 0) Spacer(Modifier.height(2.dp))
                SettingsRow(entry, index, group.lastIndex) {
                    if (entry.page == "example") onExample() else onOpen(entry.page)
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun DecisionNotifyRow(on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(LongboardColors.Dusk)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Only when a decision is needed", color = LongboardColors.Mist, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            Text(
                "No status, \"all good,\" or glucose-rising alerts. Lows and highs stay with AAPS and the CGM app.",
                color = LongboardColors.Mist,
                fontFamily = CairnSans,
                fontSize = 16.sp,
            )
        }
        Switch(checked = on, onCheckedChange = onChange, colors = mailSwitchColors())
    }
}

@Composable
private fun SearchSettings(value: String, onChange: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(LongboardColors.SearchFill)
            .border(1.dp, pale40, RoundedCornerShape(26.dp))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("⌕", color = LongboardColors.Mist, fontSize = 18.sp)
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            textStyle = androidx.compose.ui.text.TextStyle(color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 16.sp),
            cursorBrush = SolidColor(LongboardColors.PaleSky),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("search-settings"),
            decorationBox = { inner ->
                if (value.isEmpty()) Text("Search Settings", color = mist75, fontFamily = CairnSans, fontSize = 16.sp)
                inner()
            },
        )
    }
}

@Composable
private fun SettingsRow(entry: SettingCard, index: Int, last: Int, onClick: () -> Unit) {
    val shape = RoundedCornerShape(
        topStart = if (index == 0) 24.dp else 4.dp,
        topEnd = if (index == 0) 24.dp else 4.dp,
        bottomStart = if (index == last) 24.dp else 4.dp,
        bottomEnd = if (index == last) 24.dp else 4.dp,
    )
    Row(
        Modifier
            .fillMaxWidth()
            .height(74.dp)
            .clip(shape)
            .background(LongboardColors.Dusk)
            .border(1.dp, pale16, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        entry.badge()
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.title, color = LongboardColors.Mist, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, maxLines = 1)
            Text(entry.subtitle, color = mist75, fontFamily = CairnSans, fontSize = 15.sp, maxLines = 1)
        }
        Text("›", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontSize = 22.sp)
    }
}

@Composable
private fun ClinicMailField(saved: String, onSave: (String) -> Unit) {
    var draft by remember(saved) { mutableStateOf(saved) }
    Text("Clinic mail sender", color = titleInk(), fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, modifier = Modifier.padding(top = 8.dp))
    LightField(draft) { draft = it }
    Text("Read-only. Longboard never sends mail.", color = subtitleInk(), fontFamily = CairnSans, fontSize = 16.sp)
    TextButton("Save clinic mail") { onSave(draft) }
}

@Composable
private fun MailChecksPage(
    automatic: Boolean,
    onAutomatic: (Boolean) -> Unit,
    instant: Boolean,
    onPage: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    SubScreen("Mail checks", onBack) {
        val stored = remember { io.insulinriver.cairn.test.mail.mailLog(context).read() }
        Text(
            mailStatusLine(stored, java.time.ZoneId.systemDefault(), java.time.Instant.now()),
            color = subtitleInk(),
            fontFamily = CairnSans,
            fontSize = 16.sp,
            modifier = Modifier.padding(bottom = 12.dp).testTag("mail-banner"),
        )
        Group {
            SwitchRow("Automatic checks", "On open and every 15 min", automatic, onAutomatic)
            Spacer(Modifier.height(2.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(74.dp)
                    .clip(RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp, topStart = 4.dp, topEnd = 4.dp))
                    .background(LongboardColors.Dusk)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Instant wake-up", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, maxLines = 1)
                    Text(
                        "Wake on Gmail notification",
                        color = mist75,
                        fontFamily = CairnSans,
                        fontSize = 15.sp,
                        maxLines = 1,
                        modifier = Modifier.testTag("mail-notify-status"),
                    )
                }
                Box(
                    Modifier
                        .height(48.dp)
                        .semantics {
                            role = Role.Button
                            contentDescription = if (instant) "Notification access settings" else "Turn on Notification access"
                        }
                        .clickable { io.insulinriver.cairn.test.mail.openNotificationListenerSettings(context) }
                        .testTag("mail-notify-settings"),
                    contentAlignment = Alignment.Center,
                ) {
                    Switch(
                        checked = instant,
                        onCheckedChange = { io.insulinriver.cairn.test.mail.openNotificationListenerSettings(context) },
                        colors = mailSwitchColors(),
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        SettingsRow(
            SettingCard("Mail log", "No checks yet", "maillog") { PastelBadge(LongboardColors.SkyMist, "≡") },
            0,
            0,
        ) { onPage("maillog") }
        Spacer(Modifier.height(12.dp))
        Text("Longboard only reads receipts. It never sends mail.", color = subtitleInk(), fontFamily = CairnSans, fontSize = 15.sp)
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    shape: RoundedCornerShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 4.dp, bottomEnd = 4.dp),
    switchTag: String? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(74.dp)
            .clip(shape)
            .background(LongboardColors.Dusk)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, maxLines = 1)
            Text(subtitle, color = mist75, fontFamily = CairnSans, fontSize = 15.sp, maxLines = 1)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = mailSwitchColors(),
            modifier = if (switchTag == null) Modifier else Modifier.testTag(switchTag),
        )
    }
}

@Composable
private fun mailSwitchColors() = SwitchDefaults.colors(
    checkedTrackColor = LongboardColors.PaleSky,
    checkedThumbColor = LongboardColors.NightIndigo,
    uncheckedTrackColor = LongboardColors.NightIndigo,
    uncheckedThumbColor = LongboardColors.Mist,
    uncheckedBorderColor = LongboardColors.Mist,
)

const val ABOUT_SAFETY_COPY =
    "Research software. Not FDA-cleared or approved. Longboard doesn't dose insulin. Check every number before you use it. Nothing here writes to Nightscout, AAPS, or Gmail."

private val deleteRed = Color(255f / 255f, 107f / 255f, 107f / 255f)

@Composable
fun AboutSafetyPage(onBack: () -> Unit, onErase: () -> Unit = {}, onPastReceipts: () -> Unit = {}) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val about = remember { aboutInfoFromBuild(context) }
    var debugOn by remember { mutableStateOf(DebugMode.enabled(context)) }
    var diagnosticsOpen by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxSize()
            .background(LongboardColors.NightIndigo)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onBack)
                    .semantics { contentDescription = "Back" }
                    .testTag("nav-back"),
                contentAlignment = Alignment.Center,
            ) {
                Text("‹", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 28.sp)
            }
            Text("About & safety", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 24.sp)
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .border(1.dp, LongboardColors.PaleEdge16, RoundedCornerShape(24.dp))
                .background(LongboardColors.Dusk)
                .padding(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            AboutGlyphBadge(LongboardColors.WarmApricot) { AboutShieldGlyph() }
            Spacer(Modifier.width(12.dp))
            Text(
                ABOUT_SAFETY_COPY,
                color = LongboardColors.PaleSky,
                fontFamily = CairnSans,
                fontSize = 15.sp,
                lineHeight = 21.sp,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(12.dp))
        SwitchRow(
            "Debug mode",
            "Show technical sign-in and app logs",
            debugOn,
            { next ->
                debugOn = next
                if (!next) diagnosticsOpen = false
                DebugMode.setEnabled(context, next)
            },
            shape = RoundedCornerShape(24.dp),
            switchTag = "debug-mode",
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "${about.versionName} · ${about.versionCode}",
            color = mist75,
            fontFamily = CairnSans,
            fontSize = 15.sp,
        )
        if (debugOn) {
            Spacer(Modifier.height(12.dp))
            AboutDiagnosticsCard(diagnosticsOpen) { diagnosticsOpen = !diagnosticsOpen }
            Spacer(Modifier.height(12.dp))
            GeminiKeyRow()
            Spacer(Modifier.height(12.dp))
            AboutToolsCard(
                onPastReceipts = onPastReceipts,
                onCopyLog = { copyPlainText(context, io.insulinriver.cairn.test.gmail.DiagLog.copyText()) },
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .height(74.dp)
                .clip(RoundedCornerShape(24.dp))
                .border(2.dp, deleteRed, RoundedCornerShape(24.dp))
                .background(LongboardColors.Dusk)
                .clickable(onClick = onErase)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AboutGlyphBadge(deleteRed.copy(alpha = 0.15f)) { AboutTrashGlyph() }
            Spacer(Modifier.width(12.dp))
            Text("Delete everything", color = deleteRed, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
        }
    }
}

@Composable
private fun AboutDiagnosticsCard(open: Boolean, onToggle: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .border(1.dp, LongboardColors.PaleEdge16, RoundedCornerShape(24.dp))
            .background(LongboardColors.Dusk),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(74.dp)
                .clickable(onClick = onToggle)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AboutGlyphBadge(LongboardColors.SkyMist) { AboutLogGlyph() }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Diagnostics", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
                Text("Sign-in details and logs", color = mist75, fontFamily = CairnSans, fontSize = 15.sp)
            }
            Text(
                "›",
                color = LongboardColors.PaleSky,
                fontFamily = CairnSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 28.sp,
                modifier = Modifier.rotate(if (open) 90f else 0f),
            )
        }
        if (open) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(LongboardColors.NightIndigo)
                    .padding(12.dp),
            ) {
                Text(
                    SignInDiagnostic.technical ?: "No sign-in error stored.",
                    color = LongboardColors.PaleSky,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    modifier = Modifier.testTag("sign-in-diagnostic"),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    io.insulinriver.cairn.test.shadow.ReceiptParseLog.text(),
                    color = LongboardColors.PaleSky,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    modifier = Modifier.testTag("parse-log"),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "AAPS receivers accept broadcasts from any app on this phone, because AAPS requires that. Longboard only reads them.",
                    color = LongboardColors.PaleSky,
                    fontFamily = CairnSans,
                    fontSize = 15.sp,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    io.insulinriver.cairn.test.gmail.DiagLog.recent(6),
                    color = LongboardColors.PaleSky,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    modifier = Modifier.testTag("diag-log"),
                )
            }
        }
    }
}

@Composable
private fun AboutToolsCard(onPastReceipts: () -> Unit, onCopyLog: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .border(1.dp, LongboardColors.PaleEdge16, RoundedCornerShape(24.dp))
            .background(LongboardColors.Dusk)
            .padding(vertical = 8.dp),
    ) {
        Text(
            "Tools",
            color = LongboardColors.PaleSky,
            fontFamily = CairnSans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 20.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        AboutToolRow("Test past receipts", LongboardColors.Lavender, onPastReceipts) { AboutReceiptGlyph() }
        AboutToolRow("Copy debug & crash log", LongboardColors.SoftRose, onCopyLog) { AboutClipboardGlyph() }
    }
}

@Composable
private fun AboutToolRow(label: String, badge: Color, onClick: () -> Unit, glyph: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(74.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AboutGlyphBadge(badge, glyph)
        Spacer(Modifier.width(12.dp))
        Text(label, color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
    }
}

@Composable
private fun AboutGlyphBadge(fill: Color, glyph: @Composable () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).background(fill), contentAlignment = Alignment.Center) {
        glyph()
    }
}

@Composable
private fun AboutShieldGlyph() {
    Canvas(Modifier.size(22.dp)) {
        val s = size.minDimension / 22f
        val path = Path().apply {
            moveTo(11f * s, 2.5f * s)
            lineTo(19f * s, 6f * s)
            lineTo(19f * s, 11f * s)
            quadraticTo(19f * s, 17f * s, 11f * s, 20f * s)
            quadraticTo(3f * s, 17f * s, 3f * s, 11f * s)
            lineTo(3f * s, 6f * s)
            close()
        }
        drawPath(path, LongboardColors.NightIndigo)
    }
}

@Composable
private fun AboutLogGlyph() {
    Canvas(Modifier.size(22.dp)) {
        val ink = LongboardColors.NightIndigo
        val stroke = Stroke(width = 1.8.dp.toPx())
        drawRoundRect(ink, topLeft = Offset(4.dp.toPx(), 3.dp.toPx()), size = androidx.compose.ui.geometry.Size(14.dp.toPx(), 16.dp.toPx()), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()), style = stroke)
        drawLine(ink, Offset(7.dp.toPx(), 8.dp.toPx()), Offset(15.dp.toPx(), 8.dp.toPx()), stroke.width)
        drawLine(ink, Offset(7.dp.toPx(), 12.dp.toPx()), Offset(15.dp.toPx(), 12.dp.toPx()), stroke.width)
    }
}

@Composable
private fun AboutReceiptGlyph() {
    Canvas(Modifier.size(22.dp)) {
        val ink = LongboardColors.NightIndigo
        val stroke = Stroke(width = 1.8.dp.toPx())
        drawRoundRect(ink, topLeft = Offset(5.dp.toPx(), 2.dp.toPx()), size = androidx.compose.ui.geometry.Size(12.dp.toPx(), 18.dp.toPx()), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()), style = stroke)
        drawLine(ink, Offset(8.dp.toPx(), 7.dp.toPx()), Offset(14.dp.toPx(), 7.dp.toPx()), stroke.width)
        drawLine(ink, Offset(8.dp.toPx(), 11.dp.toPx()), Offset(14.dp.toPx(), 11.dp.toPx()), stroke.width)
        drawLine(ink, Offset(8.dp.toPx(), 15.dp.toPx()), Offset(12.dp.toPx(), 15.dp.toPx()), stroke.width)
    }
}

@Composable
private fun AboutClipboardGlyph() {
    Canvas(Modifier.size(22.dp)) {
        val ink = LongboardColors.NightIndigo
        val stroke = Stroke(width = 1.8.dp.toPx())
        drawRoundRect(ink, topLeft = Offset(4.dp.toPx(), 5.dp.toPx()), size = androidx.compose.ui.geometry.Size(14.dp.toPx(), 15.dp.toPx()), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()), style = stroke)
        drawRoundRect(ink, topLeft = Offset(8.dp.toPx(), 2.dp.toPx()), size = androidx.compose.ui.geometry.Size(6.dp.toPx(), 4.dp.toPx()), cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.dp.toPx()), style = stroke)
    }
}

@Composable
private fun AboutTrashGlyph() {
    Canvas(Modifier.size(22.dp)) {
        val ink = deleteRed
        val stroke = Stroke(width = 1.8.dp.toPx())
        drawLine(ink, Offset(4.dp.toPx(), 6.dp.toPx()), Offset(18.dp.toPx(), 6.dp.toPx()), stroke.width)
        drawLine(ink, Offset(9.dp.toPx(), 6.dp.toPx()), Offset(9.dp.toPx(), 3.5.dp.toPx()), stroke.width)
        drawLine(ink, Offset(9.dp.toPx(), 3.5.dp.toPx()), Offset(13.dp.toPx(), 3.5.dp.toPx()), stroke.width)
        drawLine(ink, Offset(13.dp.toPx(), 3.5.dp.toPx()), Offset(13.dp.toPx(), 6.dp.toPx()), stroke.width)
        drawRoundRect(ink, topLeft = Offset(6.dp.toPx(), 8.dp.toPx()), size = androidx.compose.ui.geometry.Size(10.dp.toPx(), 11.dp.toPx()), cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.dp.toPx()), style = stroke)
    }
}

@Composable
private fun GmailSignInLogCard(logTick: Int) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val revision = io.insulinriver.cairn.test.gmail.GmailSignInTrace.revision
    val trace = remember(logTick, revision) { io.insulinriver.cairn.test.gmail.GmailSignInTrace.read(context) }
    var copied by remember { mutableStateOf(false) }
    if (trace.isNullOrBlank()) {
        Text("No sign-in log yet.", color = subtitleInk(), fontFamily = CairnSans, fontSize = 15.sp)
        return
    }
    Column(
        Modifier
            .fillMaxWidth()
            .background(LongboardColors.NightIndigo, RoundedCornerShape(16.dp))
            .padding(14.dp),
    ) {
        Text("Last sign-in log", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        Spacer(Modifier.height(8.dp))
        Column(Modifier.fillMaxWidth().height(220.dp).verticalScroll(rememberScrollState())) {
            Text(
                trace,
                color = LongboardColors.PaleSky,
                fontFamily = FontFamily.Monospace,
                fontSize = 14.sp,
                modifier = Modifier.testTag("sign-in-log"),
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(LongboardColors.PaleSky)
                .clickable {
                    copyPlainText(context, trace)
                    copied = true
                }
                .testTag("copy-sign-in-log"),
            contentAlignment = Alignment.Center,
        ) {
            Text("Copy sign-in log", color = LongboardColors.NightIndigo, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        if (copied) {
            Text("Copied", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun SubScreen(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    val sky = if (longboardDark()) LongboardColors.PaleSky else LongboardColors.NightIndigo
    Column(
        Modifier
            .fillMaxSize()
            .background(boardPaper())
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onBack)
                    .semantics { contentDescription = "Back" }
                    .testTag("nav-back"),
                contentAlignment = Alignment.Center,
            ) {
                Text("‹", color = sky, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 28.sp)
            }
            Text(title, color = sky, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 24.sp)
        }
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun Group(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Top) { content() }
}

@Composable
private fun titleInk(): Color = if (longboardDark()) LongboardColors.PaleSky else LongboardColors.NightIndigo

@Composable
private fun subtitleInk(): Color = if (longboardDark()) mist75 else LongboardColors.NightIndigo

@Composable
private fun BrandBadge(drawable: Int, name: String) {
    Box(Modifier.size(44.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
        Image(painterResource(drawable), contentDescription = name, modifier = Modifier.size(28.dp), contentScale = ContentScale.Fit)
    }
}

@Composable
private fun PastelBadge(fill: Color, glyph: String) {
    Box(Modifier.size(44.dp).clip(CircleShape).background(fill), contentAlignment = Alignment.Center) {
        Text(glyph, color = LongboardColors.NightIndigo, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 18.sp)
    }
}
