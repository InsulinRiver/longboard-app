package io.insulinriver.cairn.test.gmail

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import io.insulinriver.cairn.test.ui.signingCertSha1
import java.util.concurrent.TimeUnit

data class GmailGrant(val accessToken: String, val scopes: List<String>, val resolution: PendingIntent?) {
    override fun toString(): String = "GmailGrant(accessToken=redacted, scopes=$scopes, hasResolution=${resolution != null})"
}

/** Holds the consent PendingIntent. [launch] does not start it. The screen starts it after a tap. */
class PlayConsentTicket(val pending: PendingIntent) : ConsentTicket {
    override fun launch() = Unit
}

/**
 * Play Services authorization client.
 * When Gmail was already granted, [authorize] returns a fresh access token and shows nothing.
 */
class PlayServicesGmailAuth(private val context: Context) : GmailAuthClient {
    var authStage: String = "authorize-fg"
    override fun authorize(): GmailAuthAttempt {
        return try {
            val result = Tasks.await(
                Identity.getAuthorizationClient(context).authorize(readonlyAuthorizationRequest()),
                20,
                TimeUnit.SECONDS,
            )
            attemptFrom(result, context).also { rememberGmailAccount(result); GmailSignInTrace.noteAuthorizeOk(context, authStage, result) }
        } catch (error: Exception) {
            val code = statusCode(error)
            val network = code == null
            val message = if (network) {
                "Longboard couldn't reach Google sign-in. Gmail stays connected on this phone."
            } else {
                GmailSignInTrace.noteAuthorizeErr(context, authStage, error)
                gmailSignInFailure(code, context.packageName, signingCertSha1(context), authStage, apiStatusMessage(error), errorClassName(error))
            }
            GmailAuthAttempt.Failed(message, network = network)
        }
    }

    override fun clearToken(accessToken: String) {
        if (accessToken.isBlank()) return
        try {
            Tasks.await(
                Identity.getAuthorizationClient(context).clearToken(
                    ClearTokenRequest.builder().setToken(accessToken).build(),
                ),
                20,
                TimeUnit.SECONDS,
            )
        } catch (_: Exception) {
            // The next authorize() still runs.
        }
    }
}

fun readonlyAuthorizationRequest(): AuthorizationRequest = AuthorizationRequest.builder()
    .setRequestedScopes(listOf(Scope(GMAIL_READONLY_SCOPE)))
    .setOptOutIncludingGrantedScopes(true)
    .build()

/**
 * Starts Google sign-in for the read-only Gmail scope.
 * Play services picks the Android OAuth client from this app's package name and signing certificate.
 * No client id is compiled into the app, and no offline server code is requested.
 */
/**
 * What to register on the Android OAuth client when sign-in fails with status 10
 * (DEVELOPER_ERROR): this package name and this signing SHA-1. The scope stays read-only.
 */
fun gmailSignInFailure(statusCode: Int?, packageName: String, signingSha1: String, stage: String = "sign-in", statusMessage: String? = null, errorClass: String? = null): String {
    val status = statusCode?.toString() ?: "none"
    return formatGmailSignInFailure(status, statusCode, packageName, signingSha1, stage, statusMessage, errorClass)
}

fun beginGmailSignIn(activity: Activity, onResult: (GmailGrant?, String) -> Unit) {
    GmailSignInTrace.begin(activity)
    Identity.getAuthorizationClient(activity)
        .authorize(readonlyAuthorizationRequest())
        .addOnSuccessListener { rememberGmailAccount(it); GmailSignInTrace.noteAuthorizeOk(activity, "authorize-fg", it); deliver(activity, it, onResult) }
        .addOnFailureListener { error ->
            val code = (error as? ApiException)?.statusCode
            GmailSignInTrace.noteAuthorizeErr(activity, "authorize-fg", error)
            onResult(null, gmailSignInFailure(code, activity.packageName, signingCertSha1(activity), "authorize-fg", apiStatusMessage(error), errorClassName(error)))
        }
}

fun grantFromIntent(activity: Activity, data: Intent?): GmailGrant? {
    if (data == null) return null
    return try {
        toGrant(Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data).also { rememberGmailAccount(it); GmailSignInTrace.noteParseAuthorization(activity, it) })
    } catch (error: Exception) {
        null.also { GmailSignInTrace.noteParseErr(activity, error) }
    }
}

fun grantFailure(activity: Activity, data: Intent?, resultCode: Int): String {
    if (data == null) {
        GmailSignInTrace.noteParseErr(activity, IllegalArgumentException("dataNull"))
    }
    if (data != null) {
        try {
            Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data).also { rememberGmailAccount(it); GmailSignInTrace.noteParseAuthorization(activity, it) }
        } catch (error: Exception) {
            GmailSignInTrace.noteParseErr(activity, error)
            val code = (error as? ApiException)?.statusCode ?: resultCode
            return gmailSignInFailure(code, activity.packageName, signingCertSha1(activity), "intent-result $resultCode", apiStatusMessage(error), errorClassName(error))
        }
    }
    return gmailSignInFailure(resultCode, activity.packageName, signingCertSha1(activity), "intent-result $resultCode", null, null)
}

private fun deliver(activity: Activity, result: AuthorizationResult, onResult: (GmailGrant?, String) -> Unit) {
    val grant = toGrant(result)
    if (grant == null) onResult(null, gmailSignInFailure(null, activity.packageName, signingCertSha1(activity)))
    else if (grant.resolution != null) onResult(grant, "")
    else onResult(grant, "Gmail connected on this phone.")
}

private fun attemptFrom(result: AuthorizationResult, context: Context): GmailAuthAttempt {
    if (result.hasResolution()) {
        val pending = result.pendingIntent
            ?: return GmailAuthAttempt.Failed(
                "Google sign-in needs a confirmation, but this phone didn't provide one.",
            )
        return GmailAuthAttempt.NeedsConsent(PlayConsentTicket(pending))
    }
    val token = result.accessToken
    if (token.isNullOrBlank()) {
        return GmailAuthAttempt.Failed(gmailSignInFailure(null, context.packageName, signingCertSha1(context)))
    }
    val scopes = grantedScopeList(result.grantedScopes)
    if (scopes.isEmpty()) return GmailAuthAttempt.MissingGrant
    if (!grantsReadonly(scopes)) {
        return GmailAuthAttempt.Failed("Longboard only reads mail. That sign-in included another permission, so it was not used.")
    }
    return GmailAuthAttempt.Token(token, scopes)
}

private fun statusCode(error: Exception): Int? {
    val direct = error as? ApiException
    if (direct != null) return direct.statusCode
    val cause = error.cause
    if (cause is ApiException) return cause.statusCode
    return null
}

private fun toGrant(result: AuthorizationResult): GmailGrant? {
    if (result.hasResolution()) {
        val pending = result.pendingIntent ?: return null
        return GmailGrant("", emptyList(), pending)
    }
    val token = result.accessToken ?: return null
    if (token.isBlank()) return null
    return GmailGrant(token, grantedScopeList(result.grantedScopes), null)
}

fun grantedScopeList(scopes: List<String>?): List<String> = scopes ?: emptyList()

/**
 * True only when gmail.readonly is present and every other scope is openid, email, or profile.
 * An empty list is not a grant. A user can untick Gmail on the consent screen and leave this empty.
 */
fun grantsReadonly(scopes: List<String>): Boolean {
    if (scopes.isEmpty()) return false
    if (!scopes.any { isReadonlyScope(it) }) return false
    return scopes.all { isAllowedIdentityOrReadonly(it) }
}

fun isAllowedIdentityOrReadonly(scope: String): Boolean {
    if (isReadonlyScope(scope)) return true
    val tail = scope.substringAfterLast('/')
    return tail in ALLOWED_IDENTITY
}

fun isReadonlyScope(scope: String): Boolean =
    scope == GMAIL_READONLY_SCOPE || scope.endsWith("/gmail.readonly")

private val ALLOWED_IDENTITY = setOf("openid", "email", "profile", "userinfo.email", "userinfo.profile")

