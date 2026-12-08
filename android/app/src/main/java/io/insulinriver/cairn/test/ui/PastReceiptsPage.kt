package io.insulinriver.cairn.test.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.gmail.GeminiKeyStore
import io.insulinriver.cairn.test.gmail.PastReceiptInspection
import io.insulinriver.cairn.test.gmail.PastReceiptPreview
import io.insulinriver.cairn.test.gmail.emptyPastReceiptNote
import io.insulinriver.cairn.test.gmail.formatReceiptWhen
import io.insulinriver.cairn.test.gmail.inspectPastReceipt
import io.insulinriver.cairn.test.gmail.loadPastReceiptPreviews
import io.insulinriver.cairn.test.gmail.officialCarbTotal
import io.insulinriver.cairn.test.shadow.cardNotice
import io.insulinriver.cairn.test.shadow.cardTitle
import io.insulinriver.cairn.test.shadow.chainLabel
import io.insulinriver.cairn.test.shadow.chainOf
import io.insulinriver.cairn.test.shadow.mealAnswers
import io.insulinriver.cairn.test.shadow.senderDisplay
import io.insulinriver.cairn.test.store.ShadowBook
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import io.insulinriver.cairn.test.ui.theme.LongboardNotificationLook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun GeminiKeyRow() {
    val context = LocalContext.current
    var draft by remember { mutableStateOf("") }
    var note by remember { mutableStateOf(if (GeminiKeyStore(context).read() != null) "Saved on this phone." else "No Gemini key saved.") }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .border(1.dp, LongboardColors.PaleEdge16, RoundedCornerShape(24.dp))
            .background(LongboardColors.Dusk)
            .padding(16.dp),
    ) {
        Text("Gemini API key", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        Text("Used only for the cloud parser. It stays on this phone.", color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 14.sp)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            textStyle = TextStyle(color = LongboardColors.PaleSky, fontFamily = CairnSans, fontSize = 16.sp),
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = LongboardColors.NightIndigo,
                unfocusedContainerColor = LongboardColors.NightIndigo,
                cursorColor = LongboardColors.PaleSky,
                focusedBorderColor = LongboardColors.PaleEdge40,
                unfocusedBorderColor = LongboardColors.PaleEdge40,
                focusedTextColor = LongboardColors.PaleSky,
                unfocusedTextColor = LongboardColors.PaleSky,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .testTag("gemini-api-key"),
        )
        Spacer(Modifier.height(12.dp))
        PrimaryPill("Save Gemini key") {
            val saved = GeminiKeyStore(context).save(draft)
            draft = ""
            note = if (saved) "Saved on this phone." else "This phone couldn't store that key."
        }
        Spacer(Modifier.height(8.dp))
        Text(note, color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 14.sp)
    }
}

@Composable
fun PastReceiptsPage(
    onBack: () -> Unit,
    onInspected: (PastReceiptInspection) -> Unit = {},
    onReconnectGmail: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("Load recent receipts to inspect them on this phone.") }
    var rows by remember { mutableStateOf(emptyList<PastReceiptPreview>()) }
    var chain by remember { mutableStateOf<String?>("all") }
    var draft by remember { mutableStateOf("") }
    var applied by remember { mutableStateOf("") }
    var nextToken by remember { mutableStateOf<String?>(null) }
    var needsReconnect by remember { mutableStateOf(false) }
    var partialFooter by remember { mutableStateOf<String?>(null) }
    fun load(append: Boolean) {
        status = "Reading mail…"
        needsReconnect = false
        val token = if (append) nextToken else null
        val selected = chain
        val words = applied
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { loadPastReceiptPreviews(context, selected, words, token) }
            rows = (if (append) rows + loaded.items else loaded.items).takeLast(io.insulinriver.cairn.test.gmail.PAST_LIST_CAP)
            nextToken = loaded.nextPageToken
            needsReconnect = loaded.needsReconnect
            partialFooter = io.insulinriver.cairn.test.gmail.partialFailureFooter(loaded.partialFailedCount)
            status = loaded.errorNote ?: if (rows.isEmpty()) emptyPastReceiptNote(selected) else "Tap a receipt."
        }
    }
    val debug = DebugMode.enabled(context)
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        TextButton("Back", onBack)
        Text("Test past receipts", color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 22.sp)
        if (!debug) {
            Text("Debug mode is off.", color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 16.sp)
            return@Column
        }
        Spacer(Modifier.height(8.dp))
        Text(status, color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 16.sp)
        partialFooter?.let { footer ->
            Spacer(Modifier.height(4.dp))
            Text(footer, color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 14.sp)
        }
        if (needsReconnect) {
            Spacer(Modifier.height(8.dp))
            TextButton("Reconnect Gmail") {
                io.insulinriver.cairn.test.store.CredentialStore(context).setGmailScopeRevokeNeeded(true)
                onReconnectGmail?.invoke()
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("all" to "All", "wendys" to "Wendy's", "chick_fil_a" to "Chick-fil-A", "mcdonalds" to "McDonald's", "other" to "Other").forEach { (key, label) ->
                val on = chain == key
                Text(
                    label,
                    color = if (on) LongboardColors.NightIndigo else LongboardColors.Mist,
                    fontFamily = CairnSans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .background(if (on) LongboardColors.PaleSky else LongboardColors.Dusk, RoundedCornerShape(24.dp))
                        .clickable {
                            chain = key
                            load(append = false)
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("chain-$key"),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        BasicTextField(
            value = draft,
            onValueChange = { draft = it },
            textStyle = TextStyle(color = LongboardColors.PaleSky, fontFamily = CairnSans, fontSize = 18.sp),
            cursorBrush = SolidColor(LongboardColors.PaleSky),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .background(LongboardColors.SearchFill, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .testTag("receipt-search"),
            decorationBox = { inner ->
                if (draft.isEmpty()) {
                    Text("Search receipts, e.g. frosty", color = LongboardColors.Mist75, fontFamily = CairnSans, fontSize = 18.sp)
                }
                inner()
            },
        )
        TextButton("Search") {
            applied = draft
            load(append = false)
        }
        TextButton("Load recent receipts") { load(append = false) }
        rows.forEach { row ->
            Spacer(Modifier.height(8.dp))
            val place = chainOf(row.from)?.let { chainLabel(it) } ?: senderDisplay(row.from).ifBlank { "Restaurant" }
            val whenText = formatReceiptWhen(row.dateUtc)
            val extra = listOf(whenText, row.total).filter { !it.isNullOrBlank() }.joinToString(" · ")
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable {
                        status = "Reading receipt…"
                        scope.launch {
                            val result = withContext(Dispatchers.IO) { inspectPastReceipt(context, io.insulinriver.cairn.test.gmail.fetchPastReceiptBody(context, row)) }
                            status = "Tap a receipt."
                            DebugReceiptHold.show(result)
                            onInspected(result)
                        }
                    }
                    .testTag("past-${row.id}")
                    .padding(vertical = 8.dp),
            ) {
                Text(place, color = LongboardColors.PaleSky, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
                if (extra.isNotBlank()) {
                    Text(extra, color = LongboardColors.Mist, fontFamily = CairnSans, fontSize = 16.sp)
                }
                if (row.subject.isNotBlank()) {
                    Text(row.subject, color = LongboardColors.Mist75, fontFamily = CairnSans, fontSize = 16.sp)
                }
            }
        }
        if (!nextToken.isNullOrBlank()) {
            TextButton("Load more") { load(append = true) }
        }
    }
}

object DebugReceiptHold {
    var current by mutableStateOf<PastReceiptInspection?>(null)
        private set

    fun show(value: PastReceiptInspection) {
        current = value
    }
}

@Composable
fun DebugReceiptPage() {
    val receipt = DebugReceiptHold.current
    val dark = io.insulinriver.cairn.test.ui.theme.longboardDark()
    val ink = io.insulinriver.cairn.test.ui.theme.boardInk()
    val quiet = if (dark) LongboardColors.Mist75 else LongboardColors.NightIndigo
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
            .testTag("debug-receipt"),
    ) {
        Text("Debug", color = ink, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 28.sp)
        Spacer(Modifier.height(12.dp))
        if (receipt == null) {
            Text(
                "Tap a receipt in Settings > Test past receipts to see it here.",
                color = ink,
                fontFamily = CairnSans,
                fontSize = 20.sp,
            )
            return@Column
        }
        Text(receipt.title, color = ink, fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 28.sp)
        if (receipt.whenText.isNotBlank()) {
            Text(receipt.whenText, color = quiet, fontFamily = CairnSans, fontSize = 18.sp)
        }
        Spacer(Modifier.height(16.dp))
        val row = receipt.decision
        if (row == null) {
            receipt.items.forEach { item ->
                Text(item.name, color = ink, fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = 22.sp)
                Text(
                    if (item.carbsG == null) "Qty ${item.qty} · Count yourself" else "Qty ${item.qty} · ${item.carbsG} g",
                    color = ink,
                    fontFamily = CairnSans,
                    fontSize = 22.sp,
                )
                if (item.rawLine.isNotBlank() && item.rawLine != item.name) {
                    Text(item.rawLine, color = quiet, fontFamily = CairnSans, fontSize = 14.sp)
                }
                Spacer(Modifier.height(12.dp))
            }
            val total = officialCarbTotal(receipt.items)
            Text(
                if (total == null) "Total carbs: Count yourself" else "Total carbs: $total g",
                color = ink,
                fontFamily = CairnSans,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
            )
            val skipped = receipt.items.count { it.carbsG == null }
            if (skipped > 0) {
                Text(
                    "Some items say Count yourself and are not in the total.",
                    color = quiet,
                    fontFamily = CairnSans,
                    fontSize = 16.sp,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "${receipt.path} · ${receipt.confidence}",
                color = quiet,
                fontFamily = CairnSans,
                fontSize = 14.sp,
            )
            return@Column
        }
        val notice = cardNotice(cardTitle(row), ShadowBook.usualOf(row), receipt.assessed)
        Row(
            Modifier.fillMaxWidth().testTag("debug-notice"),
            verticalAlignment = Alignment.Top,
        ) {
            Image(
                painter = painterResource(LongboardNotificationLook.smallIcon()),
                contentDescription = "Longboard",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    LongboardNotificationLook.title(notice.title),
                    color = ink,
                    fontFamily = CairnSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
                Text(
                    LongboardNotificationLook.text(notice.text),
                    color = ink,
                    fontFamily = CairnSans,
                    fontSize = 22.sp,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        val parents = receipt.mealLines.filter { it.parent == null }
        val counted = officialGrams(mealTiles(parents, mealAnswers(row, parents)))
        if (counted == null) {
            val total = officialCarbTotal(receipt.items)
            Text(
                if (total == null) "Total carbs: Count yourself" else "Total carbs: $total g",
                color = ink,
                fontFamily = CairnSans,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
            )
            Spacer(Modifier.height(16.dp))
        }
        Box(Modifier.fillMaxWidth().height(720.dp).testTag("debug-meal")) {
            PictorialMeal(
                row,
                receipt.mealLines.filter { it.parent == null },
                onChoice = {},
                onBack = {},
                showTestPill = false,
                logoRefresh = 0,
                readOnly = true,
            )
        }
        var rawOpen by remember(row.id) { mutableStateOf(false) }
        TextButton(if (rawOpen) "Hide raw lines" else "Raw lines") { rawOpen = !rawOpen }
        if (rawOpen) {
            Column(Modifier.fillMaxWidth().testTag("debug-raw-lines")) {
                val order = receipt.assessed?.order
                if (order != null) {
                    order.items.forEach { item ->
                        val price = item.priceCents?.let { cents ->
                            "$" + (cents / 100) + "." + (cents % 100).toString().padStart(2, '0')
                        }.orEmpty()
                        Text(
                            "${item.qty} ${item.name} $price".trim(),
                            color = ink,
                            fontFamily = CairnSans,
                            fontSize = 16.sp,
                        )
                        item.modifiers.forEach { mod ->
                            Text(
                                "  ${mod.text}",
                                color = quiet,
                                fontFamily = CairnSans,
                                fontSize = 14.sp,
                            )
                        }
                    }
                }
                if (receipt.rawBody.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(receipt.rawBody, color = quiet, fontFamily = CairnSans, fontSize = 12.sp)
                }
                Text(
                    "${receipt.path} · ${receipt.key1Status.ifBlank { receipt.confidence }}",
                    color = quiet,
                    fontFamily = CairnSans,
                    fontSize = 14.sp,
                )
            }
        }
    }
}
