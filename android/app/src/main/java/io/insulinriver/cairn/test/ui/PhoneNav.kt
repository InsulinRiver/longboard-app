package io.insulinriver.cairn.test.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.createGraph
import androidx.navigation.navArgument
import io.insulinriver.cairn.test.aaps.listLauncherChoices
import io.insulinriver.cairn.test.model.Presented
import io.insulinriver.cairn.test.model.describeAapsChoice
import io.insulinriver.cairn.test.shadow.UsualRow
import io.insulinriver.cairn.test.store.CredentialStore
import io.insulinriver.cairn.test.store.MealDraft

/**
 * One Navigation Compose back stack per bottom tab. Switching tabs saves and
 * restores that tab's stack. Re-selecting the current tab pops it to its root.
 * Back on a root other than Today returns to Today, because Today stays under
 * the other tabs. Back on Today is left for the activity to finish.
 */
internal object PhoneRoutes {
    const val TODAY = "today"
    const val TODAY_ROOT = "today/root"
    const val TODAY_MEAL = "today/meal/{id}"
    const val TODAY_WEEKLY = "today/weekly"
    const val TODAY_SAVE = "today/save"
    const val TODAY_GLASSES = "today/glasses"

    const val WHY = "why"
    const val WHY_ROOT = "why/root"

    const val AAPS = "aaps"
    const val AAPS_ROOT = "aaps/root"
    const val AAPS_GLASSES = "aaps/glasses"

    const val SETTINGS = "settings"
    const val SETTINGS_ROOT = "settings/root"
    const val SETTINGS_PAGE = "settings/page/{page}"
    const val SETTINGS_GLASSES = "settings/glasses-view"

    const val USUAL = "usual"
    const val USUAL_ROOT = "usual/root"
    const val USUAL_DETAIL = "usual/detail/{id}"
    const val USUAL_SAVE = "usual/save"

    const val DEBUG = "debug"
    const val DEBUG_ROOT = "debug/root"

    const val NIGHTSCOUT = "nightscout"
    const val TEST_EMAIL = "test-email"
    const val PICKER = "picker"

    fun meal(id: String) = "today/meal/${Uri.encode(id)}"
    fun settingsPage(page: String) = "settings/page/$page"
    fun usualDetail(id: String) = "usual/detail/${Uri.encode(id)}"
}

internal fun phoneTabId(route: String?): String? {
    val value = route ?: return null
    return when {
        value == PhoneRoutes.NIGHTSCOUT || value == PhoneRoutes.TEST_EMAIL || value == PhoneRoutes.PICKER -> null
        value.startsWith("today") -> "Today"
        value.startsWith("why") -> "Why"
        value.startsWith("aaps") -> "Loop"
        value.startsWith("settings") -> "Settings"
        value.startsWith("usual") -> "Usual"
        value.startsWith("debug") -> "Debug"
        else -> null
    }
}

internal fun graphRoute(tab: String): String? = when (tab) {
    "Today" -> PhoneRoutes.TODAY
    "Why" -> PhoneRoutes.WHY
    "Loop" -> PhoneRoutes.AAPS
    "Settings" -> PhoneRoutes.SETTINGS
    "Usual" -> PhoneRoutes.USUAL
    "Debug" -> PhoneRoutes.DEBUG
    else -> null
}

internal fun rootRoute(tab: String): String = when (tab) {
    "Today" -> PhoneRoutes.TODAY_ROOT
    "Why" -> PhoneRoutes.WHY_ROOT
    "Loop" -> PhoneRoutes.AAPS_ROOT
    "Settings" -> PhoneRoutes.SETTINGS_ROOT
    "Usual" -> PhoneRoutes.USUAL_ROOT
    "Debug" -> PhoneRoutes.DEBUG_ROOT
    else -> PhoneRoutes.TODAY_ROOT
}

internal fun isFullBleed(route: String?): Boolean {
    if (route == null) return false
    return route == PhoneRoutes.NIGHTSCOUT ||
        route == PhoneRoutes.TEST_EMAIL ||
        route == PhoneRoutes.PICKER ||
        route.endsWith("/glasses") ||
        route.endsWith("glasses-view")
}

internal fun NavHostController.openPhoneTab(graph: String) {
    val start = this.graph.findStartDestination().id
    navigate(graph) {
        popUpTo(start) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

private class PhoneInputs {
    var presented by mutableStateOf<Presented?>(null)
    var gmailOn by mutableStateOf(false)
    var activityContext by mutableStateOf<io.insulinriver.cairn.test.health.ActivityContext?>(null)
    var finishSetupCount by mutableIntStateOf(0)
    var onConnectGmail: () -> Unit = {}
    var onOpenAaps: () -> Unit = {}
    var onExample: () -> Unit = {}
    var onDocs: () -> Unit = {}
    var onAskNotifications: () -> Unit = {}
    var onRequestHealth: () -> Unit = {}
    var onFinishSetup: () -> Unit = {}
    var onPreview: () -> Unit = {}
    var overview by mutableStateOf<io.insulinriver.cairn.test.OverviewModel?>(null)
    var isf by mutableStateOf("")
    var cr by mutableStateOf("")
    var basal by mutableStateOf("")
    var portal by mutableStateOf("")
    var eraseArmed by mutableStateOf(false)
    var savedNote by mutableStateOf<String?>(null)
    var aapsChoices by mutableStateOf(listOf<Pair<String, String>>())
    var aapsTick by mutableIntStateOf(0)
    var busy by mutableStateOf(false)
    var nightscoutMessage by mutableStateOf<String?>(null)
}

@Composable
internal fun PhoneApp(
    model: io.insulinriver.cairn.test.ShadowModel,
    presented: Presented,
    gmailOn: Boolean,
    onConnectGmail: () -> Unit,
    onOpenAaps: () -> Unit,
    onExample: () -> Unit,
    onDocs: () -> Unit,
    onAskNotifications: () -> Unit,
    activityContext: io.insulinriver.cairn.test.health.ActivityContext?,
    onRequestHealth: () -> Unit,
    finishSetupCount: Int,
    onFinishSetup: () -> Unit,
    onPreview: () -> Unit = {},
    overview: io.insulinriver.cairn.test.OverviewModel?,
    navController: NavHostController? = null,
) {
    val context = LocalContext.current
    val nav = navController ?: rememberNavController()
    val inputs = remember { PhoneInputs() }
    inputs.presented = presented
    inputs.gmailOn = gmailOn
    inputs.activityContext = activityContext
    inputs.finishSetupCount = finishSetupCount
    inputs.onConnectGmail = onConnectGmail
    inputs.onOpenAaps = onOpenAaps
    inputs.onExample = onExample
    inputs.onDocs = onDocs
    inputs.onAskNotifications = onAskNotifications
    inputs.onRequestHealth = onRequestHealth
    inputs.onFinishSetup = onFinishSetup
    inputs.onPreview = onPreview
    inputs.overview = overview
    val held = remember { mutableStateOf<androidx.navigation.NavGraph?>(null) }
    val graph = held.value ?: nav.createGraph(startDestination = PhoneRoutes.TODAY) {
        navigation(startDestination = PhoneRoutes.TODAY_ROOT, route = PhoneRoutes.TODAY) {
            composable(PhoneRoutes.TODAY_ROOT) { TodayDestination(nav, model, inputs) }
            composable(PhoneRoutes.TODAY_MEAL, listOf(navArgument("id") { type = NavType.StringType })) {
                MealDestination(nav, model, inputs, it.arguments?.getString("id").orEmpty())
            }
            composable(PhoneRoutes.TODAY_WEEKLY) { WeeklyDestination(nav, model, inputs) }
            composable(PhoneRoutes.TODAY_SAVE) { SaveDestination(nav, model, inputs, PhoneRoutes.TODAY_SAVE) }
            composable(PhoneRoutes.TODAY_GLASSES) { GlassesViewScreen(onBack = { nav.popBackStack() }) }
        }
        navigation(startDestination = PhoneRoutes.WHY_ROOT, route = PhoneRoutes.WHY) {
            composable(PhoneRoutes.WHY_ROOT) { WhyScreen(model.rows, model.mailCode, model.logoTick) }
        }
        navigation(startDestination = PhoneRoutes.AAPS_ROOT, route = PhoneRoutes.AAPS) {
            composable(PhoneRoutes.AAPS_ROOT) { AapsDestination(nav, model, inputs) }
            composable(PhoneRoutes.AAPS_GLASSES) { GlassesViewScreen(onBack = { nav.popBackStack() }) }
        }
        navigation(startDestination = PhoneRoutes.SETTINGS_ROOT, route = PhoneRoutes.SETTINGS) {
            composable(PhoneRoutes.SETTINGS_ROOT) { SettingsDestination(nav, model, inputs, "root") }
            composable(PhoneRoutes.SETTINGS_PAGE, listOf(navArgument("page") { type = NavType.StringType })) {
                SettingsDestination(nav, model, inputs, it.arguments?.getString("page") ?: "root")
            }
            composable(PhoneRoutes.SETTINGS_GLASSES) { GlassesViewScreen(onBack = { nav.popBackStack() }) }
        }
        navigation(startDestination = PhoneRoutes.USUAL_ROOT, route = PhoneRoutes.USUAL) {
            composable(PhoneRoutes.USUAL_ROOT) { UsualDestination(nav, model, inputs) }
            composable(PhoneRoutes.USUAL_DETAIL, listOf(navArgument("id") { type = NavType.StringType })) {
                UsualDetailDestination(nav, model, inputs, it.arguments?.getString("id").orEmpty())
            }
            composable(PhoneRoutes.USUAL_SAVE) { SaveDestination(nav, model, inputs, PhoneRoutes.USUAL_SAVE) }
        }
        navigation(startDestination = PhoneRoutes.DEBUG_ROOT, route = PhoneRoutes.DEBUG) {
            composable(PhoneRoutes.DEBUG_ROOT) { DebugReceiptPage() }
        }
        composable(PhoneRoutes.NIGHTSCOUT) { NightscoutDestination(nav, model, inputs) }
        composable(PhoneRoutes.TEST_EMAIL) {
            TestEmailScreen(onClose = { nav.popBackStack() }, onOpenAaps = { inputs.onOpenAaps() })
        }
        composable(PhoneRoutes.PICKER) { PickerDestination(nav, model, inputs) }
    }.also { held.value = it }
    var route by remember { mutableStateOf(PhoneRoutes.TODAY_ROOT) }
    val debugOn = DebugMode.enabled(context)
    val shownTab = when {
        model.tab == "Debug" && !debugOn -> "Today"
        else -> model.tab
    }
    DisposableEffect(nav, model) {
        val listener = androidx.navigation.NavController.OnDestinationChangedListener { _, destination, _ ->
            route = destination.route ?: route
            phoneTabId(destination.route)?.let { tab ->
                if (model.tab != tab) model.tab = tab
            }
        }
        nav.addOnDestinationChangedListener(listener)
        onDispose { nav.removeOnDestinationChangedListener(listener) }
    }
    var navReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        phoneTabId(nav.currentDestination?.route)?.let { tab ->
            if (model.tab != tab) model.tab = tab
        }
        navReady = true
    }
    LaunchedEffect(model.tab, model.selected, navReady) {
        if (!navReady || nav.currentDestination == null) return@LaunchedEffect
        val pattern = nav.currentDestination?.route ?: return@LaunchedEffect
        if (isFullBleed(pattern) && phoneTabId(pattern) == null) return@LaunchedEffect
        val tab = model.tab
        if (phoneTabId(pattern) != tab) {
            val next = graphRoute(tab) ?: return@LaunchedEffect
            nav.openPhoneTab(next)
        }
        val selected = model.selected
        if (tab != "Today" || selected.isNullOrBlank()) return@LaunchedEffect
        if (selected == "weekly") {
            if (nav.currentDestination?.route != PhoneRoutes.TODAY_WEEKLY) {
                nav.navigate(PhoneRoutes.TODAY_WEEKLY) { launchSingleTop = true }
            }
            return@LaunchedEffect
        }
        val currentId = nav.currentBackStackEntry?.arguments?.getString("id")?.let(Uri::decode)
        if (nav.currentDestination?.route != PhoneRoutes.TODAY_MEAL || currentId != selected) {
            nav.navigate(PhoneRoutes.meal(selected)) { launchSingleTop = true }
        }
    }
    LaunchedEffect(debugOn) {
        if (!debugOn && model.tab == "Debug") nav.openPhoneTab(PhoneRoutes.TODAY)
    }
    val fullBleed = isFullBleed(route)
    ShadowScaffold(
        tab = shownTab,
        onTab = { id ->
            val pattern = nav.currentDestination?.route
            if (pattern != null && phoneTabId(pattern) == id) {
                if (id == "Today") model.selected = null
                nav.popBackStack(rootRoute(id), inclusive = false)
            } else {
                graphRoute(id)?.let { nav.openPhoneTab(it) }
            }
        },
        showDebug = debugOn,
        showAaps = true,
        showDock = !fullBleed,
        applyInsets = !fullBleed,
    ) {
        NavHost(navController = nav, graph = graph)
    }
}

@Composable
private fun TodayDestination(
    nav: NavHostController,
    model: io.insulinriver.cairn.test.ShadowModel,
    inputs: PhoneInputs,
) {
    val context = LocalContext.current
    TodayScreen(
        rows = model.todayRows(),
        message = model.message,
        onOpen = { id ->
            model.selected = id
            nav.navigate(PhoneRoutes.meal(id)) { launchSingleTop = true }
        },
        onDismiss = { model.dismiss(context, it) },
        onClearAll = { model.clearToday(context) },
        onCheckMail = {
            io.insulinriver.cairn.test.gmail.MailAuthFlight.shared.reset()
            model.checkMail(context)
        },
        showReconnect = model.needsReconnect,
        onReconnect = { inputs.onConnectGmail() },
        onGlasses = { nav.navigate(PhoneRoutes.TODAY_GLASSES) },
        activityContext = inputs.activityContext,
        onRequestHealth = { inputs.onRequestHealth() },
        gmailConnected = inputs.gmailOn,
        finishSetupCount = inputs.finishSetupCount,
        onConnectGmailToday = { inputs.onConnectGmail() },
        onFinishSetup = { inputs.onFinishSetup() },
        logoRefresh = model.logoTick,
        onSavedMeals = {
            model.selected = null
            nav.openPhoneTab(PhoneRoutes.USUAL)
        },
        onWeekly = {
            model.loadWeekly(context)
            model.selected = "weekly"
            nav.navigate(PhoneRoutes.TODAY_WEEKLY) { launchSingleTop = true }
        },
    )
}

@Composable
private fun MealDestination(
    nav: NavHostController,
    model: io.insulinriver.cairn.test.ShadowModel,
    inputs: PhoneInputs,
    rawId: String,
) {
    val context = LocalContext.current
    val id = Uri.decode(rawId)
    val row = model.rows.firstOrNull { it.id == id }
    val leave = {
        if (model.selected == id) model.selected = null
        nav.popBackStack()
        Unit
    }
    if (row == null) {
        LaunchedEffect(id) { nav.popBackStack() }
        return
    }
    androidx.compose.runtime.DisposableEffect(id) {
        onDispose {
            if (model.selected == id) model.selected = null
        }
    }
    val looked = lookedUpMeal(row)
    MealScreen(
        row,
        looked?.lines ?: emptyList(),
        io.insulinriver.cairn.test.shadow.choicesFor(row, looked),
        { model.choose(context, row.id, it) },
        { inputs.onOpenAaps() },
        { model.saveUsual(context, row.id, it) },
        leave,
        model.message,
        logoRefresh = model.logoTick,
        onSaveThisMeal = { name, grams, chain ->
            stashDraft(nav, MealDraft(name, grams?.takeIf { it in 1..500 }?.toString().orEmpty(), java.time.Instant.now().toString(), chain))
            nav.navigate(PhoneRoutes.TODAY_SAVE)
        },
    )
}

@Composable
private fun WeeklyDestination(
    nav: NavHostController,
    model: io.insulinriver.cairn.test.ShadowModel,
    inputs: PhoneInputs,
) {
    val context = LocalContext.current
    val picture = model.weekly
    if (picture == null) {
        LaunchedEffect(Unit) { model.loadWeekly(context) }
        LightPage {
            TextButton("Back") { nav.popBackStack() }
            androidx.compose.material3.Text("Weekly settings", color = io.insulinriver.cairn.test.ui.theme.boardInk(), fontFamily = CairnSans)
        }
        return
    }
    WeeklyScreen(
        picture,
        model.portalLine,
        { inputs.onOpenAaps() },
        { inputs.onDocs() },
        {
            if (model.selected == "weekly") model.selected = null
            nav.popBackStack()
        },
        model.message,
    )
}

@Composable
private fun SaveDestination(
    nav: NavHostController,
    model: io.insulinriver.cairn.test.ShadowModel,
    inputs: PhoneInputs,
    route: String,
) {
    val context = LocalContext.current
    val handle = nav.previousBackStackEntry?.savedStateHandle
    val draft = MealDraft(
        name = handle?.get<String>("draftName").orEmpty(),
        carbs = handle?.get<String>("draftCarbs").orEmpty(),
        timeIso = handle?.get<String>("draftTime").orEmpty(),
        chain = handle?.get<String>("draftChain").orEmpty(),
    )
    route.let { }
    SaveMealScreen(
        initialName = draft.name,
        initialCarbs = draft.carbs,
        initialTimeIso = draft.timeIso.ifBlank { java.time.Instant.now().toString() },
        initialChain = draft.chain,
        onBack = { nav.popBackStack() },
        onSave = { name, timeIso, carbs, photo, chain ->
            io.insulinriver.cairn.test.store.ShadowBook(context).saveMeal(name, timeIso, carbs, photo, chain) != null
        },
        onSaved = {
            model.reload(context)
            inputs.savedNote = io.insulinriver.cairn.test.store.SAVED_MEAL_CONFIRM
            model.selected = null
            nav.openPhoneTab(PhoneRoutes.USUAL)
            nav.popBackStack(PhoneRoutes.USUAL_ROOT, inclusive = false)
        },
    )
}

@Composable
private fun AapsDestination(
    nav: NavHostController,
    model: io.insulinriver.cairn.test.ShadowModel,
    inputs: PhoneInputs,
) {
    val shown = inputs.presented ?: return
    OverviewScreen(
        presented = shown,
        onOpenAaps = { inputs.onOpenAaps() },
        onSettings = { nav.navigate(PhoneRoutes.NIGHTSCOUT) },
        onOtherTab = {},
        useSafeArea = false,
        note = SignInDiagnostic.todayCopy(model.message),
        onMenu = { nav.openPhoneTab(PhoneRoutes.TODAY) },
        onGlasses = { nav.navigate(PhoneRoutes.AAPS_GLASSES) },
        showDock = false,
    )
}

@Composable
private fun SettingsDestination(
    nav: NavHostController,
    model: io.insulinriver.cairn.test.ShadowModel,
    inputs: PhoneInputs,
    page: String,
) {
    val context = LocalContext.current
    BackHandler(enabled = inputs.eraseArmed) { inputs.eraseArmed = false }
    PrivacyScreen(
        gmailOn = inputs.gmailOn,
        needsReconnect = model.needsReconnect,
        onGmail = { inputs.onConnectGmail() },
        onDisconnect = { model.disconnectGmail(context) },
        onNightscout = { nav.navigate(PhoneRoutes.NIGHTSCOUT) },
        onOverview = { nav.openPhoneTab(PhoneRoutes.AAPS) },
        onExample = { inputs.onExample() },
        onErase = {
            if (!inputs.eraseArmed) {
                inputs.eraseArmed = true
                model.message = "Tap Delete everything again to erase Longboard's data on this phone."
            } else {
                model.erase(context)
                (context as? android.app.Activity)?.finish()
            }
        },
        mailCheckOn = model.setup.mailCheck != "off",
        onMailCheck = { model.setMailCheck(context, it) },
        page = page,
        onPage = { next ->
            if (next != "root") nav.navigate(PhoneRoutes.settingsPage(next))
        },
        onBack = { nav.popBackStack() },
        activityContext = inputs.activityContext,
        onRequestHealth = { inputs.onRequestHealth() },
        onGlasses = { nav.navigate(PhoneRoutes.SETTINGS_GLASSES) },
        onShowDebug = { nav.openPhoneTab(PhoneRoutes.DEBUG) },
        portal = inputs.portal,
        onPortal = {
            inputs.portal = it
            io.insulinriver.cairn.test.store.ShadowBook(context).savePortal(it)
        },
        isf = inputs.isf,
        cr = inputs.cr,
        basal = inputs.basal,
        onIsf = { inputs.isf = it },
        onCr = { inputs.cr = it },
        onBasal = { inputs.basal = it },
        onSaveBaseline = { model.saveBaseline(context, inputs.isf, inputs.cr, inputs.basal) },
        aapsDirect = io.insulinriver.cairn.test.aapsdirect.AapsDirectStore.statusLine(
            io.insulinriver.cairn.test.aapsdirect.AapsDirectStore(context).load().receivedAt,
            java.time.Instant.now(),
        ),
    )
}

@Composable
private fun UsualDestination(
    nav: NavHostController,
    model: io.insulinriver.cairn.test.ShadowModel,
    inputs: PhoneInputs,
) {
    val context = LocalContext.current
    UsualScreen(
        model.usuals,
        model.logoTick,
        onSaveNew = {
            inputs.savedNote = null
            stashDraft(nav, MealDraft("", "", java.time.Instant.now().toString()))
            nav.navigate(PhoneRoutes.USUAL_SAVE)
        },
        onOpen = { nav.navigate(PhoneRoutes.usualDetail(it.id)) },
        note = inputs.savedNote,
    ) { model.removeUsual(context, it) }
}

@Composable
private fun UsualDetailDestination(
    nav: NavHostController,
    model: io.insulinriver.cairn.test.ShadowModel,
    inputs: PhoneInputs,
    rawId: String,
) {
    val context = LocalContext.current
    val id = Uri.decode(rawId)
    val row = model.usuals.firstOrNull { it.id == id }
    if (row == null) {
        LaunchedEffect(id) { nav.popBackStack() }
        return
    }
    SavedMealDetail(
        row,
        onBack = { nav.popBackStack() },
        onReuse = { reuseUsual(nav, row) },
        onRemove = {
            model.removeUsual(context, row.id)
            nav.popBackStack()
        },
    )
    inputs.savedNote?.let { }
}

@Composable
private fun NightscoutDestination(
    nav: NavHostController,
    model: io.insulinriver.cairn.test.ShadowModel,
    inputs: PhoneInputs,
) {
    NightscoutPage(
        shadow = model,
        overview = inputs.overview,
        choiceTick = inputs.aapsTick,
        busy = inputs.busy,
        message = inputs.nightscoutMessage,
        onBusy = { inputs.busy = it },
        onMessage = { inputs.nightscoutMessage = it },
        onClose = { nav.popBackStack() },
        onTestEmail = { nav.navigate(PhoneRoutes.TEST_EMAIL) },
        onChooseAaps = {
            val context = nav.context
            inputs.aapsChoices = listLauncherChoices(context).map { it.label to it.packageName }
            nav.navigate(PhoneRoutes.PICKER)
        },
        onPreview = { inputs.onPreview() },
        onStandard = {
            val context = nav.context
            CredentialStore(context).clearAapsPackage()
            inputs.aapsTick += 1
            inputs.nightscoutMessage = "Using the standard AAPS app."
        },
    )
}

@Composable
private fun PickerDestination(
    nav: NavHostController,
    model: io.insulinriver.cairn.test.ShadowModel,
    inputs: PhoneInputs,
) {
    model.let { }
    AapsPickerScreen(
        choices = inputs.aapsChoices,
        onPick = { packageName ->
            val store = CredentialStore(nav.context)
            val saved = store.setAapsPackage(packageName)
            inputs.aapsTick += 1
            inputs.nightscoutMessage = if (saved) "Saved on this phone." else "This phone couldn't store that choice."
            nav.popBackStack()
        },
        onBack = { nav.popBackStack() },
    )
}

@Composable
internal fun NightscoutPage(
    shadow: io.insulinriver.cairn.test.ShadowModel,
    overview: io.insulinriver.cairn.test.OverviewModel?,
    choiceTick: Int,
    busy: Boolean,
    message: String?,
    onBusy: (Boolean) -> Unit,
    onMessage: (String?) -> Unit,
    onClose: () -> Unit,
    onTestEmail: () -> Unit,
    onChooseAaps: () -> Unit,
    onStandard: () -> Unit,
    onPreview: () -> Unit = {},
) {
    val context = LocalContext.current
    val choice = remember(choiceTick) { describeAapsChoice(CredentialStore(context).aapsPackage()) }
    val direct = io.insulinriver.cairn.test.aapsdirect.AapsDirectStore.statusLine(
        io.insulinriver.cairn.test.aapsdirect.AapsDirectStore(context).load().receivedAt,
        java.time.Instant.now(),
    )
    io.insulinriver.cairn.test.ui.SettingsScreen(
        site = CredentialStore(context).siteAddress().orEmpty(),
        hasToken = CredentialStore(context).hasToken(),
        busy = busy,
        message = message,
        aapsChoice = choice,
        onSave = { url, token ->
            val saver = overview ?: return@SettingsScreen
            onBusy(true)
            saver.save(context, url, token) { decision ->
                onBusy(false)
                onMessage(decision.message)
                if (decision.ok) {
                    shadow.saveSetup(context, shadow.setup.copy(nightscout = "connected"))
                    onClose()
                }
            }
        },
        onClear = {
            overview?.clear(context)
            onMessage("Removed from this phone.")
        },
        onPreview = onPreview,
        onChooseAaps = onChooseAaps,
        onUseStandardAaps = onStandard,
        onClose = onClose,
        activityContext = null,
        onRunTestEmail = onTestEmail,
        aapsDirectStatus = direct,
    )
}

private fun stashDraft(nav: NavHostController, draft: MealDraft) {
    nav.currentBackStackEntry?.savedStateHandle?.apply {
        set("draftName", draft.name)
        set("draftCarbs", draft.carbs)
        set("draftTime", draft.timeIso)
        set("draftChain", draft.chain)
    }
}

private fun reuseUsual(nav: NavHostController, row: UsualRow) {
    val reuse = io.insulinriver.cairn.test.store.reuseSavedMeal(row) ?: return
    stashDraft(
        nav,
        MealDraft(reuse.name, reuse.carbGrams.toString(), java.time.Instant.now().toString(), row.chain),
    )
    nav.navigate(PhoneRoutes.USUAL_SAVE) {
        popUpTo(PhoneRoutes.USUAL_DETAIL) { inclusive = true }
    }
}
