@file:afield.runtime.completion.CompletionCategory("Synthesis")

package afield.audio.synth

import afield.ai.models.PythonWorker
import afield.app.diagnostics.logging.lprintln
import afield.document.workspace.loaderFile
import afield.graphics.texture.video.AudioDecoder
import afield.runtime.completion.CompletesPath
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * A recording as a [Speech]: [hear] is to a sound file what [speak] is to a sentence.
 *
 * `hear("poem.mp3")` writes down what was said and when. `hear("poem.mp3", text = poem)` takes words
 * you already have and finds when each was said, which is right even for words no dictionary holds.
 * Either way the result has [Speech.words], [Speech.pattern] and [Speech.signal], so whatever a
 * synthesized voice can drive, a recorded one can.
 *
 * The times come from [Cohere Transcribe 2 Nano](https://huggingface.co/CohereLabs/cohere-transcribe-2.0-nano)
 * (Apache-2.0), run on this machine by `python/fieldvoice/word_worker.py`. Its packages are the optional
 * `hear` group: `uv sync --inexact --group hear`. `keep = true` saves the times beside the recording,
 * and a recording with saved times needs neither the packages nor the model.
 */

/** The process that times words, started by the first [hear] and shared by every box. */
internal object WordTimer {
    /** The worker command; tests substitute a fake worker. */
    internal var workerCommand: () -> List<String> = {
        listOf(PythonWorker.executable(), "-u", PythonWorker.script("word_worker.py").path)
    }

    private val worker = PythonWorker(
        unavailable = "Words cannot be timed",
        noun = "word timer",
        restarts = "it will start again on the next hear(...)",
        command = { workerCommand() },
        startupMillis = { PythonWorker.envMillis("FIELD_VOICE_STARTUP_TIMEOUT_MS", 15 * 60_000L) },
        replyMillis = { PythonWorker.envMillis("FIELD_VOICE_TIMEOUT_MS", 10 * 60_000L) },
        starting = { lprintln("info,ai4", "Loading the word timer (the first use downloads 912 MB)...") },
        ready = { hello, python ->
            lprintln("info,ai4", "Word timer ready: ${hello["backend"]?.jsonPrimitive?.contentOrNull} via $python")
        },
    )

    @Serializable
    internal data class TimedWord(val text: String, val start: Double, val end: Double)

    /** What a recording's words are, as the worker says them and as a `.words.json` file keeps them. */
    @Serializable
    internal data class Timing(
        val text: String,
        val words: List<TimedWord>,
        val language: String = "en",
        /** The text that was aligned, or null when the words were transcribed. */
        val given: String? = null,
        /** SHA-256 of the sound file, so that times are never used for another recording. */
        val recording: String = "",
        val model: String = "",
    )

    /** Times the words of 16 kHz mono [samples]: those of [text] if it is given, else those it hears. */
    @Synchronized
    fun time(samples: FloatArray, text: String?, language: String): Timing {
        val clip = File.createTempFile("field-hear-", ".f32")
        try {
            val bytes = ByteBuffer.allocate(samples.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            samples.forEach { bytes.putFloat(it) }
            clip.writeBytes(bytes.array())
            val reply = worker.ask(buildJsonObject {
                put("pcm", clip.path)
                put("text", text)
                put("language", language)
            })
            PythonWorker.failure(reply)?.let { error(it.ifEmpty { "the word timer failed" }) }
            reply["note"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { lprintln("info,ai4", "hear: $it") }
            return Timing(
                text = reply["text"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
                words = Json.decodeFromJsonElement(reply.getValue("words")),
                language = language,
                given = text,
                model = reply["backend"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            )
        } finally {
            clip.delete()
        }
    }

    /** Stops the worker and frees the model; the next [hear] starts another. */
    @Synchronized
    fun stop() = worker.stop()
}

private val timingJson = Json { prettyPrint = true; ignoreUnknownKeys = true }

/** Where `keep = true` saves the times of [recording]: `poem.mp3` has `poem.words.json`. */
private fun wordsFile(recording: File) = File(recording.absoluteFile.parentFile, "${recording.nameWithoutExtension}.words.json")

/**
 * The words of the sound file [path] with their times, as a [Speech] whose samples are the recording.
 *
 * With [text], those words are timed as written, without transcribing: a poem, a script or a lyric. The
 * text should cover everything said between its first word and its last; a title before it or a credit
 * after it is skipped. Line breaks in it are kept as [Speech.lines]. Without [text], the recording is
 * transcribed.
 *
 * Reads any format FFmpeg does. The first call starts the model, which takes a few seconds (and once
 * downloads 912 MB); later ones take about a second for each minute and a half of speech on an
 * Apple-silicon GPU.
 *
 * [SpokenWord.phones] is empty for a recording: only whole words are timed. [SpokenWord.stressed]
 * comes from the pronouncing dictionary, as it does for [speak], and is false in languages other than
 * English.
 *
 * @param text the words that were spoken, or null to find out
 * @param language one of `ar de el en es fr it ja ko nl pl pt vi zh`
 * @param keep save the times as `<name>.words.json` beside the recording. When such a file exists for
 *   this recording and this [text], it is read and the model is not run, so you can also correct a time
 *   by hand. Delete it to start over.
 */
fun hear(
    @CompletesPath("*.{wav,mp3,m4a,flac,ogg,aac,mp4,mov}") path: String,
    text: String? = null,
    language: String = "en",
    keep: Boolean = false,
): Speech {
    val started = System.nanoTime()
    val file = loaderFile(path)
    require(file.isFile) { "no recording at ${file.path}" }
    val fingerprint = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
    val saved = wordsFile(file)
    val kept = saved.takeIf { it.isFile }
        ?.let { timingJson.decodeFromString<WordTimer.Timing>(it.readText()) }
        ?.takeIf { it.recording == fingerprint && it.language == language && (text == null || it.given?.squeezed() == text.squeezed()) }
    val timing = kept ?: WordTimer.time(decodeMono(file, 16_000).first, text, language).copy(recording = fingerprint)
    if (keep && kept == null) saved.writeText(timingJson.encodeToString(timing) + "\n")
    val (samples, rate) = decodeMono(file, null)
    return timing.speech(file.nameWithoutExtension, samples, rate, started)
}

/** [hear] for audio you already have: mono [samples] at [sampleRate]. */
fun hear(samples: FloatArray, sampleRate: Int, text: String? = null, language: String = "en"): Speech {
    val started = System.nanoTime()
    // Through a file, so that FFmpeg's resampler takes it to the model's 16 kHz.
    val wav = File.createTempFile("field-hear-", ".wav")
    try {
        wav.writeBytes(Speech("", "", samples, sampleRate, emptyList(), emptyList(), 0.0).wav())
        return WordTimer.time(decodeMono(wav, 16_000).first, text, language).speech("samples", samples, sampleRate, started)
    } finally {
        wav.delete()
    }
}

/** The text with every run of white space as one space, which is all that alignment sees. */
private fun String.squeezed() = trim().replace(Regex("\\s+"), " ")

private fun WordTimer.Timing.speech(name: String, samples: FloatArray, rate: Int, started: Long): Speech {
    val source = given ?: text
    // The words as written, with their lines. The model may respell a word it returns (its own spacing,
    // other dashes), so the caller's spelling is used whenever the two agree on how many there are.
    val written = source.lines().filter { it.isNotBlank() }.flatMapIndexed { line, content ->
        content.trim().split(Regex("\\s+")).filter { w -> w.any { it.isLetterOrDigit() } }.map { it to line }
    }
    val sameWords = written.size == words.size
    val stressed = if (language == "en" && sameWords) stresses(source, written.map { it.first }) else null
    val spoken = words.mapIndexed { i, w ->
        val (spelling, line) = if (sameWords) written[i] else w.text to 0
        SpokenWord(
            i, spelling.trim { !it.isLetterOrDigit() && it != '\'' && it != '’' }, w.start, w.end, emptyList(),
            stressed?.get(i) ?: false, "recording", written = spelling, line = line,
        )
    }
    return Speech(source, name, samples, rate, spoken, emptyList(), (System.nanoTime() - started) / 1e9)
}

/** Whether each of [written] carries a main stress in the phonemizer's reading of [text]. */
private fun stresses(text: String, written: List<String>): List<Boolean> {
    fun read(t: String) = SpeechPhonemizer.pieces(t).filterIsInstance<SpeechPhonemizer.Piece.Clause>().flatMap { it.words }
    val whole = read(text)
    val parts = written.map { read(it) }
    // A written word can be several spoken ones ("snicker-snack", "1871"). In context when they add up.
    val inContext = parts.sumOf { it.size } == whole.size
    var next = 0
    return parts.map { part ->
        val here = if (inContext) whole.subList(next, next + part.size) else part
        next += part.size
        here.any { word -> word.phones.any { it.second == 1 } }
    }
}

/** A sound file as mono samples at [rate], or at its own rate when that is null. */
internal fun decodeMono(file: File, rate: Int?): Pair<FloatArray, Int> {
    fun open(at: Int) = AudioDecoder(file.path).also { check(it.open(at, 1)) { "${file.path} is not a sound file FFmpeg can read" } }
    val target = rate ?: open(48_000).run { sampleRate.also { close() } }
    val decoder = open(target)
    try {
        val out = ByteArrayOutputStream()
        while (true) {
            val frame = decoder.decodeFrame() ?: break
            val bytes = ByteArray(frame.samples * 2)
            frame.data.duplicate().get(bytes)
            out.write(bytes)
        }
        val pcm = ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.nativeOrder()).asShortBuffer()
        return FloatArray(pcm.remaining()) { pcm.get(it) / 32768f } to target
    } finally {
        decoder.close()
    }
}
