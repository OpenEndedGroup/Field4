package afield.audio.synth

import afield.audio.analysis.WindowType
import afield.audio.analysis.fft
import afield.audio.engine.WavFloatArrayWriter
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt
import kotlin.system.measureNanoTime
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SineLoomDocsTest {
    @Test
    fun deterministicArtifactIsFiniteAndHasTheLawEndpointsInItsMeasuredSpectrum() {
        val first: FloatArray
        val elapsed = measureNanoTime { first = SineLoomDocs.renderSamples("morph") }
        val second = SineLoomDocs.renderSamples("morph")
        assertContentEquals(first, second)
        assertTrue(first.all { it.isFinite() })
        assertEquals(SineLoomDocs.SR * SineLoomDocs.MORPH_SECONDS.toInt(), first.size)
        println(
                "SineLoom 8-second render: ${elapsed / 1e9} s, " +
                        "peak=${first.maxOf { abs(it) }}, rms=${sqrt(first.map { it.toDouble() * it }.average())}"
        )

        val artifact = File("public/docs/assets/sineloom/morph.wav")
        assertTrue(artifact.isFile, "generate the committed artifact with SineLoomDocs.main")
        val expected = WavFloatArrayWriter.encodeMono16(first, SineLoomDocs.SR, normalizePeak = 0.72f)
        assertContentEquals(expected, artifact.readBytes(), "committed WAV must match its producer")
        val decoded = decodeMono16(artifact.readBytes())
        assertTrue(decoded.all { it.isFinite() })
        assertTrue(decoded.maxOf { abs(it) } > 0.7f)

        // Both windows lie wholly inside a held-spacing section. The measured peak moves from
        // geometric partial +1 to arithmetic partial +1; the root and partial +50 do not move.
        val early = decoded.copyOfRange(12_000, 12_000 + 32_768)
        val late = decoded.copyOfRange(7 * 48_000, 7 * 48_000 + 32_768)
        val root = 110.0
        val spread = 1.04
        val geometric = SineLoomLaw.frequencies(root, spread, 0.0)
        val arithmetic = SineLoomLaw.frequencies(root, spread, 1.0)
        val measured = SineLoomDocs.measurePartials(decoded)
        assertEquals(101, measured.early.size)
        assertEquals(101, measured.late.size)
        assertTrue(measured.early.all { it.audible })
        assertEquals(59, measured.late.count { it.audible })
        assertEquals(42, measured.clippedArithmeticVoices)
        assertTrue(measured.late.filterNot { it.audible }.all { it.hz == 0.0 })
        assertEquals(0.0, (measured.early + measured.late).maxOf { it.db }, 1e-12)
        for ((peaks, law) in listOf(measured.early to geometric, measured.late to arithmetic)) {
            for (partial in listOf(0, 1, 10, 50)) {
                val index = SineLoomLaw.index(partial)
                assertEquals(law[index], peaks[index].hz, 2.0)
            }
        }
        assertEquals(root, peakNear(early, root), 1.2)
        assertEquals(root, peakNear(late, root), 1.2)
        assertEquals(
                geometric[SineLoomLaw.index(1)],
                peakNear(early, geometric[SineLoomLaw.index(1)]),
                1.8,
        )
        assertEquals(
                arithmetic[SineLoomLaw.index(1)],
                peakNear(late, arithmetic[SineLoomLaw.index(1)]),
                1.8,
        )
        assertEquals(
                geometric[SineLoomLaw.index(50)],
                peakNear(early, geometric[SineLoomLaw.index(50)]),
                2.0,
        )
        assertEquals(
                arithmetic[SineLoomLaw.index(50)],
                peakNear(late, arithmetic[SineLoomLaw.index(50)]),
                2.0,
        )
    }
}

private fun peakNear(samples: FloatArray, targetHz: Double): Double {
    val spectrum =
            fft(
                    DoubleArray(samples.size) { samples[it].toDouble() },
                    WindowType.HANN,
                    SineLoomDocs.SR.toDouble(),
            )
    val magnitudes = spectrum.magnitudeOneSided()
    val from =
            ceil((targetHz - 3.0) * samples.size / SineLoomDocs.SR).toInt().coerceAtLeast(1)
    val to =
            floor((targetHz + 3.0) * samples.size / SineLoomDocs.SR)
                    .toInt()
                    .coerceAtMost(magnitudes.lastIndex)
    val bin = (from..to).maxByOrNull { magnitudes[it] }!!
    assertTrue(magnitudes[bin] > 0.0)
    return spectrum.binFrequency(bin)
}

private fun decodeMono16(wav: ByteArray): FloatArray {
    val bytes = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
    require(bytes.getInt(0) == 0x46464952 && bytes.getInt(8) == 0x45564157)
    require(bytes.getShort(22).toInt() == 1 && bytes.getShort(34).toInt() == 16)
    val dataSize = bytes.getInt(40)
    return FloatArray(dataSize / 2) {
        bytes.getShort(44 + it * 2).toFloat() / 32767f
    }
}
