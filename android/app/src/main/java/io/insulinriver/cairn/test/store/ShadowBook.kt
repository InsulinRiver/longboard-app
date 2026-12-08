package io.insulinriver.cairn.test.store

import android.content.Context
import io.insulinriver.cairn.test.shadow.Assessed
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.shadow.TapOutcome
import io.insulinriver.cairn.test.shadow.UsualRow
import io.insulinriver.cairn.test.net.OfficialGetTransport
import io.insulinriver.cairn.test.net.OfficialPageClient
import io.insulinriver.cairn.test.shadow.DeviceOfficialCache
import io.insulinriver.cairn.test.shadow.OfficialLookup
import io.insulinriver.cairn.test.shadow.detailWithYesResult
import io.insulinriver.cairn.test.shadow.UNREADABLE
import io.insulinriver.cairn.test.shadow.yesDisplay
import java.io.File
import io.insulinriver.cairn.test.shadow.isFoodSender
import io.insulinriver.cairn.test.shadow.isOldEmail
import io.insulinriver.cairn.test.shadow.loadItemMap
import io.insulinriver.cairn.test.shadow.quietOld
import io.insulinriver.cairn.test.shadow.loadModifierMap
import io.insulinriver.cairn.test.shadow.loadNutrition
import io.insulinriver.cairn.test.shadow.onTap
import io.insulinriver.cairn.test.shadow.usualSignature
import org.json.JSONObject
import java.time.Instant
import java.util.UUID

/**
 * Saves gate decisions on the phone and applies a tap through the same gate.
 * Re-running a receipt uses the copy stored here, not a second network read.
 */
class ShadowBook(context: Context, private val lookup: OfficialLookup? = null) {
    private val app = context.applicationContext
    private val db = DecisionDatabase(app)

    init {
        try {
            io.insulinriver.cairn.test.shadow.installAbbrevCsv(asset("nutrition/abbrev_tokens.csv"))
        } catch (_: Exception) {
        }
    }

    fun installId(): String {
        db.get(INSTALL)?.let { return it }
        val id = UUID.randomUUID().toString()
        db.put(INSTALL, id)
        return id
    }

    fun decisions(): List<DecisionRow> = db.decisions()

    fun usuals(): List<UsualRow> = db.usuals()

    fun setupJson(): String? = db.get(SETUP)

    fun saveSetup(json: String) = db.put(SETUP, json)

    fun baselineJson(): String? = db.get(BASELINE)

    fun saveBaseline(json: String) = db.put(BASELINE, json)

    fun weeksJson(): String? = db.get(WEEKS)

    fun saveWeeks(json: String) = db.put(WEEKS, json)

    fun portalSender(): String? = db.get(PORTAL)

    /** True the first time in a 7-day span. Later calls in that span do nothing. */
    fun claimWeeklyNotice(nowMs: Long): Boolean {
        val last = db.get(WEEKLY_NOTICE)?.toLongOrNull() ?: 0L
        if (nowMs - last < io.insulinriver.cairn.test.shadow.WEEK_MS) return false
        db.put(WEEKLY_NOTICE, nowMs.toString())
        return true
    }

    fun savePortal(sender: String?) = db.put(PORTAL, sender?.trim()?.takeIf { it.isNotEmpty() })

    fun learnedJson(): String? = db.get(LEARNED)

    fun saveLearnedJson(json: String) = db.put(LEARNED, json)

    fun estimateJson(): String? = db.get(ESTIMATE)

    fun saveEstimateJson(json: String) = db.put(ESTIMATE, json)

    fun seen(messageId: String): Boolean = db.decisions().any { it.messageId == messageId }

    fun look(receipt: Receipt): io.insulinriver.cairn.test.shadow.Assessed {
        val stored = db.decisions().firstOrNull { it.messageId == receipt.messageId }
            ?.let { io.insulinriver.cairn.test.shadow.assessedFromStored(it.detail, receipt) }
        if (stored != null) return stored
        return io.insulinriver.cairn.test.shadow.interpretReceipt(
            receipt, nutrition(), itemMap(), modifierMap(), activeLookup(), officialCatalog(),
            io.insulinriver.cairn.test.shadow.UnavailableKey1,
        )
    }

    /**
     * Background ingest never calls the model. A foreground caller may pass [key1]
     * or, when the app is open and [key1] is omitted, the on-device reader.
     */
    fun ingest(
        receipt: Receipt,
        proposedAt: Instant,
        place: io.insulinriver.cairn.test.shadow.ReadPlace = io.insulinriver.cairn.test.shadow.ReadPlace.BACKGROUND,
        key1: io.insulinriver.cairn.test.shadow.CatalogKey1? = null,
    ): DecisionRow? {
        if (seen(receipt.messageId)) return null
        if (io.insulinriver.cairn.test.ordertime.OrderTimeReceiptGate.alreadyCovered(app, receipt)) return null
        val reader = readerFor(place, key1)
        val assessed = io.insulinriver.cairn.test.shadow.interpretReceipt(
            receipt, nutrition(), itemMap(), modifierMap(), activeLookup(), officialCatalog(), reader,
        )
        val old = isOldEmail(receipt.dateUtc, proposedAt)
        val row = remember(receipt, if (old) quietOld(assessed) else assessed, proposedAt, matchingUsual(receipt))
        queueAfterRead(receipt, assessed, place)
        if (!old) return row
        val hidden = row.copy(dismissedAt = proposedAt.toString())
        db.upsert(hidden)
        return hidden
    }

    private fun readerFor(
        place: io.insulinriver.cairn.test.shadow.ReadPlace,
        key1: io.insulinriver.cairn.test.shadow.CatalogKey1?,
    ): io.insulinriver.cairn.test.shadow.CatalogKey1 {
        if (place == io.insulinriver.cairn.test.shadow.ReadPlace.BACKGROUND) {
            return io.insulinriver.cairn.test.shadow.UnavailableKey1
        }
        if (key1 != null) return key1
        if (io.insulinriver.cairn.test.shadow.AppForeground.isOpen()) {
            return io.insulinriver.cairn.test.shadow.productionCatalogKey1()
        }
        return io.insulinriver.cairn.test.shadow.UnavailableKey1
    }

    private fun queueAfterRead(
        receipt: Receipt,
        assessed: io.insulinriver.cairn.test.shadow.Assessed,
        place: io.insulinriver.cairn.test.shadow.ReadPlace,
    ) {
        if (!officialChain(receipt)) return
        val waiting = place == io.insulinriver.cairn.test.shadow.ReadPlace.BACKGROUND ||
            io.insulinriver.cairn.test.shadow.awaitingRead(assessed)
        if (waiting) enqueueRead(receipt.messageId, System.currentTimeMillis())
        else dequeueRead(receipt.messageId)
    }

    fun remember(receipt: Receipt, assessed: Assessed, proposedAt: Instant, usualName: String?): DecisionRow {
        val row = decisionRow(receipt, assessed, proposedAt, usualName)
        db.upsert(row)
        return row
    }

    fun answer(entryId: String, choiceId: String, device: String, now: Instant, tapId: String): TapOutcome? {
        val row = db.decisions().firstOrNull { it.id == entryId } ?: return null
        if (row.answer != null) {
            return io.insulinriver.cairn.test.shadow.TapOutcome(
                false,
                io.insulinriver.cairn.test.shadow.refusalText("entry_already_written"),
                row.grams,
                row.sources,
                false,
                false,
                null,
                null,
                false,
                "entry_already_written",
            )
        }
        val receipt = receiptOf(row) ?: return null
        val proposedAt = proposedOf(row) ?: return null
        val assessed = io.insulinriver.cairn.test.shadow.assessedFromStored(row.detail, receipt)
            ?: io.insulinriver.cairn.test.shadow.failClosedAssessed(receipt)
        val pending = pendingItem(row.detail)
        val prior = io.insulinriver.cairn.test.shadow.decodeLineAnswers(lineAnswersOf(row.detail))
        val effective = if (pending != null && choiceId.toIntOrNull() != null) "count:$pending:$choiceId" else choiceId
        val used = usedTaps()
        val written = db.decisions().filter { it.answer != null }.map { it.id }.toSet()
        val outcome = onTap(
            assessed,
            effective,
            entryId,
            proposedAt,
            now,
            tapId,
            device,
            installId(),
            used,
            written,
            prior,
        )
        if (device != installId()) return outcome
        rememberTap(tapId)
        if ((outcome.reason == "ask_count" || outcome.reason == "ask_side") && outcome.followUpName != null) {
            db.upsert(row.copy(question = outcome.text, answer = null, handoff = "open", detail = withLineAnswers(row.detail, outcome.lineAnswers, outcome.followUpName)))
            return outcome
        }
        val shown = yesDisplay(outcome)
        val detail = withPending(row.detail, null).let { base ->
            if (shown == null) base else detailWithYesResult(base, shown)
        }
        db.upsert(
            row.copy(
                answer = outcome.lineAnswers.ifBlank { choiceId },
                grams = if (outcome.allOfficial) outcome.grams else null,
                sources = outcome.source ?: row.sources,
                handoff = when {
                    outcome.allowed -> "allowed"
                    outcome.reason == "stale_tap" -> "expired"
                    else -> "refused:" + outcome.reason
                },
                recordedAt = row.recordedAt,
                detail = detail,
            ),
        )
        return outcome
    }

    fun saveUsualFrom(entryId: String, name: String, savedAt: String): Boolean {
        val row = db.decisions().firstOrNull { it.id == entryId && it.handoff == "allowed" } ?: return false
        val receipt = receiptOf(row) ?: return false
        val order = io.insulinriver.cairn.test.shadow.parse(receipt)
        db.saveUsual(UsualRow(entryId, name.trim().ifEmpty { order.chain }, order.chain, usualSignature(order), savedAt))
        return true
    }

    /**
     * Saves a meal the user typed. Grams must be their own count, from 1 to 500.
     * A photo path is optional. This does not require a receipt or an allowed handoff.
     */
    fun saveMeal(name: String, mealTimeIso: String, carbGrams: Int, photoPath: String?, chain: String = ""): UsualRow? {
        val clean = name.trim()
        if (clean.isEmpty() || mealTimeIso.isBlank() || carbGrams !in 1..500) return null
        val row = UsualRow(
            id = UUID.randomUUID().toString(),
            name = clean,
            chain = chain,
            signature = "",
            savedAt = Instant.now().toString(),
            mealTime = mealTimeIso,
            carbGrams = carbGrams,
            photoPath = photoPath,
        )
        db.saveUsual(row)
        return row
    }

    fun matchingUsual(receipt: Receipt): String? {
        val order = try {
            io.insulinriver.cairn.test.shadow.parse(receipt)
        } catch (_: Exception) {
            return null
        }
        val sig = usualSignature(order)
        return db.usuals().firstOrNull { it.signature == sig }?.name
    }

    fun dismiss(id: String, at: java.time.Instant): Boolean {
        val row = db.decisions().firstOrNull { it.id == id } ?: return false
        if (!row.dismissedAt.isNullOrBlank()) return true
        db.upsert(row.copy(dismissedAt = at.toString()))
        return true
    }

    fun dismissAllUndismissed(at: java.time.Instant): Int {
        var n = 0
        for (row in db.decisions()) {
            if (row.dismissedAt.isNullOrBlank()) {
                db.upsert(row.copy(dismissedAt = at.toString()))
                n += 1
            }
        }
        return n
    }

    /**
     * Hides already-stored rows whose email received time is older than the r28 window.
     * Rule, question, and detail stay as they were recorded. Why still lists them.
     */
    fun dismissStoredOldEmails(now: Instant): Int {
        var n = 0
        for (row in db.decisions()) {
            if (!row.dismissedAt.isNullOrBlank()) continue
            val dateUtc = try {
                JSONObject(row.detail).optString("dateUtc", "").ifBlank { null }
            } catch (_: Exception) {
                null
            }
            if (!isOldEmail(dateUtc, now)) continue
            db.upsert(row.copy(dismissedAt = now.toString()))
            n += 1
        }
        return n
    }

    /**
     * Hides already-stored couldn't-read rows whose sender is not food.
     * Rule, question, and detail stay as they were recorded. Why still lists them.
     * A food sender's couldn't-read card stays. ASK and parse_incomplete rows stay.
     */
    fun dismissStoredNonFoodUnreadable(now: Instant): Int {
        var n = 0
        for (row in db.decisions()) {
            if (!row.dismissedAt.isNullOrBlank()) continue
            val couldNotRead = row.question == UNREADABLE || row.rule == "error_fixed_ask"
            if (!couldNotRead) continue
            if (row.shownAs == "ASK" || row.rule == "parse_incomplete") continue
            val from = try {
                JSONObject(row.detail).optString("from", "")
            } catch (_: Exception) {
                ""
            }
            if (isFoodSender(from)) continue
            db.upsert(row.copy(dismissedAt = now.toString()))
            n += 1
        }
        return n
    }

    fun queuedReads(nowMs: Long = System.currentTimeMillis()): List<io.insulinriver.cairn.test.shadow.QueuedRead> {
        val rows = io.insulinriver.cairn.test.shadow.parseReadQueue(db.get(io.insulinriver.cairn.test.shadow.READ_QUEUE_KEY))
        return io.insulinriver.cairn.test.shadow.pruneReadQueue(rows, nowMs)
    }

    fun enqueueRead(messageId: String, nowMs: Long) {
        val next = io.insulinriver.cairn.test.shadow.enqueueRead(queuedReads(nowMs), messageId, nowMs)
        db.put(io.insulinriver.cairn.test.shadow.READ_QUEUE_KEY, io.insulinriver.cairn.test.shadow.encodeReadQueue(next))
    }

    fun dequeueRead(messageId: String) {
        val next = queuedReads().filterNot { it.messageId == messageId }
        db.put(io.insulinriver.cairn.test.shadow.READ_QUEUE_KEY, io.insulinriver.cairn.test.shadow.encodeReadQueue(next))
    }

    fun clearReadQueue() {
        db.put(io.insulinriver.cairn.test.shadow.READ_QUEUE_KEY, null)
        db.put(io.insulinriver.cairn.test.shadow.READ_BUSY_UNTIL_KEY, null)
    }

    /**
     * Reads queued receipts one at a time while [foreground] is true.
     * A receipt leaves the queue only after a definitive read. Busy and unavailable stay queued.
     * Does not post a notification and does not insert a second decision row.
     */
    fun drainQueuedReads(
        nowMs: Long = System.currentTimeMillis(),
        foreground: () -> Boolean = { io.insulinriver.cairn.test.shadow.AppForeground.isOpen() },
        key1ForReceipt: () -> io.insulinriver.cairn.test.shadow.CatalogKey1 = {
            io.insulinriver.cairn.test.shadow.productionCatalogKey1(foreground)
        },
    ): Int {
        if (!foreground()) return 0
        val busyUntil = db.get(io.insulinriver.cairn.test.shadow.READ_BUSY_UNTIL_KEY)?.toLongOrNull() ?: 0L
        if (nowMs < busyUntil) return 0
        val pending = queuedReads(nowMs)
        db.put(io.insulinriver.cairn.test.shadow.READ_QUEUE_KEY, io.insulinriver.cairn.test.shadow.encodeReadQueue(pending))
        val started = System.currentTimeMillis()
        var finished = 0
        for (entry in pending) {
            if (!foreground()) break
            if (System.currentTimeMillis() - started > io.insulinriver.cairn.test.shadow.READ_DRAIN_BUDGET_MS) break
            val row = db.decisions().firstOrNull { it.messageId == entry.messageId }
            if (row == null) {
                dequeueRead(entry.messageId)
                continue
            }
            if (row.answer != null || lineAnswersOf(row.detail).isNotBlank()) {
                dequeueRead(entry.messageId)
                continue
            }
            val receipt = receiptOf(row) ?: run {
                dequeueRead(entry.messageId)
                continue
            }
            val key1 = key1ForReceipt()
            val assessed = io.insulinriver.cairn.test.shadow.interpretReceipt(
                receipt, nutrition(), itemMap(), modifierMap(), activeLookup(), officialCatalog(), key1,
            )
            val signals = key1 as? io.insulinriver.cairn.test.shadow.Key1Signals
            if (signals?.busy == true) {
                db.put(
                    io.insulinriver.cairn.test.shadow.READ_BUSY_UNTIL_KEY,
                    (nowMs + io.insulinriver.cairn.test.shadow.READ_BUSY_BACKOFF_MS).toString(),
                )
                break
            }
            if (io.insulinriver.cairn.test.shadow.awaitingRead(assessed)) break
            applyRead(row, assessed)
            dequeueRead(entry.messageId)
            finished += 1
        }
        return finished
    }

    private fun applyRead(row: DecisionRow, assessed: io.insulinriver.cairn.test.shadow.Assessed) {
        val detail = io.insulinriver.cairn.test.shadow.withResolved(row.detail, assessed)
        db.upsert(
            row.copy(
                outcome = assessed.outcome,
                shownAs = assessed.shownAs,
                rule = assessed.rule,
                reason = assessed.reason,
                question = assessed.question.orEmpty(),
                sources = assessed.lines.mapNotNull { it.source }.distinct().joinToString("; "),
                uncounted = uncountedStored(assessed),
                detail = detail,
            ),
        )
    }

    private fun officialChain(receipt: Receipt): Boolean {
        val chain = io.insulinriver.cairn.test.shadow.chainOf(receipt.from) ?: return false
        return officialCatalog().rowsFor(chain, "US").isNotEmpty()
    }

    fun officialCitations(): List<io.insulinriver.cairn.test.read.CitedCarb> =
        io.insulinriver.cairn.test.read.officialCitations(nutrition(), itemMap())

    private fun activeLookup(): OfficialLookup = lookup ?: OfficialLookup(
        officialPages(),
        DeviceOfficialCache(File(app.filesDir, "official-carbs.json")),
    )

    /**
     * Unit tests run on a stub Build fingerprint and must not open a socket.
     * A test that wants a lookup passes its own OfficialLookup.
     */
    private fun officialPages(): OfficialPageClient {
        val fingerprint = android.os.Build.FINGERPRINT.orEmpty()
        if (fingerprint.isEmpty() || fingerprint.equals("robolectric", ignoreCase = true)) {
            return OfficialPageClient { null }
        }
        return OfficialGetTransport()
    }

    private fun nutrition() = loadNutrition(asset("nutrition/nutrition.json"), asset("nutrition/manifest.json"))

    private fun itemMap() = loadItemMap(asset("nutrition/item_map.csv"))

    private fun modifierMap() = loadModifierMap(asset("nutrition/modifier_map.csv"))

    private fun officialCatalog() = io.insulinriver.cairn.test.shadow.parseOfficialCatalog(asset("nutrition/official/catalog.json"))

    private fun asset(path: String): String = app.assets.open(path).bufferedReader().use { it.readText() }

    private fun usedTaps(): Set<String> {
        val raw = db.get(USED) ?: return emptySet()
        return raw.split('\n').filter { it.isNotBlank() }.toSet()
    }

    private fun rememberTap(tapId: String) {
        db.put(USED, (usedTaps() + tapId).joinToString("\n"))
    }

    companion object {
        const val INSTALL = "install"
        const val SETUP = "setup"
        const val BASELINE = "baseline"
        const val WEEKS = "weeks"
        const val PORTAL = "portal"
        const val USED = "used_taps"
        const val WEEKLY_NOTICE = "weekly_notice"
        const val LEARNED = "learned_meals"
        const val ESTIMATE = "estimate_record"

        fun decisionRow(receipt: Receipt, assessed: Assessed, proposedAt: Instant, usualName: String?): DecisionRow =
            DecisionRow(
                id = receipt.messageId,
                recordedAt = proposedAt.toString(),
                messageId = receipt.messageId,
                outcome = assessed.outcome,
                shownAs = assessed.shownAs,
                rule = assessed.rule,
                reason = assessed.reason,
                question = assessed.question.orEmpty(),
                answer = null,
                grams = null,
                sources = assessed.lines.mapNotNull { it.source }.distinct().joinToString("; "),
                handoff = if (assessed.shownAs == "ASK") "open" else assessed.shownAs.lowercase(),
                detail = io.insulinriver.cairn.test.shadow.withResolved(detailJson(receipt, proposedAt, usualName), assessed),
                uncounted = uncountedStored(assessed),
            )

        fun detailJson(receipt: Receipt, proposedAt: Instant, usualName: String?): String = JSONObject()
            .put("from", receipt.from)
            .put("dateUtc", receipt.dateUtc)
            .put("body", io.insulinriver.cairn.test.read.redact(receipt.body).take(100_000))
            .put("proposedAt", proposedAt.toEpochMilli())
            .put("usual", usualName ?: "")
            .toString()

        fun receiptOf(row: DecisionRow): Receipt? = try {
            val o = JSONObject(row.detail)
            Receipt(row.messageId, o.getString("from"), o.getString("dateUtc"), o.getString("body"))
        } catch (_: Exception) {
            null
        }

        fun proposedOf(row: DecisionRow): Instant? = try {
            Instant.ofEpochMilli(JSONObject(row.detail).getLong("proposedAt"))
        } catch (_: Exception) {
            null
        }

        fun pendingItem(detail: String): String? = try {
            org.json.JSONObject(detail).optString("pending", "").ifBlank { null }
        } catch (_: Exception) {
            null
        }

        fun lineAnswersOf(detail: String): String = try {
            org.json.JSONObject(detail).optString("lines", "")
        } catch (_: Exception) {
            ""
        }

        fun withLineAnswers(detail: String, encoded: String, pending: String?): String = try {
            val obj = org.json.JSONObject(detail)
            if (encoded.isBlank()) obj.remove("lines") else obj.put("lines", encoded)
            if (pending == null) obj.remove("pending") else obj.put("pending", pending)
            obj.toString()
        } catch (_: Exception) {
            detail
        }

        fun withPending(detail: String, name: String?): String = try {
            val obj = org.json.JSONObject(detail)
            if (name == null) obj.remove("pending") else obj.put("pending", name)
            obj.toString()
        } catch (_: Exception) {
            detail
        }

        fun uncountedStored(assessed: Assessed): String {
            val names = assessed.lines.filter { it.rule == "unknown_not_counted" }.map { it.name }.distinct()
            if (names.isNotEmpty()) return names.joinToString("\n")
            val namable = assessed.lines.isNotEmpty() || assessed.order?.items?.isNotEmpty() == true
            return if (namable) "" else "*"
        }

        fun usualOf(row: DecisionRow): String? = try {
            JSONObject(row.detail).optString("usual", "").takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }
}
