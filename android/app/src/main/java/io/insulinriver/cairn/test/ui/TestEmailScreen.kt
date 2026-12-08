package io.insulinriver.cairn.test.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import io.insulinriver.cairn.test.gmail.LogoCache
import io.insulinriver.cairn.test.gmail.LogoGetTransport
import io.insulinriver.cairn.test.gmail.cacheLogoBytes
import io.insulinriver.cairn.test.net.OfficialGetTransport
import io.insulinriver.cairn.test.shadow.DeviceOfficialCache
import io.insulinriver.cairn.test.shadow.OfficialLookup
import io.insulinriver.cairn.test.shadow.TestEmail
import io.insulinriver.cairn.test.shadow.loadItemMap
import io.insulinriver.cairn.test.shadow.loadModifierMap
import io.insulinriver.cairn.test.shadow.loadNutrition
import io.insulinriver.cairn.test.shadow.onTap
import io.insulinriver.cairn.test.shadow.rowAfterYes
import io.insulinriver.cairn.test.shadow.testEmailRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant

/**
 * Local ship-gate card for the bundled TEST mail. No Gmail call, no notification,
 * and no Nightscout or AAPS write. The logo is cached the same way real mail caches one.
 */
@Composable
fun TestEmailScreen(onClose: () -> Unit, onOpenAaps: () -> Unit) {
    val context = LocalContext.current
    val result = remember {
        fun read(path: String) = context.assets.open(path).bufferedReader().use { it.readText() }
        val html = read(TestEmail.ASSET)
        val nutrition = loadNutrition(read("nutrition/nutrition.json"), read("nutrition/manifest.json"))
        val items = loadItemMap(read("nutrition/item_map.csv"))
        val mods = loadModifierMap(read("nutrition/modifier_map.csv"))
        val lookup = OfficialLookup(
            OfficialGetTransport(),
            DeviceOfficialCache(File(context.filesDir, "official-carbs.json")),
        )
        TestEmail.run(html, nutrition, items, mods, lookup)
    }
    var row by remember { mutableStateOf(testEmailRow(result)) }
    var logoTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(result.logo?.src) {
        val logo = result.logo ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val cache = LogoCache(context.cacheDir)
            if (cache.read(TestEmail.MESSAGE_ID) == null) {
                val bytes = LogoGetTransport().get(logo.src).bytes
                cacheLogoBytes(cache, TestEmail.MESSAGE_ID, logo.src, bytes)
            }
        }
        logoTick += 1
    }
    Column(Modifier.fillMaxSize()) {
        MealScreen(
            row = row,
            lines = result.assessed.lines,
            choices = result.assessed.choices.map { it.id to it.label },
            onChoice = { id ->
                val now = Instant.now()
                val tap = onTap(
                    result.assessed,
                    id,
                    TestEmail.MESSAGE_ID,
                    now,
                    now,
                    "test-tap-$id",
                    "this-phone",
                    "this-phone",
                    emptySet(),
                    emptySet(),
                )
                row = rowAfterYes(row, tap)
            },
            onOpenAaps = onOpenAaps,
            onSaveUsual = {},
            onBack = onClose,
            message = null,
            showTestPill = true,
            logoRefresh = logoTick,
        )
    }
}
