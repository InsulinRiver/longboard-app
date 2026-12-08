package io.insulinriver.cairn.test.mail

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.insulinriver.cairn.test.gmail.Gmail403Kind
import io.insulinriver.cairn.test.gmail.Gmail403Session
import io.insulinriver.cairn.test.gmail.GmailTokens
import io.insulinriver.cairn.test.gmail.MailCheckPlace
import io.insulinriver.cairn.test.gmail.PlayServicesGmailAuth
import io.insulinriver.cairn.test.gmail.classify403
import io.insulinriver.cairn.test.shadow.setupFrom
import io.insulinriver.cairn.test.shadow.toJson
import io.insulinriver.cairn.test.store.CredentialStore
import io.insulinriver.cairn.test.store.MailInbox
import io.insulinriver.cairn.test.store.ShadowBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val MAIL_BACKOFF_PREFS = "cairn"
const val KEY_MAIL_BACKOFF_UNTIL_MS = "mail_backoff_until_ms"
const val RATE_LIMIT_BACKOFF_MS = 15L * 60L * 1000L
const val DAILY_LIMIT_BACKOFF_MS = 24L * 60L * 60L * 1000L

fun isMailBackoffActive(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
    val until = context.applicationContext.getSharedPreferences(MAIL_BACKOFF_PREFS, Context.MODE_PRIVATE)
        .getLong(KEY_MAIL_BACKOFF_UNTIL_MS, 0L)
    return until > nowMs
}

fun setMailBackoffUntil(context: Context, untilMs: Long) {
    context.applicationContext.getSharedPreferences(MAIL_BACKOFF_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putLong(KEY_MAIL_BACKOFF_UNTIL_MS, untilMs)
        .apply()
}

/**
 * Read-only mail check. Asks Play Services for a fresh token, then reads mail.
 * If Google needs a confirmation, this posts one quiet notice and does not open a screen.
 * Writes nothing to Gmail, Nightscout, or AAPS.
 */
class MailCheckWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val book = ShadowBook(applicationContext)
        val setup = setupFrom(book.setupJson())
        if (setup.mailCheck == "off") return@withContext Result.success()
        val nowMs = System.currentTimeMillis()
        if (isMailBackoffActive(applicationContext, nowMs)) return@withContext Result.success()
        val store = CredentialStore(applicationContext)
        store.migrateGmailGrant(setup.gmail)
        if (!store.gmailGranted()) return@withContext Result.success()
        var authNote = "token"
        val auth = PlayServicesGmailAuth(applicationContext).also { it.authStage = "authorize-bg" }
        val session = Gmail403Session(
            auth,
            GmailTokens.cache,
            store.asGrantStore(),
            MailCheckPlace.BACKGROUND,
            revokeStore = store.asScopeRevokeStore(),
            reuseCachedToken = false,
            onAuth = { authNote = it },
        )
        val plan = performMailCheck(mailOff = false, session) { token ->
            val report = MailInbox(applicationContext).pull(token)
            recordPull(applicationContext, authNote, report)
            announcePull(applicationContext, report)
            report
        }
        val report = plan.report
        val kind = if (report == null) null else classify403(
            http = report.http,
            status = report.remoteStatus.ifBlank { null },
            reason = report.remoteReason.ifBlank { null },
            legacy = report.remoteLegacyReason.ifBlank { null },
        )
        when (kind) {
            Gmail403Kind.RATE_LIMIT -> setMailBackoffUntil(applicationContext, nowMs + RATE_LIMIT_BACKOFF_MS)
            Gmail403Kind.DAILY_LIMIT -> setMailBackoffUntil(applicationContext, nowMs + DAILY_LIMIT_BACKOFF_MS)
            else -> Unit
        }
        val pullOk = report != null && report.http in 200..299 && !report.failed
        if (plan.needsReconnect) {
            recordAuth(applicationContext, authNote, "mail-reconnect")
            val current = setupFrom(book.setupJson())
            if (current.gmail != "needs_reconnect") {
                book.saveSetup(current.copy(gmail = "needs_reconnect").toJson())
            }
            if (plan.postReconnectNotice) announceReconnect(applicationContext)
        } else if (pullOk && setup.gmail == "needs_reconnect") {
            book.saveSetup(setup.copy(gmail = "connected").toJson())
        }
        Result.success()
    }
}
