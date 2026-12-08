package io.insulinriver.cairn.test.gmail

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import io.insulinriver.cairn.test.BuildConfig
import io.insulinriver.cairn.test.ui.formatSigningCerts
import io.insulinriver.cairn.test.ui.signingCertList
import java.time.Instant

/**
 * One scrubbed Connect Gmail trace in ordinary app preferences.
 * A new Connect tap overwrites it. Disconnect clears it.
 */
object GmailSignInTrace {
    const val LOG_TAG = "LongboardGmailAuth"
    private const val PREFS = "longboard-gmail-trace"
    private const val KEY = "trace"
    private val secretKey = Regex("token|auth|secret|email|account|cookie|credential", RegexOption.IGNORE_CASE)
    private val secretText = Regex("token|auth|secret|account|cookie|credential|ya29|bearer", RegexOption.IGNORE_CASE)

    /** Bumps when the stored blob changes so a visible Gmail card re-reads it. */
    var revision by mutableStateOf(0)
        private set

    fun read(context: Context): String? =
        prefs(context).getString(KEY, null)?.takeIf { it.isNotBlank() }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY).apply()
        revision += 1
    }

    /** Fresh trace: header plus the request-built step. */
    fun begin(context: Context) {
        val header = buildString {
            append("header time=").append(Instant.now().toString())
            append(" version=").append(BuildConfig.VERSION_NAME)
            append(" (").append(BuildConfig.VERSION_CODE).append(")")
            append(" package=").append(context.packageName)
            val certs = signingCertList(context)
            append(" sha1=").append(certs.apkSigners.firstOrNull() ?: certs.history.firstOrNull() ?: "unknown")
            append(" ").append(formatSigningCerts(certs.apkSigners, certs.history, certs.legacy))
            append(" signingCertificateHistory=").append(certs.history.size)
            append(" playServices=").append(playServicesVersion(context))
            append(" model=").append(Build.MODEL ?: "unknown")
            append(" API ").append(Build.VERSION.SDK_INT)
        }
        val step = "1 request-built scopes=$GMAIL_READONLY_SCOPE optOutIncludingGrantedScopes=true"
        write(context, scrubTraceText(header) + "\n" + step)
    }

    fun noteAuthorizeOk(context: Context, stage: String, result: AuthorizationResult) {
        val scopes = grantedScopeList(result.grantedScopes)
        val token = !result.accessToken.isNullOrBlank()
        append(
            context,
            "2 $stage-ok hasResolution=${result.hasResolution()} pendingIntentPresent=${result.pendingIntent != null} hasAccessToken=$token grantedScopes=${scopes.size} ${scopes.joinToString(" ")}",
        )
    }

    fun noteAuthorizeErr(context: Context, stage: String, error: Throwable) {
        append(context, "2 $stage-err ${errorDetail(error)}")
    }

    fun noteResolution(context: Context) {
        append(context, "3 resolution-launched StartIntentSenderForResult")
    }

    fun noteIntentResult(context: Context, resultCode: Int, data: Intent?) {
        val extras = data?.extras
        val pairs = extras?.keySet()?.map { key -> key to extras.get(key) }.orEmpty()
        val summary = summarizeExtras(pairs)
        append(
            context,
            "4 intent-result resultCode=${resultCodeLabel(resultCode)} dataNull=${data == null} extras=$summary",
        )
    }

    fun noteParseOk(context: Context, grant: GmailGrant) {
        val pending = grant.resolution != null
        val followUp = if (pending) " follow-up-resolution-not-launched" else ""
        appendStep5(
            context,
            "5 parse-intent-ok hasAccessToken=${grant.accessToken.isNotBlank()} hasResolution=$pending pendingIntentPresent=$pending grantedScopes=${grant.scopes.size} ${grant.scopes.joinToString(" ")} grantsReadonly=${grantsReadonly(grant.scopes)}$followUp",
        )
    }

    /** Logs a successful parse of the account-picker intent, including a still-open resolution. */
    fun noteParseAuthorization(context: Context, result: AuthorizationResult) {
        val token = !result.accessToken.isNullOrBlank()
        val pending = result.pendingIntent != null
        val resolution = result.hasResolution()
        val scopes = grantedScopeList(result.grantedScopes)
        val followUp = if (resolution) " follow-up-resolution-not-launched" else ""
        appendStep5(
            context,
            "5 parse-intent-ok hasAccessToken=$token hasResolution=$resolution pendingIntentPresent=$pending grantedScopes=${scopes.size} ${scopes.joinToString(" ")} grantsReadonly=${grantsReadonly(scopes)}$followUp",
        )
    }

    fun noteParseErr(context: Context, error: Throwable) {
        appendStep5(context, "5 parse-intent-err ${parseErrorDetail(error)}")
    }

    /** Class name, Play status, and cause chain. Secrets are already scrubbed. */
    fun parseErrorDetail(error: Throwable): String {
        val api = generateSequence(error) { it.cause }.mapNotNull { it as? ApiException }.firstOrNull()
        val status = if (api == null) {
            "statusCode=none statusName=none statusMessage="
        } else {
            val message = safeExtraString(api.status.statusMessage ?: api.message ?: "")
            "statusCode=${api.statusCode} statusName=${statusName(api.statusCode)} statusMessage=$message"
        }
        return "class=${error.javaClass.name} $status causes=${causeChain(error)}"
    }

    fun noteStore(context: Context, outcome: String) {
        append(context, "6 post-auth-store outcome=$outcome")
    }

    fun resultCodeLabel(resultCode: Int): String = when (resultCode) {
        Activity.RESULT_OK -> "RESULT_OK"
        Activity.RESULT_CANCELED -> "RESULT_CANCELED"
        else -> resultCode.toString()
    }

    /**
     * Every extra key, with its Java type and a safe value.
     * Secret keys are omitted. Status parcels expose statusCode and a scrubbed statusMessage.
     */
    fun summarizeExtras(entries: List<Pair<String, Any?>>): String {
        return entries.mapNotNull { (key, value) ->
            if (secretKey.containsMatchIn(key)) return@mapNotNull null
            val type = value?.javaClass?.name ?: "null"
            val rendered = renderExtra(value)
            if (rendered == null) "$key:$type" else "$key:$type=$rendered"
        }.joinToString(",")
    }

    private fun renderExtra(value: Any?): String? = when (value) {
        null -> "null"
        is Boolean, is Int, is Long, is Short, is Byte, is Float, is Double -> value.toString()
        is String -> safeExtraString(value)
        is Status -> {
            val message = value.statusMessage?.let { safeExtraString(it) }.orEmpty()
            "statusCode=${value.statusCode} statusMessage=$message"
        }
        else -> null
    }

    private fun safeExtraString(value: String): String {
        if (value.length > 80) return "[redacted]"
        val scrubbed = scrubTraceText(value)
        if (scrubbed.length > 80 || scrubbed.contains('@') || secretText.containsMatchIn(scrubbed)) return "[redacted]"
        return scrubbed
    }

    private fun errorDetail(error: Throwable): String {
        val api = generateSequence(error) { it.cause }.mapNotNull { it as? com.google.android.gms.common.api.ApiException }.firstOrNull()
        val code = api?.statusCode
        val codeText = if (code == null) "none" else "$code ${statusName(code)}"
        val chain = causeChain(error)
        return "class=${error.javaClass.simpleName} statusCode=$codeText message=${scrubTraceText(apiStatusMessage(error) ?: error.message ?: "")} causes=$chain"
    }

    private fun causeChain(error: Throwable): String {
        val parts = ArrayList<String>()
        var current = error.cause
        var guard = 0
        while (current != null && guard < 4) {
            val message = safeExtraString(current.message ?: "")
            parts += "causeClass=${current.javaClass.name} causeMessage=$message"
            current = current.cause
            guard += 1
        }
        return if (parts.isEmpty()) "none" else parts.joinToString(" | ")
    }

    private fun statusName(code: Int): String = try {
        CommonStatusCodes.getStatusCodeString(code)
    } catch (_: Exception) {
        "unknown"
    }

    private fun appendStep5(context: Context, line: String) {
        val last = read(context)?.lineSequence()?.lastOrNull().orEmpty()
        if (last.startsWith("5 parse-intent")) return
        append(context, line)
    }

    private fun append(context: Context, line: String) {
        val safe = scrubTraceText(line)
        Log.w(LOG_TAG, safe)
        val current = read(context)
        write(context, if (current.isNullOrBlank()) safe else current + "\n" + safe)
    }

    private fun write(context: Context, text: String) {
        prefs(context).edit().putString(KEY, text).apply()
        revision += 1
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun playServicesVersion(context: Context): String = try {
        GoogleApiAvailability.getInstance().getApkVersion(context).toString()
    } catch (_: Exception) {
        "unknown"
    }
}

/** Redacts emails, Bearer tokens, and ya29 tokens. Status text still uses [scrubStatusMessage]. */
fun scrubTraceText(raw: String): String = raw
    .replace(Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"), "[redacted-email]")
    .replace(Regex("ya29\\.[A-Za-z0-9._\\-]+"), "[redacted-token]")
    .replace(Regex("(?i)bearer\\s+\\S+"), "Bearer [redacted-token]")
