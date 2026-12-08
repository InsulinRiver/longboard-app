package io.insulinriver.cairn.test.gmail

import android.accounts.Account
import android.app.Activity
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.Scope
import java.util.Timer
import java.util.TimerTask
import java.util.concurrent.atomic.AtomicBoolean

enum class Gmail403Kind { SCOPE, API_DISABLED, RATE_LIMIT, DAILY_LIMIT, ACCOUNT_POLICY, UNKNOWN }

private val SHORT_RATE = setOf("rateLimitExceeded", "userRateLimitExceeded", "RATE_LIMIT_EXCEEDED", "RESOURCE_EXHAUSTED")

/** True when the sentence tells the user to tap Reconnect Gmail. The button must match. */
fun kindShowsReconnect(kind: Gmail403Kind): Boolean = when (kind) {
    Gmail403Kind.SCOPE, Gmail403Kind.UNKNOWN -> true
    Gmail403Kind.API_DISABLED, Gmail403Kind.RATE_LIMIT, Gmail403Kind.DAILY_LIMIT, Gmail403Kind.ACCOUNT_POLICY -> false
}

fun classify403(http: Int, status: String?, reason: String?, legacy: String?): Gmail403Kind? {
    val r = reason?.ifBlank { null }
    val l = legacy?.ifBlank { null }
    val disabled = r == "SERVICE_DISABLED" || r == "accessNotConfigured" || l == "accessNotConfigured"
    val scope = r == "ACCESS_TOKEN_SCOPE_INSUFFICIENT" || r == "insufficientPermissions" || l == "insufficientPermissions"
    val daily = r == "dailyLimitExceeded" || l == "dailyLimitExceeded"
    val rate = http == 429 ||
        status == "RESOURCE_EXHAUSTED" ||
        r in SHORT_RATE ||
        l in SHORT_RATE
    val policy = r == "ACCESS_DENIED" || r == "domainPolicy" || l == "domainPolicy"
    if (http != 403 && http != 429 && !disabled && !scope && !daily && !rate && !policy) return null
    return when {
        disabled -> Gmail403Kind.API_DISABLED
        scope -> Gmail403Kind.SCOPE
        daily -> Gmail403Kind.DAILY_LIMIT
        rate -> Gmail403Kind.RATE_LIMIT
        policy -> Gmail403Kind.ACCOUNT_POLICY
        http == 429 -> Gmail403Kind.RATE_LIMIT
        else -> Gmail403Kind.UNKNOWN
    }
}

fun sentence403(kind: Gmail403Kind): MailCheckWords = when (kind) {
    Gmail403Kind.SCOPE -> MailCheckWords(
        "Gmail said this sign-in can't read mail. Tap Reconnect Gmail and allow reading email.",
        "mail-scope",
    )
    Gmail403Kind.API_DISABLED -> MailCheckWords(
        "Gmail is turned off for this Google Cloud project. This needs a fix in Google Cloud, not on your phone.",
        "mail-disabled",
    )
    Gmail403Kind.RATE_LIMIT -> MailCheckWords(
        "Gmail asked Longboard to slow down. Longboard will try again in 15 minutes.",
        "mail-403-rate",
    )
    Gmail403Kind.DAILY_LIMIT -> MailCheckWords(
        "Gmail's daily read limit was reached. It resets tomorrow.",
        "mail-403-daily",
    )
    Gmail403Kind.ACCOUNT_POLICY -> MailCheckWords(
        "This Google account doesn't allow other apps to read mail. Try your personal Gmail account.",
        "mail-403-policy",
    )
    Gmail403Kind.UNKNOWN -> MailCheckWords(
        "Gmail refused this read and didn't say why. Tap Reconnect Gmail. If it happens again, check the Mail log.",
        "mail-403",
    )
}

/** The sentence mentions Reconnect Gmail exactly when the button should say Reconnect Gmail. */
fun copyAgreesWithButton(kind: Gmail403Kind, needsReconnect: Boolean, gmailOn: Boolean): Boolean {
    val asks = sentence403(kind).sentence.contains("Reconnect Gmail")
    val shows = gmailButtonLabel(needsReconnect, gmailOn) == "Reconnect Gmail"
    return asks == shows && asks == kindShowsReconnect(kind)
}

fun classifyPull403(report: PullReport): Gmail403Kind? = classify403(
    http = report.http,
    status = report.remoteStatus.ifBlank { null },
    reason = report.remoteReason.ifBlank { null },
    legacy = report.remoteLegacyReason.ifBlank { null },
)

interface ScopeRevokeStore {
    fun scopeRevokeNeeded(): Boolean
    fun setScopeRevokeNeeded(value: Boolean)
    fun gmailAccountName(): String? = null
    fun setGmailAccountName(name: String?) {}
}

object NoOpScopeRevokeStore : ScopeRevokeStore {
    override fun scopeRevokeNeeded(): Boolean = false
    override fun setScopeRevokeNeeded(value: Boolean) {}
}

enum class RevokeOutcome { REVOKED, NO_ACCOUNT, FAILED }

/** In-memory copy for this process. The name is also kept in encrypted prefs. */
@Volatile
var lastGmailAccount: Account? = null

object GmailReconnectMemory {
    @Volatile var persist: ScopeRevokeStore? = null
}

const val REVOKE_TIMEOUT_MS = 10_000L

fun shouldRevokeBeforeSignIn(reconnecting: Boolean, scopeRevokeNeeded: Boolean): Boolean =
    reconnecting || scopeRevokeNeeded

fun rememberGmailAccount(result: AuthorizationResult) {
    val account = result.toGoogleSignInAccount()?.account ?: return
    lastGmailAccount = account
    val name = account.name?.trim().orEmpty()
    if (name.isNotEmpty()) GmailReconnectMemory.persist?.setGmailAccountName(name)
}

fun revokeAccountName(): String? {
    val live = lastGmailAccount?.name?.trim().orEmpty()
    if (live.isNotEmpty()) return live
    return GmailReconnectMemory.persist?.gmailAccountName()?.trim()?.takeIf { it.isNotEmpty() }
}

fun accountForRevoke(): Account? {
    val name = revokeAccountName() ?: return null
    return Account(name, "com.google")
}

fun dropCachedGmailToken(cache: MemoryTokenCache = GmailTokens.cache) {
    cache.drop()
}

/** One in-flight Check mail and one in-flight Reconnect. A second tap does nothing. */
object MailActionGate {
    private val check = AtomicBoolean(false)
    private val reconnect = AtomicBoolean(false)
    fun enterCheck(): Boolean = check.compareAndSet(false, true)
    fun leaveCheck() { check.set(false) }
    fun enterReconnect(): Boolean = reconnect.compareAndSet(false, true)
    fun leaveReconnect() { reconnect.set(false) }
}

fun armRevokeTimeout(timeoutMs: Long, onTimeout: () -> Unit): () -> Unit {
    val timer = Timer(true)
    timer.schedule(object : TimerTask() {
        override fun run() { onTimeout() }
    }, timeoutMs)
    return { timer.cancel() }
}

/**
 * Reconnect revokes the old grant, then asks again. A first connect does not revoke.
 * [revoke] always runs to completion before [signIn] when [reconnecting] is true.
 */
fun reconnectThenSignIn(reconnecting: Boolean, revoke: (onDone: () -> Unit) -> Unit, signIn: () -> Unit) {
    if (!reconnecting) {
        signIn()
        return
    }
    revoke { signIn() }
}

/** Foreground reconnect: revoke the old grant, then open Google sign-in. Never called from MailCheckWorker. */
fun beginGmailReconnect(activity: Activity, reconnecting: Boolean, onResult: (GmailGrant?, String) -> Unit) {
    if (!MailActionGate.enterReconnect()) return
    val finish = { grant: GmailGrant?, text: String ->
        try {
            onResult(grant, text)
        } finally {
            MailActionGate.leaveReconnect()
        }
    }
    val revokeFirst = shouldRevokeBeforeSignIn(
        reconnecting,
        GmailReconnectMemory.persist?.scopeRevokeNeeded() == true,
    )
    try {
        reconnectThenSignIn(
            reconnecting = revokeFirst,
            revoke = { done -> revokeGmailAccess(activity) { done() } },
            signIn = { beginGmailSignIn(activity, finish) },
        )
    } catch (error: Exception) {
        MailActionGate.leaveReconnect()
        throw error
    }
}

/** Foreground-only revoke before re-consent. Drops the cached token. Never called from MailCheckWorker. */
fun revokeGmailAccess(activity: Activity, onDone: (RevokeOutcome) -> Unit) {
    dropCachedGmailToken()
    val account = accountForRevoke()
    if (account == null) {
        onDone(RevokeOutcome.NO_ACCOUNT)
        return
    }
    val once = AtomicBoolean(false)
    fun finish(outcome: RevokeOutcome) {
        if (once.compareAndSet(false, true)) onDone(outcome)
    }
    val cancel = armRevokeTimeout(REVOKE_TIMEOUT_MS) { finish(RevokeOutcome.FAILED) }
    try {
        val req = RevokeAccessRequest.builder()
            .setAccount(account)
            .setScopes(listOf(Scope(GMAIL_READONLY_SCOPE)))
            .build()
        Identity.getAuthorizationClient(activity)
            .revokeAccess(req)
            .addOnSuccessListener { cancel(); finish(RevokeOutcome.REVOKED) }
            .addOnFailureListener { cancel(); finish(RevokeOutcome.FAILED) }
    } catch (_: Exception) {
        cancel()
        finish(RevokeOutcome.FAILED)
    }
}

/**
 * WP1 session wrapper with HTTP 403 SCOPE recovery (retry once -> NeedsReconnect)
 * and optional foreground token cache reuse.
 */
class Gmail403Session(
    private val auth: GmailAuthClient,
    private val cache: MemoryTokenCache,
    private val grants: GmailGrantStore,
    private val place: MailCheckPlace,
    private val revokeStore: ScopeRevokeStore = NoOpScopeRevokeStore,
    private val reuseCachedToken: Boolean = false,
    private val onAuth: (String) -> Unit = {},
    private val flight: MailAuthFlight = MailAuthFlight.shared,
) {
    var consent: ConsentTicket? = null
        private set

    /** Today's Check. Classifies a [PullReport] and shares [use] with the worker. */
    fun <T> use(call: (String) -> T, unauthorized: (T) -> Boolean): UseResult<T> =
        use(call, unauthorized) { pullKind(it) }

    /**
     * One implementation for both callers. A token-fetch failure (timeout, Play Services hiccup)
     * is [UseResult.Failed]. It does not ask the user to reconnect.
     */
    fun <T> use(
        call: (String) -> T,
        unauthorized: (T) -> Boolean,
        forbidden: (T) -> Gmail403Kind?,
    ): UseResult<T> {
        if (!MailActionGate.enterCheck()) return UseResult.Failed("Longboard is already checking mail.", announce = false)
        try {
            if (!grants.isGranted()) return UseResult.NotConnected("Gmail isn't connected.")
            when (val first = mailFresh(allowCache = reuseCachedToken)) {
                is MailFresh.Consent -> return reconnect()
                is MailFresh.MissingGrant -> return reconnect()
                is MailFresh.Failed -> return UseResult.Failed(first.message, announce = first.announce)
                is MailFresh.Token -> {
                    val step = handleCall(first.value, call, unauthorized, forbidden, canRetry = true)
                    if (step != null) return step
                }
            }
            return when (val second = mailFresh(allowCache = false)) {
                is MailFresh.Consent -> reconnect()
                is MailFresh.MissingGrant -> reconnect()
                is MailFresh.Failed -> UseResult.Failed(second.message, announce = second.announce)
                is MailFresh.Token -> handleCall(second.value, call, unauthorized, forbidden, canRetry = false)
                    ?: reconnect()
            }
        } finally {
            MailActionGate.leaveCheck()
        }
    }

    private fun <T> handleCall(
        token: String,
        call: (String) -> T,
        unauthorized: (T) -> Boolean,
        forbidden: (T) -> Gmail403Kind?,
        canRetry: Boolean,
    ): UseResult<T>? {
        val value = call(token)
        val kind = forbidden(value)
        if (!unauthorized(value) && kind == null) return success(value)
        if (kind == Gmail403Kind.UNKNOWN) {
            forget(token)
            revokeStore.setScopeRevokeNeeded(true)
            return reconnect(sentence403(Gmail403Kind.UNKNOWN).sentence)
        }
        if (kind != null && kind != Gmail403Kind.SCOPE) {
            cache.drop()
            return UseResult.Ready(value)
        }
        forget(token)
        if (kind == Gmail403Kind.SCOPE) revokeStore.setScopeRevokeNeeded(true)
        if (canRetry) return null
        return if (kind == Gmail403Kind.SCOPE) reconnect(sentence403(Gmail403Kind.SCOPE).sentence) else reconnect()
    }

    private fun <T> pullKind(value: T): Gmail403Kind? {
        val report = value as? PullReport ?: return null
        return classifyPull403(report)
    }

    private fun forget(accessToken: String) {
        cache.drop()
        auth.clearToken(accessToken)
    }

    private fun <T> success(value: T): UseResult<T> {
        revokeStore.setScopeRevokeNeeded(false)
        grants.setReconnectNoted(false)
        return UseResult.Ready(value)
    }

    private fun mailFresh(allowCache: Boolean): MailFresh {
        if (allowCache && place == MailCheckPlace.FOREGROUND) {
            cache.current()?.let { return MailFresh.Token(it) }
        }
        val outcome = flight.authorize {
            auth.also {
                (it as? PlayServicesGmailAuth)?.authStage =
                    if (place == MailCheckPlace.BACKGROUND) "authorize-bg" else "authorize-fg"
            }.authorize()
        }
        return when (val attempt = outcome.attempt) {
            is GmailAuthAttempt.NeedsConsent -> {
                consent = attempt.ticket
                onAuth("consent")
                MailFresh.Consent
            }
            is GmailAuthAttempt.MissingGrant -> {
                cache.drop()
                onAuth("scopes-missing")
                MailFresh.MissingGrant
            }
            is GmailAuthAttempt.Failed -> {
                if (outcome.announce) onAuth(if (attempt.network) "failed-network" else "failed")
                MailFresh.Failed(attempt.message, attempt.network, announce = outcome.announce)
            }
            is GmailAuthAttempt.Token -> {
                if (attempt.scopes.isEmpty()) {
                    cache.drop()
                    onAuth("scopes-missing")
                    MailFresh.MissingGrant
                } else if (!grantsReadonly(attempt.scopes)) {
                    cache.drop()
                    onAuth("scopes-rejected")
                    MailFresh.Failed(
                        "Longboard only reads mail. That sign-in included another permission, so it was not used.",
                        network = false,
                    )
                } else {
                    cache.store(attempt.accessToken)
                    grants.setGranted(true)
                    consent = null
                    onAuth("token-${scopeNote(attempt.scopes)}")
                    MailFresh.Token(attempt.accessToken)
                }
            }
        }
    }

    private sealed class MailFresh {
        data class Token(val value: String) : MailFresh()
        data object Consent : MailFresh()
        data object MissingGrant : MailFresh()
        data class Failed(val message: String, val network: Boolean, val announce: Boolean = true) : MailFresh()
    }

    private fun reconnect(customMessage: String? = null): UseResult<Nothing> {
        val bg = place == MailCheckPlace.BACKGROUND
        val post = bg && !grants.reconnectNoted()
        if (post) grants.setReconnectNoted(true)
        return UseResult.NeedsReconnect(
            showButton = !bg,
            postNotice = post,
            message = if (bg) RECONNECT_NOTICE else (customMessage ?: RECONNECT_MESSAGE),
        )
    }
}
