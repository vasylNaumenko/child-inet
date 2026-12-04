package app.childinet.control

import android.content.Context
import app.childinet.R
import app.childinet.describe
import app.childinet.data.Preset
import app.childinet.data.SavedProfile
import app.childinet.data.Schedule
import app.childinet.data.Storage
import app.childinet.router.RouterException
import app.childinet.router.RouterState
import app.childinet.router.TpLinkClient
import kotlinx.coroutines.CancellationException

/** Один клиент на текущие адрес и пароль; пересоздаётся, когда их меняют. */
class RouterProvider(private val storage: Storage) {
    private var cached: Pair<String, TpLinkClient>? = null

    @Synchronized
    fun client(): TpLinkClient {
        val host = storage.host
        val password = storage.password()
            ?: throw RouterException(RouterException.Reason.NoPassword)
        val key = host + "\u0000" + password
        cached?.takeIf { it.first == key }?.let { return it.second }
        return TpLinkClient(host, password).also { cached = key to it }
    }

    @Synchronized
    fun reset() {
        cached = null
    }
}

/**
 * Все действия с интернетом профиля: из UI, из уведомления, по будильнику и из повторов.
 * «Выключить» = пауза интернета у профиля родительского контроля на роутере.
 */
class InternetController(
    private val context: Context,
    private val storage: Storage,
    private val routers: RouterProvider,
    private val alarms: AlarmScheduler,
    private val notifier: Notifier,
) {
    /** Состояние с роутера; заодно обновляет кэш имён профилей. */
    suspend fun loadState(): RouterState {
        val state = routers.client().state()
        storage.saveProfiles(state.profiles.map { SavedProfile(it.id, it.name) })
        return state
    }

    suspend fun enableParentalControls() = routers.client().enableParentalControls()

    /** Дать поиграть [playMinutes] (0 — выключить сразу), потом выключить на [offMinutes]. */
    suspend fun start(id: String, playMinutes: Int, offMinutes: Int) {
        storage.savePreset(id, Preset(playMinutes, offMinutes))
        val now = System.currentTimeMillis()
        if (playMinutes <= 0) {
            routers.client().setInternetBlocked(id, true)
            ScheduleWorker.cancel(context, id)
            rest(id, now, now + offMinutes * MINUTE, offMinutes)
        } else {
            // Если интернет был выключен — включаем на время игры.
            routers.client().setInternetBlocked(id, false)
            ScheduleWorker.cancel(context, id)
            play(id, Schedule(phaseStart = now, blockAt = now + playMinutes * MINUTE, offMinutes = offMinutes))
        }
    }

    /** Докинуть времени игры. Роутер не трогаем — сдвигается только момент выключения. */
    fun extend(id: String, minutes: Int): Boolean {
        val s = storage.schedules.value[id]?.takeIf { it.playing } ?: return false
        val from = maxOf(s.blockAt!!, System.currentTimeMillis())
        play(id, s.copy(blockAt = from + minutes * MINUTE))
        return true
    }

    /** Отменить таймер; интернет остаётся как есть. */
    fun cancelTimer(id: String) {
        stopSchedule(id)
        ScheduleWorker.cancel(context, id)
        notifier.cancel(id)
    }

    suspend fun allow(id: String) {
        routers.client().setInternetBlocked(id, false)
        cancelTimer(id)
    }

    /** Выключить без таймера — до ручного включения. */
    suspend fun block(id: String) {
        routers.client().setInternetBlocked(id, true)
        cancelTimer(id)
    }

    /**
     * Сработал будильник (или повтор из WorkManager): выполнить то, что подошло по времени.
     * true — сделано или делать нечего; false — роутер недоступен, нужен повтор.
     */
    suspend fun onAlarm(id: String, fromWorker: Boolean = false): Boolean {
        val s = storage.schedules.value[id] ?: return true
        val due = s.nextAt ?: return true
        val now = System.currentTimeMillis()
        if (due > now + EARLY_TOLERANCE_MS) {
            alarms.schedule(id, due) // таймер успели продлить
            return true
        }
        return try {
            if (s.playing) {
                val end = s.blockAt!! + s.offMinutes * MINUTE
                if (end <= now) {
                    // Всё время отдыха роутер был недоступен — выключать уже незачем.
                    stopSchedule(id)
                    notifier.cancel(id)
                } else {
                    routers.client().setInternetBlocked(id, true)
                    rest(id, now, end, s.offMinutes)
                }
            } else {
                routers.client().setInternetBlocked(id, false)
                stopSchedule(id)
                notifier.showEnabled(id, storage.nameOf(id))
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            notifier.showWaiting(id, storage.nameOf(id), blocking = s.playing)
            if (!fromWorker) ScheduleWorker.enqueue(context, id)
            false
        }
    }

    /** Кнопка «Включить сейчас» в уведомлении. */
    suspend fun enableFromNotification(id: String) {
        try {
            allow(id)
            notifier.showEnabled(id, storage.nameOf(id))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            storage.schedules.value[id]?.let { notifier.show(id, storage.nameOf(id), it, note = context.getString(R.string.n_failed, e.describe(context))) }
        }
    }

    /** После перезагрузки, обновления приложения и при открытии: будильники и просроченные таймеры. */
    suspend fun restoreTimers() {
        val now = System.currentTimeMillis()
        for ((id, s) in storage.schedules.value) {
            val due = s.nextAt ?: continue
            if (due <= now) {
                onAlarm(id)
            } else {
                alarms.schedule(id, due)
                notifier.show(id, storage.nameOf(id), s)
            }
        }
    }

    private fun play(id: String, s: Schedule) {
        storage.setSchedule(id, s)
        alarms.schedule(id, s.blockAt!!)
        notifier.show(id, storage.nameOf(id), s)
    }

    private fun rest(id: String, start: Long, end: Long, offMinutes: Int) {
        val s = Schedule(phaseStart = start, unblockAt = end, offMinutes = offMinutes)
        storage.setSchedule(id, s)
        alarms.schedule(id, end)
        notifier.show(id, storage.nameOf(id), s)
    }

    /** Без отмены повтора: onAlarm зовётся и из самого ScheduleWorker. */
    private fun stopSchedule(id: String) {
        storage.clearSchedule(id)
        alarms.cancel(id)
    }

    private companion object {
        const val MINUTE = 60_000L
        const val EARLY_TOLERANCE_MS = 5_000L
    }
}
