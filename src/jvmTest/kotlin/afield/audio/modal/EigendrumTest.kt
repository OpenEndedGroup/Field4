package afield.audio.modal

import kotlin.math.PI
import kotlin.math.abs
import afield.audio.synth.SynthContext
import afield.audio.synth.pat
import kotlin.test.Test
import kotlin.test.assertTrue

/** Checks the finite-element drum spectra against analytic values and the Kac isospectral pair. */
class EigendrumTest {
    private fun rel(a: Double, b: Double) = abs(a - b) / b

    /**
     * Unit square: λ = π²(m² + n²). The first six (with multiplicity) must land within 1.5%.
     */
    @Test
    fun unitSquareMatchesAnalytic() {
        val modes = drumMesh(doubleArrayOf(0.0, 0.0, 1.0, 0.0, 1.0, 1.0, 0.0, 1.0), 0.04).modes(6)
        val exact = listOf(2, 5, 5, 8, 10, 10).map { PI * PI * it }
        for (i in 0 until 6) {
            println("square λ$i = ${modes.lambda[i]} exact ${exact[i]} rel ${rel(modes.lambda[i], exact[i])}")
            assertTrue(rel(modes.lambda[i], exact[i]) < 0.015, "square mode $i: ${modes.lambda[i]} vs ${exact[i]}")
        }
    }

    /**
     * Unit disk: λ₁ = j₀,₁² ≈ 5.7832, λ₂,₃ = j₁,₁² ≈ 14.682 (a degenerate pair).
     */
    @Test
    fun unitDiskMatchesBesselZeros() {
        val modes = polarDrumMesh(0.05, 256) { 1.0 }.modes(4)
        val exact = listOf(5.783186, 14.681971, 14.681971, 26.374616)
        for (i in 0 until 4) {
            println("disk λ$i = ${modes.lambda[i]} exact ${exact[i]} rel ${rel(modes.lambda[i], exact[i])}")
            assertTrue(rel(modes.lambda[i], exact[i]) < 0.015, "disk mode $i: ${modes.lambda[i]} vs ${exact[i]}")
        }
    }

    /**
     * The Gordon–Webb–Wolpert pair: two different shapes whose first ten eigenvalues agree to 1%.
     * Driscoll (1997) gives λ₁ = 2.53794 for drums of half this size, so 4 × 2.53794 here.
     */
    @Test
    fun kacPairIsIsospectral() {
        val a = drumMesh(KacPair.drumA, 0.06)
        val b = drumMesh(KacPair.drumB, 0.06)
        assertTrue(rel(a.area, 3.5) < 1e-9 && rel(b.area, 3.5) < 1e-9, "both drums have area 3.5: ${a.area} ${b.area}")
        val la = a.modes(10).lambda
        val lb = b.modes(10).lambda
        for (i in 0 until 10) {
            println("kac λ$i A=${la[i]} B=${lb[i]} rel ${rel(la[i], lb[i])}")
            assertTrue(rel(la[i], lb[i]) < 0.01, "kac mode $i: ${la[i]} vs ${lb[i]}")
        }
        assertTrue(rel(la[0], 4 * 2.53794) < 0.01, "λ₁ near 4 × Driscoll 2.53794 (his drums have half our side): ${la[0]}")
    }

    /** A strike on the square's centre line silences the (2,1) mode, which has a nodal line there. */
    @Test
    fun strikeOnNodalLineSilencesMode() {
        val modes = drumMesh(doubleArrayOf(0.0, 0.0, 1.0, 0.0, 1.0, 1.0, 0.0, 1.0), 0.05).modes(4)
        val onAxis = modes.strike(0.5, 0.5, 0.03)
        println("centre strike amplitudes ${onAxis.toList()}")
        assertTrue(abs(onAxis[1]) < 0.02 * abs(onAxis[0]) && abs(onAxis[2]) < 0.02 * abs(onAxis[0]))
        val sound = modes.render(modes.strike(0.3, 0.2), seconds = 0.5, sampleRate = 8000)
        assertTrue(sound.any { abs(it) > 0.5f })
    }

    /**
     * The live voice: block-rendered as the audio engine does, silent until struck, ringing after a
     * strike posted from another thread, and still ringing (no reset) after a retune to a new shape.
     */
    @Test
    fun modalDrumSignalRendersStrikesAndRetunes() {
        val square = drumMesh(doubleArrayOf(0.0, 0.0, 1.0, 0.0, 1.0, 1.0, 0.0, 1.0), 0.06).modes(8)
        val drum = ModalDrum(square, fundamental = 150.0)
        val ctx = afield.audio.synth.SynthContext(44_100f, 512)
        val block = FloatArray(512)
        fun peakOf(blocks: Int): Float { var p = 0f; repeat(blocks) { drum.render(block, 512, ctx); ctx.cycleId++; p = maxOf(p, block.maxOf { abs(it) }) }; return p }
        assertTrue(peakOf(4) == 0f, "silent before a strike")
        val poster = Thread { drum.strike(0.3, 0.2) }; poster.start(); poster.join()
        val struck = peakOf(8)
        println("peak after strike $struck, frames ${drum.framesRendered}")
        assertTrue(struck > 0.01f)
        drum.retune(polarDrumMesh(0.08) { 0.6 }.modes(8))
        val after = peakOf(8)
        println("peak after retune $after")
        assertTrue(after > 0.001f && after < struck * 1.5f, "retune keeps the ring without a jump")
    }

    /**
     * A strike with `after` lands on its own sample, wherever the blocks fall, so a rhythm keeps time to
     * the sample: here, the onsets of a pattern played into [ModalDrum.record].
     */
    @Test
    fun strikesAfterLandOnTheSampleAPatternAsksFor() {
        val square = drumMesh(doubleArrayOf(0.0, 0.0, 1.0, 0.0, 1.0, 1.0, 0.0, 1.0), 0.08).modes(6)
        val sr = 44_100
        val cps = 2.3
        val onsets = pat("a b [a a a] b").eventSequence().map { it.arc.start.toDouble() / cps }.takeWhile { it < 0.8 }.toList()
        assertTrue(onsets.size >= 9, "$onsets")

        fun play(times: List<Double>): FloatArray {
            val drum = ModalDrum(square, fundamental = 150.0)
            var next = 0
            return drum.record(1.0, sr) { t ->
                while (next < times.size && times[next] < t + 0.05) drum.strike(0.3, 0.2, after = times[next++] - t)
            }
        }
        // Each strike alone: silence up to its sample, and sound from the next one.
        val alone = onsets.map { play(listOf(it)) }
        for ((onset, sound) in onsets.zip(alone)) {
            val first = sound.indexOfFirst { it != 0f }
            assertTrue(abs(first - onset * sr) <= 1.0, "a strike at ${onset * sr} is first heard at $first")
        }
        // All of them together are the sum: none is lost, doubled or moved.
        val together = play(onsets)
        val worst = together.indices.maxOf { i -> abs(together[i] - alone.sumOf { it[i].toDouble() }) }
        println("${onsets.size} strikes on their samples, the rhythm is their sum to $worst")
        assertTrue(worst < 1e-5)
    }

    /** A live engine with its clock in our hands: it asks for blocks six at a time, then waits for them to play. */
    private class Engine(val drum: ModalDrum) {
        val sr = 48_000
        var time = 1000.0
        val heard = ArrayList<Float>()
        private val context = SynthContext(sr.toFloat(), 512)

        init {
            drum.clock = { time }
        }

        fun run(seconds: Double) {
            val end = time + seconds
            while (time < end) {
                repeat(6) {
                    val block = FloatArray(512)
                    drum.render(block, 512, context)
                    context.cycleId++
                    heard.addAll(block.asList())
                }
                time += 6 * 512.0 / sr
            }
        }

        /** Strike [after] from now and play on: how many samples off the engine's own steady delay it lands. */
        fun late(after: Double): Double {
            val from = heard.size
            // The sixth block of a burst is the furthest ahead of the clock the engine gets.
            val steady = drum.framesRendered + 5 * 512 - time * sr
            val asked = time * sr
            drum.strike(0.3, 0.2, after = after)
            val offset = drum.framesRendered - from
            run(after + 0.8)
            val landed = (from until heard.size).first { heard[it] != 0f }
            return landed + offset - (asked + after * sr + steady)
        }
    }

    private fun shortDrum() =
        ModalDrum(drumMesh(doubleArrayOf(0.0, 0.0, 1.0, 0.0, 1.0, 1.0, 0.0, 1.0), 0.1).modes(6), fundamental = 150.0, alpha = 400.0)

    /** Live strikes keep a steady delay however raggedly blocks are asked for, and again soon after a dropout. */
    @Test
    fun liveStrikesRecoverFromADropout() {
        val engine = Engine(shortDrum())
        engine.run(1.0)
        val before = listOf(0.1, 0.1234, 0.2).map { engine.late(it) }
        engine.time += 0.2
        engine.run(0.4)
        val after = listOf(0.1, 0.1234).map { engine.late(it) }
        println("samples late: steady $before, after a dropout $after")
        assertTrue((before + after).all { abs(it) <= 1 }, "$before, then $after")
    }

    /** `after` is kept when the engine has not started: on a new drum, after a recording, and into one. */
    @Test
    fun strikesTimedBeforeTheFirstBlockKeepTheirWait() {
        fun wait(sound: List<Float>, sr: Int) = sound.indexOfFirst { it != 0f }.toDouble() / sr
        val fresh = Engine(shortDrum())
        fresh.drum.strike(0.3, 0.2, after = 0.1)
        fresh.run(0.5)
        val recorded = Engine(shortDrum())
        recorded.drum.record(0.1)
        recorded.drum.strike(0.3, 0.2, after = 0.1)
        recorded.run(0.5)
        val into = Engine(shortDrum()).drum
        into.strike(0.3, 0.2, after = 0.1)
        val waits = listOf(wait(fresh.heard, 48_000), wait(recorded.heard, 48_000), wait(into.record(0.5).asList(), 44_100))
        println("asked for 0.1 s, waited $waits")
        assertTrue(waits.all { abs(it - 0.1) < 0.001 }, "$waits")
    }
}
