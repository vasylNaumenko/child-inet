package app.childinet.control

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.childinet.R
import app.childinet.data.Schedule
import app.childinet.ui.MainActivity
import java.text.DateFormat
import java.util.Date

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

    fun show(id: String, name: String, s: Schedule, note: String? = null) {
        val b = NotificationCompat.Builder(context, CH_TIMER)
            .setSmallIcon(R.drawable.ic_stat_wifi)
            .setColor(ACCENT)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setShowWhen(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
        if (s.playing) {
            b.setContentTitle(context.getString(R.string.n_playing_title, name))
                .setContentText(note ?: context.getString(R.string.n_playing_text, timeOf(s.blockAt!!), s.offMinutes))
                .setWhen(s.blockAt!!)
                .addAction(0, context.getString(R.string.extend_by, 10), TimerReceiver.extendIntent(context, id, 10))
                .addAction(0, context.getString(R.string.n_cancel), TimerReceiver.cancelIntent(context, id))
        } else {
            b.setContentTitle(context.getString(R.string.n_resting_title, name))
                .setContentText(note ?: context.getString(R.string.n_resting_text, timeOf(s.unblockAt!!)))
                .setWhen(s.unblockAt!!)
                .addAction(0, context.getString(R.string.enable_now), TimerReceiver.enableNowIntent(context, id))
        }
        post(id, b.build())
    }

    fun showWaiting(id: String, name: String, blocking: Boolean) {
        val n = NotificationCompat.Builder(context, CH_EVENTS)
            .setSmallIcon(R.drawable.ic_stat_wifi)
            .setColor(ACCENT)
            .setContentTitle(context.getString(if (blocking) R.string.n_waiting_block else R.string.n_waiting_allow, name))
            .setContentText(context.getString(R.string.n_waiting_text))
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .build()
        post(id, n)
    }

    fun showEnabled(id: String, name: String) {
        val n = NotificationCompat.Builder(context, CH_EVENTS)
            .setSmallIcon(R.drawable.ic_stat_wifi)
            .setColor(ACCENT)
            .setContentTitle(context.getString(R.string.n_enabled, name))
            .setAutoCancel(true)
            .setTimeoutAfter(10 * 60_000L)
            .setContentIntent(openApp())
            .build()
        post(id, n)
    }

    fun cancel(id: String) = NotificationManagerCompat.from(context).cancel(idOf(id))

    @SuppressLint("MissingPermission")
    private fun post(id: String, n: Notification) {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) NotificationManagerCompat.from(context).notify(idOf(id), n)
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun idOf(id: String) = ("profile:$id").hashCode()

    private fun timeOf(at: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at))

    private companion object {
        const val CH_TIMER = "timer"
        const val CH_EVENTS = "events"
        const val ACCENT = 0xFF7ED8B8.toInt()
    }
}
