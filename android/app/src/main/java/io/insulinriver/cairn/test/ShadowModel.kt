package io.insulinriver.cairn.test

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.FileObserver
import android.os.Handler
import android.os.Looper
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.insulinriver.cairn.test.gmail.ConsentTicket
import io.insulinriver.cairn.test.gmail.GmailGetTransport
import io.insulinriver.cairn.test.gmail.Gmail403Session
import io.insulinriver.cairn.test.gmail.GmailTokens
import io.insulinriver.cairn.test.gmail.MailCheckPlace
import io.insulinriver.cairn.test.gmail.PlayConsentTicket
import io.insulinriver.cairn.test.gmail.PlayServicesGmailAuth
import io.insulinriver.cairn.test.gmail.UseResult
import io.insulinriver.cairn.test.gmail.isReplaceableMailBanner
import io.insulinriver.cairn.test.mail.MailCheckScheduler
import io.insulinriver.cairn.test.mail.mailLog
import io.insulinriver.cairn.test.mail.recordAuth
import io.insulinriver.cairn.test.mail.recordPull
import io.insulinriver.cairn.test.ui.mailStatusLine
import java.util.concurrent.atomic.AtomicBoolean
import io.insulinriver.cairn.test.shadow.visibleOnToday
import io.insulinriver.cairn.test.shadow.cardTitle
import io.insulinriver.cairn.test.store.CredentialStore.GmailSave
import io.insulinriver.cairn.test.store.MailInbox
import io.insulinriver.cairn.test.gmail.PullReport
import io.insulinriver.cairn.test.gmail.GmailGrant
import io.insulinriver.cairn.test.gmail.beginGmailReconnect
import io.insulinriver.cairn.test.gmail.mailWebUrl
import io.insulinriver.cairn.test.gmail.messageGetUrl
import io.insulinriver.cairn.test.gmail.parseMessage
import io.insulinriver.cairn.test.gmail.parseMessageList
import io.insulinriver.cairn.test.gmail.portalSearchUrl
import io.insulinriver.cairn.test.net.HttpsGetTransport
import io.insulinriver.cairn.test.net.NightscoutReader
import io.insulinriver.cairn.test.notify.MealNotifier
import io.insulinriver.cairn.test.shadow.Baseline
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.Receipt
import io.insulinriver.cairn.test.shadow.UsualRow
import io.insulinriver.cairn.test.shadow.WeekMark
import io.insulinriver.cairn.test.shadow.WeeklyPicture
import io.insulinriver.cairn.test.shadow.baselineFrom
import io.insulinriver.cairn.test.shadow.chainOf
import io.insulinriver.cairn.test.shadow.merchantQuery
import io.insulinriver.cairn.test.shadow.nextMarks
import io.insulinriver.cairn.test.shadow.parseProfiles
import io.insulinriver.cairn.test.shadow.parseSegments
import io.insulinriver.cairn.test.shadow.setupFrom
import io.insulinriver.cairn.test.shadow.toJson
import io.insulinriver.cairn.test.shadow.weeklyNotice
import io.insulinriver.cairn.test.shadow.weeklyPicture
import io.insulinriver.cairn.test.store.CredentialStore
import io.insulinriver.cairn.test.store.ShadowBook
import io.insulinriver.cairn.test.store.eraseCairn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID

class ShadowModel : ViewModel() {
    var tab by mutableStateOf("Today")
    var setup by mutableStateOf(io.insulinriver.cairn.test.shadow.SetupState())
    var rows by mutableStateOf(listOf<DecisionRow>())
    var usuals by mutableStateOf(listOf<UsualRow>())
    var selected by mutableStateOf<String?>(null)
    var message by mutableStateOf<String?>(null)
    var weekly by mutableStateOf<WeeklyPicture?>(null)
    var portalLine by mutableStateOf<String?>(null)
    var gmailOn by mutableStateOf(false)
    var showOverview by mutableStateOf(false)
    var showNightscout by mutableStateOf(false)
    var lastPullMs by mutableStateOf(0L)
    var needsReconnect by mutableStateOf(false)
    var mailCode by mutableStateOf("")
    var logoTick by mutableStateOf(0)
    private var consent: ConsentTicket? = null
    private var authNote = "token"
    private val mailPulling = AtomicBoolean(false)
    private var mailWatch: FileObserver? = null

    fun boot(context: Context) {
        val book = ShadowBook(context)
        setup = setupFrom(book.setupJson())
        reload(context)
        val store = CredentialStore(context)
        store.migrateGmailGrant(setup.gmail)
        gmailOn = store.gmailGranted()
        needsReconnect = gmailOn && setup.gmail == "needs_reconnect"
        MailCheckScheduler.sync(context, setup.mailCheck != "off")
        watchMailLog(context)
        alignMailBanner(context)
    }

    fun openFromNotification(context: Context, intent: android.content.Intent) {
        val target = intent.getStringExtra(MealNotifier.EXTRA_OPEN) ?: return
        val entry = intent.getStringExtra(MealNotifier.EXTRA_ENTRY)
        when (target) {
            "weekly" -> {
                tab = "Today"
                selected = "weekly"
                loadWeekly(context)
                MealNotifier.cancel(context, "weekly")
            }
            "settings" -> {
                tab = "Settings"
            }
            "entry" -> {
                tab = "Today"
                if (entry != null) selected = entry
            }
            "open_aaps" -> {
                if (entry != null) selected = entry
                // Caller opens AAPS and sets the inline message on the card.
                if (entry != null) MealNotifier.cancel(context, entry)
            }
        }
    }

    fun reload(context: Context) {
        val book = ShadowBook(context)
        rows = book.decisions().asReversed()
        usuals = book.usuals()
    }

    fun saveSetup(context: Context, next: io.insulinriver.cairn.test.shadow.SetupState) {
        setup = next
        ShadowBook(context).saveSetup(next.toJson())
    }

    fun connectGmail(activity: Activity, launcher: ActivityResultLauncher<IntentSenderRequest>) {
        val pending = (consent as? PlayConsentTicket)?.pending
        if (pending != null && !needsReconnect) {
            consent = null
            io.insulinriver.cairn.test.gmail.GmailSignInTrace.noteResolution(activity)
            launcher.launch(IntentSenderRequest.Builder(pending).build())
            return
        }
        beginGmailReconnect(activity, needsReconnect || io.insulinriver.cairn.test.store.CredentialStore(activity).gmailScopeRevokeNeeded()) { grant, text ->
            if (grant?.resolution != null) {
                io.insulinriver.cairn.test.gmail.GmailSignInTrace.noteResolution(activity)
                launcher.launch(IntentSenderRequest.Builder(grant.resolution).build())
            } else if (grant != null && grant.accessToken.isNotBlank()) {
                storeGrant(activity, grant)
            } else if (text.isNotBlank()) {
                message = text
            }
        }
    }

    fun storeGrant(context: Context, grant: GmailGrant) {
        if (grant.scopes.isEmpty()) {
            needsReconnect = true
            mailCode = "mail-scopes-missing"
            message = io.insulinriver.cairn.test.gmail.RECONNECT_MESSAGE
            recordAuth(context, "scopes-missing", "mail-scopes-missing")
            return
        }
        val result = CredentialStore(context).saveGmailAccess(grant.accessToken, grant.scopes)
        io.insulinriver.cairn.test.gmail.GmailSignInTrace.noteStore(context, result.name)
        gmailOn = result == GmailSave.Saved
        message = when (result) {
            GmailSave.Saved -> "Gmail connected on this phone."
            GmailSave.NotReadOnly -> "Longboard only reads mail. That sign-in included another permission, so it was not kept."
            GmailSave.StorageFailed -> "This phone couldn't open secure storage, so Gmail was not connected."
            GmailSave.BadToken -> "Longboard couldn't connect Gmail."
        }
        if (result == GmailSave.Saved) {
            GmailTokens.cache.store(grant.accessToken)
            needsReconnect = false
            consent = null
            if (setup.gmail == "unset" || setup.gmail == "needs_reconnect" || setup.gmail == "skipped") {
                saveSetup(context, setup.copy(gmail = "connected"))
            }
            MailCheckScheduler.sync(context, setup.mailCheck != "off")
            checkMail(context)
        }
    }

    fun disconnectGmail(context: Context) {
        io.insulinriver.cairn.test.gmail.GmailSignInTrace.clear(context)
        CredentialStore(context).clearGmail()
        GmailTokens.cache.drop()
        consent = null
        gmailOn = false
        needsReconnect = false
        message = "Gmail is disconnected on this phone. Google keeps the permission until you turn it off in your Google account."
    }

    fun checkMail(context: Context) {
        val store = CredentialStore(context)
        store.migrateGmailGrant(setup.gmail)
        if (!store.gmailGranted()) {
            gmailOn = false
            message = "Gmail isn't connected."
            return
        }
        if (!mailPulling.compareAndSet(false, true)) return
        lastPullMs = System.currentTimeMillis()
        viewModelScope.launch {
            try {
                val session = gmailSession(context, MailCheckPlace.FOREGROUND)
                val result = withContext(Dispatchers.IO) {
                    session.use(
                        call = { token -> pull(context, token) },
                        unauthorized = { it.expired },
                    )
                }
                consent = session.consent
                applyMailResult(context, result)
                reload(context)
            } finally {
                mailPulling.set(false)
            }
        }
    }

    fun checkMailOnOpen(context: Context) {
        alignMailBanner(context)
        if (setup.mailCheck == "off") return
        val store = CredentialStore(context)
        val disk = setupFrom(ShadowBook(context).setupJson())
        store.migrateGmailGrant(disk.gmail)
        if (disk.gmail == "needs_reconnect" && store.gmailGranted()) {
            setup = disk
            gmailOn = true
            needsReconnect = true
        }
        if (!store.gmailGranted()) return
        val now = System.currentTimeMillis()
        if (lastPullMs != 0L && now - lastPullMs < 60_000L) return
        checkMail(context)
    }

    /** Foreground drain of receipts the background check left unread. No new notification. */
    fun drainReads(context: Context) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                ShadowBook(context).drainQueuedReads()
            }
            reload(context)
        }
    }

    fun setMailCheck(context: Context, on: Boolean) {
        saveSetup(context, setup.copy(mailCheck = if (on) "on" else "off"))
        MailCheckScheduler.sync(context, on)
        message = if (on) "Longboard will check mail when you open the app and about every 15 minutes." else "Automatic mail checks are off. You can still use Check mail."
        if (on) checkMailOnOpen(context)
    }

    fun todayRows(now: Instant = Instant.now()) = rows.filter { visibleOnToday(it, now) }

    fun dismiss(context: Context, id: String) {
        ShadowBook(context).dismiss(id, Instant.now())
        MealNotifier.cancel(context, id)
        if (selected == id) selected = null
        reload(context)
    }

    fun clearToday(context: Context) {
        val book = ShadowBook(context)
        val ids = todayRows().map { it.id }
        book.dismissAllUndismissed(Instant.now())
        ids.forEach { MealNotifier.cancel(context, it) }
        selected = null
        reload(context)
        message = "Cleared from Today. The Why tab still has the history."
    }

    fun choose(context: Context, entryId: String, choiceId: String) {
        val book = ShadowBook(context)
        val outcome = book.answer(entryId, choiceId, book.installId(), Instant.now(), UUID.randomUUID().toString())
        message = outcome?.text
        reload(context)
    }

    fun saveUsual(context: Context, entryId: String, name: String) {
        val ok = ShadowBook(context).saveUsualFrom(entryId, name, Instant.now().toString())
        message = if (ok) "Saved as a usual meal." else "That meal isn't confirmed, so it was not saved."
        reload(context)
    }

    fun removeUsual(context: Context, id: String) {
        io.insulinriver.cairn.test.store.DecisionDatabase(context).deleteUsual(id)
        reload(context)
    }

    fun saveBaseline(context: Context, isf: String, cr: String, basal: String): Boolean {
        val parsed = Baseline(
            parseSegments(isf) ?: return false,
            parseSegments(cr) ?: return false,
            parseSegments(basal) ?: return false,
        )
        if (!parsed.complete()) return false
        ShadowBook(context).saveBaseline(parsed.toJson())
        saveSetup(context, setup.copy(baseline = "saved"))
        message = "Baseline saved on this phone."
        return true
    }

    fun loadWeekly(context: Context) {
        viewModelScope.launch {
            val picture = withContext(Dispatchers.IO) { readWeekly(context) }
            weekly = picture.picture
            portalLine = picture.portal
            if (picture.consent != null) consent = picture.consent
            if (picture.reconnect) {
                needsReconnect = true
                gmailOn = CredentialStore(context).gmailGranted()
                if (setup.gmail != "needs_reconnect" && gmailOn) {
                    saveSetup(context, setup.copy(gmail = "needs_reconnect"))
                }
            }
        }
    }

    fun askNotifications(activity: Activity, launcher: ActivityResultLauncher<String>) {
        if (Build.VERSION.SDK_INT < 33) {
            saveSetup(activity, setup.copy(notifications = "on"))
            return
        }
        val granted = ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (granted) saveSetup(activity, setup.copy(notifications = "on"))
        else launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    fun erase(context: Context) {
        eraseCairn(context)
        rows = emptyList()
        usuals = emptyList()
        setup = io.insulinriver.cairn.test.shadow.SetupState()
        weekly = null
        gmailOn = false
        needsReconnect = false
        consent = null
        mailCode = ""
        authNote = "token"
        GmailTokens.cache.drop()
        selected = null
        MailCheckScheduler.sync(context, false)
        message = "Longboard's data on this phone was erased."
    }

    private fun alignMailBanner(context: Context) {
        val status = mailStatusLine(mailLog(context).read(), java.time.ZoneId.systemDefault(), java.time.Instant.now())
        if (status == "No mail checks yet." || status == "Mail status unknown") return
        val current = message
        if (current.isNullOrBlank() || isReplaceableMailBanner(current)) message = status
    }

    private fun watchMailLog(context: Context) {
        if (mailWatch != null) return
        val dir = java.io.File(context.applicationContext.filesDir, "cairn")
        dir.mkdirs()
        val app = context.applicationContext
        mailWatch = object : FileObserver(dir, FileObserver.CLOSE_WRITE or FileObserver.MODIFY) {
            override fun onEvent(event: Int, path: String?) {
                if (path != "mail-log.txt") return
                Handler(Looper.getMainLooper()).post { alignMailBanner(app) }
            }
        }
        mailWatch?.startWatching()
    }

    private fun gmailSession(context: Context, place: MailCheckPlace) = Gmail403Session(
        PlayServicesGmailAuth(context),
        GmailTokens.cache,
        CredentialStore(context).asGrantStore(),
        place, revokeStore = CredentialStore(context).asScopeRevokeStore(),
        onAuth = { authNote = it },
    )

    private fun applyMailResult(context: Context, result: UseResult<PullReport>) {
        val store = CredentialStore(context)
        logoTick += 1
        when (result) {
            is UseResult.Ready -> {
                gmailOn = true
                needsReconnect = false
                consent = null
                if (setup.gmail == "needs_reconnect" && result.value.http in 200..299 && !result.value.failed) saveSetup(context, setup.copy(gmail = "connected"))
                message = result.value.note
                mailCode = if (result.value.failed || result.value.expired) result.value.failureCode else ""
            }
            is UseResult.NeedsReconnect -> {
                gmailOn = store.gmailGranted()
                needsReconnect = true
                if (setup.gmail != "needs_reconnect") saveSetup(context, setup.copy(gmail = "needs_reconnect"))
                message = result.message
                mailCode = "mail-reconnect"
                recordAuth(context, authNote, "mail-reconnect")
            }
            is UseResult.NotConnected -> {
                gmailOn = false
                message = result.message
            }
            is UseResult.Failed -> if (result.announce) {
                gmailOn = store.gmailGranted()
                if (!result.message.contains("Reconnect")) message = result.message
                mailCode = "mail-auth"
                recordAuth(context, "failed", "mail-auth")
            }
        }
    }

    private fun pull(context: Context, token: String): PullReport {
        val report = MailInbox(context).pull(token, place = io.insulinriver.cairn.test.shadow.ReadPlace.FOREGROUND)
        ShadowBook(context).drainQueuedReads()
        recordPull(context, authNote, report)
        val book = ShadowBook(context)
        for (row in report.added) {
            notifyNewCard(context, book, row)
        }
        return report
    }

    private fun notifyNewCard(context: Context, book: ShadowBook, row: io.insulinriver.cairn.test.shadow.DecisionRow) {
        if (row.shownAs == "ASK") {
            val receipt = ShadowBook.receiptOf(row)
            val looked = receipt?.let { book.look(it) }
            val usual = ShadowBook.usualOf(row)
            if (io.insulinriver.cairn.test.shadow.isUnreadableAsk(cardTitle(row)) || io.insulinriver.cairn.test.shadow.isUnreadableAsk(looked?.question)) {
                MealNotifier.showFound(context, row.id, "Longboard", cardTitle(row))
            } else {
                val notice = io.insulinriver.cairn.test.shadow.cardNotice(cardTitle(row), usual, looked)
                val choices = looked?.choices?.map { it.id to it.label }.orEmpty()
                MealNotifier.show(context, row.id, notice, choices, book.installId())
            }
        } else {
            MealNotifier.showFound(context, row.id, "Longboard", cardTitle(row))
        }
    }

    private data class WeeklyRead(
        val picture: WeeklyPicture,
        val portal: String?,
        val reconnect: Boolean,
        val consent: ConsentTicket?,
    )

    private fun readWeekly(context: Context): WeeklyRead {
        val book = ShadowBook(context)
        val baseline = baselineFrom(book.baselineJson())
        val creds = CredentialStore(context).load()
        val profiles = if (creds == null) emptyList() else {
            val backoff = io.insulinriver.cairn.test.net.NightscoutBackoff(io.insulinriver.cairn.test.appBackoff(context))
            val body = NightscoutReader(HttpsGetTransport()).readProfile(creds.first, creds.second, backoff)
            io.insulinriver.cairn.test.saveBackoff(context, backoff)
            if (body == null) emptyList() else parseProfiles(body)
        }
        val marks = marksFrom(book.weeksJson())
        val updated = nextMarks(baseline, profiles, marks, System.currentTimeMillis())
        if (updated != marks) book.saveWeeks(marksJson(updated))
        val picture = weeklyPicture(baseline, profiles, updated)
        if (picture.endoPrompt) maybeWeeklyNotice(context, book)
        val portal = portalLine(context, book)
        return WeeklyRead(picture, portal.text, portal.reconnect, portal.consent)
    }

    private fun maybeWeeklyNotice(context: Context, book: ShadowBook) {
        if (!book.claimWeeklyNotice(System.currentTimeMillis())) return
        MealNotifier.show(context, "weekly", weeklyNotice(), weeklyNotice().actions, book.installId())
    }

    private data class PortalLine(val text: String?, val reconnect: Boolean, val consent: ConsentTicket?)

    private fun portalLine(context: Context, book: ShadowBook): PortalLine {
        val sender = book.portalSender() ?: return PortalLine(
            "No clinic sender is saved. The prompt stays as plain text.",
            reconnect = false,
            consent = null,
        )
        val session = gmailSession(context, MailCheckPlace.FOREGROUND)
        val outcome = session.use(
            call = { token -> readPortal(token, sender) },
            unauthorized = { it.denied },
        )
        return when (outcome) {
            is UseResult.Ready -> PortalLine(outcome.value.text, reconnect = false, consent = null)
            is UseResult.NeedsReconnect -> PortalLine(outcome.message, reconnect = true, consent = session.consent)
            is UseResult.NotConnected -> PortalLine(
                "Gmail isn't connected, so there is no mail link.",
                reconnect = false,
                consent = null,
            )
            is UseResult.Failed -> PortalLine(
                "Longboard couldn't look for that mail. Nothing was sent.",
                reconnect = false,
                consent = null,
            )
        }
    }

    private data class PortalFetch(val text: String, val denied: Boolean)

    private fun readPortal(token: String, sender: String): PortalFetch {
        val listed = GmailGetTransport().get(portalSearchUrl(sender), token)
        if (listed.code == 401) return PortalFetch("", denied = true)
        if (listed.code != 200) return PortalFetch("Longboard couldn't look for that mail. Nothing was sent.", denied = false)
        val id = parseMessageList(listed.body).firstOrNull()?.id
            ?: return PortalFetch("No matching mail. Schedule a visit yourself. Longboard doesn't book one.", denied = false)
        val got = GmailGetTransport().get(messageGetUrl(id).replace("format=full", "format=metadata"), token)
        if (got.code == 401) return PortalFetch("", denied = true)
        if (got.code != 200) {
            return PortalFetch("A matching mail was found. Open it from Gmail. Longboard doesn't book a visit.", denied = false)
        }
        val msg = parseMessage(got.body)
        val web = mailWebUrl(id)
        return PortalFetch(listOfNotNull(msg?.from, msg?.subject, web).joinToString("\n"), denied = false)
    }

    private fun marksFrom(json: String?): List<WeekMark> {
        if (json.isNullOrBlank()) return emptyList()
        val arr = try {
            JSONArray(json)
        } catch (_: Exception) {
            return emptyList()
        }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            WeekMark(o.optLong("at"), o.optBoolean("capped"))
        }
    }

    private fun marksJson(marks: List<WeekMark>): String {
        val arr = JSONArray()
        for (m in marks) arr.put(JSONObject().put("at", m.atMs).put("capped", m.capped))
        return arr.toString()
    }
}
