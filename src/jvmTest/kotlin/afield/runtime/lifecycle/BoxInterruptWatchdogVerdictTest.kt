package afield.runtime.lifecycle

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The watchdog's verdict separates a box that will not return from a Runloop starved of CPU. The
 * numbers are the 2026-11-28 case: a 30 s allowance at host load ~135, where the Runloop thread got
 * a few seconds of CPU in 30 s of wall time.
 */
class BoxInterruptWatchdogVerdictTest {
    private val limit = 30_000L

    @Test
    fun aSpinningBoxIsInterruptedAtItsAllowance() {
        assertTrue(BoxInterrupt.Watchdog.allowanceSpent(stalledMs = 30_000, cpuMs = 29_500, limitMs = limit))
    }

    @Test
    fun aStarvedRunloopIsNotInterruptedAtTheWallLimit() {
        assertFalse(BoxInterrupt.Watchdog.allowanceSpent(stalledMs = 30_000, cpuMs = 2_100, limitMs = limit))
        assertFalse(BoxInterrupt.Watchdog.allowanceSpent(stalledMs = 90_000, cpuMs = 14_000, limitMs = limit))
    }

    @Test
    fun aStarvedSpinnerIsInterruptedOnceItHasHadHalfTheAllowanceOnCpu() {
        assertTrue(BoxInterrupt.Watchdog.allowanceSpent(stalledMs = 70_000, cpuMs = 15_000, limitMs = limit))
    }

    @Test
    fun aStallOffCpuIsStillInterruptedAtFourTimesTheAllowance() {
        assertTrue(BoxInterrupt.Watchdog.allowanceSpent(stalledMs = 120_000, cpuMs = 0, limitMs = limit))
    }

    @Test
    fun unknownCpuKeepsTheWallClockRuleAndZeroMeansNever() {
        assertTrue(BoxInterrupt.Watchdog.allowanceSpent(stalledMs = 30_000, cpuMs = -1, limitMs = limit))
        assertFalse(BoxInterrupt.Watchdog.allowanceSpent(stalledMs = 29_999, cpuMs = 29_999, limitMs = limit))
        assertFalse(BoxInterrupt.Watchdog.allowanceSpent(stalledMs = 1_000_000, cpuMs = 1_000_000, limitMs = 0))
    }

    @Test
    fun thisThreadsCpuTimeIsMeasurable() {
        val t0 = BoxInterrupt.Watchdog.cpuNanos(Thread.currentThread())
        var x = 0L
        repeat(5_000_000) { x += it.toLong() xor (x shl 1) }
        val t1 = BoxInterrupt.Watchdog.cpuNanos(Thread.currentThread())
        assertTrue(t0 < 0 || t1 > t0, "cpu time should advance ($t0 -> $t1, $x)")
    }
}
