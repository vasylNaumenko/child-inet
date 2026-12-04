package app.childinet.control

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.childinet.R
import app.childinet.data.Schedule
import app.childinet.formatTime
import app.childinet.ui.MainActivity

/** One notification per profile: playing → on a break → back online (or waiting for the router). */
class Notifier(private val context: Context) {

    fun createChannels() {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_TIMER, context.getString(R.string.channel_timers), NotificationManager.IMPORTANCE_LOW)
                .apply { description = context.getString(R.string.channel_timers_desc) }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_EVENTS, context.getString(R.string.channel_events), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = context.getString(R.string.channel_events_desc) }
        )
    }

    /** Ongoing countdown for the current phase of a timer. */
    fun show(id: String, name: String, s: Schedule, note: String? = null) {
        val b = builder(CH_TIMER)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setShowWhen(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (s.playing) {
            b.setContentTitle(context.getString(R.string.n_playing_title, name))
                .setContentText(note ?: context.getString(R.string.n_playing_text, formatTime(s.blockAt!!), s.offMinutes))
                .setWhen(s.blockAt!!)
                .addAction(0, context.getString(R.string.extend_by, 10), TimerReceiver.extendIntent(context, id, 10))
                .addAction(0, context.getString(R.string.n_cancel), TimerReceiver.cancelIntent(context, id))
        } else {
            b.setContentTitle(context.getString(R.string.n_resting_title, name))
                .setContentText(note ?: context.getString(R.string.n_resting_text, formatTime(s.unblockAt!!)))
                .setWhen(s.unblockAt!!)
                .addAction(0, context.getString(R.string.enable_now), TimerReceiver.enableNowIntent(context, id))
        }
        post(id, b.build())
    }

    fun showWaiting(id: String, name: String, blocking: Boolean) = post(
        id,
        builder(CH_EVENTS)
            .setContentTitle(context.getString(if (blocking) R.string.n_waiting_block else R.string.n_waiting_allow, name))
            .setContentText(context.getString(R.string.n_waiting_text))
            .setOnlyAlertOnce(true)
            .build(),
    )

    /** A timer step failed for good (e.g. wrong password); the timer has been dropped. */
    fun showFailed(id: String, name: String, message: String) = post(
        id,
        builder(CH_EVENTS)
            .setContentTitle(name)
            .setContentText(context.getString(R.string.n_failed, message))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.n_failed, message)))
            .setAutoCancel(true)
            .build(),
    )

    fun showEnabled(id: String, name: String) = post(
        id,
        builder(CH_EVENTS)
            .setContentTitle(context.getString(R.string.n_enabled, name))
            .setAutoCancel(true)
            .setTimeoutAfter(10 * 60_000L)
            .build(),
    )

    fun cancel(id: String) = NotificationManagerCompat.from(context).cancel(idOf(id))

    private fun builder(channel: String) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_stat_wifi)
        .setColor(ACCENT)
        .setContentIntent(openApp())

    @SuppressLint("MissingPermission") // checked by canPost()
    private fun post(id: String, n: Notification) {
        if (canPost(context)) NotificationManagerCompat.from(context).notify(idOf(id), n)
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun idOf(id: String) = ("profile:$id").hashCode()

    companion object {
        private const val CH_TIMER = "timer"
        private const val CH_EVENTS = "events"
        private const val ACCENT = 0xFF7ED8B8.toInt()

        /** Permission granted (Android 13+) and notifications not turned off by the user. */
        fun canPost(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
}
