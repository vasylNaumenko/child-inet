package app.childinet.control

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.childinet.ChildInetApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Будильники не переживают перезагрузку — ставим их заново, просроченные таймеры доделываем. */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val controller = (context.applicationContext as ChildInetApp).graph.controller
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                controller.restoreTimers()
            } finally {
                pending.finish()
            }
        }
    }
}
