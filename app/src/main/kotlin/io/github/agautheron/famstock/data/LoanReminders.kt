package io.github.agautheron.famstock.data

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.agautheron.famstock.R
import io.github.agautheron.famstock.core.ItemLinks
import io.github.agautheron.famstock.core.Reminder
import io.github.agautheron.famstock.core.overdueReminders
import io.github.agautheron.famstock.ui.MainActivity
import io.github.agautheron.famstock.ui.formatDate
import java.time.LocalDate

/**
 * Local notifications for overdue loans, so reminders also work offline and without the
 * Nextcloud app. One notification per loan and return date; removed once the loan is closed.
 */
object LoanReminders {
    private const val CHANNEL = "overdue-loans"
    const val EXTRA_LINK = "io.github.agautheron.famstock.LINK"

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL, context.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_DEFAULT)
        channel.description = context.getString(R.string.notif_channel_text)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /** Sends the reminders of [account] that were not sent yet, and withdraws the ones no longer due. */
    fun update(context: Context, account: Account, graph: AppGraph) {
        val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        val sentKey = "sent-${account.id}"
        val sent = prefs.getStringSet(sentKey, emptySet()).orEmpty()
        val reminders = graph.store(account.id).current.overdueReminders(account.loginName, LocalDate.now().toString())
        val current = reminders.associateBy { notificationTag(account, it) }

        val manager = NotificationManagerCompat.from(context)
        (sent - current.keys).forEach { manager.cancel(it, 0) }
        if (manager.areNotificationsEnabled()) {
            (current.keys - sent).forEach { tag -> show(context, manager, account, tag, current.getValue(tag)) }
            prefs.edit().putStringSet(sentKey, current.keys).apply()
        } else {
            // not shown: try again once notifications are allowed
            prefs.edit().putStringSet(sentKey, sent intersect current.keys).apply()
        }
    }

    fun forget(context: Context, accountId: String) {
        val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        val manager = NotificationManagerCompat.from(context)
        prefs.getStringSet("sent-$accountId", emptySet()).orEmpty().forEach { manager.cancel(it, 0) }
        prefs.edit().remove("sent-$accountId").apply()
    }

    private fun notificationTag(account: Account, reminder: Reminder) = "${account.id}:${reminder.key}"

    @SuppressLint("MissingPermission") // checked with areNotificationsEnabled()
    private fun show(context: Context, manager: NotificationManagerCompat, account: Account, tag: String, reminder: Reminder) {
        val loan = reminder.loan
        val text = if (loan.isLent) {
            context.getString(R.string.notif_lent, reminder.item.name, loan.person, formatDate(loan.due))
        } else {
            context.getString(R.string.notif_borrowed, reminder.item.name, loan.person, formatDate(loan.due))
        }
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_LINK, ItemLinks.build(account.server, reminder.item.id))
        val pending = PendingIntent.getActivity(context, tag.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notif_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        manager.notify(tag, 0, notification)
    }
}
