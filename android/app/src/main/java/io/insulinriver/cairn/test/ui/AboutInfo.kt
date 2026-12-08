package io.insulinriver.cairn.test.ui

import android.content.Context
import android.content.pm.PackageManager
import io.insulinriver.cairn.test.BuildConfig
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class AboutInfo(
    val versionName: String,
    val versionCode: Int,
    val gitCommit: String,
    val buildTimeUtcMillis: Long,
    val buildType: String,
    val signingSha1: String,
)

object AboutFormat {
    val ZONE: ZoneId
        get() = ZoneId.systemDefault()

    private val BUILT_AT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM d, yyyy, h:mm a", Locale.US)

    fun version(versionName: String, versionCode: Int): String = "$versionName ($versionCode)"

    fun buildDate(utcMillis: Long, zone: ZoneId = ZONE): String {
        val local = Instant.ofEpochMilli(utcMillis).atZone(zone)
        return BUILT_AT.format(local) + " MT"
    }

    fun sha1(certificateBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(certificateBytes)
        return digest.joinToString(":") { byte -> "%02X".format(byte.toInt() and 0xFF) }
    }
}

fun signingCertSha1(context: Context): String {
    val listed = signingCertList(context)
    return listed.apkSigners.firstOrNull() ?: listed.history.firstOrNull() ?: "unknown"
}

data class SigningCertList(
    val apkSigners: List<String>,
    val history: List<String>,
    val legacy: String?,
)

/** Indexed SHA-1s for the sign-in trace. `legacy` null means GET_SIGNATURES had no cert. */
fun formatSigningCerts(apkSigners: List<String>, history: List<String>, legacy: String?): String {
    val apk = if (apkSigners.isEmpty()) {
        "apkSigner=none"
    } else {
        apkSigners.mapIndexed { index, sha -> "apkSigner[$index]=$sha" }.joinToString(" ")
    }
    val hist = if (history.isEmpty()) {
        "history=none"
    } else {
        history.mapIndexed { index, sha -> "history[$index]=$sha" }.joinToString(" ")
    }
    val legacyText = when {
        legacy == null -> "legacySignatures0=unavailable"
        history.isNotEmpty() && legacy.equals(history[0], ignoreCase = true) -> "legacySignatures0=same-as-history0"
        else -> "legacySignatures0=$legacy"
    }
    return "$apk $hist $legacyText"
}

fun signingCertList(context: Context): SigningCertList {
    val apk = ArrayList<String>()
    val history = ArrayList<String>()
    try {
        val info = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_SIGNING_CERTIFICATES,
        )
        info.signingInfo?.apkContentsSigners?.forEach { apk += AboutFormat.sha1(it.toByteArray()) }
        info.signingInfo?.signingCertificateHistory?.forEach { history += AboutFormat.sha1(it.toByteArray()) }
    } catch (_: Exception) {
        // Leave both lists empty. The trace still records that they were missing.
    }
    return SigningCertList(apk, history, legacySignatureSha1(context))
}

@Suppress("DEPRECATION")
private fun legacySignatureSha1(context: Context): String? = try {
    val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
    val first = info.signatures?.firstOrNull() ?: return null
    AboutFormat.sha1(first.toByteArray())
} catch (_: Exception) {
    null
}

fun aboutInfoFromBuild(context: Context): AboutInfo = AboutInfo(
    versionName = BuildConfig.VERSION_NAME,
    versionCode = BuildConfig.VERSION_CODE,
    gitCommit = BuildConfig.GIT_COMMIT,
    buildTimeUtcMillis = BuildConfig.BUILD_TIME_UTC_MILLIS,
    buildType = BuildConfig.BUILD_TYPE,
    signingSha1 = signingCertSha1(context),
)
