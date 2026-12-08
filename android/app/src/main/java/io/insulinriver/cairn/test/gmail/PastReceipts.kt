package io.insulinriver.cairn.test.gmail

import android.content.Context
import io.insulinriver.cairn.test.shadow.Assessed
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.shadow.chainOf
import io.insulinriver.cairn.test.shadow.installAbbrevCsv
import io.insulinriver.cairn.test.shadow.interpretReceipt
import io.insulinriver.cairn.test.shadow.loadItemMap
import io.insulinriver.cairn.test.shadow.loadModifierMap
import io.insulinriver.cairn.test.shadow.loadNutrition
import io.insulinriver.cairn.test.shadow.loadOfficialCatalog
import io.insulinriver.cairn.test.shadow.productionCatalogKey1
import io.insulinriver.cairn.test.shadow.senderDisplay
import io.insulinriver.cairn.test.store.CredentialStore

data class PastReceiptPreview(
    val id: String,
    val from: String,
    val subject: String,
    val body: String,
    val html: String?,
    val dateUtc: String? = null,
    val total: String? = null,
)

data class PastReceiptItemView(
    val name: String,
    val qty: Int,
    val carbsG: Int?,
    val rawLine: String,
)

data class PastReceiptInspection(
    val title: String,
    val logo: String,
    val path: String,
    val confidence: String,
    val lines: List<String>,
    val whenText: String = "",
    val items: List<PastReceiptItemView> = emptyList(),
    val decision: DecisionRow? = null,
    val mealLines: List<FoodLine> = emptyList(),
    val assessed: Assessed? = null,
    val rawBody: String = "",
    val key1Status: String = "",
)

fun officialCarbTotal(items: List<PastReceiptItemView>): Int? {
    val known = items.mapNotNull { row -> row.carbsG?.times(row.qty) }
    return known.takeIf { it.isNotEmpty() }?.sum()
}

data class PastReceiptsLoadResult(
    val items: List<PastReceiptPreview>,
    val errorNote: String?,
    val nextPageToken: String? = null,
    val needsReconnect: Boolean = false,
    val partialFailedCount: Int = 0,
)

/** Tests set this so the screen never opens a Gmail connection. */
var pastReceiptOverride: (() -> List<PastReceiptPreview>)? = null

private val RESTAURANT_FROM = listOf(
    "mcdonalds", "wendys", "chick-fil-a", "chickfila", "burgerking", "bk.com",
    "sonic", "starbucks", "tacobell", "taco-bell",
)

private val DELIVERY_FROM = listOf(
    "doordash", "ubereats", "grubhub", "postmates", "seamless", "chownow", "toasttab", "instacart",
)

private val PAST_DENY = listOf("amazon", "apple.com", "itunes.com", "paypal", "venmo")

fun pastReceiptsQuery(chain: String?, text: String?): String {
    val froms = when (chain) {
        "wendys" -> listOf("wendys")
        "mcdonalds" -> listOf("mcdonalds")
        "chick_fil_a" -> listOf("chick-fil-a", "chickfila")
        "other" -> RESTAURANT_FROM.filter { it != "mcdonalds" && it != "wendys" && it != "chick-fil-a" && it != "chickfila" } + DELIVERY_FROM
        else -> RESTAURANT_FROM + DELIVERY_FROM
    }
    val fromQuery = froms.joinToString(" OR ") { "from:$it" }
    val deny = PAST_DENY.joinToString(" ") { "-from:$it" }
    val extra = text?.trim()?.takeIf { it.isNotEmpty() }?.let { " ${gmailQuote(it)}" }.orEmpty()
    return "newer_than:365d -in:sent -in:chat $deny ($fromQuery)$extra"
}

fun gmailQuote(text: String): String {
    val flat = text.replace(Regex("[\\r\\n\"]"), " ").replace(Regex("\\s+"), " ").trim()
    return "\"$flat\""
}

fun keepsPastReceipt(from: String, chain: String? = null): Boolean {
    val mapped = chainOf(from)
    val delivery = isDeliverySender(from)
    if (mapped == null && !delivery) return false
    return when (chain) {
        null, "", "all" -> true
        "wendys", "mcdonalds", "chick_fil_a" -> mapped == chain
        "other" -> delivery || (mapped != null && mapped != "wendys" && mapped != "mcdonalds" && mapped != "chick_fil_a")
        else -> mapped == chain
    }
}

fun emptyPastReceiptNote(chain: String?): String = when (chain) {
    "wendys" -> "No Wendy's receipts found in the last year."
    "mcdonalds" -> "No McDonald's receipts found in the last year."
    "chick_fil_a" -> "No Chick-fil-A receipts found in the last year."
    "other" -> "No other restaurant receipts found in the last year."
    else -> "No restaurant receipts found in the last year."
}

fun snippetTotal(body: String): String? {
    val line = body.lineSequence().map { it.trim() }.firstOrNull { row ->
        row.startsWith("total", ignoreCase = true) || row.startsWith("subtotal", ignoreCase = true)
    } ?: return null
    val money = Regex("""\$?\d+\.\d{2}""").find(line)?.value ?: return null
    return if (money.startsWith("$")) money else "$$money"
}

fun formatReceiptWhen(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    val instant = runCatching { java.time.Instant.parse(raw) }.getOrNull()
        ?: runCatching {
            java.time.ZonedDateTime.parse(raw, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()
        }.getOrNull()
        ?: return ""
    val local = instant.atZone(java.time.ZoneId.systemDefault())
    return java.time.format.DateTimeFormatter.ofPattern("EEE MMM d, h:mm a", java.util.Locale.US).format(local)
}

private fun isDeliverySender(from: String): Boolean {
    val s = from.lowercase(java.util.Locale.US)
    return DELIVERY_FROM.any { s.contains(it) }
}

private fun classifyResult403(r: io.insulinriver.cairn.test.net.GetResult): Gmail403Kind? =
    classify403(r.code, r.remoteStatus, r.remoteReason, null)

fun partialFailureFooter(failedCount: Int): String? = when {
    failedCount <= 0 -> null
    failedCount == 1 -> "Couldn't read 1 of these emails."
    else -> "Couldn't read $failedCount of these emails."
}

fun loadPastReceiptsWith(
    session: Gmail403Session,
    get: (url: String, token: String) -> io.insulinriver.cairn.test.net.GetResult,
    query: String,
    chain: String?,
    pageToken: String?,
    onPullReport: (PullReport) -> Unit = {},
): PastReceiptsLoadResult {
    return when (
        val listed = session.use(
            call = { token -> get(messagesListUrl(query, pageToken), token) },
            unauthorized = { it.code == 401 },
            forbidden = ::classifyResult403,
        )
    ) {
        is UseResult.NeedsReconnect -> {
            DiagLog.record("past_receipts needs_reconnect")
            PastReceiptsLoadResult(emptyList(), RECONNECT_MESSAGE, needsReconnect = true)
        }
        is UseResult.NotConnected -> {
            DiagLog.record("past_receipts not_connected")
            PastReceiptsLoadResult(emptyList(), RECONNECT_MESSAGE, needsReconnect = true)
        }
        is UseResult.Failed -> {
            DiagLog.record("past_receipts failed")
            PastReceiptsLoadResult(emptyList(), listed.message.ifBlank { "Longboard couldn't finish reading Gmail." })
        }
        is UseResult.Ready -> readListedMessagesWith(session, get, listed.value, chain, onPullReport)
    }
}

private fun readListedMessagesWith(
    session: Gmail403Session,
    get: (url: String, token: String) -> io.insulinriver.cairn.test.net.GetResult,
    page: io.insulinriver.cairn.test.net.GetResult,
    chain: String?,
    onPullReport: (PullReport) -> Unit,
): PastReceiptsLoadResult {
    if (page.code !in 200..299) {
        DiagLog.record("past_receipts http status=${page.code}")
        val report = PullReport(emptyList(), emptyList(), 0, 0, failed = true).withListResult(page)
        onPullReport(report)
        val words = describeMailFailure(report)
        val needReconnect = classifyResult403(page) in setOf(Gmail403Kind.SCOPE, Gmail403Kind.UNKNOWN)
        return PastReceiptsLoadResult(emptyList(), words.sentence, needsReconnect = needReconnect)
    }
    val listed = parseMessageListPage(page.body)
    val refs = listed.messages.take(20)
    val messages = ArrayList<PastReceiptPreview>()
    var problem: String? = null
    var failedCount = 0
    for (ref in refs) {
        when (
            val got = session.use(
                call = { token -> get(messageMetaUrl(ref.id), token) },
                unauthorized = { it.code == 401 },
                forbidden = ::classifyResult403,
            )
        ) {
            is UseResult.NeedsReconnect -> {
                DiagLog.record("past_receipts needs_reconnect")
                return PastReceiptsLoadResult(messages, RECONNECT_MESSAGE, listed.nextPageToken, needsReconnect = true, partialFailedCount = failedCount)
            }
            is UseResult.NotConnected -> {
                DiagLog.record("past_receipts not_connected")
                return PastReceiptsLoadResult(messages, RECONNECT_MESSAGE, listed.nextPageToken, needsReconnect = true, partialFailedCount = failedCount)
            }
            is UseResult.Failed -> {
                DiagLog.record("past_receipts failed")
                failedCount += 1
                problem = got.message.ifBlank { "Longboard couldn't finish reading Gmail." }
            }
            is UseResult.Ready -> {
                val body = got.value
                if (body.code !in 200..299) {
                    DiagLog.record("past_receipts http status=${body.code}")
                    val report = PullReport(emptyList(), emptyList(), 0, refs.size, failed = true).withListResult(body)
                    onPullReport(report)
                    val words = describeMailFailure(report)
                    val kind = classifyResult403(body)
                    if (kind == Gmail403Kind.API_DISABLED || kind == Gmail403Kind.RATE_LIMIT || kind == Gmail403Kind.DAILY_LIMIT || kind == Gmail403Kind.ACCOUNT_POLICY) {
                        return PastReceiptsLoadResult(messages, words.sentence, listed.nextPageToken, partialFailedCount = failedCount)
                    }
                    failedCount += 1
                    problem = words.sentence
                    continue
                }
                val message = parseMessageMeta(body.body) ?: continue
                if (!keepsPastReceipt(message.from, chain)) continue
                messages += PastReceiptPreview(
                    message.id,
                    message.from,
                    message.subject,
                    "",
                    null,
                    message.dateUtc,
                    snippetTotal(messageSnippet(body.body)),
                )
            }
        }
    }
    return PastReceiptsLoadResult(
        items = messages,
        errorNote = if (messages.isEmpty()) problem else null,
        nextPageToken = listed.nextPageToken,
        partialFailedCount = failedCount,
    )
}

fun loadPastReceiptPreviews(
    context: Context,
    chain: String? = null,
    text: String? = null,
    pageToken: String? = null,
): PastReceiptsLoadResult {
    pastReceiptOverride?.let { return PastReceiptsLoadResult(it(), null) }
    return try {
        val store = CredentialStore(context)
        if (!store.gmailGranted()) {
            DiagLog.record("past_receipts not_granted")
            return PastReceiptsLoadResult(emptyList(), RECONNECT_MESSAGE, needsReconnect = true)
        }
        val session = Gmail403Session(
            PlayServicesGmailAuth(context),
            GmailTokens.cache,
            store.asGrantStore(),
            MailCheckPlace.FOREGROUND,
            revokeStore = store.asScopeRevokeStore(),
            reuseCachedToken = true,
        )
        val transport = GmailGetTransport()
        val query = pastReceiptsQuery(chain, text)
        loadPastReceiptsWith(
            session = session,
            get = { url, token -> transport.get(url, token) },
            query = query,
            chain = chain,
            pageToken = pageToken,
            onPullReport = { report -> io.insulinriver.cairn.test.mail.recordPull(context, "past-receipts", report) },
        )
    } catch (error: kotlinx.coroutines.CancellationException) {
        throw error
    } catch (error: Exception) {
        DiagLog.record("past_receipts exception class=${error.javaClass.name}")
        PastReceiptsLoadResult(emptyList(), "Longboard couldn't finish reading Gmail.")
    }
}

fun messageSnippet(json: String): String = try {
    org.json.JSONObject(json).optString("snippet", "")
} catch (_: Exception) {
    ""
}

const val PAST_LIST_CAP = 40

fun fetchPastReceiptBody(context: Context, preview: PastReceiptPreview): PastReceiptPreview {
    if (preview.body.isNotBlank()) return preview
    return try {
        val store = CredentialStore(context)
        if (!store.gmailGranted()) {
            DiagLog.record("past_receipts not_granted")
            return preview
        }
        val session = Gmail403Session(
            PlayServicesGmailAuth(context),
            GmailTokens.cache,
            store.asGrantStore(),
            MailCheckPlace.FOREGROUND,
            revokeStore = store.asScopeRevokeStore(),
            reuseCachedToken = true,
        )
        val transport = GmailGetTransport()
        when (
            val got = session.use(
                call = { token ->
                    val got = transport.get(messageGetUrl(preview.id), token)
                    if (got.code in 200..299) {
                        val message = parseMessage(got.body)
                        if (message != null && keepsPastReceipt(message.from)) {
                            rememberReceiptLogo(context, message, token, transport)
                        }
                    }
                    got
                },
                unauthorized = { it.code == 401 },
                forbidden = { body ->
                    classify403(body.code, body.remoteStatus, body.remoteReason, body.remoteLegacyReason)
                },
            )
        ) {
            is UseResult.Ready -> {
                val body = got.value
                if (body.code !in 200..299) {
                    DiagLog.record("past_receipts http status=${body.code}")
                    preview
                } else {
                    val message = parseMessage(body.body)
                    if (message == null || !keepsPastReceipt(message.from)) preview
                    else preview.copy(
                        from = message.from.ifBlank { preview.from },
                        subject = message.subject.ifBlank { preview.subject },
                        body = message.body,
                        html = message.html,
                        dateUtc = message.dateUtc ?: preview.dateUtc,
                        total = preview.total ?: snippetTotal(message.body),
                    )
                }
            }
            is UseResult.NeedsReconnect, is UseResult.NotConnected -> {
                DiagLog.record("past_receipts needs_reconnect")
                preview
            }
            is UseResult.Failed -> {
                DiagLog.record("past_receipts failed")
                preview
            }
        }
    } catch (error: kotlinx.coroutines.CancellationException) {
        throw error
    } catch (error: Exception) {
        DiagLog.record("past_receipts exception class=${error.javaClass.name}")
        preview
    }
}

fun inspectPastReceipt(context: Context, preview: PastReceiptPreview): PastReceiptInspection {
    try {
        installAbbrevCsv(readAsset(context, "nutrition/abbrev_tokens.csv"))
    } catch (_: Exception) {
    }
    val whenUtc = preview.dateUtc?.takeIf { it.isNotBlank() } ?: java.time.Instant.now().toString()
    val receipt = Receipt(
        preview.id,
        preview.from,
        whenUtc,
        preview.body.ifBlank { preview.subject },
        preview.html,
    )
    val nutrition = loadNutrition(readAsset(context, "nutrition/nutrition.json"), readAsset(context, "nutrition/manifest.json"))
    val items = loadItemMap(readAsset(context, "nutrition/item_map.csv"))
    val mods = loadModifierMap(readAsset(context, "nutrition/modifier_map.csv"))
    val catalog = loadOfficialCatalog { name -> readAsset(context, name) }
    val assessed = interpretReceipt(
        receipt,
        nutrition,
        items,
        mods,
        catalog = catalog,
        key1 = productionCatalogKey1(),
    )
    val row = io.insulinriver.cairn.test.store.ShadowBook.decisionRow(
        receipt,
        assessed,
        java.time.Instant.now(),
        null,
    )
    val cache = LogoCache.open(context)
    val logo = fetchAndCacheLogo(cache, preview.id, preview.from, preview.html)
        ?: senderDisplay(preview.from).ifBlank { "Receipt" }
    val views = (assessed.order?.items ?: emptyList()).map { item ->
        val line = assessed.lines.firstOrNull { it.parent == null && it.name == item.name }
        PastReceiptItemView(item.name, item.qty, wholeGrams(line?.carbsG), item.name)
    }
    val key1 = key1StatusOf(assessed)
    val lines = if (views.isEmpty()) listOf("unknown / Count yourself") else views.map { row ->
        val carbs = row.carbsG?.let { "$it g" } ?: "Count yourself"
        "${row.name} · qty ${row.qty} · $carbs"
    }
    return PastReceiptInspection(
        title = senderDisplay(preview.from).ifBlank { "Receipt" },
        logo = logo,
        path = "rules",
        confidence = key1,
        lines = lines,
        whenText = formatReceiptWhen(preview.dateUtc),
        items = views,
        decision = row,
        mealLines = assessed.lines,
        assessed = assessed,
        rawBody = preview.body,
        key1Status = key1,
    )
}

private fun wholeGrams(grams: Double?): Int? {
    if (grams == null || grams.isNaN() || grams < 0) return null
    val asLong = grams.toLong()
    return if (grams == asLong.toDouble()) asLong.toInt() else null
}

private fun key1StatusOf(assessed: Assessed): String {
    val notes = assessed.engine?.notes.orEmpty()
    val tally = notes.firstOrNull { it.startsWith("key1_tally") }
    if (notes.any { it == "key1_awaiting" }) return if (tally == null) "unavailable" else "$tally · awaiting"
    return tally ?: "none"
}

private fun readAsset(context: Context, name: String): String =
    context.assets.open(name).bufferedReader().use { it.readText() }
