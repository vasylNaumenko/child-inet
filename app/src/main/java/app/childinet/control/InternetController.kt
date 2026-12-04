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

/** One client for the current address and password; recreated when they change. */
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
 * Every internet action for a profile: from the UI, notifications, alarms and retries.
 * "Turn off" means pausing the internet of a parental control profile on the router.
 */
class InternetController(
    private val context: Context,
    private val storage: Storage,
    private val routers: RouterProvider,
    private val alarms: AlarmScheduler,
    private val notifier: Notifier,
) {
    /** State from the router; also refreshes the cached profile names. */
    suspend fun loadState(): RouterState {
        val state = routers.client().state()
        storage.saveProfiles(state.profiles.map { SavedProfile(it.id, it.name) })
        return state
    }

    suspend fun enableParentalControls() = routers.client().enableParentalControls()

    /** Let them play for [playMinutes] (0 = block right away), then go offline for [offMinutes]. */
    suspend fun start(id: String, playMinutes: Int, offMinutes: Int) {
        storage.savePreset(id, Preset(playMinutes, offMinutes))
        val now = System.currentTimeMillis()
        if (playMinutes <= 0) {
            routers.client().setInternetBlocked(id, true)
            ScheduleWorker.cancel(context, id)
            rest(id, now, now + offMinutes * MINUTE, offMinutes)
        } else {
            // If the internet was off, turn it on for the play time.
            routers.client().setInternetBlocked(id, false)
            ScheduleWorker.cancel(context, id)
            play(id, Schedule(phaseStart = now, blockAt = now + playMinutes * MINUTE, offMinutes = offMinutes))
        }
    }

    /** Add play time. The router isn't touched; only the block moment moves. */
    fun extend(id: String, minutes: Int): Boolean {
        val s = storage.schedules.value[id]?.takeIf { it.playing } ?: return false
        val from = maxOf(s.blockAt!!, System.currentTimeMillis())
        play(id, s.copy(blockAt = from + minutes * MINUTE))
        return true
    }

    /** Cancel the timer; the internet stays as it is. */
    fun cancelTimer(id: String) {
        stopSchedule(id)
        ScheduleWorker.cancel(context, id)
        notifier.cancel(id)
    }

    suspend fun allow(id: String) {
        routers.client().setInternetBlocked(id, false)
        cancelTimer(id)
    }

    /** Turn off without a timer, until turned on manually. */
    suspend fun block(id: String) {
        routers.client().setInternetBlocked(id, true)
        cancelTimer(id)
    }

    /**
     * An alarm (or a WorkManager retry) fired: run the step that is due.
     * true: done or nothing to do; false: the router is unreachable and a retry is needed.
     */
    suspend fun onAlarm(id: String, fromWorker: Boolean = false): Boolean {
        val s = storage.schedules.value[id] ?: return true
        val due = s.nextAt ?: return true
        val now = System.currentTimeMillis()
        if (due > now + EARLY_TOLERANCE_MS) {
            alarms.schedule(id, due) // the timer was extended meanwhile
            return true
        }
        return try {
            if (s.playing) {
                val end = s.blockAt!! + s.offMinutes * MINUTE
                if (end <= now) {
                    // The router was unreachable for the whole break; no point in blocking now.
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

    /** The "Turn on now" notification button. */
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

    /** After a reboot, an app update or on launch: reschedule alarms and finish due timers. */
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

    /** Doesn't cancel the retry: onAlarm is also called from ScheduleWorker itself. */
    private fun stopSchedule(id: String) {
        storage.clearSchedule(id)
        alarms.cancel(id)
    }

    private companion object {
        const val MINUTE = 60_000L
        const val EARLY_TOLERANCE_MS = 5_000L
    }
}
