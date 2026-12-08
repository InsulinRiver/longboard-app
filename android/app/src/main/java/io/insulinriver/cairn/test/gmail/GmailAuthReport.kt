package io.insulinriver.cairn.test.gmail

import android.util.Log
import com.google.android.gms.common.api.ApiException
import io.insulinriver.cairn.test.ui.SignInDiagnostic

const val GMAIL_AUTH_LOG = "GmailAuth"

/** Status text with addresses and token-shaped secrets removed. */
fun scrubStatusMessage(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val cleaned = raw
        .replace(Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"), "")
        .replace(Regex("ya29\\.[A-Za-z0-9_\\-]+"), "")
        .replace(Regex("(?i)bearer\\s+\\S+"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
    return cleaned.ifBlank { null }
}

fun apiStatusMessage(error: Throwable): String? {
    val api = error as? ApiException ?: error.cause as? ApiException
    val status = api?.status?.statusMessage
    return scrubStatusMessage(status ?: api?.message)
}

fun errorClassName(error: Throwable): String {
    val own = error.javaClass.simpleName.ifBlank { error.javaClass.name }
    val cause = error.cause?.javaClass?.simpleName?.takeIf { it.isNotBlank() }
    return if (cause == null || cause == own) own else "$own cause $cause"
}

/**
 * Diagnostic line for Settings → About & safety.
 * The SHA-1 registration hint is only for status 10 (DEVELOPER_ERROR).
 */
fun formatGmailSignInFailure(
    statusText: String,
    statusCode: Int?,
    packageName: String,
    signingSha1: String,
    stage: String,
    statusMessage: String?,
    errorClass: String?,
): String {
    val scrubbed = scrubStatusMessage(statusMessage)
    val detail = buildString {
        append("Google sign-in failed")
        append(" (stage $stage, status $statusText")
        if (!scrubbed.isNullOrBlank()) append(", message $scrubbed")
        if (!errorClass.isNullOrBlank()) append(", $errorClass")
        append("). Package $packageName. Signing SHA-1 $signingSha1.")
        if (statusCode == 10) append(" Register that package and SHA-1 on the Android OAuth client.")
        append(" The scope stays gmail.readonly.")
    }
    Log.w(GMAIL_AUTH_LOG, detail)
    SignInDiagnostic.note(detail)
    return detail
}
