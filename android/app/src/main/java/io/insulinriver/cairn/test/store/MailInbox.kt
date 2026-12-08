package io.insulinriver.cairn.test.store

import android.content.Context
import io.insulinriver.cairn.test.gmail.GmailGetTransport
import io.insulinriver.cairn.test.gmail.PullReport
import io.insulinriver.cairn.test.gmail.attachmentGetUrl
import io.insulinriver.cairn.test.gmail.messageGetUrl
import io.insulinriver.cairn.test.gmail.parsedMessageHook
import io.insulinriver.cairn.test.gmail.LogoCache
import io.insulinriver.cairn.test.gmail.parseMessage
import io.insulinriver.cairn.test.gmail.rememberReceiptLogo
import io.insulinriver.cairn.test.gmail.runLogoBackfill
import io.insulinriver.cairn.test.gmail.messagesListUrl
import io.insulinriver.cairn.test.gmail.parseMessageListPage
import io.insulinriver.cairn.test.gmail.processListedMessages
import io.insulinriver.cairn.test.gmail.finishListedPull
import io.insulinriver.cairn.test.gmail.pullNote
import io.insulinriver.cairn.test.net.GetResult
import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.shadow.isQuietOldReceipt
import io.insulinriver.cairn.test.shadow.merchantQuery
import io.insulinriver.cairn.test.shadow.visibleOnToday
import java.time.Instant

/**
 * Read-only Gmail pull. Writes nothing to Gmail or Nightscout.
 * Scope stays gmail.readonly. The generic receipt reader does not require a known restaurant.
 */
class MailInbox(context: Context, private val transport: GmailGetTransport = GmailGetTransport()) {
    private val app = context.applicationContext

    fun pull(
        token: String,
        now: Instant = Instant.now(),
        place: io.insulinriver.cairn.test.shadow.ReadPlace = io.insulinriver.cairn.test.shadow.ReadPlace.BACKGROUND,
    ): PullReport {
        val refs = mutableListOf<io.insulinriver.cairn.test.gmail.GmailMessageRef>()
        var page: String? = null
        var pages = 0
        var expired = false
        var failed = false
        var listResult: GetResult? = null
        while (pages < 5) {
            val listed = transport.get(messagesListUrl(merchantQuery(), page), token)
            if (listed.code == 401) {
                expired = true
                listResult = listed
                break
            }
            if (listed.code != 200 || listed.problem != null) {
                failed = true
                listResult = listed
                break
            }
            val chunk = parseMessageListPage(listed.body)
            refs += chunk.messages
            pages += 1
            page = chunk.nextPageToken ?: break
        }
        if (expired || (failed && refs.isEmpty())) {
            val base = PullReport(
                emptyList(),
                emptyList(),
                0,
                refs.size,
                expired = expired,
                failed = failed,
            )
            val done = finishListedPull(base, listFailed = failed, listResult = listResult)
            return if (expired) done.copy(note = pullNote(done)) else done
        }
        val book = ShadowBook(app)
        parsedMessageHook.set { message ->
            try {
                rememberReceiptLogo(app, message, token, transport)
            } catch (_: Exception) {
            }
        }
        val report = try {
            processListedMessages(
                refs,
                alreadySeen = { book.seen(it) },
                load = { id -> transport.get(messageGetUrl(id), token) },
                now = now,
                ingest = { receipt: Receipt -> book.ingest(receipt, now, place) },
                loadAttachment = { messageId, attachmentId ->
                    val url = attachmentGetUrl(messageId, attachmentId)
                    if (url == null) GetResult(0, "", "refused") else transport.get(url, token)
                },
            )
        } finally {
            parsedMessageHook.remove()
        }
        val finished = reportWithoutQuietOld(finishListedPull(report, listFailed = failed, listResult = listResult))
        backfillSeenLogos(token, now)
        return finished
    }

    private fun backfillSeenLogos(token: String, now: Instant) {
        val cache = LogoCache.open(app)
        val ids = ShadowBook(app).decisions()
            .filter { visibleOnToday(it, now) }
            .map { it.messageId }
            .filter { it.isNotBlank() }
            .distinct()
        runLogoBackfill(cache, ids) { id ->
            val got = transport.get(messageGetUrl(id), token)
            if (got.code !in 200..299 || got.problem != null) return@runLogoBackfill false
            val message = parseMessage(got.body) ?: return@runLogoBackfill false
            rememberReceiptLogo(app, message, token, transport)
            cache.read(message.id) != null
        }
    }
}

/** Drops quiet old receipts from [PullReport.added] so they are not announced. They stay in the decision database. */
fun reportWithoutQuietOld(report: PullReport): PullReport {
    val kept = report.added.filterNot { isQuietOldReceipt(it) }
    if (kept.size == report.added.size) return report
    val filtered = report.copy(added = kept)
    if (report.failed || report.expired) return filtered
    return filtered.copy(note = pullNote(filtered))
}
