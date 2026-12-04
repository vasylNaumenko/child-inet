package app.childinet.control

import android.content.Context
import app.childinet.data.SavedProfile
import app.childinet.data.Schedule
import app.childinet.data.Storage
import app.childinet.describe
import app.childinet.router.RouterException
import app.childinet.router.RouterState
import app.childinet.router.TpLinkClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/** One client for the current address and password; recreated when they change. */
class RouterProvider(private val storage: Storage) {
    private var cached: Pair<String, TpLinkClient>? = null

    @Synchronized
    fun client(): TpLinkClient {
        val host = storage.host
        val password = storage.password() ?: throw RouterException(RouterException.Reason.NoPassword)
        val key = host + "\u0000" + password
        cached?.takeIf { it.first == key }?.let { return it.second }
        return TpLinkClient(host, password).also { cached = key to it }
    }
}

/**
 * Every internet action for a profile: from the UI, notifications, alarms and retries.
 * "Turn off" means pausing the internet of a parental control profile on the router.
 * All timer changes go through one [mutex], so a notification tap can't race an alarm.
 */
class InternetController(
    private val context: Context,
    private val storage: Storage,
    private val routers: RouterProvider,
    private val alarms: AlarmScheduler,
    private val notifier: Notifier,
) {
    private val mutex = Mutex()

    /** State from the router; also refreshes the cached profile names. Never logs out another admin. */
    suspend fun loadState(): RouterState = routers.client().state().also(::rememberNames)

    /** Checks the address and password on the router and saves them only if the login works. */
    suspend fun connect(host: String, password: String): RouterState {
        val pw = password.ifEmpty { storage.password() ?: throw RouterException(RouterException.Reason.NoPassword) }
        val state = TpLinkClient(host, pw).state(takeOver = true)
        storage.saveRouter(host, password)
        rememberNames(state)
        return state
    }

    suspend fun enableParentalControls() = routers.client().enableParentalControls()

    /** Let them play for [playMinutes] (0 = block right away), then go offline for [offMinutes]. */
    suspend fun start(id: String, playMinutes: Int, offMinutes: Int) = mutex.withLock {
        val now = System.currentTimeMillis()
        ScheduleWorker.cancel(context, id)
        if (playMinutes <= 0) {
            routers.client().setInternetBlocked(id, true)
            rest(id, now, now + offMinutes * TimerLogic.MINUTE, offMinutes)
        } else {
            // If the internet was off, turn it on for the play time.
            routers.client().setInternetBlocked(id, false)
            play(id, Schedule(phaseStart = now, blockAt = now + playMinutes * TimerLogic.MINUTE, offMinutes = offMinutes))
        }
    }

    /** Add play time. The router isn't touched; only the block moment moves. */
    suspend fun extend(id: String, minutes: Int): Boolean = mutex.withLock {
        val s = storage.schedules.value[id]?.takeIf { it.playing } ?: return@withLock false
        play(id, s.copy(blockAt = maxOf(s.blockAt!!, System.currentTimeMillis()) + minutes * TimerLogic.MINUTE))
        true
    }

    /** Cancel the timer; the internet stays as it is. */
    suspend fun cancelTimer(id: String) = mutex.withLock { clear(id) }

    suspend fun allow(id: String) = mutex.withLock {
        routers.client().setInternetBlocked(id, false)
        clear(id)
    }

    /** Turn off without a timer, until turned on manually. */
    suspend fun block(id: String) = mutex.withLock {
        routers.client().setInternetBlocked(id, true)
        clear(id)
    }

    /**
     * An alarm (or a retry) fired: do whatever is due for this profile.
     * true: done or nothing to do; false: the router is away for now and a retry is needed.
     */
    suspend fun onAlarm(id: String, fromWorker: Boolean = false): Boolean = mutex.withLock {
        val s = storage.schedules.value[id] ?: return@withLock true
        try {
            when (val step = TimerLogic.next(s, System.currentTimeMillis())) {
                is Step.Wait -> {
                    alarms.schedule(id, step.at)
                    notifier.show(id, storage.nameOf(id), s)
                }
                is Step.Block -> {
                    routers.client().setInternetBlocked(id, true)
                    rest(id, System.currentTimeMillis(), step.until, s.offMinutes)
                }
                Step.Unblock -> {
                    routers.client().setInternetBlocked(id, false)
                    stop(id)
                    notifier.showEnabled(id, storage.nameOf(id))
                }
                Step.Expired -> {
                    stop(id)
                    notifier.cancel(id)
                }
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e.isTransient()) {
                notifier.showWaiting(id, storage.nameOf(id), blocking = s.playing)
                if (!fromWorker) ScheduleWorker.enqueue(context, id)
                false
            } else {
                // Retrying won't help (wrong password, profile removed…): drop the timer and tell the parent.
                stop(id)
                notifier.showFailed(id, storage.nameOf(id), e.describe(context))
                true
            }
        }
    }

    /** The "Turn on now" notification button. */
    suspend fun enableFromNotification(id: String) = mutex.withLock {
        try {
            routers.client().setInternetBlocked(id, false)
            clear(id)
            notifier.showEnabled(id, storage.nameOf(id))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            storage.schedules.value[id]?.let { notifier.show(id, storage.nameOf(id), it, note = e.describe(context)) }
        }
    }

    /** After a reboot, an app update or on launch: reschedule alarms and finish due timers. */
    suspend fun restoreTimers() {
        storage.schedules.value.keys.forEach { onAlarm(it) }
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

    /** Drops the timer but not its retry: onAlarm also runs inside ScheduleWorker. */
    private fun stop(id: String) {
        storage.clearSchedule(id)
        alarms.cancel(id)
    }

    /** Drops the timer, its retry and its notification. */
    private fun clear(id: String) {
        stop(id)
        ScheduleWorker.cancel(context, id)
        notifier.cancel(id)
    }

    private fun rememberNames(state: RouterState) =
        storage.saveProfiles(state.profiles.map { SavedProfile(it.id, it.name) })

    private fun Exception.isTransient() = (this as? RouterException)?.transient ?: (this is IOException)
}
