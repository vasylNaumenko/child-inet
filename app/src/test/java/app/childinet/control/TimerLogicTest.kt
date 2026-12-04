package app.childinet.control

import app.childinet.control.TimerLogic.MINUTE
import app.childinet.data.Schedule
import org.junit.Assert.assertEquals
import org.junit.Test

class TimerLogicTest {
    private val t0 = 1_000_000_000L
    private val playing = Schedule(phaseStart = t0, blockAt = t0 + 30 * MINUTE, offMinutes = 15)
    private val resting = Schedule(phaseStart = t0, unblockAt = t0 + 15 * MINUTE, offMinutes = 15)

    @Test
    fun waitsUntilPlayTimeIsOver() =
        assertEquals(Step.Wait(t0 + 30 * MINUTE), TimerLogic.next(playing, t0 + 10 * MINUTE))

    @Test
    fun alarmSlightlyEarlyCountsAsOnTime() =
        assertEquals(Step.Block(t0 + 45 * MINUTE), TimerLogic.next(playing, t0 + 30 * MINUTE - 3_000))

    @Test
    fun lateAlarmKeepsThePlannedEndOfTheBreak() =
        assertEquals(Step.Block(t0 + 45 * MINUTE), TimerLogic.next(playing, t0 + 40 * MINUTE))

    @Test
    fun breakMissedEntirelyIsDropped() =
        assertEquals(Step.Expired, TimerLogic.next(playing, t0 + 45 * MINUTE))

    @Test
    fun waitsUntilBreakIsOver() =
        assertEquals(Step.Wait(t0 + 15 * MINUTE), TimerLogic.next(resting, t0 + MINUTE))

    @Test
    fun unblocksWhenBreakIsOver() =
        assertEquals(Step.Unblock, TimerLogic.next(resting, t0 + 15 * MINUTE))

    @Test
    fun unblocksEvenIfVeryLate() =
        assertEquals(Step.Unblock, TimerLogic.next(resting, t0 + 600 * MINUTE))
}
