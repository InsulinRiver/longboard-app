package io.insulinriver.cairn.test.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.aaps.openSavedAaps
import io.insulinriver.cairn.test.read.CANNOT_CHECK
import io.insulinriver.cairn.test.shadow.UNREADABLE
import io.insulinriver.cairn.test.read.EstimateSession
import io.insulinriver.cairn.test.read.ReceiptCaptureActivity
import io.insulinriver.cairn.test.read.ReceiptKind
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import io.insulinriver.cairn.test.ui.theme.boardInk
import io.insulinriver.cairn.test.read.confirmPrompt
import io.insulinriver.cairn.test.read.decodeMeals
import io.insulinriver.cairn.test.read.earlierMeal
import io.insulinriver.cairn.test.read.encodeMeals
import io.insulinriver.cairn.test.read.fingerprintOf
import io.insulinriver.cairn.test.read.decodeEstimate
import io.insulinriver.cairn.test.read.encodeEstimate
import io.insulinriver.cairn.test.read.groupsOf
import io.insulinriver.cairn.test.read.lastTimeLine
import io.insulinriver.cairn.test.read.shownOfficial
import io.insulinriver.cairn.test.read.persistedReceipt
import io.insulinriver.cairn.test.read.readReceipt
import io.insulinriver.cairn.test.read.ReceiptRead
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.insulinriver.cairn.test.read.saveLearned
import io.insulinriver.cairn.test.read.toggleGroup
import io.insulinriver.cairn.test.store.ShadowBook
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Paste or an in-app photo.
 * Official cited grams are shown on their own, including before a dose.
 * Cairn's estimate stays hidden until the user confirms they entered carbs in AAPS. SHOW_BEFORE_DOSE stays false and applies only to that estimate.
 */
@Composable
fun ReceiptPanel(onOpenAaps: () -> Unit = {}) {
    val context = LocalContext.current
    val store = remember { ShadowBook(context) }
    var meals by remember { mutableStateOf(decodeMeals(store.learnedJson().orEmpty())) }
    var paste by remember { mutableStateOf("") }
    var redacted by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(ReceiptKind.EMAIL) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var answers by remember { mutableStateOf(mapOf<String, String>()) }
    var drafts by remember { mutableStateOf(mapOf<String, String>()) }
    var gramsText by remember { mutableStateOf("") }
    var pendingGrams by remember { mutableStateOf<Int?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var opened by remember { mutableStateOf<Pair<String, String>?>(null) }
    var attempted by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    var allItems by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var read by remember { mutableStateOf<ReceiptRead?>(null) }
    var failed by remember { mutableStateOf(false) }
    val session = remember { EstimateSession().also { it.restore(decodeEstimate(store.estimateJson())) } }
    val citations = remember { store.officialCitations() }
    fun show(text: String, next: ReceiptKind) {
        attempted = true
        redacted = text
        kind = next
        paste = text
        selected = emptySet()
        allItems = false
        answers = emptyMap()
        drafts = emptyMap()
        pendingGrams = null
        opened = null
        gramsText = ""
        note = null
    }
    LaunchedEffect(attempted, redacted, kind, answers) {
        if (!attempted || redacted.isBlank()) {
            read = null
            failed = false
            reading = false
            return@LaunchedEffect
        }
        reading = true
        val result = withContext(Dispatchers.IO) {
            try {
                readReceipt(cleanReceiptTextForReader(redacted), kind, citations, answers, emptySet()) to false
            } catch (_: Exception) {
                null to true
            }
        }
        read = result.first
        failed = result.second
        reading = false
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        show(persistedReceipt(result.data?.getStringExtra(ReceiptCaptureActivity.EXTRA_TEXT).orEmpty()), ReceiptKind.PHOTO)
    }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = LongboardColors.SearchFill,
        unfocusedContainerColor = LongboardColors.SearchFill,
        cursorColor = LongboardColors.PaleSky,
        focusedBorderColor = LongboardColors.PaleEdge40,
        unfocusedBorderColor = LongboardColors.PaleEdge40,
        focusedTextColor = LongboardColors.Mist,
        unfocusedTextColor = LongboardColors.Mist,
    )
    val clipboard = LocalClipboardManager.current
    Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ReceiptActionCard("Take photo", LongboardColors.WarmApricot, Modifier.weight(1f)) {
                camera.launch(Intent(context, ReceiptCaptureActivity::class.java))
            }
            ReceiptActionCard("Paste mail", LongboardColors.SoftRose, Modifier.weight(1f)) { open = true }
        }
        if (open) Dialog(onDismissRequest = { open = false }) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(LongboardColors.Dusk, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
        Box(Modifier.size(width = 36.dp, height = 4.dp).background(LongboardColors.Mist75, RoundedCornerShape(2.dp)))
        Text("Paste receipt mail", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 24.sp)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = paste,
            onValueChange = { paste = it },
            modifier = Modifier.fillMaxWidth().testTag("receipt-paste"),
            textStyle = TextStyle(color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 16.sp),
            placeholder = { Text("Paste a receipt", color = LongboardColors.Mist75, fontFamily = CairnSans, fontSize = 16.sp) },
            colors = fieldColors,
            shape = RoundedCornerShape(16.dp),
        )
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .height(40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(LongboardColors.NightIndigo)
                .border(1.dp, LongboardColors.PaleEdge40, RoundedCornerShape(20.dp))
                .clickable {
                    clipboard.getText()?.text?.let { paste = it }
                }
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("Paste from clipboard", color = LongboardColors.Mist, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { show(persistedReceipt(paste), ReceiptKind.EMAIL) },
            modifier = Modifier.fillMaxWidth().height(64.dp),
            shape = RoundedCornerShape(32.dp),
            colors = ButtonDefaults.buttonColors(containerColor = LongboardColors.PaleSky, contentColor = LongboardColors.NightIndigo),
        ) {
            Text("Read receipt", fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        }
        }
        }
        if (reading) {
            Text("Reading receipt…", color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 16.sp)
            return@Column
        }
        val currentRead = read
        if (attempted && (failed || currentRead == null || currentRead.lines.isEmpty())) {
            Text(UNREADABLE, color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 15.sp)
            return@Column
        }
        val current = read ?: return@Column
        val estimate = current.carbGrams?.let { kotlin.math.round(it).toInt() }
        if (session.receiptId != current.receiptId) {
            session.open(current.receiptId, selected, estimate, "bundled")
        } else if (session.claimKey() != selected.toList().sorted().joinToString(",") || session.record?.estimate != estimate) {
            session.changeGroups(selected, estimate, "bundled")
        }
        val via = if (kind == ReceiptKind.PHOTO) "photo of receipt" else "pasted email"
        Text(listOfNotNull(current.merchant, current.printedTime, via).joinToString(", "), color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 14.sp)
        if (current.lines.isEmpty()) {
            Text(UNREADABLE, color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 15.sp)
            return@Column
        }
        current.lines.forEach { line ->
            val mark = if (line.questions.isNotEmpty() || line.qty == null) " (not sure)" else ""
            Text("${line.name}$mark", color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 15.sp)
        }
        current.questions.forEach { q ->
            Text(q.prompt, color = Plum, fontFamily = CairnSans, fontSize = 14.sp)
            BasicTextField(
                value = drafts[q.id].orEmpty(),
                onValueChange = { drafts = drafts + (q.id to it) },
                textStyle = TextStyle(color = LongboardColors.Mist, fontFamily = CairnSans),
                cursorBrush = SolidColor(Plum),
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            )
            TextButton("Answer") { answers = answers + (q.id to drafts[q.id].orEmpty()) }
            if (q.kind == "qty") TextButton("Not an item") { answers = answers + (q.id to "Not an item") }
        }
        val groups = groupsOf(current)
        groups.forEach { group ->
            val on = group.id in selected
            TextButton((if (on) "Selected " else "") + group.label) {
                selected = toggleGroup(selected, group.id, groups)
                session.changeGroups(selected, null, "bundled")
            }
        }
        TextButton("Both/All") {
            allItems = true
            selected = toggleGroup(selected, "both-all", groups)
            session.changeGroups(groups.map { it.id }.toSet(), null, "bundled")
        }
        val chosen = if (allItems) groups.map { it.id }.toSet() else selected
        val board = shownOfficial(current.lines, current.merchant, citations, current.questions.isNotEmpty(), chosen)
        board.lines.forEach { Text(it, color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 15.sp) }
        if (current.questions.isEmpty()) board.totalText?.let { Text(it, color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 16.sp) }
        board.note?.let { Text(it, color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 14.sp) }
        board.label?.let { Text(it, color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 13.sp) }
        if (current.carbText == io.insulinriver.cairn.test.read.SUBTOTAL_MISMATCH) {
            Text(current.carbText, color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 15.sp)
        }
        session.visibleText()?.let { Text(it, color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 14.sp) }
        val itemKey = selected.toList().sorted().joinToString(",")
        earlierMeal(meals, current.merchant.orEmpty(), itemKey, current.receiptId)?.let { prior ->
            Text(lastTimeLine(prior.grams, prior.at), color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 14.sp)
        }
        BasicTextField(
            value = gramsText,
            onValueChange = { gramsText = it.filter { ch -> ch.isDigit() } },
            textStyle = TextStyle(color = LongboardColors.Mist, fontFamily = CairnSans),
            cursorBrush = SolidColor(Plum),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        if (fingerprintOf(current) == null) {
            Text(CANNOT_CHECK, color = Plum, fontFamily = CairnSans, fontSize = 14.sp)
        }
        TextButton("Review grams") {
            if (selected.isEmpty()) return@TextButton
            val g = gramsText.toIntOrNull()
            if (g != null && g in 1..500) pendingGrams = g
        }
        val pending = pendingGrams
        if (pending != null) {
            Text(confirmPrompt(pending), color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 14.sp)
            TextButton("Save this") {
                if (selected.isEmpty()) return@TextButton
                val at = ZonedDateTime.now(ZoneId.systemDefault())
                val result = saveLearned(current, meals, pending, itemKey, at)
                meals = result.meals
                store.saveLearnedJson(encodeMeals(meals))
                note = result.note
                if (result.writeEstimate) {
                    val showedOfficial = board.lines.any { it.contains(" g") } || board.totalText != null
                    session.saveGrams(pending, at.toInstant().toEpochMilli(), "bundled", estimate)
                    val kept = session.record
                    if (kept != null) store.saveEstimateJson(encodeEstimate(kept.copy(shownPreDose = showedOfficial)))
                }
                pendingGrams = null
            }
            TextButton("Change") { pendingGrams = null }
        }
        TextButton("Open AAPS") {
            val ok = if (context is Activity) openSavedAaps(context) else false
            if (ok) opened = current.receiptId to session.claimKey()
            if (ok) onOpenAaps()
        }
        if (opened == current.receiptId to session.claimKey()) {
            TextButton("I've entered this in AAPS") { session.confirmDose(System.currentTimeMillis()) }
        }
        note?.let { Text(it, color = Plum, fontFamily = CairnSans, fontSize = 14.sp) }
    }
}

@Composable
internal fun PastelIcon(kind: String, fill: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    val ink = LongboardColors.NightIndigo
    Box(modifier.background(fill, CircleShape), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(9.dp)) {
            val stroke = Stroke(width = size.minDimension * 0.12f, cap = StrokeCap.Round)
            val w = size.width
            val h = size.height
            when (kind) {
                "mail" -> {
                    drawRoundRect(
                        ink,
                        topLeft = Offset(w * 0.06f, h * 0.18f),
                        size = Size(w * 0.88f, h * 0.64f),
                        cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                        style = stroke,
                    )
                    drawLine(ink, Offset(w * 0.12f, h * 0.28f), Offset(w * 0.5f, h * 0.58f), stroke.width, StrokeCap.Round)
                    drawLine(ink, Offset(w * 0.88f, h * 0.28f), Offset(w * 0.5f, h * 0.58f), stroke.width, StrokeCap.Round)
                }
                "store" -> {
                    drawLine(ink, Offset(w * 0.15f, h * 0.42f), Offset(w * 0.5f, h * 0.12f), stroke.width, StrokeCap.Round)
                    drawLine(ink, Offset(w * 0.85f, h * 0.42f), Offset(w * 0.5f, h * 0.12f), stroke.width, StrokeCap.Round)
                    drawRoundRect(
                        ink,
                        topLeft = Offset(w * 0.22f, h * 0.42f),
                        size = Size(w * 0.56f, h * 0.46f),
                        cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
                        style = stroke,
                    )
                }
                else -> {
                    drawRoundRect(
                        ink,
                        topLeft = Offset(w * 0.08f, h * 0.28f),
                        size = Size(w * 0.84f, h * 0.58f),
                        cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                        style = stroke,
                    )
                    drawCircle(ink, radius = w * 0.16f, center = Offset(w * 0.5f, h * 0.56f), style = stroke)
                    drawLine(ink, Offset(w * 0.28f, h * 0.28f), Offset(w * 0.38f, h * 0.14f), stroke.width, StrokeCap.Round)
                    drawLine(ink, Offset(w * 0.38f, h * 0.14f), Offset(w * 0.62f, h * 0.14f), stroke.width, StrokeCap.Round)
                }
            }
        }
    }
}

@Composable
private fun ReceiptActionCard(label: String, badge: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .heightIn(min = 96.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(LongboardColors.NightIndigo)
            .border(1.dp, LongboardColors.PaleEdge16, RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(12.dp)
            .testTag(if (label == "Paste mail") "paste-mail" else "take-photo"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        PastelIcon(if (label == "Paste mail") "mail" else "camera", badge, Modifier.size(44.dp))
        Spacer(Modifier.height(8.dp))
        Text(label, color = LongboardColors.Mist, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1)
    }
}

private const val PANEL_REDACTED = "[redacted]"

private val PANEL_BARE_PRICE = Regex("""^\s*[-+]?\s*\$?\s*\d+\.\d{2}\s*$""")
private val PANEL_MASK_ONLY = Regex("""^[xX*#•\-_=.:/\s]+$""")
private val PANEL_TERMINAL_NOISE = Regex(
    """(?i)^(?:app(?:lication)?\s*#?|appr(?:oval)?(?:\s*code|\s*#)?|approved|aid|seq(?:\s*#|uence)?|""" +
        """auth(?:orization)?(?:\s*code|\s*#)?|ref(?:\s*#|erence)?|batch(?:\s*#)?|term(?:inal)?(?:\s*id|\s*#)?|""" +
        """tid|mid|merchant\s*id|store\s*#|trans(?:action)?(?:\s*type|\s*id|\s*#)?|entry(?:\s*method)?|""" +
        """chip(?:\s*read)?|contactless|tvr|tsi|atc|tc|arqc|iad|cvm|pin\s*verified|resp(?:onse)?|host|""" +
        """trace(?:\s*#)?|invoice(?:\s*#)?|inv\s*#|payment\s*id|pay\s*id|sale|purchase|check\s*#|table\s+\d+|""" +
        """ordered|server|cashier|cardholder|cardmember|guest|customer\s*copy|merchant\s*copy|""" +
        """receipt\s*#|amount|amt|tender(?:ed)?|emv|icc|arc|cryptogram|""" +
        """issuer|verified\s*by|no\s*signature|signature(?=\s*:|\s*$|\s+\[redacted]))(?:\s*[:#\-]|\s|$)""",
)
private val PANEL_STREET_ADDRESS = Regex(
    """(?i)(?:^\d{1,6}\s+[A-Za-z0-9.'\-\s]+\b(?:blvd|boulevard|st|street|ave|avenue|rd|road|dr|drive|way|ln|lane|pkwy|parkway|hwy|highway|ct|court|pl|place|cir|circle|trl|trail|ter|terrace|loop)\.?(?:\s|$))|""" +
        """(?:\b(?:blvd|boulevard|ave|avenue|pkwy|parkway|hwy|highway)\.?\s*$)""",
)
private val PANEL_CITY_STATE_ZIP = Regex("""(?i)^[A-Za-z.\s]+,\s*[A-Z]{2}\s+\d{5}(?:-\d{4})?$""")
private val PANEL_PHONE = Regex("""^(?:\+?1[\s.-]?)?\(?\d{3}\)?[\s.-]?\d{3}[\s.-]?\d{4}$""")
private val PANEL_URL_OR_EMAIL = Regex("""(?i)(?:https?://|www\.|@\S+\.\S+|\b\S+\.(?:com|net|org|io)\b)""")
private val PANEL_TWO_PRICE_ITEM = Regex("""^(\d{1,3})\s*[xX×]?\s+(.+?)\s+\$?(\d+\.\d{2})\s+\$?(\d+\.\d{2})$""")
private val PANEL_ONE_PRICE_ITEM = Regex("""^(\d{1,3})\s*[xX×]?\s+(.+?)\s+\$?(\d+\.\d{2})$""")
private val PANEL_LABELED_MONEY = Regex("""(?i)^(subtotal|sales\s+tax|tax(?:\s+amount)?|tip|gratuity|grand\s+total|total(?:\s+due)?)\s*:?\s+\$(\d+\.\d{2})$""")
private val PANEL_PRICED_MOD = Regex("""^(?:[-•*]\s*)?((?:add|extra|no|remove|light|sub)\b.+?)\s*\+?\s*\$?(\d+\.\d{2})$""", RegexOption.IGNORE_CASE)

private fun panelCents(token: String): Int? {
    val parts = token.split('.')
    if (parts.size != 2 || parts[1].length != 2) return null
    val dollars = parts[0].toIntOrNull() ?: return null
    val cents = parts[1].toIntOrNull() ?: return null
    return dollars * 100 + cents
}

private fun formatPanelCents(cents: Int): String = "%d.%02d".format(java.util.Locale.US, cents / 100, cents % 100)

private fun isPanelNoiseLine(line: String): Boolean {
    val t = line.trim()
    if (t.isEmpty()) return true
    if (PANEL_BARE_PRICE.matches(t)) return true
    if (PANEL_TERMINAL_NOISE.containsMatchIn(t)) return true
    if (PANEL_STREET_ADDRESS.containsMatchIn(t) || PANEL_CITY_STATE_ZIP.matches(t) || PANEL_PHONE.matches(t)) return true
    if (!t.startsWith("From:", true) && PANEL_URL_OR_EMAIL.containsMatchIn(t)) return true
    val withoutRedacted = t.replace(PANEL_REDACTED, " ").trim()
    if (withoutRedacted.isNotEmpty() && PANEL_MASK_ONLY.matches(withoutRedacted)) return true
    if (withoutRedacted.isNotEmpty() && !withoutRedacted.contains(' ') && !Regex("""\d+\.\d{2}\s*$""").containsMatchIn(t)) {
        val digits = withoutRedacted.count { it.isDigit() }
        val letters = withoutRedacted.count { it.isLetter() }
        if (digits >= 2 && letters >= 2 && withoutRedacted.length >= 6) return true
    }
    return false
}

/**
 * Cleans OCR/pasted receipt text before ReadRules runs:
 * drops EMV payment-terminal noise, street addresses, and bare price columns,
 * normalizes $ prices, and folds priced modifiers onto the preceding item price.
 */
internal fun cleanReceiptTextForReader(raw: String): String {
    val out = mutableListOf<String>()
    var lastItemIndex = -1
    var lastItemPrefix = ""
    var lastItemCents: Int? = null
    for (rawLine in raw.replace("\r\n", "\n").split('\n')) {
        val line = rawLine.trim()
        if (line.isEmpty() || isPanelNoiseLine(line)) continue
        val labeled = PANEL_LABELED_MONEY.matchEntire(line)
        if (labeled != null) {
            out += "${labeled.groupValues[1].trim()} ${labeled.groupValues[2]}"
            lastItemIndex = -1
            continue
        }
        val pricedMod = PANEL_PRICED_MOD.matchEntire(line)
        if (pricedMod != null && lastItemIndex >= 0 && lastItemCents != null) {
            val extra = panelCents(pricedMod.groupValues[2])
            if (extra != null) {
                val updated = lastItemCents + extra
                lastItemCents = updated
                out[lastItemIndex] = "$lastItemPrefix ${formatPanelCents(updated)}"
                out += pricedMod.groupValues[1].trim()
                continue
            }
        }
        val two = PANEL_TWO_PRICE_ITEM.matchEntire(line)
        if (two != null) {
            val normalized = "${two.groupValues[1]} ${two.groupValues[2].trim()} ${two.groupValues[3]} ${two.groupValues[4]}"
            lastItemIndex = out.size
            lastItemPrefix = "${two.groupValues[1]} ${two.groupValues[2].trim()}"
            lastItemCents = panelCents(two.groupValues[4])
            out += normalized
            continue
        }
        val one = PANEL_ONE_PRICE_ITEM.matchEntire(line)
        if (one != null) {
            val prefix = "${one.groupValues[1]} ${one.groupValues[2].trim()}"
            lastItemIndex = out.size
            lastItemPrefix = prefix
            lastItemCents = panelCents(one.groupValues[3])
            out += "$prefix ${one.groupValues[3]}"
            continue
        }
        out += line
    }
    return out.joinToString("\n")
}

