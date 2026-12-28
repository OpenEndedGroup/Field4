package afield.audio.engine

/**
 * Reads a WAV file into a mono `FloatArray`: [WavFloatArrayLoader.loadWavToFloatArray] accepts PCM (8, 16, 24 and 32 bit) and IEEE float (32 and 64 bit) files and keeps the left channel of a stereo file.
 *
 * The result, [WavFloatData], carries the sample rate and can report RMS at a time and apply a filter.
 */

import afield.document.workspace.loaderFile
import afield.runtime.completion.CompletesPath
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

class WavFloatData(
    val samples: FloatArray,
    val sampleRate: Int
) {
    /**
     * Calculates the Root Mean Square (RMS) of a chunk of audio at the given time.
     * 
     * @param timeSeconds The start time of the chunk in seconds.
     * @param windowSeconds The duration of the chunk in seconds (default 20ms).
     * @return The RMS value of the chunk, or 0.0f if the time is out of bounds.
     */
    fun getRMSAtTime(timeSeconds: Float, windowSeconds: Float = 0.02f): Float {
        val startIndex = (timeSeconds * sampleRate).toInt()
        val windowSamples = (windowSeconds * sampleRate).toInt()
        
        if (startIndex < 0 || startIndex >= samples.size) return 0.0f
        
        val endIndex = minOf(startIndex + windowSamples, samples.size)
        val actualWindowSamples = endIndex - startIndex
        
        if (actualWindowSamples <= 0) return 0.0f
        
        var sumSquares = 0.0
        for (i in startIndex until endIndex) {
            val sample = samples[i]
            sumSquares += sample * sample
        }
        
        return sqrt(sumSquares / actualWindowSamples).toFloat()
    }

    /**
     * Creates a new WavFloatData by applying a FloatFilter to all samples.
     * This is useful for pre-filtering the entire audio file before playback.
     */
    fun applyFilter(filter: afield.math.statistics.FloatFilter): WavFloatData {
        val newSamples = FloatArray(samples.size)
        for (i in samples.indices) {
            newSamples[i] = filter(samples[i])
        }
        return WavFloatData(newSamples, sampleRate)
    }
}

object WavFloatArrayLoader {
    /**
     * Loads a WAV file into a FloatArray with values from -1.0 to 1.0.
     * If the WAV file is stereo, it takes only the left channel.
     */
    fun loadWavToFloatArray(@CompletesPath("*.wav") path: String): WavFloatData {
        val file = loaderFile(path)
        require(file.exists()) { "WAV file not found: $path" }
        val bytes = file.readBytes()
        val wav = WavPcm.read(bytes, path)
        val floatSamples = FloatArray(wav.frameCount) {
            val left = wav.nextSample()
            if (wav.channels == 2) wav.nextSample() // skip right channel
            left
        }
        return WavFloatData(floatSamples, wav.sampleRate)
    }
}

/**
 * A WAV file's format and its samples, read in file order by [nextSample]. Every WAV loader in Field
 * reads through this, so they all accept the same files: PCM of 8, 16, 24 or 32 bits and IEEE float of
 * 32 or 64, mono or stereo, with a plain or an extensible header.
 */
internal class WavPcm private constructor(
    /** 1 for integer PCM, 3 for IEEE float. */
    val audioFormat: Int,
    val channels: Int,
    val sampleRate: Int,
    val bitsPerSample: Int,
    /** The data chunk alone, little-endian, at its first sample. */
    val data: ByteBuffer,
) {
    val frameCount: Int = data.remaining() / (channels * (bitsPerSample / 8))

    /** The next sample, scaled to -1..1; stereo files alternate left and right. */
    fun nextSample(): Float = when (bitsPerSample) {
        8 -> ((data.get().toInt() and 0xFF) - 128) / 128.0f
        16 -> data.short / 32768.0f
        24 -> {
            val low = (data.get().toInt() and 0xFF) or ((data.get().toInt() and 0xFF) shl 8)
            (low or (data.get().toInt() shl 16)) / 8388608.0f
        }
        32 -> if (audioFormat == FLOAT) data.float else data.int / 2147483648.0f
        else -> data.double.toFloat()
    }

    companion object {
        private const val PCM = 1
        private const val FLOAT = 3
        private const val EXTENSIBLE = 0xFFFE

        /** Parses the whole file in [bytes]; [path] is only for the error messages. */
        fun read(bytes: ByteArray, path: String): WavPcm {
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

            fun readFourCC(): String {
                val id = ByteArray(4)
                buf.get(id)
                return String(id, Charsets.US_ASCII)
            }

            require(readFourCC() == "RIFF") { "Invalid WAV (missing RIFF header): $path" }
            buf.int // file size
            require(readFourCC() == "WAVE") { "Invalid WAV (missing WAVE header): $path" }

            var fmtFound = false
            var dataFound = false
            var audioFormat = 0
            var channels = 0
            var sampleRate = 0
            var bitsPerSample = 0
            var dataOffset = 0
            var dataSize = 0

            while (buf.remaining() >= 8) {
                val chunkId = readFourCC()
                val chunkSize = buf.int
                val chunkStart = buf.position()

                when (chunkId) {
                    "fmt " -> {
                        audioFormat = buf.short.toInt() and 0xFFFF
                        channels = buf.short.toInt() and 0xFFFF
                        sampleRate = buf.int
                        buf.int // byteRate
                        buf.short // blockAlign
                        bitsPerSample = buf.short.toInt() and 0xFFFF
                        // An extensible header, usual for 24-bit files, keeps the real format in its subformat.
                        if (audioFormat == EXTENSIBLE && chunkSize >= 26) audioFormat = buf.getShort(chunkStart + 24).toInt() and 0xFFFF
                        fmtFound = true
                    }
                    "data" -> {
                        dataOffset = chunkStart
                        dataSize = chunkSize
                        dataFound = true
                    }
                }

                if (fmtFound && dataFound) break
                buf.position(chunkStart + chunkSize)
                if (chunkSize % 2 == 1 && buf.remaining() > 0) buf.position(buf.position() + 1)
            }

            require(fmtFound) { "Invalid WAV (missing fmt chunk): $path" }
            require(dataFound) { "Invalid WAV (missing data chunk): $path" }
            require(audioFormat == PCM || audioFormat == FLOAT) { "Unsupported WAV format (only PCM and IEEE Float supported): $path" }
            require(bitsPerSample in if (audioFormat == PCM) listOf(8, 16, 24, 32) else listOf(32, 64)) {
                "Unsupported WAV bit depth: $bitsPerSample (format $audioFormat): $path"
            }
            require(channels == 1 || channels == 2) { "Unsupported WAV channels: $channels" }
            require(dataSize >= 0 && dataSize <= bytes.size - dataOffset) {
                "Invalid WAV data chunk bounds: offset=$dataOffset size=$dataSize total=${bytes.size}"
            }
            val data = ByteBuffer.wrap(bytes, dataOffset, dataSize).slice().order(ByteOrder.LITTLE_ENDIAN)
            return WavPcm(audioFormat, channels, sampleRate, bitsPerSample, data)
        }
    }
}
