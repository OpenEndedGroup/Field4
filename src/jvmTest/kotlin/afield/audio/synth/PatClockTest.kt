package afield.audio.synth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Transport tests for `PatClock.kt`, which had no coverage at all.
 *
 * The clock reads from `System.nanoTime`, so the timing assertions here sleep for a real
 * interval and then assert a relationship — "the reading went backwards", "the reading kept
 * the time it had accrued" — rather than a number. `Thread.sleep` may oversleep by any amount, so
 * how far a reading should have moved comes from `System.nanoTime` taken around the clock's own
 * calls ([timed], [assertAdvanced]), never from the length of the sleep. Each one seeks to a large,
 * distinctive anchor first so that a rewind to `accumulated` is unmistakable and not a small drift.
 */
class PatClockTest {

    /** Long enough that a clock which stopped or rewound is unmistakable, short enough to be free. */
    private val sleepMillis = 80L

    /** What [call] returned, and the `nanoTime` just before and just after it. */
    private class Timed<T>(val value: T, val began: Long, val ended: Long)

    private fun <T> timed(call: () -> T): Timed<T> {
        val began = System.nanoTime()
        val value = call()
        return Timed(value, began, System.nanoTime())
    }

    /**
     * Checks that a clock running at [rate] moved from [from], its reading at some moment inside
     * [start], to [reading]: by no less than the time between the two calls, and no more than the
     * time that spans both.
     */
    private fun assertAdvanced(from: Double, start: Timed<*>, reading: Timed<Double>, rate: Double = 1.0) {
        val least = from + (reading.began - start.ended) / 1e9 * rate - 1e-6
        val most = from + (reading.ended - start.began) / 1e9 * rate + 1e-6
        assertTrue(reading.value in least..most, "read ${reading.value}, expected $least..$most")
    }

    private fun stoppedClock(): PatClock = PatClock(label = "test")

    // ── reading a running clock ───────────────────────────────────────────────────────────

    @Test
    fun `a stopped clock holds its accumulated reading`() {
        val clock = stoppedClock().seek(100.0)
        assertEquals(100.0, clock.now, 0.0)
        Thread.sleep(sleepMillis)
        assertEquals(100.0, clock.now, 0.0)
        assertTrue(!clock.isRunning)
    }

    @Test
    fun `a running clock advances in real time at its rate`() {
        val clock = stoppedClock().seek(100.0)
        val started = timed { clock.start() }
        Thread.sleep(sleepMillis)
        assertAdvanced(100.0, started, timed { clock.now })
    }

    @Test
    fun `pause folds the elapsed time into the reading and resume continues from it`() {
        val clock = stoppedClock().seek(100.0)
        val started = timed { clock.start() }
        Thread.sleep(sleepMillis)
        val pausing = timed { clock.pause().now }
        assertAdvanced(100.0, started, pausing)
        val paused = pausing.value

        // Time passes while paused; it must not count.
        Thread.sleep(sleepMillis)
        assertEquals(paused, clock.now, 0.0)

        // Resuming a paused clock is correct: pause() already folded the elapsed time in.
        val resumed = timed { clock.start() }
        Thread.sleep(sleepMillis)
        assertAdvanced(paused, resumed, timed { clock.now })
    }

    // ── start() on a clock that is already running ─────────────────────────────────────────

    @Test
    fun `start on a running clock keeps the reading it has`() {
        // REGRESSION FENCE, 2026-09-15. Until this date start() re-anchored `sourceAnchor` without
        // folding the elapsed time into `accumulated`, so a clock that was already running lost
        // everything it had accrued since it was last started, sought or reset: the reading here
        // went back to 100.0. A bare start() must not move the reading at all.
        val clock = stoppedClock().seek(100.0)
        val started = timed { clock.start() }
        Thread.sleep(sleepMillis)

        val before = timed { clock.now }
        assertAdvanced(100.0, started, before)

        clock.start()
        val after = timed { clock.now }

        assertTrue(after.value >= before.value, "start() rewound the reading from ${before.value} to ${after.value}")
        assertTrue(after.value <= before.value + (after.ended - before.began) / 1e9 + 1e-6, "start() moved the reading from ${before.value} to ${after.value}")

        // And it is still running afterwards, from there.
        Thread.sleep(sleepMillis)
        assertAdvanced(after.value, after, timed { clock.now })
    }

    @Test
    fun `start with an explicit time re-zeros a running clock`() {
        // Passing `at` is the unambiguous case: it is documented to set the reading, and it does.
        val clock = stoppedClock().seek(100.0).start()
        Thread.sleep(sleepMillis)
        val restarted = timed { clock.start(at = 7.0) }
        assertAdvanced(7.0, restarted, timed { clock.now })
    }

    // ── reachability from ordinary box code ───────────────────────────────────────────────

    @Test
    fun `calling musicClock on the running shared clock leaves the reading alone`() {
        // This is the route the bug reached ordinary box code by. `musicClock()` defaults to
        // `started = true`, and `PatClock.shared(started = true)` calls `start()` on the clock it
        // hands back, so before 2026-09-15 a bare `musicClock()` in a second box wound the global
        // transport backwards by however long it had been running, and everything already waiting
        // on a future time through `waitForPatTime` waited that much longer.
        val first = musicClock()
        assertTrue(first.isRunning)
        Thread.sleep(sleepMillis)

        val before = timed { first.now }
        val second = musicClock()
        assertTrue(first === second, "musicClock() should hand back the one shared clock")
        val after = timed { second.now }

        assertTrue(after.value >= before.value, "musicClock() rewound the shared clock from ${before.value} to ${after.value}")
        assertTrue(after.value <= before.value + (after.ended - before.began) / 1e9 + 1e-6, "musicClock() moved the shared clock from ${before.value} to ${after.value}")
    }

    @Test
    fun `asking for the shared clock without starting it leaves the reading alone`() {
        val clock = musicClock()
        Thread.sleep(sleepMillis)
        val before = clock.now
        assertTrue(PatClock.shared(started = false) === clock)
        assertTrue(clock.now >= before, "shared(started = false) moved the reading to ${clock.now} from $before")
    }

    // ── subdivision ──────────────────────────────────────────────────────────────────────

    @Test
    fun `a child clock tracks the parent scaled by its factor`() {
        val parent = stoppedClock().seek(10.0).start()
        val subdividing = timed { parent.subdivide(4.0, label = "sixteenths") }
        val child = subdividing.value
        // subdivide() reads the parent once for the child's seed and again to anchor it, so the child
        // may trail by at most the time the call took.
        val lag = (subdividing.ended - subdividing.began) / 1e9 * 4.0 + 1e-6
        repeat(2) {
            // The child reads the parent, so its reading falls between the parent's either side of it.
            val earlier = parent.now
            val reading = child.now
            val later = parent.now
            assertTrue(reading in earlier * 4.0 - lag..later * 4.0 + 1e-6, "read $reading, expected ${earlier * 4.0 - lag}..${later * 4.0}")
            Thread.sleep(sleepMillis)
        }
    }
}
