package io.insulinriver.cairn.test.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.shadow.UsualRow
import io.insulinriver.cairn.test.store.SAVED_MEAL_HINT
import io.insulinriver.cairn.test.store.SavedMealPhotos
import io.insulinriver.cairn.test.store.formatSavedWhen
import io.insulinriver.cairn.test.store.parseCarbCount
import io.insulinriver.cairn.test.store.parseSavedWhen
import io.insulinriver.cairn.test.store.reuseSavedMeal
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import io.insulinriver.cairn.test.ui.theme.boardInk
import io.insulinriver.cairn.test.ui.theme.boardPaper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SaveMealScreen(
    initialName: String,
    initialCarbs: String,
    initialTimeIso: String,
    initialChain: String = "",
    onBack: () -> Unit,
    onSave: (name: String, timeIso: String, carbs: Int, photoPath: String?, chain: String) -> Boolean,
    onSaved: () -> Unit,
) {
    var askPhoto by remember { mutableStateOf(false) }
    BackHandler(enabled = askPhoto) { askPhoto = false }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(initialName) }
    var carbs by remember { mutableStateOf(initialCarbs.filter { it.isDigit() }.take(3)) }
    var timeText by remember { mutableStateOf(formatSavedWhen(initialTimeIso)) }
    var photo by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    val ready = name.isNotBlank() && parseCarbCount(carbs) != null && !busy
    val ink = boardInk()
    val camera = androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { shot ->
        if (shot == null) return@rememberLauncherForActivityResult
        scope.launch {
            val path = withContext(Dispatchers.IO) { SavedMealPhotos.writeJpeg(context, shot) }
            if (!shot.isRecycled) shot.recycle()
            photo = path
        }
    }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val path = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let { SavedMealPhotos.writeBytes(context, it) }
            }
            photo = path
        }
    }
    LaunchedEffect(photo) {
        preview = withContext(Dispatchers.IO) { photo?.let { SavedMealPhotos.decode(context, it) } }
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(boardPaper())
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
    ) {
        BigTap("Back", filled = false, onClick = onBack)
        Spacer(Modifier.height(12.dp))
        Text("Save this meal", color = ink, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp)
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(250.dp)
                .border(1.5.dp, ink, RoundedCornerShape(20.dp))
                .background(LongboardColors.Dusk, RoundedCornerShape(20.dp))
                .clickable { askPhoto = true }
                .semantics { contentDescription = "Add a photo" },
            contentAlignment = Alignment.Center,
        ) {
            val shown = preview
            if (shown != null) {
                Image(shown.asImageBitmap(), contentDescription = "Meal photo", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Text("Add a photo", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 22.sp)
            }
        }
        if (askPhoto) {
            Spacer(Modifier.height(8.dp))
            BigTap("Take a photo", filled = true) { askPhoto = false; camera.launch(null) }
            Spacer(Modifier.height(8.dp))
            BigTap("Choose a photo", filled = true) { askPhoto = false; pick.launch("image/*") }
        }
        Spacer(Modifier.height(16.dp))
        BasicTextField(
            value = name,
            onValueChange = { name = it.take(80) },
            textStyle = TextStyle(color = ink, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 28.sp),
            cursorBrush = SolidColor(ink),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("saved-meal-name")
                .semantics { contentDescription = "Meal name" },
        )
        Spacer(Modifier.height(8.dp))
        BasicTextField(
            value = timeText,
            onValueChange = { timeText = it.take(40) },
            textStyle = TextStyle(color = ink, fontFamily = CairnSans, fontSize = 20.sp),
            cursorBrush = SolidColor(ink),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("saved-meal-time")
                .semantics { contentDescription = "Meal time" },
        )
        Spacer(Modifier.height(16.dp))
        Text("Your carb count", color = ink, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = carbs,
                onValueChange = { carbs = it.filter { ch -> ch.isDigit() }.take(3) },
                textStyle = TextStyle(color = ink, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 56.sp),
                cursorBrush = SolidColor(ink),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 64.dp)
                    .testTag("saved-meal-carbs")
                    .semantics { contentDescription = "Your carb count" },
            )
            Text("g", color = ink, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 32.sp)
        }
        Spacer(Modifier.height(12.dp))
        Text(SAVED_MEAL_HINT, color = ink, fontFamily = CairnSans, fontSize = 16.sp, lineHeight = 22.sp)
        Spacer(Modifier.height(16.dp))
        BigTap("Save meal", filled = true, enabled = ready, tag = "save-meal") {
            val grams = parseCarbCount(carbs) ?: return@BigTap
            if (name.isBlank() || busy) return@BigTap
            busy = true
            val whenIso = parseSavedWhen(timeText, initialTimeIso)
            val savedName = name.trim()
            val savedPhoto = photo
            scope.launch {
                val ok = withContext(Dispatchers.IO) { onSave(savedName, whenIso, grams, savedPhoto, initialChain) }
                busy = false
                if (ok) onSaved()
            }
        }
    }
}

@Composable
fun SavedMealDetail(
    row: UsualRow,
    onBack: () -> Unit,
    onReuse: () -> Unit,
    onRemove: () -> Unit,
) {
    val context = LocalContext.current
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(row.photoPath) {
        preview = withContext(Dispatchers.IO) { SavedMealPhotos.decode(context, row.photoPath) }
    }
    val ink = boardInk()
    val reuse = reuseSavedMeal(row)
    Column(
        Modifier
            .fillMaxSize()
            .background(boardPaper())
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
    ) {
        BigTap("Back", filled = false, onClick = onBack)
        Spacer(Modifier.height(12.dp))
        val shown = preview
        if (shown != null) {
            Image(
                shown.asImageBitmap(),
                contentDescription = "Meal photo",
                modifier = Modifier.fillMaxWidth().height(250.dp),
                contentScale = ContentScale.Crop,
            )
            Spacer(Modifier.height(12.dp))
        }
        Text(row.name, color = ink, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp)
        val whenText = row.mealTime?.let { formatSavedWhen(it) }
        if (whenText != null) {
            Text(whenText, color = ink, fontFamily = CairnSans, fontSize = 20.sp, modifier = Modifier.padding(top = 8.dp))
        }
        if (row.carbGrams != null) {
            Text("${row.carbGrams} g", color = ink, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 56.sp, modifier = Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(16.dp))
        if (reuse != null) BigTap("Use this count", filled = true, onClick = onReuse)
        Spacer(Modifier.height(8.dp))
        BigTap("Remove", filled = false, onClick = onRemove)
    }
}

@Composable
private fun BigTap(label: String, filled: Boolean, enabled: Boolean = true, tag: String? = null, onClick: () -> Unit) {
    val ink = if (filled) LongboardColors.NightIndigo else boardInk()
    val fill = if (filled) LongboardColors.PaleSky else LongboardColors.Dusk
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(fill, RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .then(if (tag == null) Modifier else Modifier.testTag(tag))
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = ink, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 18.sp)
    }
}
