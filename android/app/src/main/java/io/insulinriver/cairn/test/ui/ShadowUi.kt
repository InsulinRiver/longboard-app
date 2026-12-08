package io.insulinriver.cairn.test.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import io.insulinriver.cairn.test.shadow.cardSubtitle
import io.insulinriver.cairn.test.shadow.cardTitle
import io.insulinriver.cairn.test.shadow.COPY_GRAMS_ENABLED
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.ui.theme.ExampleDataLabel
import io.insulinriver.cairn.test.model.Presented
import io.insulinriver.cairn.test.ui.theme.boardAccent
import io.insulinriver.cairn.test.ui.theme.boardInk
import io.insulinriver.cairn.test.ui.theme.boardMuted
import io.insulinriver.cairn.test.ui.theme.boardPaper
import io.insulinriver.cairn.test.shadow.SHADOW_LABEL
import io.insulinriver.cairn.test.shadow.UsualRow
import io.insulinriver.cairn.test.shadow.WeeklyPicture
import io.insulinriver.cairn.test.shadow.copyButtonLabel
import io.insulinriver.cairn.test.shadow.formatPercent
import io.insulinriver.cairn.test.gmail.gmailButtonLabel
import io.insulinriver.cairn.test.shadow.lineText
import io.insulinriver.cairn.test.shadow.senderDisplay

@Composable
fun ShadowScaffold(
    tab: String,
    onTab: (String) -> Unit,
    showDebug: Boolean = false,
    showAaps: Boolean = true,
    showDock: Boolean = true,
    applyInsets: Boolean = true,
    content: @Composable () -> Unit,
) {
    val loop = tab == "Loop"
    val dark = io.insulinriver.cairn.test.ui.theme.longboardDark()
    // Dark pages paint Night Indigo through the status bar. The light Loop tab keeps a Night strip.
    // The dock is Dusk in dark theme, so nav icons follow the dock, not a forced cream bar.
    ApplyCairnSystemBars(darkStatusBackdrop = dark || loop, darkNavBackdrop = dark)
    val backdrop = if (loop && !dark) Night else io.insulinriver.cairn.test.ui.theme.boardPaper()
    Column(
        Modifier
            .fillMaxSize()
            .background(backdrop)
            .then(
                if (applyInsets) {
                    Modifier.windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.navigationBars).union(WindowInsets.displayCutout))
                } else {
                    Modifier
                },
            ),
    ) {
        Box(Modifier.weight(1f)) { content() }
        if (!showDock) return@Column
        val nav = if (dark) io.insulinriver.cairn.test.ui.theme.LongboardColors.NavSurface else io.insulinriver.cairn.test.ui.theme.LongboardColors.Paper
        Column(Modifier.fillMaxWidth().background(nav)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(io.insulinriver.cairn.test.ui.theme.LongboardColors.PaleEdge25))
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                val tabs = listOf("Today" to "Today", "Why" to "Why") +
                    (if (showAaps) listOf("Loop" to "AAPS") else emptyList()) +
                    listOf("Settings" to "Settings") +
                    if (showDebug) listOf("Debug" to "Debug") else emptyList()
                tabs.forEach { (id, label) ->
                    val selected = tab == id
                    val ink = if (selected) {
                        if (dark) io.insulinriver.cairn.test.ui.theme.LongboardColors.PaleSky else io.insulinriver.cairn.test.ui.theme.LongboardColors.NightIndigo
                    } else {
                        io.insulinriver.cairn.test.ui.theme.navRestInk(dark)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onTab(id) }.padding(horizontal = 4.dp, vertical = 4.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            if (selected) {
                                Box(
                                    Modifier
                                        .height(32.dp)
                                        .width(64.dp)
                                        .background(io.insulinriver.cairn.test.ui.theme.navIndicator(dark), RoundedCornerShape(16.dp))
                                        .testTag("nav-indicator"),
                                )
                            }
                            io.insulinriver.cairn.test.ui.theme.DockIcon(if (id == "Loop") "Loop" else label, ink, selected)
                        }
                        Text(
                            label,
                            color = ink,
                            fontFamily = CairnSans,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            fontSize = 14.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PromiseScreen(onAccept: () -> Unit) {
    LightPage(useSafeArea = true) {
        Text(androidx.compose.ui.res.stringResource(io.insulinriver.cairn.test.R.string.app_name), style = BrandStyle.copy(color = boardInk()))
        Spacer(Modifier.height(12.dp))
        Text("Nothing reaches your loop without you.", color = boardInk(), fontFamily = CairnSerif, fontSize = 28.sp)
        Spacer(Modifier.height(12.dp))
        Text(
            "Research software. Not FDA-cleared or approved. Longboard doesn't dose insulin. Check every number before you use it. AAPS stays the dosing app. Longboard sends no bolus and writes no carbs.",
            color = boardInk(),
            fontFamily = CairnSans,
            fontSize = 15.sp,
        )
        Spacer(Modifier.height(18.dp))
        PlumButton("I understand", onAccept)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    rows: List<DecisionRow>,
    message: String?,
    onOpen: (String) -> Unit,
    onDismiss: (String) -> Unit,
    onClearAll: () -> Unit,
    onCheckMail: () -> Unit,
    showReconnect: Boolean = false,
    onReconnect: () -> Unit = {},
    onGlasses: (() -> Unit)? = null,
    activityContext: io.insulinriver.cairn.test.health.ActivityContext? = null,
    onRequestHealth: () -> Unit = {},
    example: Boolean = false,
    gmailConnected: Boolean = true,
    finishSetupCount: Int = 0,
    onConnectGmailToday: () -> Unit = {},
    onFinishSetup: () -> Unit = {},
    logoRefresh: Int = 0,
    onSavedMeals: () -> Unit = {},
    onWeekly: () -> Unit,
) {
    val pending = rows.any { decisionPending(it) }
    val dark = io.insulinriver.cairn.test.ui.theme.longboardDark()
    val ink = io.insulinriver.cairn.test.ui.theme.v2Body(dark)
    val shownMessage = SignInDiagnostic.todayCopy(message)
    onGlasses?.let { }
    onRequestHealth.let { }
    activityContext?.let { }
    onWeekly.let { }
    Column(Modifier.fillMaxSize().background(boardPaper())) {
    LazyColumn(
        Modifier
            .weight(1f)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        item {
            TodayHeader()
            Spacer(Modifier.height(16.dp))
            if (example) {
                ExampleDataLabel()
                Spacer(Modifier.height(8.dp))
            }
            if (showReconnect) {
                Text(
                    "Longboard is not checking your mail until you reconnect Gmail.",
                    color = if (dark) io.insulinriver.cairn.test.ui.theme.LongboardColors.PaleSky else ink,
                    fontFamily = CairnSans,
                    fontSize = 15.sp,
                    maxLines = 2,
                )
                Spacer(Modifier.height(8.dp))
                TextButton("Reconnect Gmail", onReconnect)
            } else if (shownMessage == SignInDiagnostic.RETRY) {
                Text(shownMessage, color = if (dark) io.insulinriver.cairn.test.ui.theme.LongboardColors.PaleSky else ink, fontFamily = CairnSans, fontSize = 15.sp, maxLines = 2)
                Spacer(Modifier.height(8.dp))
            }
            if (io.insulinriver.cairn.test.onboard.showGmailHero(gmailConnected)) {
                GmailHero(onConnectGmailToday)
            } else if (rows.isEmpty()) {
                WatchingHero(onCheckMail)
            } else {
                TextButton("Check mail", onCheckMail)
            }
            if (finishSetupCount > 0) {
                Spacer(Modifier.height(18.dp))
                FinishSetupCard(finishSetupCount, onFinishSetup)
            }
            if (rows.isNotEmpty()) TextButton("Clear all", onClearAll)
            Spacer(Modifier.height(8.dp))
            SavedMealsButton(onClick = onSavedMeals)
        }
        items(rows, key = { it.id }) { row ->
            val dismissState = rememberSwipeToDismissBoxState(
                confirmValueChange = { value ->
                    if (value == SwipeToDismissBoxValue.StartToEnd || value == SwipeToDismissBoxValue.EndToStart) {
                        onDismiss(row.id)
                        true
                    } else false
                },
            )
            SwipeToDismissBox(
                state = dismissState,
                backgroundContent = {},
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("receipt-${row.id}"),
            ) {
                val open = decisionPending(row)
                val edge = if (open) io.insulinriver.cairn.test.ui.theme.v2OpenEdge(dark) else io.insulinriver.cairn.test.ui.theme.v2CardEdge(dark)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .border(if (open) 3.dp else 1.5.dp, edge, RoundedCornerShape(16.dp))
                        .background(io.insulinriver.cairn.test.ui.theme.v2Card(dark), RoundedCornerShape(16.dp))
                        .clickable { onOpen(row.id) }
                        .padding(14.dp)
                        .semantics { contentDescription = "receipt-card" },
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ReceiptMark(row, logoRefresh)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            val place = markName(row)
                            if (place.isNotBlank()) {
                                Text(place, color = ink, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            }
                            Text(presentCopy(cardTitle(row)), color = ink, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            Text(presentCopy(cardSubtitle(row)), color = io.insulinriver.cairn.test.ui.theme.v2Meta(dark), fontFamily = CairnSans, fontSize = 12.sp)
                        }
                    }
                    TextButton("Dismiss") { onDismiss(row.id) }
                }
            }
        }
        item {
            Spacer(Modifier.height(12.dp))
            ReceiptPanel()
        }
    }
    if (!pending) SlimFacetRibbon()
    }
}

@Suppress("UNUSED_PARAMETER", "UNUSED_VARIABLE")
@Composable
fun MealScreen(
    row: DecisionRow,
    lines: List<io.insulinriver.cairn.test.shadow.FoodLine>,
    choices: List<Pair<String, String>>,
    onChoice: (String) -> Unit,
    onOpenAaps: () -> Unit,
    onSaveUsual: (String) -> Unit,
    onBack: () -> Unit,
    message: String? = null,
    showTestPill: Boolean = false,
    logoRefresh: Int = 0,
    onSaveThisMeal: ((String, Int?, String) -> Unit)? = null,
) {
    // choices, onOpenAaps, and message stay on the signature so existing
    // callers compile. Yes logs through onChoice, then launches AAPS from
    // PictorialMeal. The carb sentence stays off this screen.
    io.insulinriver.cairn.test.shadow.mealScreenResult(row, message)
    val save: (String, Int?, String) -> Unit = onSaveThisMeal ?: { name, _, _ -> onSaveUsual(name) }
    PictorialMeal(row, lines, onChoice, onBack, showTestPill, logoRefresh, save)
}

@Composable
fun UsualScreen(
    rows: List<UsualRow>,
    logoRefresh: Int = 0,
    onSaveNew: () -> Unit = {},
    onOpen: (UsualRow) -> Unit = {},
    note: String? = null,
    onRemove: (String) -> Unit,
) {
    val dark = io.insulinriver.cairn.test.ui.theme.longboardDark()
    val ink = io.insulinriver.cairn.test.ui.theme.v2Body(dark)
    val intro = io.insulinriver.cairn.test.ui.theme.v2Intro(dark)
    Box(Modifier.fillMaxSize().background(boardPaper())) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
            Pintail()
            Spacer(Modifier.height(10.dp))
            Text("Saved meals", color = ink, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp)
            Text("Longboard never saves a meal on its own.", color = intro, fontFamily = CairnSans, fontSize = 18.sp, lineHeight = 24.sp, modifier = Modifier.padding(top = 8.dp))
            if (!note.isNullOrBlank()) {
                Text(note, color = ink, fontFamily = CairnSans, fontSize = 18.sp, lineHeight = 24.sp, modifier = Modifier.padding(top = 8.dp))
            }
            Spacer(Modifier.height(12.dp))
            SavedMealsButton("Save a meal", onSaveNew)
            if (rows.isEmpty()) Text("None saved.", color = intro, fontFamily = CairnSans, fontSize = 20.sp, lineHeight = 30.sp, modifier = Modifier.padding(top = 12.dp))
            rows.forEach { row ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .border(1.5.dp, io.insulinriver.cairn.test.ui.theme.v2CardEdge(dark), RoundedCornerShape(16.dp))
                        .background(io.insulinriver.cairn.test.ui.theme.v2Card(dark), RoundedCornerShape(16.dp))
                        .clickable { onOpen(row) }
                        .padding(20.dp)
                        .semantics { contentDescription = "saved-meal-${row.id}" },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ChainMark(row.chain, row.id, logoRefresh)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(row.name, color = ink, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp)
                            val whenText = row.mealTime?.let { io.insulinriver.cairn.test.store.formatSavedWhen(it) }
                            if (whenText != null) Text(whenText, color = ink, fontFamily = CairnSans, fontSize = 18.sp, lineHeight = 24.sp)
                            if (row.carbGrams != null) Text("${row.carbGrams} g", color = ink, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp)
                        }
                    }
                    Box(
                        Modifier
                            .heightIn(min = 48.dp)
                            .clickable { onRemove(row.id) }
                            .padding(vertical = 8.dp)
                            .semantics { contentDescription = "Remove ${row.name}" },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text("Remove", color = io.insulinriver.cairn.test.ui.theme.v2Action(dark), fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                    }
                }
            }
        }
        FacetField(false, Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.4f))
    }
}

@Composable
fun WhyScreen(rows: List<DecisionRow>, mailCode: String = "", logoRefresh: Int = 0) {
    val dark = io.insulinriver.cairn.test.ui.theme.longboardDark()
    val ink = io.insulinriver.cairn.test.ui.theme.v2Body(dark)
    val intro = io.insulinriver.cairn.test.ui.theme.v2Intro(dark)
    val pending = rows.any { decisionPending(it) }
    Box(Modifier.fillMaxSize().background(boardPaper())) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
            Pintail()
            Spacer(Modifier.height(10.dp))
            Text("What Longboard did, and why", color = ink, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp)
            if (mailCode.isNotBlank()) {
                Text("Mail check code", color = io.insulinriver.cairn.test.ui.theme.v2Meta(dark), fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 26.sp, modifier = Modifier.padding(top = 8.dp))
                Text(mailCode, color = intro, fontFamily = CairnSans, fontSize = 20.sp, lineHeight = 30.sp)
            }
            whyDisplayGroups(rows).forEach { group ->
                key(group.rows.first().id) { WhyDecisionCard(group, ink, logoRefresh) }
            }
        }
        if (!pending) {
            FacetField(false, Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.4f))
        }
    }
}

@Composable
private fun WhyDecisionCard(group: WhyDisplayGroup, ink: androidx.compose.ui.graphics.Color, logoRefresh: Int) {
    val dark = io.insulinriver.cairn.test.ui.theme.longboardDark()
    val row = group.rows.first()
    val open = group.rows.any { decisionPending(it) }
    val edge = if (open) io.insulinriver.cairn.test.ui.theme.v2OpenEdge(dark) else io.insulinriver.cairn.test.ui.theme.v2CardEdge(dark)
    var expanded by remember { mutableStateOf(false) }
    BackHandler(enabled = expanded) { expanded = false }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .border(if (open) 3.dp else 1.5.dp, edge, RoundedCornerShape(16.dp))
            .background(io.insulinriver.cairn.test.ui.theme.v2Card(dark), RoundedCornerShape(16.dp))
            .padding(20.dp),
    ) {
        if (group.rows.size > 1) {
            Text(
                "${group.rows.size} receipts",
                color = io.insulinriver.cairn.test.ui.theme.v2Action(dark),
                fontFamily = CairnSans,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                lineHeight = 28.sp,
            )
        }
        val shownRows = if (group.rows.size == 1 || expanded) group.rows else listOf(group.rows.first())
        shownRows.forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                ReceiptMark(item, logoRefresh)
                Spacer(Modifier.width(8.dp))
                Text(
                    whyVendorLines(listOf(item)).firstOrNull().orEmpty(),
                    color = io.insulinriver.cairn.test.ui.theme.v2Meta(dark),
                    fontFamily = CairnSans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp,
                    lineHeight = 26.sp,
                )
            }
        }
        if (group.rows.size > 1) {
            val label = if (expanded) "Hide the other receipts" else "Show the ${group.rows.size} receipts"
            TextButton(label) { expanded = !expanded }
        }
        ActionTitle(v2ActionTitle(row))
        Text(presentCopy(io.insulinriver.cairn.test.shadow.shownReason(row)), color = ink, fontFamily = CairnSans, fontSize = 20.sp, lineHeight = 30.sp)
        ConfidenceSlot()
        CouldntCountBlock(emptyList(), row.uncounted)
        val answer = when {
            !row.answer.isNullOrBlank() -> "You answered ${row.answer}"
            row.handoff == "expired" -> "No answer, expired"
            row.shownAs.equals("ASK", true) -> "Not answered yet"
            else -> "No question asked"
        }
        Text(answer, color = io.insulinriver.cairn.test.ui.theme.v2Meta(dark), fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 30.sp)
    }
}

@Composable
fun WeeklyScreen(picture: WeeklyPicture, portal: String?, onOpenAaps: () -> Unit, onDocs: () -> Unit, onBack: () -> Unit, message: String? = null) {
    LightPage {
        TextButton("Back", onBack)
        Text(if (picture.endoPrompt) "Time to see your endo" else "Weekly settings", style = BrandStyle.copy(color = boardInk()))
        Text(picture.note, color = boardInk(), fontFamily = CairnSans, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp))
        picture.rows.forEach { row ->
            val pct = formatPercent(row.percent)
            val cap = if (row.percent == null) "" else if (row.atCap) " · at the 20% cap" else " · inside the 20% cap"
            Text("${row.kind} ${row.time}: baseline ${row.baseline} · Nightscout ${row.current ?: "missing"} · $pct$cap", color = boardInk(), fontFamily = CairnSans, fontSize = 14.sp, modifier = Modifier.padding(vertical = 4.dp))
        }
        if (picture.endoPrompt && portal != null) {
            Text(portal, color = boardInk(), fontFamily = CairnSans, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(12.dp))
        if (message != null) Text(message, color = boardAccent(), fontFamily = CairnSans, fontSize = 14.sp)
        PlumButton(if (picture.endoPrompt) "OK" else "Review in AAPS", onOpenAaps)
        TextButton("AAPS Autotune documentation", onDocs)
    }
}

@Composable
fun PrivacyScreen(
    gmailOn: Boolean,
    needsReconnect: Boolean = false,
    onGmail: () -> Unit,
    onDisconnect: () -> Unit,
    onNightscout: () -> Unit,
    onOverview: () -> Unit,
    onExample: () -> Unit,
    onErase: () -> Unit,
    portal: String,
    onPortal: (String) -> Unit,
    isf: String,
    cr: String,
    basal: String,
    onIsf: (String) -> Unit,
    onCr: (String) -> Unit,
    onBasal: (String) -> Unit,
    onSaveBaseline: () -> Unit,
    mailCheckOn: Boolean = true,
    onMailCheck: (Boolean) -> Unit = {},
    page: String = "root",
    onPage: (String) -> Unit = {},
    onBack: () -> Unit = { onPage("root") },
    activityContext: io.insulinriver.cairn.test.health.ActivityContext? = null,
    onRequestHealth: () -> Unit = {},
    onGlasses: () -> Unit = {},
    aapsDirect: String = "",
    onShowDebug: () -> Unit = {},
) {
    MaterialSettings(
        gmailOn = gmailOn,
        needsReconnect = needsReconnect,
        onGmail = onGmail,
        onDisconnect = onDisconnect,
        onNightscout = onNightscout,
        onOverview = onOverview,
        onExample = onExample,
        onErase = onErase,
        mailCheckOn = mailCheckOn,
        onMailCheck = onMailCheck,
        portal = portal,
        onPortal = onPortal,
        isf = isf,
        cr = cr,
        basal = basal,
        onIsf = onIsf,
        onCr = onCr,
        onBasal = onBasal,
        onSaveBaseline = onSaveBaseline,
        page = page,
        onPage = onPage,
        onBack = onBack,
        activity = activityContext,
        onRequestHealth = onRequestHealth,
        onGlasses = onGlasses,
        aapsDirect = aapsDirect,
        onShowDebug = onShowDebug,
    )
}

/** Receipt parsing stays off the main thread. The meal screen waits for this result. */
@Composable
internal fun lookedUpMeal(row: DecisionRow): io.insulinriver.cairn.test.shadow.Assessed? {
    val context = LocalContext.current
    val book = remember(context) { io.insulinriver.cairn.test.store.ShadowBook(context) }
    val looked by produceState<io.insulinriver.cairn.test.shadow.Assessed?>(initialValue = null, row.id) {
        value = lookupMeal(book, row)
    }
    return looked
}

/** Receipt parsing stays off the main thread. The meal screen waits for this result. */
internal suspend fun lookupMeal(
    book: io.insulinriver.cairn.test.store.ShadowBook,
    row: io.insulinriver.cairn.test.shadow.DecisionRow,
): io.insulinriver.cairn.test.shadow.Assessed? = withContext(Dispatchers.IO) {
    io.insulinriver.cairn.test.store.ShadowBook.receiptOf(row)?.let { book.look(it) }
}

@Composable
fun ShadowHost(
    model: io.insulinriver.cairn.test.ShadowModel,
    presented: Presented,
    gmailOn: Boolean,
    onConnectGmail: () -> Unit,
    onOpenAaps: () -> Unit,
    onNightscout: () -> Unit,
    onExample: () -> Unit,
    onDocs: () -> Unit,
    onAskNotifications: () -> Unit,
    onHome: () -> Unit = {},
    activityContext: io.insulinriver.cairn.test.health.ActivityContext? = null,
    onRequestHealth: () -> Unit = {},
    finishSetupCount: Int = 0,
    onFinishSetup: () -> Unit = {},
    onPreview: () -> Unit = {},
    overview: io.insulinriver.cairn.test.OverviewModel? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var step by rememberSaveable { mutableStateOf(if (model.setup.promise) "rest" else "promise") }
    var setupNightscout by rememberSaveable { mutableStateOf(false) }
    val setupStep = when {
        !model.setup.ready() && step == "rest" -> "rest"
        !model.setup.ready() && step == "promise" && !model.setup.promise -> "promise"
        else -> null
    }
    val legacyBack = backDestination(false, false, false, false, null, false, "shadow", false, model.tab, model.selected, false, setupStep)
    BackHandler(enabled = legacyBack == "promise" && !setupNightscout) { step = "promise" }
    if (!model.setup.ready() && setupNightscout) {
        BackHandler { setupNightscout = false }
        NightscoutPage(
            shadow = model,
            overview = overview,
            choiceTick = 0,
            busy = false,
            message = null,
            onBusy = {},
            onMessage = {},
            onClose = { setupNightscout = false },
            onTestEmail = {},
            onChooseAaps = {},
            onStandard = {},
        )
        return
    }
    if (!model.setup.ready() || SafetyFlags.restorePending(context)) {
        onNightscout.let { }
        overview.let { }
        setupNightscout.let { }
        step.let { }
        SetupFlow(
            setup = model.setup,
            gmailOn = gmailOn,
            nightscoutOn = io.insulinriver.cairn.test.store.CredentialStore(context).hasCredentials(),
            notificationsOn = model.setup.notifications == "on",
            restorePending = SafetyFlags.restorePending(context),
            onSave = { model.saveSetup(context, it) },
            onConnectGmail = onConnectGmail,
            onSaveNightscout = { url, token ->
                val saver = overview
                if (saver == null || token.isBlank()) {
                    model.saveSetup(context, model.setup.copy(nightscout = if (url.isBlank()) "unset" else "skipped"))
                } else {
                    saver.save(context, url, token) { decision ->
                        model.message = decision.message
                        if (!decision.ok) model.message = io.insulinriver.cairn.test.onboard.CONNECT_ERROR
                    }
                }
            },
            nightscoutError = model.message?.takeIf { it == io.insulinriver.cairn.test.onboard.CONNECT_ERROR },
            onAskNotifications = onAskNotifications,
        )
        return
    }
    onHome.let { }
    PhoneApp(
        model = model,
        presented = presented,
        gmailOn = gmailOn,
        onConnectGmail = onConnectGmail,
        onOpenAaps = onOpenAaps,
        onExample = onExample,
        onDocs = onDocs,
        onAskNotifications = onAskNotifications,
        activityContext = activityContext,
        onRequestHealth = onRequestHealth,
        finishSetupCount = finishSetupCount,
        onFinishSetup = onFinishSetup,
        onPreview = onPreview,
        overview = overview,
    )
}

private fun answeredLine(line: io.insulinriver.cairn.test.shadow.FoodLine, qty: Int, final: Boolean): String {
    if (line.source != null && line.carbsG != null && line.qty > 0) {
        val each = line.carbsG / line.qty
        val body = "${line.name}: " + io.insulinriver.cairn.test.read.officialQtyLine(qty, each, final) + " · ${line.source}"
        return if (line.review.isNullOrBlank()) body else "$body · ${line.review}"
    }
    return lineText(line, final)
}

@Composable
fun LightPage(useSafeArea: Boolean = false, content: @Composable () -> Unit) {
    if (useSafeArea) ApplyCairnSystemBars(darkStatusBackdrop = false)
    Column(
        Modifier
            .fillMaxSize()
            .background(boardPaper())
            .then(
                if (useSafeArea) Modifier.windowInsetsPadding(
                    WindowInsets.statusBars.union(WindowInsets.navigationBars).union(WindowInsets.displayCutout),
                ) else Modifier,
            )
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
    ) { content() }
}

@Composable
fun PlumButton(label: String, onClick: () -> Unit) {
    val dark = io.insulinriver.cairn.test.ui.theme.longboardDark()
    val fill = if (dark) io.insulinriver.cairn.test.ui.theme.LongboardColors.PaleSky else io.insulinriver.cairn.test.ui.theme.LongboardColors.NightIndigo
    val ink = if (dark) io.insulinriver.cairn.test.ui.theme.LongboardColors.NightIndigo else io.insulinriver.cairn.test.ui.theme.LongboardColors.PaleSky
    Box(
        Modifier
            .padding(vertical = 4.dp)
            .background(fill, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = ink, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

@Composable
fun TextButton(label: String, onClick: () -> Unit) {
    Text(label, color = boardAccent(), fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.clickable(onClick = onClick).padding(vertical = 6.dp))
}

@Composable
fun SavedMealsButton(label: String = "Saved meals", onClick: () -> Unit) {
    val dark = io.insulinriver.cairn.test.ui.theme.longboardDark()
    val fill = if (dark) io.insulinriver.cairn.test.ui.theme.LongboardColors.PaleSky else io.insulinriver.cairn.test.ui.theme.LongboardColors.NightIndigo
    val ink = if (dark) io.insulinriver.cairn.test.ui.theme.LongboardColors.NightIndigo else io.insulinriver.cairn.test.ui.theme.LongboardColors.PaleSky
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(fill, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = ink, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1)
    }
}

private fun presentCopy(text: String) = text.replace(Regex("""\bCairn\b"""), "Longboard")

@Composable
fun ReceiptMark(
    row: DecisionRow,
    refresh: Int = 0,
    markSize: androidx.compose.ui.unit.Dp = 48.dp,
    letterInk: androidx.compose.ui.graphics.Color? = null,
    showName: Boolean = false,
) {
    val from = rowFrom(row)
    val chainName = io.insulinriver.cairn.test.shadow.chainOf(from)?.let { io.insulinriver.cairn.test.shadow.chainLabel(it) }
    val name = chainName ?: senderDisplay(from)
    val desc = if (name.isNotBlank()) "$name mark" else "Receipt mark"
    val context = LocalContext.current
    val bytes = remember(row.messageId, refresh) {
        markBytes(context, row.messageId, rowFrom(row), null)
    }
    val image = remember(bytes) { bytes?.let { decodeLogo(it) } }
    val banner = image != null && image.width.toFloat() / image.height.coerceAtLeast(1) >= 2.5f
    val mealHeader = showName && markSize >= 72.dp
    if (image != null && (!banner || mealHeader)) {
        if (banner) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = desc,
                contentScale = ContentScale.Crop,
                alignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .testTag("receipt-banner"),
            )
        } else {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = desc,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(markSize).testTag("receipt-mark"),
            )
        }
    } else {
        Row(
            Modifier
                .testTag("receipt-house")
                .then(
                    if (showName) {
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .background(io.insulinriver.cairn.test.ui.theme.LongboardColors.Dusk, RoundedCornerShape(28.dp))
                            .border(1.dp, io.insulinriver.cairn.test.ui.theme.LongboardColors.PaleEdge40, RoundedCornerShape(28.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    } else {
                        Modifier.size(markSize)
                    },
                )
                .semantics { contentDescription = desc },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PastelIcon("store", io.insulinriver.cairn.test.ui.theme.LongboardColors.WarmApricot, Modifier.size(32.dp))
            if (showName) {
                Spacer(Modifier.width(10.dp))
                Text(
                    name.ifBlank { "Meal receipt" },
                    color = letterInk ?: io.insulinriver.cairn.test.ui.theme.LongboardColors.PaleSky,
                    fontFamily = CairnSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ChainMark(chain: String, messageId: String, refresh: Int) {
    val name = io.insulinriver.cairn.test.shadow.chainLabel(chain) ?: chain
    val desc = if (name.isNotBlank()) "$name mark" else "Receipt mark"
    val context = LocalContext.current
    val bytes = remember(chain, messageId, refresh) { markBytes(context, messageId, "", chain) }
    val image = remember(bytes) { bytes?.let { decodeLogo(it) } }
    val banner = image != null && image.width.toFloat() / image.height.coerceAtLeast(1) >= 2.5f
    if (image != null && !banner) {
        Image(
            bitmap = image.asImageBitmap(),
            contentDescription = desc,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(48.dp).testTag("receipt-mark"),
        )
    } else {
        PastelIcon(
            "store",
            io.insulinriver.cairn.test.ui.theme.LongboardColors.WarmApricot,
            Modifier.size(32.dp).testTag("receipt-house").semantics { contentDescription = desc },
        )
    }
}

private fun decodeLogo(bytes: ByteArray): android.graphics.Bitmap? {
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > 1200 && sample < 32) sample *= 2
    val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
    return android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}

private fun markBytes(context: android.content.Context, messageId: String, from: String, chain: String?): ByteArray? {
    val cache = io.insulinriver.cairn.test.gmail.LogoCache.open(context)
    cache.read(messageId)?.let { return it }
    val key = chain?.takeIf { it.isNotBlank() } ?: io.insulinriver.cairn.test.shadow.chainOf(from)
    return key?.let { cache.readByChain(it) }
}

private fun markName(row: DecisionRow): String {
    val from = rowFrom(row)
    val chainName = io.insulinriver.cairn.test.shadow.chainOf(from)?.let { io.insulinriver.cairn.test.shadow.chainLabel(it) }
    return chainName ?: io.insulinriver.cairn.test.shadow.senderDisplay(from)
}

private fun rowFrom(row: DecisionRow): String = try {
    org.json.JSONObject(row.detail).optString("from", "")
} catch (_: Exception) {
    ""
}

@Composable
fun LightField(value: String, onChange: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        textStyle = androidx.compose.ui.text.TextStyle(color = if (io.insulinriver.cairn.test.ui.theme.longboardDark()) io.insulinriver.cairn.test.ui.theme.LongboardColors.PaleSky else io.insulinriver.cairn.test.ui.theme.LongboardColors.NightIndigo, fontFamily = CairnSans, fontSize = 16.sp),
        cursorBrush = SolidColor(Plum),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .border(1.5.dp, if (io.insulinriver.cairn.test.ui.theme.longboardDark()) io.insulinriver.cairn.test.ui.theme.LongboardColors.MauveHaze else io.insulinriver.cairn.test.ui.theme.LongboardColors.NightIndigo, RoundedCornerShape(12.dp))
            .background(if (io.insulinriver.cairn.test.ui.theme.longboardDark()) io.insulinriver.cairn.test.ui.theme.LongboardColors.Dusk else io.insulinriver.cairn.test.ui.theme.LongboardColors.Paper, RoundedCornerShape(12.dp))
            .padding(12.dp),
    )
}

fun backDestination(
    showSettings: Boolean,
    showAbout: Boolean,
    showAapsPicker: Boolean,
    showGlasses: Boolean,
    otherTab: String?,
    showOverview: Boolean,
    settingsReturn: String,
    confirmClear: Boolean,
    shadowTab: String,
    shadowSelected: String?,
    openGlasses: Boolean,
    setupStep: String?,
): String {
    if (showAbout) return "home"
    if (showGlasses) return "home"
    if (showAapsPicker) return "settings"
    if (showSettings && confirmClear) return "dialog-closed"
    if (showSettings) {
        return when (settingsReturn) {
            "shadow" -> "shadow"
            "tab" -> "tab"
            else -> "home"
        }
    }
    if (otherTab != null) return "home"
    if (showOverview) return "unconsumed"
    if (openGlasses) return "shadow-glasses-closed"
    if (shadowSelected != null) return "shadow-selection-cleared"
    if (setupStep == "rest") return "promise"
    if (setupStep == "promise") return "home"
    if (shadowTab != "Today") return "today"
    return "home"
}
