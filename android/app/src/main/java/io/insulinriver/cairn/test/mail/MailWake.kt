package io.insulinriver.cairn.test.mail

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Duration
import java.time.Instant

private val GMAIL_PACKAGES = setOf(
    "com.google.android.gm",
    "com.google.android.gm.lite",
)

fun isGmailPackage(packageName: String): Boolean = packageName in GMAIL_PACKAGES

/** True only for a Gmail package while mail check is on and Gmail is granted. */
fun shouldWake(packageName: String, mailCheckOn: Boolean, gmailGranted: Boolean): Boolean =
    isGmailPackage(packageName) && mailCheckOn && gmailGranted

/**
 * True when no pull was queued in this window, or [now] is at least [window] after the last one.
 * Equality is allowed, so a wake exactly [window] later may enqueue.
 */
fun shouldEnqueuePull(lastEnqueueAt: Instant?, now: Instant, window: Duration = Duration.ofSeconds(5)): Boolean {
    if (lastEnqueueAt == null) return true
    return !now.isBefore(lastEnqueueAt.plus(window))
}

fun notificationAccessOn(context: Context): Boolean {
    val enabled = NotificationManagerCompat.getEnabledListenerPackages(context)
    return context.packageName in enabled
}

/** Opens the system notification-access screen. Longboard cannot turn the switch on itself. */
fun openNotificationListenerSettings(context: Context) {
    val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}

data class MailWakeState(var lastEnqueueAt: Instant? = null)

object MailWake {
    const val SOON = "cairn-mail-check-soon"
    val process = MailWakeState()
}

/**
 * Enqueues one read-only [MailCheckWorker] when [shouldWake] and [shouldEnqueuePull] both pass.
 * A burst inside the window becomes one unique one-time job.
 */
fun wakeForPackage(
    context: Context,
    packageName: String,
    mailCheckOn: Boolean,
    gmailGranted: Boolean,
    now: Instant,
    state: MailWakeState,
): Boolean {
    if (!shouldWake(packageName, mailCheckOn, gmailGranted)) return false
    if (!shouldEnqueuePull(state.lastEnqueueAt, now)) return false
    val constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()
    val request = OneTimeWorkRequestBuilder<MailCheckWorker>()
        .setConstraints(constraints)
        .build()
    WorkManager.getInstance(context.applicationContext)
        .enqueueUniqueWork(MailWake.SOON, ExistingWorkPolicy.KEEP, request)
    state.lastEnqueueAt = now
    return true
}
