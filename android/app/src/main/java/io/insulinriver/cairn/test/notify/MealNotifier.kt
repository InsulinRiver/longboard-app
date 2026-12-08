package io.insulinriver.cairn.test.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import io.insulinriver.cairn.test.MainActivity
import io.insulinriver.cairn.test.ui.theme.LongboardNotificationLook
import io.insulinriver.cairn.test.aaps.aapsLaunchIntent
import io.insulinriver.cairn.test.shadow.AfterTap
import io.insulinriver.cairn.test.shadow.Notice
import io.insulinriver.cairn.test.shadow.afterNotificationTap
import io.insulinriver.cairn.test.shadow.noticeButtons
import io.insulinriver.cairn.test.store.ShadowBook
import java.time.Instant
import java.util.UUID

object MealNotifier {
    const val QUESTIONS = "cairn_meal_questions"
    const val USUAL = "cairn_usual_meals"
    const val WEEKLY = "cairn_weekly"
    const val EXTRA_ENTRY = "entry"
    const val EXTRA_CHOICE = "choice"
    const val EXTRA_DEVICE = "device"
    const val EXTRA_OPEN = "cairn_open"

    fun ensure(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(quiet(QUESTIONS, "Meal questions", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(quiet(USUAL, "Usual meals", NotificationManager.IMPORTANCE_MIN))
        nm.createNotificationChannel(quiet(WEEKLY, "Weekly settings", NotificationManager.IMPORTANCE_LOW))
    }

    fun show(ctx: Context, entryId: String, notice: Notice, choices: List<Pair<String, String>>, device: String) {
        val offered = choices.ifEmpty { notice.actions }
        val buttons = noticeButtons(offered)
        check(buttons == null || buttons.isNotEmpty()) { "Decision notifications must carry answer buttons." }
        ensure(ctx)
        val destination = if (buttons == null || LongboardNotificationLook.isCarbCard(notice)) openApp(ctx, "entry", entryId) else Intent(ctx, MainActivity::class.java)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(ctx, requestCode(entryId, 0), destination, flags)
        val channel = when {
            notice.usual -> USUAL
            entryId == "weekly" -> WEEKLY
            else -> QUESTIONS
        }
        val builder = Notification.Builder(ctx, channel)
            .setSmallIcon(LongboardNotificationLook.smallIcon())
            .setContentTitle(LongboardNotificationLook.title(notice.title))
            .setContentText(LongboardNotificationLook.text(notice.text))
            .setStyle(LongboardNotificationLook.style(notice.text))
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setOngoing(false)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setColor(0xFF1C1951.toInt())
        if (!LongboardNotificationLook.isCarbCard(notice)) buttons?.forEachIndexed { index, (id, label) ->
            val pi = actionIntent(ctx, entryId, id, device, index)
            builder.addAction(Notification.Action.Builder(null, label, pi).build())
        }
        ctx.getSystemService(NotificationManager::class.java).notify(idOf(entryId), builder.build())
    }

    fun showFound(ctx: Context, entryId: String, title: String, text: String) {
        ensure(ctx)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(ctx, idOf(entryId), openApp(ctx, "entry", entryId), flags)
        val later = PendingIntent.getBroadcast(
            ctx,
            idOf(entryId) + 1,
            Intent(ctx, MealActionReceiver::class.java).putExtra(EXTRA_ENTRY, entryId).putExtra(EXTRA_CHOICE, "later").putExtra(EXTRA_DEVICE, ""),
            flags,
        )
        val builder = Notification.Builder(ctx, QUESTIONS)
            .setSmallIcon(LongboardNotificationLook.smallIcon())
            .setContentTitle(LongboardNotificationLook.title(title))
            .setContentText(LongboardNotificationLook.text(text))
            .setStyle(LongboardNotificationLook.style(text))
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setOngoing(false)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setColor(0xFF1C1951.toInt())
        ctx.getSystemService(NotificationManager::class.java).notify(idOf(entryId), builder.build())
    }

    fun cancel(ctx: Context, entryId: String) {
        ctx.getSystemService(NotificationManager::class.java).cancel(idOf(entryId))
    }

    fun cancelAll(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java).cancelAll()
    }

    fun applyAfterTap(ctx: Context, entryId: String, after: AfterTap, device: String) {
        when (after) {
            is AfterTap.Dismiss -> cancel(ctx, entryId)
            is AfterTap.Ask -> show(ctx, entryId, after.notice, after.choices, device)
        }
    }

    private fun requestCode(entryId: String, salt: Int): Int = (entryId.hashCode() * 31 + salt) and 0x7fffffff

    private fun actionIntent(ctx: Context, entryId: String, choice: String, device: String, index: Int): PendingIntent {
        val request = requestCode(entryId, index + 1)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        when (choice) {
            "open", "open_aaps" -> return PendingIntent.getActivity(ctx, request, openApp(ctx, if (choice == "open") "entry" else "open_aaps", entryId), flags)
            "review" -> return PendingIntent.getActivity(ctx, request, openApp(ctx, "weekly"), flags)
            "reconnect" -> return PendingIntent.getActivity(ctx, request, openApp(ctx, "settings"), flags)
        }
        val intent = Intent(ctx, MealActionReceiver::class.java)
            .putExtra(EXTRA_ENTRY, entryId)
            .putExtra(EXTRA_CHOICE, choice)
            .putExtra(EXTRA_DEVICE, device)
        return PendingIntent.getBroadcast(ctx, request, intent, flags)
    }

    fun openApp(ctx: Context, target: String, entryId: String? = null): Intent {
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(EXTRA_OPEN, target)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (entryId != null) intent.putExtra(EXTRA_ENTRY, entryId)
        return intent
    }

    private fun quiet(id: String, name: String, importance: Int): NotificationChannel {
        val channel = NotificationChannel(id, name, importance)
        channel.setSound(null, null)
        channel.enableVibration(false)
        channel.description = "Quiet. One notice when Longboard needs an answer on the phone."
        if (Build.VERSION.SDK_INT >= 29) channel.setAllowBubbles(false)
        return channel
    }

    private fun idOf(entryId: String): Int = entryId.hashCode() and 0x7fffffff
}

class MealActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val entry = intent.getStringExtra(MealNotifier.EXTRA_ENTRY) ?: return
        val choice = intent.getStringExtra(MealNotifier.EXTRA_CHOICE) ?: return
        val device = intent.getStringExtra(MealNotifier.EXTRA_DEVICE).orEmpty()
        if (choice == "later") {
            MealNotifier.cancel(ctx, entry)
            return
        }
        val book = ShadowBook(ctx)
        val outcome = book.answer(entry, choice, device, Instant.now(), UUID.randomUUID().toString()) ?: return
        val after = afterNotificationTap(outcome, aapsLaunchIntent(ctx) != null)
        MealNotifier.applyAfterTap(ctx, entry, after, device)
    }
}
