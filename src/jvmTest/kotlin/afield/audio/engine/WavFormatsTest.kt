package afield.audio.engine

import afield.audio.synth.DirtSampleLibrary
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteRecursively
import kotlin.io.path.ExperimentalPathApi
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Every WAV loader reads through [WavPcm], so a file one of them accepts is accepted by all. */
@OptIn(ExperimentalPathApi::class)
class WavFormatsTest {
    /** Stereo frames whose right channel is minus the left. All are exact in every depth from 8 bits up. */
    private val left = floatArrayOf(0f, 0.5f, -0.5f, 0.25f)

    private fun wav(format: Int, bits: Int, extensible: Boolean = false): ByteArray {
        val fmtSize = if (extensible) 40 else 16
        val dataSize = left.size * 2 * bits / 8
        val out = ByteBuffer.allocate(28 + fmtSize + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray()).putInt(20 + fmtSize + dataSize).put("WAVEfmt ".toByteArray()).putInt(fmtSize)
        out.putShort((if (extensible) 0xFFFE else format).toShort()).putShort(2).putInt(44100)
            .putInt(44100 * 2 * bits / 8).putShort((2 * bits / 8).toShort()).putShort(bits.toShort())
        // Extension size, valid bits and speaker mask, then a subformat GUID that starts with the format.
        if (extensible) out.putShort(22).putShort(bits.toShort()).putInt(3).putShort(format.toShort()).put(ByteArray(14))
        out.put("data".toByteArray()).putInt(dataSize)
        for (l in left) for (v in listOf(l, -l)) when {
            format == 3 && bits == 32 -> out.putFloat(v)
            format == 3 -> out.putDouble(v.toDouble())
            bits == 8 -> out.put((v * 128 + 128).toInt().toByte())
            bits == 16 -> out.putShort((v * 32768).toInt().toShort())
            bits == 24 -> (v * 8388608).toInt().let { out.put(it.toByte()).put((it shr 8).toByte()).put((it shr 16).toByte()) }
            else -> out.putInt((v * 2147483648.0).toInt())
        }
        return out.array()
    }

    private val formats = listOf(1 to 8, 1 to 16, 1 to 24, 1 to 32, 3 to 32, 3 to 64)

    private fun inTempFolder(body: (Path) -> Unit) {
        val folder = Files.createTempDirectory("wav-formats")
        try { body(folder) } finally { folder.deleteRecursively() }
    }

    @Test
    fun everyFormatDecodesToTheSameSamples() {
        for ((format, bits) in formats) for (extensible in listOf(false, true)) {
            val wav = WavPcm.read(wav(format, bits, extensible), "test")
            assertEquals(left.size, wav.frameCount)
            assertContentEquals(left.flatMap { listOf(it, 0f - it) }.toFloatArray(), FloatArray(left.size * 2) { wav.nextSample() + 0f }, "format $format, $bits bits, extensible=$extensible")
        }
    }

    @Test
    fun aDirtFolderPlaysEveryFormat() = inTempFolder { root ->
        val family = Files.createDirectory(root.resolve("hit"))
        formats.forEachIndexed { i, (format, bits) -> Files.write(family.resolve("$i.wav"), wav(format, bits, extensible = bits == 24)) }
        DirtSampleLibrary.shared(root, preload = false).use { library ->
            for (i in formats.indices) {
                val sample = library.sample("hit:$i")!!
                assertContentEquals(left, sample.left, "left of ${formats[i]}")
                assertEquals(-0.5f, sample.right[1], "right of ${formats[i]}")
            }
        }
    }

    @Test
    fun theFloatArrayLoaderKeepsTheLeftChannel() = inTempFolder { root ->
        val file = Files.write(root.resolve("a.wav"), wav(1, 24))
        assertContentEquals(left, WavFloatArrayLoader.loadWavToFloatArray(file.toString()).samples)
    }

    @Test
    fun anUnknownDepthIsRefusedByName() {
        val bytes = wav(1, 16).also { it[34] = 12 }
        assertFailsWith<IllegalArgumentException> { WavPcm.read(bytes, "odd.wav") }
    }
}
