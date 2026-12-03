package afield.audio.analysis.waveform

import afield.audio.synth.Const
import afield.audio.synth.Param
import afield.audio.synth.renderSignalsOffline
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class WaveformMorphTest {
    @Test
    fun `phase inversion and periodicity survive log speed extrapolation`() {
        val map = PhaseWarp(-0.27, doubleArrayOf(0.7, -0.4, 0.21, 0.35)).scaled(2.2).phaseMap()
        var previous = map.at(-3.0)
        for (i in 1..1500) {
            val u = -3.0 + i / 249.0
            val mapped = map.at(u)
            assertTrue(mapped > previous)
            assertEquals(u, map.inverse(mapped), 1e-10)
            assertEquals(1.0, map.at(u + 1) - mapped, 1e-10)
            previous = mapped
        }
    }

    @Test
    fun `authored phase sweeps share their clock and hold their final map`() {
        val cycle = FloatArray(128) { sin(2 * PI * it / 128).toFloat() }
        val fixed = PhaseWarpSweep.bake(cycle, 1.0, rowsPerSecond = 8.0) { PhaseWarp() }
        val changing = PhaseWarpSweep.bake(cycle, 1.0, rowsPerSecond = 8.0) { seconds ->
            PhaseWarp(coefficients = [1.4 * seconds, 0.0].toDoubleArray())
        }
        val dry = renderSignalsOffline(0.05, fixed.voice(125.0), sampleRate = 8_000)[0]
        val first = renderSignalsOffline(0.05, changing.voice(125.0), sampleRate = 8_000)[0]
        val final = renderSignalsOffline(0.05, changing.voice(125.0, startSeconds = 1.0), sampleRate = 8_000)[0]
        assertTrue(dry.indices.maxOf { abs(dry[it] - first[it]) } < 0.1)
        assertTrue(dry.indices.maxOf { abs(dry[it] - final[it]) } > 0.5)
        assertTrue(final.copyOfRange(0, 64).contentEquals(final.copyOfRange(64, 128)))
    }

    @Test
    fun `landmarks keep the same strictly ordered anchor rows with and without local DTW`() {
        val rate = 8_000
        val takes = [8_000, 12_000].map { frames ->
            val samples = FloatArray(frames) { sin(2 * PI * 200 * it / rate).toFloat() }
            WaveformSurface.analyzeWithPitch(samples, rate) { 200.0 }
        }
        val anchors = [WaveformLandmark([0.30, 0.82]), WaveformLandmark([0.31, 0.95])]
        for (radius in [0.0, 0.3]) {
            val fit = WaveformRegistration.fit(takes, WaveformRegistrationSettings(12, radius), anchors)
            val clocks = (0 until fit.timeRows).map { fit.sourceTimes(it).toList() }
            assertTrue(anchors.all { it.sourceSeconds in clocks })
            assertTrue(clocks.zipWithNext().all { (a, b) -> a.indices.all { a[it] < b[it] } })
        }
    }

    @Test
    fun `remainder follows multiple overlapping attacks and adds back`() {
        val rate = 8_000
        val samples = FloatArray(800) { 0.45f }
        val surface = WaveformSurface.analyzeWithPitch(samples, rate) { null }
        val split = surface.splitRemainder([0.010, 0.020, 0.055], 0.020, 0.004)
        for (i in samples.indices) {
            assertEquals(samples[i], split.transients[i] + split.bed[i], 1e-6f)
        }
        assertEquals(0f, split.transients[0])
        assertEquals(0.45f, split.transients[180], 1e-6f)
        assertEquals(0.45f, split.transients[500], 1e-6f)
    }

    @Test
    fun `a shared phase template gives the same clocks and sound when sources are permuted`() {
        val rate = 8_000
        val takes = (0..3).map { source ->
            val samples = FloatArray(4_000 + 360 * source) { i ->
                val phase = 2 * PI * 200 * i / rate + source * 0.11
                val envelope = sin(PI * i / (4_000 + 360 * source))
                ((sin(phase) + 0.22 * sin((source + 2) * phase + 0.3)) * envelope).toFloat()
            }
            WaveformSurface.analyzeWithPitch(samples, rate) { seconds ->
                200.0.takeIf { seconds > 0.025 + 0.007 * source }
            }
        }
        val settings = WaveformRegistrationSettings(timeRows = 20, reference = WaveformReference.SHARED_TEMPLATE)
        val weights = [0.13, 0.24, 0.31, 0.32]
        val first = WaveformRegistration.fit(takes, settings)
        val reversed = WaveformRegistration.fit(takes.reversed(), settings)
        for (row in 0 until settings.timeRows) {
            assertTrue(first.sourceTimes(row).contentEquals(reversed.sourceTimes(row).reversedArray()))
        }
        val left = BakedWaveformMorph.bake(first, WaveformMix(weights.toDoubleArray())).render(rate)
        val right = BakedWaveformMorph.bake(reversed, WaveformMix(weights.reversed().toDoubleArray())).render(rate)
        assertEquals(left.size, right.size)
        assertTrue(left.indices.maxOf { abs(left[it] - right[it]) } < 1e-6f)
    }

    @Test
    fun `stretch magnitude reports the limiting constraint`() {
        val shaped = PhaseWarp(0.25, [0.8, -1.2].toDoubleArray())
        assertEquals(6.0, shaped.maxStretchMagnitude)
        shaped.scaled(-5.99).phaseMap()
        assertFailsWith<IllegalArgumentException> { shaped.scaled(6.01) }

        val rotated = PhaseWarp(400_000.0)
        assertEquals(2.5, rotated.maxStretchMagnitude)
        assertFailsWith<IllegalArgumentException> { rotated.scaled(2.51) }
        assertEquals(Double.POSITIVE_INFINITY, PhaseWarp().maxStretchMagnitude)
    }

    @Test
    fun `convex endpoints reproduce the original phase samples`() {
        val a = FloatArray(128) { sin(2 * PI * it / 128).toFloat() }
        val b = FloatArray(128) { sin(6 * PI * it / 128 + 0.21).toFloat() }
        val warp = PhaseWarp(0.11, doubleArrayOf(0.81, -0.24))
        assertTrue(a.contentEquals(elasticWaveform(a, b, warp, 0.0)))
        val end = elasticWaveform(a, b, warp, 1.0)
        assertTrue(b.indices.maxOf { abs(b[it] - end[it]) } < 1e-6)
    }

    @Test
    fun `dry unvoiced material is recovered from its additive remainder`() {
        val impulse = FloatArray(40) { if (it == 5) 0.5f else 0f }
        val surface = WaveformSurface.analyze(impulse, 8_000)
        assertEquals(0, surface.cycleCount)
        assertTrue(surface.periodic().all { it == 0f })
        val recovered = surface.reconstruct()
        assertTrue(impulse.indices.all { abs(impulse[it] - recovered[it]) < 1e-7 })
    }

    @Test
    fun `a score pitch spans inharmonic audio and leaves its rests unvoiced`() {
        val sr = 8_000
        val tone = FloatArray(sr / 3) { i ->
            if (i < sr / 10) 0f else (0.24 * sin(2 * PI * 200 * i / sr) + 0.12 * sin(2 * PI * 313 * i / sr)).toFloat()
        }
        val surface = WaveformSurface.analyzeWithPitch(tone, sr) { t -> 200.0.takeIf { t >= 0.1 } }
        assertEquals(200.0, surface.referenceHz)
        assertEquals(0.0, surface.slice(0.04).rms)
        assertTrue(surface.slice(0.17).rms > 0.1)
        assertTrue(surface.cycleCount in 40..50)
        val reconstructed = surface.reconstruct()
        assertTrue(tone.indices.all { abs(tone[it] - reconstructed[it]) < 1e-6 })
    }

    @Test
    fun `grid cells and dynamic controls share a phase clock`() {
        val sr = 8_000
        val a = FloatArray(sr / 4) { (0.28 * sin(2 * PI * 160 * it / sr)).toFloat() }
        val b = FloatArray(sr / 4) { (0.28 * sin(2 * PI * 160 * it / sr) + 0.14 * sin(4 * PI * 160 * it / sr)).toFloat() }
        val analysis = WaveformAnalysis(minHz = 120.0, maxHz = 280.0, phaseSamples = 64)
        val sources = listOf(a, b).map { WaveformSurface.analyze(it, sr, analysis) }
        val reg = WaveformRegistration.fit(sources, WaveformRegistrationSettings(timeRows = 16, timeRadius = 0.0))
        val grid = WaveformMorphGrid.bake(reg, resolution = 3) { x, _ -> WaveformMix.pair(x) }
        val left = renderSignalsOffline(0.25, grid.voice(Const(0f)), sampleRate = sr)[0]
        val baked = BakedWaveformMorph.bake(reg, WaveformMix.pair(0.0)).render(sr)
        assertTrue(left.indices.maxOf { abs(left[it] - baked[it]) } < 1e-5)
        val right = renderSignalsOffline(0.25, grid.voice(Const(1f)), sampleRate = sr)[0]
        val x = Param { if (time < 0.1f) 0f else 1f }
        val moved = renderSignalsOffline(0.25, grid.voice(x), sampleRate = sr)[0]
        assertTrue((0..700).all { moved[it] == left[it] })
        assertTrue((1_400 until moved.size).maxOf { abs(moved[it] - right[it]) } < 0.01)
        assertTrue(moved.indices.maxOf { abs(moved[it] - left[it]) } > 0.06)
    }

    @Test
    fun `relative playback drops the periodic layer above the output band`() {
        val sr = 8_000
        val tone = FloatArray(sr / 4) { (0.25 * sin(2 * PI * 160 * it / sr)).toFloat() }
        val surface = WaveformSurface.analyze(tone, sr, WaveformAnalysis(minHz = 130.0, maxHz = 200.0))
        val fit = WaveformRegistration.fit(listOf(surface, surface), WaveformRegistrationSettings(timeRows = 12))
        val morph = BakedWaveformMorph.bake(fit, WaveformMix.pair(0.5), relativePitch = true)
        assertTrue(morph.render(sr, 440.0, 0f, 0f).maxOf { abs(it) } > 0.15f)
        assertTrue(morph.render(sr, 5_000.0, 0f, 0f).all { it == 0f })
    }
}
