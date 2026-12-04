package app.childinet.control

import app.childinet.data.Schedule

/** What a timer has to do now. */
sealed interface Step {
    /** Nothing is due yet: wake up again at [at]. */
    data class Wait(val at: Long) : Step

    /** Play time is over: block until [until]. */
    data class Block(val until: Long) : Step

    /** The break is over: unblock. */
    data object Unblock : Step

    /** The whole break passed while the router was unreachable: just drop the timer. */
    data object Expired : Step
}

/** The timer state machine, kept pure so it can be unit-tested. */
object TimerLogic {
    const val MINUTE = 60_000L

    /** Alarms may fire a little early; treat that as on time. */
    const val EARLY_TOLERANCE_MS = 5_000L

    fun next(s: Schedule, now: Long): Step {
        val due = s.nextAt ?: return Step.Expired
        if (due > now + EARLY_TOLERANCE_MS) return Step.Wait(due)
        if (!s.playing) return Step.Unblock
        val end = s.blockAt!! + s.offMinutes * MINUTE
        return if (end <= now) Step.Expired else Step.Block(end)
    }
}
