package app.childinet.control

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import app.childinet.ChildInetApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Будильник таймера и кнопки уведомления: «Включить сейчас», «+10 мин», «Отменить». */
class TimerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        val controller = (context.applicationContext as ChildInetApp).graph.controller
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_ALARM -> controller.onAlarm(id)
                    ACTION_ENABLE_NOW -> controller.enableFromNotification(id)
                    ACTION_EXTEND -> controller.extend(id, intent.getIntExtra(EXTRA_MINUTES, 10))
                    ACTION_CANCEL -> controller.cancelTimer(id)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val ACTION_ALARM = "app.childinet.action.ALARM"
        private const val ACTION_ENABLE_NOW = "app.childinet.action.ENABLE_NOW"
        private const val ACTION_EXTEND = "app.childinet.action.EXTEND"
        private const val ACTION_CANCEL = "app.childinet.action.CANCEL"
        private const val EXTRA_ID = "id"
        private const val EXTRA_MINUTES = "minutes"

        fun alarmIntent(context: Context, id: String) = pending(context, id, ACTION_ALARM)

        fun enableNowIntent(context: Context, id: String) = pending(context, id, ACTION_ENABLE_NOW)

        fun extendIntent(context: Context, id: String, minutes: Int) =
            pending(context, id, ACTION_EXTEND) { putExtra(EXTRA_MINUTES, minutes) }

        fun cancelIntent(context: Context, id: String) = pending(context, id, ACTION_CANCEL)

        /** data с id профиля делает PendingIntent уникальным для каждого профиля. */
        private fun pending(context: Context, id: String, action: String, extra: Intent.() -> Unit = {}): PendingIntent {
            val intent = Intent(context, TimerReceiver::class.java)
                .setAction(action)
                .setData(Uri.parse("childinet://profile/" + Uri.encode(id)))
                .putExtra(EXTRA_ID, id)
                .apply(extra)
            return PendingIntent.getBroadcast(
                context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
