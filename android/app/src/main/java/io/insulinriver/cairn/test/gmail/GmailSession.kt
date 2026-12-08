package io.insulinriver.cairn.test.gmail

/**
 * Asks Play Services for a Gmail read token.
 * A real client shows no UI. Consent is a ticket the screen may launch later, after a tap.
 */
interface GmailAuthClient {
    fun authorize(): GmailAuthAttempt

    /** Forget one access token so the next [authorize] does not reuse it. */
    fun clearToken(accessToken: String) {}
}

/** The Google consent screen. Only a tap in the foreground may call [launch]. */
interface ConsentTicket {
    fun launch()
}

sealed class GmailAuthAttempt {
    data class Token(val accessToken: String, val scopes: List<String>) : GmailAuthAttempt() {
        override fun toString(): String = "Token(accessToken=redacted, scopes=$scopes)"
    }
    data class NeedsConsent(val ticket: ConsentTicket) : GmailAuthAttempt()
    data class Failed(val message: String, val network: Boolean = false) : GmailAuthAttempt()
    /** A token came back without a granted-scope list. Do not use it. */
    data object MissingGrant : GmailAuthAttempt()
}

enum class MailCheckPlace { FOREGROUND, BACKGROUND }

/** "The user granted Gmail" lives here. An access token does not. */
interface GmailGrantStore {
    fun isGranted(): Boolean
    fun setGranted(value: Boolean)
    fun reconnectNoted(): Boolean
    fun setReconnectNoted(value: Boolean)
}

/**
 * One access token, kept in memory, with an expiry.
 * This is never the connected state. Drop it on expiry and on HTTP 401.
 */
class MemoryTokenCache(
    private val clock: () -> Long,
    private val ttlMs: Long = ACCESS_TOKEN_TTL_MS,
) {
    private val lock = Any()
    private var token: String? = null
    private var expiresAtMs: Long = 0L

    fun current(): String? = synchronized(lock) {
        val saved = token ?: return null
        if (clock() >= expiresAtMs) {
            token = null
            expiresAtMs = 0L
            return null
        }
        saved
    }

    fun store(accessToken: String) = synchronized(lock) {
        token = accessToken
        expiresAtMs = clock() + ttlMs
    }

    fun drop() = synchronized(lock) {
        token = null
        expiresAtMs = 0L
    }

    companion object {
        /**
         * Access tokens from this sign-in last about an hour.
         * Forget ours earlier so a later read does not keep a token that is about to die.
         */
        const val ACCESS_TOKEN_TTL_MS = 50L * 60L * 1000L
    }
}

object GmailTokens {
    val cache: MemoryTokenCache = MemoryTokenCache(clock = System::currentTimeMillis)
}

const val RECONNECT_MESSAGE = "Gmail needs to be connected again. Tap Reconnect Gmail."
const val RECONNECT_NOTICE = "Tap to reconnect Gmail."

sealed class UseResult<out T> {
    data class Ready<T>(val value: T) : UseResult<T>()
    data class NeedsReconnect(val showButton: Boolean, val postNotice: Boolean, val message: String) : UseResult<Nothing>()
    data class NotConnected(val message: String) : UseResult<Nothing>()
    data class Failed(val message: String, val announce: Boolean = true) : UseResult<Nothing>()
}

/**
 * Gets a token for one mail check, then runs the check.
 * Always calls [GmailAuthClient.authorize] first. On HTTP 401, drops the token,
 * authorizes once more, and retries the check once. Does not clear the granted flag.
 */
class GmailSession(
    private val auth: GmailAuthClient,
    private val cache: MemoryTokenCache,
    private val grants: GmailGrantStore,
    private val place: MailCheckPlace,
    private val onAuth: (String) -> Unit = {},
) {
    var consent: ConsentTicket? = null
        private set

    fun <T> use(call: (String) -> T, unauthorized: (T) -> Boolean): UseResult<T> {
        if (!grants.isGranted()) return UseResult.NotConnected("Gmail isn't connected.")
        when (val first = freshToken()) {
            is Fresh.Consent -> return reconnect()
            is Fresh.MissingGrant -> return reconnect()
            is Fresh.Failed -> return UseResult.Failed(first.message)
            is Fresh.Token -> {
                val value = call(first.value)
                if (!unauthorized(value)) return success(value)
                forget(first.value)
            }
        }
        when (val second = freshToken()) {
            is Fresh.Consent -> return reconnect()
            is Fresh.MissingGrant -> return reconnect()
            is Fresh.Failed -> {
                if (second.network) return UseResult.Failed(second.message)
                return reconnect()
            }
            is Fresh.Token -> {
                val value = call(second.value)
                if (unauthorized(value)) {
                    forget(second.value)
                    return reconnect()
                }
                return success(value)
            }
        }
    }

    private fun forget(accessToken: String) {
        cache.drop()
        auth.clearToken(accessToken)
    }

    private fun <T> success(value: T): UseResult<T> {
        grants.setReconnectNoted(false)
        return UseResult.Ready(value)
    }

    private fun reconnect(): UseResult<Nothing> {
        val background = place == MailCheckPlace.BACKGROUND
        val post = background && !grants.reconnectNoted()
        if (post) grants.setReconnectNoted(true)
        return UseResult.NeedsReconnect(
            showButton = !background,
            postNotice = post,
            message = if (background) RECONNECT_NOTICE else RECONNECT_MESSAGE,
        )
    }

    private fun freshToken(): Fresh {
        return when (val attempt = auth.also { (it as? PlayServicesGmailAuth)?.authStage = if (place == MailCheckPlace.BACKGROUND) "authorize-bg" else "authorize-fg" }.authorize()) {
            is GmailAuthAttempt.NeedsConsent -> {
                consent = attempt.ticket
                onAuth("consent")
                Fresh.Consent
            }
            is GmailAuthAttempt.MissingGrant -> {
                cache.drop()
                onAuth("scopes-missing")
                Fresh.MissingGrant
            }
            is GmailAuthAttempt.Failed -> {
                onAuth(if (attempt.network) "failed-network" else "failed")
                Fresh.Failed(attempt.message, attempt.network)
            }
            is GmailAuthAttempt.Token -> {
                if (attempt.scopes.isEmpty()) {
                    cache.drop()
                    onAuth("scopes-missing")
                    Fresh.MissingGrant
                } else if (!grantsReadonly(attempt.scopes)) {
                    cache.drop()
                    onAuth("scopes-rejected")
                    Fresh.Failed(
                        "Longboard only reads mail. That sign-in included another permission, so it was not used.",
                        network = false,
                    )
                } else {
                    cache.store(attempt.accessToken)
                    grants.setGranted(true)
                    consent = null
                    onAuth("token-${scopeNote(attempt.scopes)}")
                    Fresh.Token(attempt.accessToken)
                }
            }
        }
    }

    private sealed class Fresh {
        data class Token(val value: String) : Fresh() {
            override fun toString(): String = "Token(redacted)"
        }
        data object Consent : Fresh()
        data object MissingGrant : Fresh()
        data class Failed(val message: String, val network: Boolean) : Fresh()
    }
}

/**
 * An older build stored an access token, or marked Gmail as needing reconnect after that token died.
 * A saved "connected" with no token is a disconnect, so it does not count.
 */
fun migratedGmailGrant(hadAccessToken: Boolean, setupGmail: String): Boolean =
    hadAccessToken || setupGmail == "needs_reconnect"

fun gmailButtonLabel(needsReconnect: Boolean, gmailOn: Boolean): String = when {
    needsReconnect -> "Reconnect Gmail"
    gmailOn -> "Gmail connected"
    else -> "Connect Gmail"
}
