package io.insulinriver.cairn.test.ordertime

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import io.insulinriver.cairn.test.ui.theme.LongboardNotificationLook

/** Standard notifications. No custom actions and no full-screen intent. */
object OrderTimeNotifier {
    const val CHANNEL_HIGH = "longboard_order_placed"
    const val CHANNEL_LOW = "longboard_order_quiet"
    private const val MISS_ID = 0x4C420001

    fun headsUp(ctx: Context, meal: OrderMeal) {
        show(ctx, idOf(meal.id), CHANNEL_HIGH, true, OrderTimeCopy.headsUpTitle(meal.displayName), OrderTimeCopy.headsUpText(meal.items), meal.id)
    }

    fun missed(ctx: Context) {
        show(ctx, MISS_ID, CHANNEL_LOW, false, OrderTimeCopy.QUIET_TITLE, OrderTimeCopy.QUIET_TEXT, null)
    }

    fun changed(ctx: Context, meal: OrderMeal) {
        val text = meal.alert ?: return
        show(ctx, idOf(meal.id) xor 0x1000, CHANNEL_LOW, false, "Order changed", text, meal.id)
    }

    fun show(
        ctx: Context,
        id: Int,
        channel: String,
        high: Boolean,
        title: String,
        text: String,
        mealId: String?,
    ) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        ensure(nm)
        val intent = Intent(ctx, OrderTimeActivity::class.java)
        if (mealId != null) intent.putExtra(OrderTimeActivity.EXTRA_MEAL, mealId)
        val open = PendingIntent.getActivity(
            ctx,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = Notification.Builder(ctx, channel)
            .setSmallIcon(LongboardNotificationLook.smallIcon())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setColor(0xFF1C1951.toInt())
        nm.notify(id, builder.build())
    }

    private fun ensure(nm: NotificationManager) {
        nm.createNotificationChannel(NotificationChannel(CHANNEL_HIGH, "Food orders", NotificationManager.IMPORTANCE_HIGH))
        val quiet = NotificationChannel(CHANNEL_LOW, "Unread orders", NotificationManager.IMPORTANCE_LOW)
        quiet.setSound(null, null)
        quiet.enableVibration(false)
        nm.createNotificationChannel(quiet)
    }

    private fun idOf(mealId: String): Int = mealId.hashCode() and 0x7fffffff
}
