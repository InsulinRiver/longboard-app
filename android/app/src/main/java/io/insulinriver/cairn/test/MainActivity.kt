package io.insulinriver.cairn.test

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.meta.wearable.dat.core.voiceinvocations.isVoiceInvocationsIntent
import io.insulinriver.cairn.test.aaps.aapsOpenMessage
import io.insulinriver.cairn.test.glasses.DatWearables
import io.insulinriver.cairn.test.aaps.listLauncherChoices
import io.insulinriver.cairn.test.aaps.openSavedAaps
import io.insulinriver.cairn.test.model.describeAapsChoice
import io.insulinriver.cairn.test.store.CredentialStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import io.insulinriver.cairn.test.gmail.grantFailure
import io.insulinriver.cairn.test.onboard.at
import io.insulinriver.cairn.test.onboard.fail
import io.insulinriver.cairn.test.onboard.saveNightscout
import io.insulinriver.cairn.test.onboard.succeed
import io.insulinriver.cairn.test.gmail.grantFromIntent
import io.insulinriver.cairn.test.notify.MealNotifier
import io.insulinriver.cairn.test.shadow.AUTOTUNE_DOCS
import io.insulinriver.cairn.test.ui.AboutScreen
import io.insulinriver.cairn.test.ui.AapsPickerScreen
import io.insulinriver.cairn.test.ui.NotBuiltScreen
import io.insulinriver.cairn.test.ui.OverviewScreen
import io.insulinriver.cairn.test.ui.SettingsScreen
import io.insulinriver.cairn.test.ui.ShadowHost
import androidx.health.connect.client.PermissionController
import io.insulinriver.cairn.test.health.HealthConnectReader
import io.insulinriver.cairn.test.health.installHealthConnectUri
import io.insulinriver.cairn.test.ui.backDestination
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val nearbyPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        DatWearables.onNearbyPermission(this, granted)
    }
    private val model: OverviewModel by viewModels()
    private val shadow: ShadowModel by viewModels()
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            model.refresh(applicationContext)
            handler.postDelayed(this, 60_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DatWearables.bindNearbyRequest {
            nearbyPermission.launch(android.Manifest.permission.BLUETOOTH_CONNECT)
        }
        DatWearables.installForegroundWatch(application)
        io.insulinriver.cairn.test.shadow.AppForeground.install(application)
        io.insulinriver.cairn.test.gmail.installCrashLog(applicationContext)
        io.insulinriver.cairn.test.gmail.installReceiptParsers(applicationContext)
        if (isVoiceInvocationsIntent(intent)) {
            DatWearables.onVoice(this)
        }
        DatWearables.onCallback(this, intent)
        SecureWindow.apply(window)
        applyCairnBars()
        model.syncGate(applicationContext)
        shadow.boot(applicationContext)
        io.insulinriver.cairn.test.store.ShadowBook(applicationContext)
            .dismissStoredOldEmails(java.time.Instant.now())
        io.insulinriver.cairn.test.store.ShadowBook(applicationContext)
            .dismissStoredNonFoodUnreadable(java.time.Instant.now())
        shadow.reload(applicationContext)
        shadow.openFromNotification(applicationContext, intent)
        handleOpenAapsIntent(intent)
        setContent {
            androidx.compose.material3.MaterialTheme(
                colorScheme = io.insulinriver.cairn.test.ui.theme.longboardScheme(this@MainActivity),
            ) {
                CairnRoot(model, shadow) { }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isVoiceInvocationsIntent(intent)) {
            DatWearables.onVoice(this)
        }
        DatWearables.onCallback(this, intent)
        shadow.openFromNotification(applicationContext, intent)
        handleOpenAapsIntent(intent)
    }

    private fun handleOpenAapsIntent(intent: Intent) {
        if (intent.getStringExtra(MealNotifier.EXTRA_OPEN) != "open_aaps") return
        shadow.message = aapsOpenMessage(openSavedAaps(this))
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(tick)
        handler.post(tick)
        shadow.checkMailOnOpen(applicationContext)
        shadow.drainReads(applicationContext)
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }
}

@Composable
private fun CairnRoot(model: OverviewModel, shadow: ShadowModel, onFinishSetup: (io.insulinriver.cairn.test.onboard.OnboardingStep) -> Unit) {
    val context = LocalContext.current
    val activity = context as Activity
    val view = LocalView.current
    var healthTick by remember { mutableStateOf(0) }
    var health by remember { mutableStateOf<io.insulinriver.cairn.test.health.ActivityContext?>(null) }
    val healthLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        healthTick += 1
    }
    LaunchedEffect(shadow.tab) {
        if (shadow.tab == "Today" || shadow.tab == "Settings") healthTick += 1
    }
    val healthOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(healthOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) healthTick += 1
        }
        healthOwner.lifecycle.addObserver(observer)
        onDispose { healthOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(healthTick) {
        health = withContext(Dispatchers.IO) { HealthConnectReader.read(context) }
    }
    val requestHealth = { healthLauncher.launch(HealthConnectReader.permissions) }
    val legacyBack = backDestination(false, false, false, false, null, shadow.showOverview, "shadow", false, shadow.tab, shadow.selected, false, null)
    BackHandler(enabled = legacyBack == "dialog-closed") { }
    SideEffect {
        view.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    }
    val openAaps = {
        shadow.message = aapsOpenMessage(openSavedAaps(context))
    }
    val gmailLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        io.insulinriver.cairn.test.gmail.GmailSignInTrace.noteIntentResult(activity, result.resultCode, result.data)
        if (result.resultCode == Activity.RESULT_OK) {
            val grant = grantFromIntent(activity, result.data)
            if (grant != null && grant.resolution == null && grant.accessToken.isNotBlank()) shadow.storeGrant(context, grant)
            else shadow.message = grantFailure(activity, result.data, result.resultCode)
        } else {
            shadow.message = grantFailure(activity, result.data, result.resultCode)
        }
    }
    val notifyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        shadow.saveSetup(context, shadow.setup.copy(notifications = if (it) "on" else "skipped", done = true, usualNoted = true))
    }
    io.insulinriver.cairn.test.ui.ShadowHost(
        model = shadow,
        presented = model.presented,
        gmailOn = shadow.gmailOn,
        onConnectGmail = {
            io.insulinriver.cairn.test.gmail.MailAuthFlight.shared.reset()
            shadow.connectGmail(activity, gmailLauncher)
        },
        onOpenAaps = openAaps,
        onNightscout = {},
        onHome = {
            shadow.showOverview = false
            shadow.tab = "Today"
        },
        onExample = { context.startActivity(Intent(context, ExampleShadowActivity::class.java)) },
        onDocs = {
            context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(io.insulinriver.cairn.test.shadow.AUTOTUNE_DOCS)))
        },
        onAskNotifications = { shadow.askNotifications(activity, notifyLauncher) },
        activityContext = health,
        onRequestHealth = requestHealth,
        finishSetupCount = io.insulinriver.cairn.test.onboard.optionalSetupCount(
            io.insulinriver.cairn.test.onboard.ConnectionLive(
                healthOn = health?.action?.let { it != "Allow Health Connect" && it != "Install Health Connect" } == true,
                aapsDirect = runCatching { io.insulinriver.cairn.test.aapsdirect.AapsDirectStore(context).hasData() }.getOrDefault(false),
                nightscoutOn = CredentialStore(context).hasCredentials(),
                gmailOn = shadow.gmailOn,
                glassesOn = runCatching {
                    com.meta.wearable.dat.core.Wearables.registrationState.value == com.meta.wearable.dat.core.types.RegistrationState.REGISTERED
                }.getOrDefault(false),
            ),
        ),
        onPreview = { context.startActivity(Intent(context, ExampleOverviewActivity::class.java)) },
        onFinishSetup = {
            val live = io.insulinriver.cairn.test.onboard.ConnectionLive(
                healthOn = health?.action?.let { it != "Allow Health Connect" && it != "Install Health Connect" } == true,
                aapsDirect = runCatching { io.insulinriver.cairn.test.aapsdirect.AapsDirectStore(context).hasData() }.getOrDefault(false),
                nightscoutOn = CredentialStore(context).hasCredentials(),
                gmailOn = shadow.gmailOn,
                glassesOn = false,
            )
            io.insulinriver.cairn.test.onboard.nextUnconnected(live)?.let(onFinishSetup)
        },
        overview = model,
    )
}


@Composable
private fun FirstLaunch(
    model: OverviewModel,
    shadow: ShadowModel,
    start: io.insulinriver.cairn.test.onboard.OnboardingStep,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as Activity
    var board by remember { mutableStateOf(io.insulinriver.cairn.test.onboard.OnboardingStore.load(context).at(start)) }
    var healthOn by remember { mutableStateOf(false) }
    val current = androidx.compose.runtime.rememberUpdatedState(board)
    fun update(next: io.insulinriver.cairn.test.onboard.OnboardingBoard) {
        board = next
        io.insulinriver.cairn.test.onboard.OnboardingStore.save(context, next)
        if (next.completed) onClose()
    }
    val healthLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        val all = io.insulinriver.cairn.test.health.HealthConnectReader.permissions.all { it in granted }
        healthOn = all
        update(if (all) current.value.succeed() else current.value.fail())
    }
    val gmailLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        io.insulinriver.cairn.test.gmail.GmailSignInTrace.noteIntentResult(activity, result.resultCode, result.data)
        if (result.resultCode == Activity.RESULT_OK) {
            val grant = grantFromIntent(activity, result.data)
            if (grant != null && grant.resolution == null && grant.accessToken.isNotBlank()) {
                shadow.storeGrant(context, grant)
                update(if (shadow.gmailOn) current.value.succeed() else current.value.fail())
            } else {
                shadow.message = grantFailure(activity, result.data, result.resultCode)
                update(current.value.fail())
            }
        } else {
            shadow.message = grantFailure(activity, result.data, result.resultCode)
            update(current.value.fail())
        }
    }
    val glassesOn = runCatching {
        com.meta.wearable.dat.core.Wearables.registrationState.value == com.meta.wearable.dat.core.types.RegistrationState.REGISTERED
    }.getOrDefault(false)
    io.insulinriver.cairn.test.onboard.OnboardingScreen(
        board = board,
        live = io.insulinriver.cairn.test.onboard.OnboardingStore.live(context, healthOn, glassesOn),
        onChange = { update(it) },
        onConnectHealth = { healthLauncher.launch(io.insulinriver.cairn.test.health.HealthConnectReader.permissions) },
        onConnectGmail = {
            io.insulinriver.cairn.test.gmail.MailAuthFlight.shared.reset()
            shadow.connectGmail(activity, gmailLauncher)
        },
        onConnectGlasses = {
            val before = io.insulinriver.cairn.test.glasses.DatWearables.lastError
            io.insulinriver.cairn.test.glasses.DatWearables.connect(activity)
            val registered = runCatching {
                com.meta.wearable.dat.core.Wearables.registrationState.value == com.meta.wearable.dat.core.types.RegistrationState.REGISTERED
            }.getOrDefault(false)
            val failed = io.insulinriver.cairn.test.glasses.DatWearables.lastError != null &&
                io.insulinriver.cairn.test.glasses.DatWearables.lastError != before
            update(when {
                registered -> current.value.succeed()
                failed -> current.value.fail()
                else -> current.value
            })
        },
        onSaveNightscout = { url, token ->
            if (token.isBlank()) {
                update(current.value.saveNightscout(io.insulinriver.cairn.test.net.parseOrigin(url) != null))
            } else {
                model.save(context, url, token) { decision ->
                    update(current.value.saveNightscout(decision.ok))
                }
            }
        },
    )
}

fun ComponentActivity.applyCairnBars() {
    enableEdgeToEdge(
        statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }
}
