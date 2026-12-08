package io.insulinriver.cairn.test.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Job
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.types.LinkState
import com.meta.wearable.dat.core.types.RegistrationState
import io.insulinriver.cairn.test.glasses.GlassesStrings
import io.insulinriver.cairn.test.glasses.DatWearables
import io.insulinriver.cairn.test.glasses.hudPicture
import io.insulinriver.cairn.test.net.HttpsGetTransport
import io.insulinriver.cairn.test.store.CredentialStore
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun GlassesViewScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = context as ComponentActivity
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var fetchTick by remember { mutableStateOf(0) }
    var registration by remember { mutableStateOf<RegistrationState?>(null) }
    var link by remember { mutableStateOf<LinkState?>(null) }
    val scope = rememberCoroutineScope()
    suspend fun reload() {
        bitmap = withContext(Dispatchers.IO) { phoneHud(context) }
        fetchTick += 1
    }
    LaunchedEffect(Unit) {
        DatWearables.prepare(activity)
        while (true) {
            reload()
            delay(60_000)
        }
    }
    LaunchedEffect(DatWearables.wearableReady) {
        if (!DatWearables.wearableReady) return@LaunchedEffect
        launch {
            Wearables.registrationState.collect { registration = it }
        }
        launch {
            var watch: Job? = null
            Wearables.devices.collect { ids ->
                watch?.cancel()
                val flow = ids.firstOrNull()?.let { Wearables.devicesMetadata[it] }
                if (flow == null) {
                    link = null
                } else {
                    watch = launch {
                        flow.collect { link = it.linkState }
                    }
                }
            }
        }
    }
    val sentAt = DatWearables.lastSentMillis
    val sentLine = if (sentAt == null) null else lastSentLine(sentAt, ZoneId.systemDefault())
    val notice = DatWearables.lastError?.let { devModeNotice(it) }
    val status = glassesViewStatus(
        listOfNotNull(linkStatusLine(registration, link, null), sentLine, notice).joinToString("\n"),
        if (fetchTick >= 0) DatWearables.fetchReport else null,
    )
    GlassesViewContent(
        bitmap = bitmap,
        status = status,
        error = DatWearables.lastError,
        onBack = onBack,
        onRefresh = { scope.launch { reload() } },
        onConnect = { DatWearables.connect(activity) },
        onSend = { DatWearables.sendNow(activity) },
    )
}

internal fun linkStatusLine(registration: RegistrationState?, link: LinkState?, devMode: Boolean?): String {
    if (devMode != null && registration == null) return "Not connected"
    if (registration == null) return "Not connected"
    val registered = registration == RegistrationState.REGISTERED
    val head = if (registered) "Registered" else "Not registered"
    val clause = when (link) {
        LinkState.CONNECTED -> "glasses linked"
        LinkState.CONNECTING -> "glasses linking"
        LinkState.DISCONNECTED -> "glasses not linked"
        null -> null
    }
    return if (clause == null) head else "$head, $clause"
}

internal fun devModeNotice(error: String): String? {
    val upper = error.uppercase(Locale.US)
    val definitive = upper.contains("DEV_MODE") || upper.contains("DEVELOPER_MODE") || upper.contains("DEVELOPER MODE")
    return if (definitive) GlassesStrings.DEV_MODE_OFF else null
}

internal fun glassesViewStatus(base: String, fetch: String?): String =
    if (fetch.isNullOrBlank()) base else base + "\n" + fetch

internal fun lastSentLine(millis: Long, zone: ZoneId): String {
    val clock = Instant.ofEpochMilli(millis).atZone(zone).format(DateTimeFormatter.ofPattern("h:mm", Locale.US))
    return "Last sent to glasses $clock"
}

internal fun registrationLine(registered: Boolean, errorName: String?): String {
    if (registered) return "Connected"
    if (!errorName.isNullOrBlank()) return "Error $errorName"
    return "Not connected"
}

@Composable
internal fun GlassesLabelButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .background(LongboardColors.NightIndigo, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = LongboardColors.Mist, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

internal fun phoneHud(context: android.content.Context): Bitmap {
    val loaded = CredentialStore(context).load()
    val origin = loaded?.first ?: ""
    val token = loaded?.second ?: ""
    return hudPicture(HttpsGetTransport(), origin, token, System.currentTimeMillis(), context).bitmap
}

@Composable
internal fun GlassesViewContent(
    bitmap: Bitmap?,
    status: String,
    error: String?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onConnect: () -> Unit,
    onSend: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(
                WindowInsets.statusBars.union(WindowInsets.navigationBars).union(WindowInsets.displayCutout),
            ),
    ) {
        Text(
            "Back",
            color = Color.White,
            fontFamily = CairnSans,
            fontSize = 16.sp,
            modifier = Modifier.clickable(onClick = onBack).padding(16.dp),
        )
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Glasses view",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            }
        }
        status.split("\n").forEach { row ->
            Text(
                row,
                color = Color.White,
                fontFamily = CairnSans,
                fontSize = 16.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (!error.isNullOrBlank()) {
            Text(
                "Last glasses error: $error",
                color = Color.White,
                fontFamily = CairnSans,
                fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        GlassesLabelButton("Refresh", onRefresh, Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth())
        GlassesLabelButton("Connect glasses", onConnect, Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth())
        GlassesLabelButton("Send to glasses now", onSend, Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth())
    }
}
