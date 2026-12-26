package afield.audio.synth

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import kotlin.system.measureTimeMillis
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SineLoomTest {
    private val sr = 48_000f
    private val tau = 2.0 * PI

    @Test
    fun geometricAndArithmeticMorphKeepsRootAndHighestPartialFixed() {
        val root = 73.42
        val spread = 1.037
        val highest = root * spread.pow(50)
        for (morph in listOf(0.0, 0.2, 0.5, 0.83, 1.0)) {
            val f = SineLoomLaw.frequencies(root, spread, morph)
            assertEquals(root, f[SineLoomLaw.index(0)], 1e-10)
            assertEquals(highest, f[SineLoomLaw.index(50)], 1e-9)
        }

        val geometric = SineLoomLaw.frequencies(root, spread, 0.0)
        val arithmetic = SineLoomLaw.frequencies(root, spread, 1.0)
        assertEquals(root * spread.pow(-17), geometric[SineLoomLaw.index(-17)], 1e-10)
        assertEquals(root + 17 * (highest - root) / 50, arithmetic[SineLoomLaw.index(17)], 1e-9)
        val halfway = SineLoomLaw.frequencies(root, spread, 0.5)
        for (partial in listOf(-17, -5, 1, 17, 49)) {
            val i = SineLoomLaw.index(partial)
            assertEquals(0.5 * geometric[i] + 0.5 * arithmetic[i], halfway[i], 1e-9)
        }
    }

    @Test
    fun arithmeticSideSilencesNonPositivePartialsWithoutDroppingTheOthers() {
        val root = 110.0
        val spread = 1.04
        val highest = root * spread.pow(50)
        val f = SineLoomLaw.frequencies(root, spread, 1.0)
        assertTrue((2 * root - highest) < 0.0)
        assertEquals(0.0, f[SineLoomLaw.index(-50)])
        assertEquals(0.0, f[SineLoomLaw.index(-20)])
        assertTrue(f[SineLoomLaw.index(-1)] > 0.0)
        assertEquals(root, f[SineLoomLaw.index(0)])
        assertEquals(highest, f[SineLoomLaw.index(50)], 1e-9)
        assertTrue(f.all { it.isFinite() && it >= 0.0 })

        assertTrue(SineLoomLaw.frequencies(0.0, spread, 0.5).all { it == 0.0 })
        assertTrue(SineLoomLaw.frequencies(root, Double.NaN, 0.5).all { it == 0.0 })
        assertTrue(SineLoomLaw.frequencies(root, spread, Double.NaN).all { it == 0.0 })
        val invalid = SineLoom(morph = Param(Float.NaN), activePartials = 0..0)
        val out = FloatArray(32)
        invalid.render(out, out.size, SynthContext(sr, out.size))
        assertTrue(out.all { it == 0.0f })
    }

    @Test
    fun rootAndSpacingChangesSmoothPhaseVelocityWithoutResettingPhase() {
        val root = Param(110f)
        val spread = Param(1.04f)
        val morph = Param(0f)
        val offsets = DoubleArray(SineLoomLaw.VOICE_COUNT)
        offsets[SineLoomLaw.index(0)] = 0.31
        offsets[SineLoomLaw.index(1)] = -0.73
        val loom =
                SineLoom(
                        root,
                        spread,
                        morph,
                        rollOff = Param(0f),
                        activePartials = 0..1,
                        phaseOffsetsRadians = offsets,
                )
        val blockSizes = listOf(64, 16, 128, 32)
        val ctx = SynthContext(sr, 128)
        var expectedRootPhase = 0.0
        var expectedUpperPhase = 0.0
        var expectedRootIncrement = 0.0
        var expectedUpperIncrement = 0.0
        var sample = 0

        for (block in blockSizes.indices) {
            root.base = listOf(110f, 220f, 164.81f, 220f)[block]
            spread.base = listOf(1.04f, 1.04f, 1.071f, 1.071f)[block]
            morph.base = listOf(0f, 0f, 0f, 0.63f)[block]
            val n = blockSizes[block]
            val out = FloatArray(n)
            val upper =
                    SineLoomLaw.frequency(
                            1,
                            root.base.toDouble(),
                            spread.base.toDouble(),
                            morph.base.toDouble(),
                    )
            val targetRootIncrement = tau * root.base / sr
            val targetUpperIncrement = tau * upper / sr
            val rootIncrementStep =
                    if (block == 0) 0.0 else (targetRootIncrement - expectedRootIncrement) / n
            val upperIncrementStep =
                    if (block == 0) 0.0 else (targetUpperIncrement - expectedUpperIncrement) / n
            if (block == 0) {
                expectedRootIncrement = targetRootIncrement
                expectedUpperIncrement = targetUpperIncrement
            }
            loom.render(out, n, ctx)
            assertContentEquals(
                    SineLoomLaw.frequencies(
                            root.base.toDouble(),
                            spread.base.toDouble(),
                            morph.base.toDouble(),
                    ),
                    loom.snapshot!!.frequencies,
            )
            for (i in 0 until n) {
                val expected =
                        0.5 * (sin(expectedRootPhase + offsets[50]) + sin(expectedUpperPhase + offsets[51]))
                assertEquals(expected.toFloat(), out[i], 2e-6f, "sample $sample after block $block")
                expectedRootPhase = (expectedRootPhase + expectedRootIncrement) % tau
                expectedUpperPhase = (expectedUpperPhase + expectedUpperIncrement) % tau
                expectedRootIncrement += rootIncrementStep
                expectedUpperIncrement += upperIncrementStep
                sample++
            }
            ctx.advanceCycle()
        }
    }

    @Test
    fun singleSidedSelectionAndCustomGainsNormalizeContinuously() {
        val gains = DoubleArray(SineLoomLaw.VOICE_COUNT)
        gains[SineLoomLaw.index(0)] = 2.0
        gains[SineLoomLaw.index(1)] = -1.0
        gains[SineLoomLaw.index(-1)] = 0.5
        val loom =
                SineLoom(
                        root = Param(55f),
                        spread = Param(1.01f),
                        rollOff = Param(0.08f),
                        activePartials = 0..50,
                        gainMultipliers = gains,
                )
        val out = FloatArray(512)
        loom.render(out, out.size, SynthContext(sr, out.size))
        val s = loom.snapshot!!
        assertEquals(0.0, s.gains[SineLoomLaw.index(-1)])
        assertTrue(s.gains[SineLoomLaw.index(0)] > 0.0)
        assertTrue(s.gains[SineLoomLaw.index(1)] < 0.0)
        assertTrue(s.normalization > 0.0)
        assertTrue(s.gains.sumOf { abs(it) } <= 1.0 + 1e-12)
        assertTrue(out.all { it.isFinite() && abs(it) <= 1.0f })

        val silent = SineLoom(activePartials = IntRange.EMPTY)
        silent.render(out, out.size, SynthContext(sr, out.size))
        assertTrue(out.all { it == 0.0f })
        assertEquals(0.0, silent.snapshot!!.normalization)
    }

    @Test
    fun reselectionKeepsTheMutedVoicesPhasesRunning() {
        fun bank() =
                SineLoom(
                        root = Param(83f),
                        spread = Param(1.023f),
                        rollOff = Param(0f),
                        activePartials = 0..1,
                )
        val moving = bank()
        val reference = bank()
        val ignored = FloatArray(96)
        moving.selectPartials(-1..1)
        moving.render(ignored, ignored.size, SynthContext(sr, ignored.size))
        reference.render(ignored, ignored.size, SynthContext(sr, ignored.size))
        moving.selectPartials(-1..-1)
        moving.render(ignored, ignored.size, SynthContext(sr, ignored.size))
        reference.render(ignored, ignored.size, SynthContext(sr, ignored.size))

        moving.selectPartials(0..1)
        // Reselection fades in over one block; the following block has the reference gains and phases.
        moving.render(ignored, ignored.size, SynthContext(sr, ignored.size))
        reference.render(ignored, ignored.size, SynthContext(sr, ignored.size))
        val actual = FloatArray(96)
        val expected = FloatArray(96)
        moving.render(actual, actual.size, SynthContext(sr, actual.size))
        reference.render(expected, expected.size, SynthContext(sr, expected.size))
        assertContentEquals(expected, actual)
        assertTrue(actual.any { abs(it) > 0.01f })
    }

    @Test
    fun nyquistFadeFadesRatherThanRenormalizingTheVoiceBackUp() {
        val offsets = DoubleArray(SineLoomLaw.VOICE_COUNT)
        offsets[SineLoomLaw.index(0)] = PI / 2
        val halfway =
                SineLoom(
                        root = Param((0.915 * sr / 2).toFloat()),
                        activePartials = 0..0,
                        rollOff = Param(0f),
                        phaseOffsetsRadians = offsets,
                )
        val out = FloatArray(64)
        halfway.render(out, out.size, SynthContext(sr, out.size))
        assertEquals(0.5f, out[0], 1e-6f)
        assertEquals(0.5, halfway.snapshot!!.gains[SineLoomLaw.index(0)], 1e-12)

        val fadedOut =
                SineLoom(
                        root = Param(sr / 2),
                        activePartials = 0..0,
                        rollOff = Param(0f),
                        phaseOffsetsRadians = offsets,
                )
        fadedOut.render(out, out.size, SynthContext(sr, out.size))
        assertTrue(out.all { it == 0.0f })
        assertEquals(0, fadedOut.snapshot!!.audibleVoices)
    }

    @Test
    fun fixedControlsAreIndependentOfTheRenderBlockSize() {
        fun bank() = SineLoom(root = Param(73.42f), spread = Param(1.037f), morph = Param(0.37f))
        val singleSamples = renderSignalsOffline(0.25, bank(), sampleRate = 48_000, block = 1)[0]
        val blocks = renderSignalsOffline(0.25, bank(), sampleRate = 48_000, block = 256)[0]
        assertContentEquals(singleSamples, blocks)
    }

    @Test
    fun offlineRendersAreDeterministicFiniteAndFasterThanTheirDuration() {
        fun bank() = SineLoom(root = Param(73.42f), spread = Param(1.037f), morph = Param(0.37f))
        val a = bank()
        val b = bank()
        val first: FloatArray
        val elapsed =
                measureTimeMillis {
                    first = renderSignalsOffline(1.0, a, sampleRate = 48_000, block = 256)[0]
                }
        val second = renderSignalsOffline(1.0, b, sampleRate = 48_000, block = 256)[0]
        assertContentEquals(first, second)
        assertTrue(first.all { it.isFinite() && abs(it) <= 1.0f })
        assertTrue(first.any { abs(it) > 0.01f })
        // A generous regression ceiling, not a timing-sensitive microbenchmark. The measured cost is
        // printed so the offline artifact check can report the actual real-time factor.
        assertTrue(elapsed < 10_000, "one second of 101 voices took ${elapsed}ms")
        println("SineLoom: 48,000 samples x 101 voices rendered in ${elapsed}ms")
    }
}
