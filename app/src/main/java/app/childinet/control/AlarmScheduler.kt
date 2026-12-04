package app.childinet.control

import android.app.AlarmManager
import android.content.Context
import android.os.Build

/** Будильник на момент, когда интернет надо включить обратно; срабатывает и в режиме сна. */
class AlarmScheduler(private val context: Context) {
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    fun schedule(id: String, at: Long) {
        val pi = TimerReceiver.alarmIntent(context, id)
        val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        try {
            if (exactAllowed) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (e: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun cancel(id: String) = alarmManager.cancel(TimerReceiver.alarmIntent(context, id))
}
