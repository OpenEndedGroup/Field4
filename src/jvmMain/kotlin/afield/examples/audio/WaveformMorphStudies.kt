package afield.examples.audio

import afield.audio.analysis.waveform.BakedWaveformMorph
import afield.audio.analysis.waveform.PhaseWarp
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformMix
import afield.audio.analysis.waveform.WaveformMorphGrid
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformRegistrationSettings
import afield.audio.analysis.waveform.WaveformSurface
import afield.audio.analysis.waveform.bandlimit
import afield.audio.analysis.waveform.circularWaveformShift
import afield.audio.analysis.waveform.elasticWaveform
import afield.audio.analysis.waveform.fitPhaseWarp
import afield.audio.analysis.waveform.mix
import afield.audio.analysis.waveform.periodicSample
import afield.audio.analysis.waveform.spectralWaveformBlend
import afield.audio.engine.WavFloatArrayLoader
import afield.audio.engine.WavFloatArrayWriter
import afield.audio.synth.FFT
import afield.audio.synth.LpcDocs
import afield.audio.synth.LpcWhiten
import afield.audio.synth.Param
import afield.audio.synth.Piano
import afield.audio.synth.PianoPreparation
import afield.audio.synth.SamplesSignal
import afield.audio.synth.Signal
import afield.audio.synth.StereoAudioSample
import afield.audio.synth.SynthContext
import afield.audio.synth.WavetableOsc
import afield.audio.synth.renderSignalsOffline
import afield.audio.synth.patF0Frames
import afield.audio.synth.patMidiToHz
import afield.audio.synth.pianoRender
import afield.document.workspace.bundledDocsDirectory
import java.nio.file.Path
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/*
FIELD_TEST
id: audio.waveform.morph.studies
runner: jvm-main
entrypoint: afield.examples.audio.WaveformMorphStudies
tags: [smoke, synth, audio, waveform, cpu]
timeoutSec: 120
expect:
  exitCode: 0
  stdoutContains:
    - "All nine waveform studies rendered"
*/

/** Reproducible study inputs, measurements and listening clips for the waveform morph guide. */
object WaveformMorphStudies {
    const val sampleRate = 22_050
    val instruments: List<String> = listOf("flute", "cello", "trumpet", "clarinet")
    val analysis = WaveformAnalysis(minHz = 90.0, maxHz = 1_020.0, attackSeconds = 0.15)
    private val assets: Path by lazy {
        val location = Path.of(WaveformMorphStudies::class.java.protectionDomain.codeSource.location.toURI())
        checkNotNull(bundledDocsDirectory(location)) { "Could not find the waveform study recordings" }.resolve("assets")
    }
    internal fun recordedAsset(name: String): FloatArray {
        val wav = WavFloatArrayLoader.loadWavToFloatArray(assets.resolve("waveform_morph/$name-source.wav").toString())
        check(wav.sampleRate == sampleRate)
        return levelMatch(wav.samples)
    }

    private val instrumentAudio = instruments.associateWith { name -> lazy { recordedAsset(name) } }
    private const val VOWEL_HZ = 174.614
    private val voiceAudio by lazy {
        val voice = renderSignalsOffline(2.6, LpcDocs.vowelVoice(Param(VOWEL_HZ.toFloat())), sampleRate = sampleRate)[0]
        levelMatch(voice.also { taper(it, 0, it.size, 0.11) })
    }

    private fun levelMatch(samples: FloatArray): FloatArray {
        val gain = (0.4f / samples.maxOf { abs(it) }).coerceAtMost(12f)
        return FloatArray(samples.size) { samples[it] * gain }
    }

    fun recorded(name: String): FloatArray = (if (name == "voice") voiceAudio else instrumentAudio.getValue(name).value).copyOf()

    private val surfaces = (instruments + "voice").associateWith { name -> lazy {
        val samples = recorded(name)
        if (name == "voice") WaveformSurface.analyzeWithPitch(samples, sampleRate, analysis) { VOWEL_HZ }
        else WaveformSurface.analyze(samples, sampleRate, analysis)
    } }

    fun surface(name: String): WaveformSurface = surfaces.getValue(name).value

    data class Recovery(
        val reference: FloatArray,
        val moving: FloatArray,
        val known: PhaseWarp,
        val fitted: PhaseWarp,
        val shiftError: Double,
        val warpError: Double,
        val mapError: Double,
    )

    /** A generated truth set whose cycle has several features to register. */
    fun syntheticRecovery(): Recovery {
        val n = 256
        val reference = FloatArray(n) { i ->
            val angle = 2 * PI * i / n
            (sin(angle) + 0.43 * sin(angle * 2 + 0.7) + 0.28 * sin(angle * 4 + 0.1)).toFloat()
        }
        val known = PhaseWarp(0.09, doubleArrayOf(0.46, -0.18, 0.12, 0.2, 0.0, 0.0))
        val truth = known.phaseMap(n)
        val moving = FloatArray(n) { i -> periodicSample(reference, truth.inverse(i.toDouble() / n)).toFloat() }
        val shift = circularWaveformShift(reference, moving)
        val fit = fitPhaseWarp(reference, moving, harmonics = 3, regularization = 0.001)
        val fitted = fit.phaseMap(n)
        val warpError = rmse(reference, FloatArray(n) { i -> periodicSample(moving, fitted.at(i.toDouble() / n)).toFloat() })
        val shiftError = rmse(reference, FloatArray(n) { i -> periodicSample(moving, i.toDouble() / n + shift).toFloat() })
        val mapError = sqrt(reference.indices.sumOf {
            val u = it.toDouble() / n
            (truth.at(u) - fitted.at(u)).pow(2)
        } / n)
        return Recovery(reference, moving, known, fit, shiftError, warpError, mapError)
    }

    /** Waveforms whose zero-crossing counts differ. The intermediate rows use one fixed fit. */
    fun topologyRows(steps: Int = 17): List<FloatArray> {
        require(steps >= 2)
        val a = FloatArray(128) { i -> sin(2 * PI * i / 128 + 0.08).toFloat() }
        val b = FloatArray(128) { i ->
            val phase = 2 * PI * i / 128
            (sin(phase + 0.08) + 1.15 * sin(3 * phase + 0.43)).toFloat()
        }
        val warp = fitPhaseWarp(a, b)
        return List(steps) { elasticWaveform(a, b, warp, it.toDouble() / (steps - 1)) }
    }

    private val stationary by lazy {
        val start = (0.48 * sampleRate).toInt()
        val count = sampleRate
        val a = recorded("trumpet").copyOfRange(start, start + count)
        val b = recorded("clarinet").copyOfRange(start, start + count)
        val analyzed = listOf(a, b).map { WaveformSurface.analyze(it, sampleRate, analysis) }
        val slices = analyzed.map { it.slice(0.35) }
        val first = slices[0].shape
        val source = slices[1].shape
        val shift = circularWaveformShift(first, source)
        val second = FloatArray(source.size) { i -> periodicSample(source, i.toDouble() / source.size + shift).toFloat() }
        val warp = fitPhaseWarp(first, second)
        val pitch = 587.33f
        val gain = (rms(a) + rms(b)) * 0.5
        fun oscillator(row: FloatArray): FloatArray {
            val harmonics = bandlimit(row, FFT(row.size))[4] // 16 harmonics at 587 Hz, for a common 22.05 kHz output rate.
            return renderSignalsOffline(1.0, WavetableOsc(harmonics, Param(pitch)), sampleRate = sampleRate)[0]
        }
        linkedMapOf(
            "waveform" to oscillator(FloatArray(first.size) { (first[it] + second[it]) * 0.5f }),
            "fourier" to oscillator(spectralWaveformBlend(first, second, 0.5)),
            "elastic" to oscillator(elasticWaveform(first, second, warp, 0.5)),
        ).mapValues { (_, wave) -> FloatArray(wave.size) { (wave[it] * gain).toFloat() } } +
            ("audio" to FloatArray(count) { (a[it] + b[it]) * 0.5f })
    }

    private val noteLengths = listOf(
        doubleArrayOf(0.9, 1.5, 0.62, 1.6, 0.85),
        doubleArrayOf(1.48, 0.66, 1.18, 0.75, 1.54),
    )
    private const val noteGapSeconds = 0.045
    private val longAudio by lazy { listOf("flute", "clarinet").zip(noteLengths).map { (name, lengths) -> phrase(name, lengths) } }

    fun longSource(index: Int): FloatArray = longAudio[index].copyOf()

    private val longSurfaces by lazy { longAudio.map { WaveformSurface.analyze(it, sampleRate, analysis) } }

    fun longRegistration(timeRadius: Double = 0.27): WaveformRegistration = WaveformRegistration.fit(
        longSurfaces,
        WaveformRegistrationSettings(timeRows = 132, timeRadius = timeRadius),
    )

    private fun phrase(name: String, lengths: DoubleArray): FloatArray {
        val source = StereoAudioSample(recorded(name), sampleRate = sampleRate.toFloat())
        val pitches = doubleArrayOf(0.0, 5.0, 2.0, -2.0, 4.0)
        val gains = doubleArrayOf(0.48, 0.92, 0.57, 1.0, 0.73)
        val gap = (sampleRate * noteGapSeconds).toInt()
        val sizes = lengths.map { (it * sampleRate).toInt() }
        val samples = FloatArray(sizes.sum() + gap * (sizes.size - 1))
        var offset = 0
        for (note in sizes.indices) {
            val ratio = 2.0.pow(pitches[note] / 12)
            for (i in 0 until sizes[note]) samples[offset + i] = (source.readLeft(i * ratio) * gains[note]).toFloat()
            taper(samples, offset, sizes[note], 0.035)
            offset += sizes[note] + gap
        }
        return samples
    }

    val fourWay: WaveformRegistration by lazy { WaveformRegistration.fit(instruments.map(::surface)) }

    /** Bilinear source weights ordered flute, cello, trumpet, clarinet. */
    fun cornerWeights(x: Double, y: Double): DoubleArray {
        require(x in 0.0..1.0 && y in 0.0..1.0)
        return doubleArrayOf((1 - x) * (1 - y), x * (1 - y), (1 - x) * y, x * y)
    }

    private val pairwise = listOf("flute" to "cello", "cello" to "voice", "trumpet" to "clarinet").associateWith { pair ->
        lazy { WaveformRegistration.fit(listOf(surface(pair.first), surface(pair.second))) }
    }

    fun instrumentPair(first: String, second: String): WaveformRegistration = pairwise.getValue(first to second).value

    val fourWayGrid: WaveformMorphGrid by lazy {
        WaveformMorphGrid.bake(fourWay, resolution = 5, relativePitch = true, durationSeconds = 4.0) { x, y ->
            WaveformMix(cornerWeights(x, y))
        }
    }

    private fun fourWayPath(): FloatArray {
        val grid = fourWayGrid
        val x = Param { (0.5 - 0.48 * cos(2 * PI * time / grid.durationSeconds)).toFloat() }
        val y = Param { (0.5 - 0.48 * sin(2 * PI * time / grid.durationSeconds)).toFloat() }
        return renderSignalsOffline(
            grid.durationSeconds, grid.voice(x, y, baseHz = 261.626, attackGain = 0f, residualGain = 0.20f),
            sampleRate = sampleRate,
        )[0]
    }

    private fun residualTransfer(lpc: Boolean): FloatArray {
        val flute = surface("flute")
        val cello = surface("cello").periodic()
        val breath = fluteRemainder(flute)
        val carrier = if (lpc) renderSignalsOffline(
            flute.durationSeconds,
            SamplesSignal(breath) / LpcWhiten(order = 20, frameSize = 512, hop = 128),
            sampleRate = sampleRate,
        )[0] else breath
        // A fixed gain per layer avoids normalizing away the comparison with the periodic-only cut.
        val available = carrier.copyOf(cello.size)
        val gain = 0.25 * rms(cello) / rms(available).coerceAtLeast(0.0001)
        return FloatArray(cello.size) { i -> (cello[i] + gain * available[i]).toFloat() }
    }

    private fun fluteRemainder(flute: WaveformSurface): FloatArray {
        val attack = flute.attack()
        val residue = flute.residual()
        return FloatArray(attack.size) { attack[it] + residue[it] }
    }

    /**
     * An unprepared Field piano note, its elastic midpoint with a prepared note, then the
     * prepared note at [midi]. Set [plainMidi] to change the pitch of the unprepared source.
     * One string holds the loose bolt. The others preserve pitch evidence through the attack.
     * [midpointResidualGain] changes the level of the raw, untransposed remainder in the blend.
     * Set [useScorePitch] to guide the fit with the scheduled MIDI pitches for inharmonic strikes.
     */
    fun pianoPreparationComparison(
        midi: Int = 69,
        boltGrams: Double = 1.8,
        plainMidi: Int = midi,
        midpointResidualGain: Float = 1f,
        useScorePitch: Boolean = false,
    ): FloatArray {
        require(midi in 36..84 && plainMidi in 36..84 && boltGrams.isFinite() && boltGrams >= 0)
        val clean = pianoStrike(plainMidi, emptyList())
        val prepared = pianoStrike(midi, listOf(looseBolt(midi, boltGrams)))
        fun analyze(samples: FloatArray, key: Int): WaveformSurface {
            val pitch = patMidiToHz(key.toDouble())
            val settings = WaveformAnalysis(minHz = pitch * 0.55, maxHz = pitch * 1.4, attackSeconds = 0.13)
            return if (useScorePitch) {
                WaveformSurface.analyzeWithPitch(samples, sampleRate, settings) { time ->
                    pitch.takeIf { time in 0.035..1.68 }
                }
            } else {
                WaveformSurface.analyze(samples, sampleRate, settings)
            }
        }
        val surfaces = listOf(analyze(clean, plainMidi), analyze(prepared, midi))
        val fit = WaveformRegistration.fit(surfaces, WaveformRegistrationSettings(timeRadius = 0.10))
        val middle = BakedWaveformMorph.bake(fit, WaveformMix.pair(0.5)).render(sampleRate, residualGain = midpointResidualGain)
        return listeningSequence(listOf(clean, middle, prepared), PIANO_GAP_SECONDS, peak = 0.64f)
    }

    private fun pianoStrike(key: Int, preparations: List<PianoPreparation>): FloatArray =
        pianoRender(
            PIANO_TAKE_SECONDS,
            Piano(sampleRate = sampleRate, room = Param(0f), thump = Param(0.5f), preparations = preparations),
        ) {
            noteOn(key, 0.73, atFrame = (sampleRate * 0.035).toLong())
            noteOff(key, atFrame = (sampleRate * 1.56).toLong())
        }.mono

    private fun looseBolt(key: Int, grams: Double = 1.8): PianoPreparation = PianoPreparation(
        key..key, position = Param(0.30f), mass = Param(grams.toFloat()),
        rattle = Param(0.75f), gap = Param(0.12f), string = 1,
    )

    internal val preparedPiano by lazy {
        val key = 74 // D5, near the recorded cello section's 588 Hz median.
        val piano = levelMatch(pianoStrike(key, listOf(looseBolt(key))))
        val frequency = patMidiToHz(key.toDouble())
        val prepared = WaveformSurface.analyzeWithPitch(piano, sampleRate, analysis) { time ->
            frequency.takeIf { time in 0.035..1.68 }
        }
        piano to prepared
    }

    /** Recorded bowed cello, an elastic midpoint, and Field's prepared piano at about 588 Hz. */
    fun preparedCelloComparison(): FloatArray {
        val (piano, prepared) = preparedPiano
        val registration = WaveformRegistration.fit(
            listOf(surface("cello"), prepared), WaveformRegistrationSettings(timeRadius = 0.12),
        )
        val morph = BakedWaveformMorph.bake(registration, WaveformMix.pair(0.5))
        val samples = morph.render(sampleRate, residualGain = 0.5f)
        return listeningSequence(listOf(recorded("cello"), samples, piano), PIANO_GAP_SECONDS, peak = 0.60f)
    }

    private fun listeningSequence(takes: List<FloatArray>, gapSeconds: Double, peak: Float? = null): FloatArray {
        val gain = if (peak == null) 1f else peak / takes.maxOf { take -> take.maxOf { abs(it) } }.coerceAtLeast(1e-5f)
        val gap = (gapSeconds * sampleRate).toInt()
        val result = FloatArray(takes.sumOf { it.size } + gap * (takes.size - 1))
        var start = 0
        for (take in takes) {
            for (i in take.indices) result[start + i] = take[i] * gain
            taper(result, start, take.size, 0.014)
            start += take.size + gap
        }
        return result
    }

    /**
     * Two prepared periodic tables share a fundamental. At shape weight 2.5 the weighted
     * first harmonic cancels. The second and fourth harmonics survive the phase extrapolation.
     */
    fun extrapolationRow(shapeMix: Double, phaseStretch: Double): FloatArray {
        val size = 256
        val a = FloatArray(size) { i ->
            val p = 2 * PI * i / size
            (sin(p) + 0.14 * sin(2 * p) + 0.06 * sin(4 * p)).toFloat()
        }
        val correspondingB = FloatArray(size) { i ->
            val p = 2 * PI * i / size
            (0.6 * sin(p) + 0.38 * sin(2 * p) - 0.08 * sin(4 * p)).toFloat()
        }
        val warp = PhaseWarp(rotation = 0.035, coefficients = doubleArrayOf(0.0, 0.0, 0.45, -0.20))
        val map = warp.phaseMap(size)
        val b = FloatArray(size) { i -> periodicSample(correspondingB, map.inverse(i.toDouble() / size)).toFloat() }
        return elasticWaveform(a, b, warp, shapeMix, phaseMix = 0.65, phaseStretch = phaseStretch)
    }

    private fun extrapolationClip(extrapolated: Boolean): FloatArray {
        if (extrapolated) return renderExtrapolationSweep()
        val cycle = extrapolationRow(0.65, 1.0)
        val wave = bandlimit(cycle, FFT(cycle.size))[5]
        val gain = (0.18 / rms(wave)).toFloat()
        return renderSignalsOffline(1.7, WavetableOsc(wave, Param(165f)) * gain, sampleRate = sampleRate)[0]
    }

    private const val PIANO_TAKE_SECONDS = 2.1
    private const val PIANO_GAP_SECONDS = 0.2
    private const val PLAIN_F4 = 65
    private const val PREPARED_A4 = 69

    val clipNames: List<String> = listOf(
        "02-topology", "03-original", "03-periodic", "03-residual",
        "04-audio", "04-waveform", "04-fourier", "04-elastic", "04-waveform-elastic",
        "05-flute-cello", "05-cello-voice", "05-sung-phrase", "05-cello-song", "05-trumpet-clarinet", "05-piano-prepared", "05-piano-pitch-gap", "05-piano-score-pitch", "05-prepared-cello",
        "06-second", "06-linear-time", "06-dtw",
        "07-cello", "07-flute-residual", "07-transfer", "07-lpc",
        "08-four-way", "09-interior", "09-extrapolated",
        "music-hammer-and-bow", "music-sung-strings", "music-octave-switches",
        "music-marf-lanterns", "music-crosscurrent", "music-faultline",
        "music-remainder-orchard", "phase-field-fixed", "phase-field-composed",
        "row-straight", "row-vibrato", "row-auto", "row-landmarked-direct", "row-landmarked-elastic",
        "centre-flute-first", "centre-clarinet-first", "centre-shared",
    )

    /** All generated audio passes through the same offline renderer used by live Field signals. */
    fun clip(name: String): FloatArray {
        val samples = when (name) {
            "02-topology" -> topologyRows(9).flatMap { row ->
                val note = renderSignalsOffline(0.24, WavetableOsc(row, Param(150f)) * 0.30f, sampleRate = sampleRate)[0]
                taper(note, 0, note.size, 0.025)
                note.asIterable()
            }.toFloatArray()
            "03-original" -> longSource(0)
            "03-periodic" -> longSurfaces[0].periodic()
            "03-residual" -> {
                val original = longAudio[0]
                val periodic = longSurfaces[0].periodic()
                FloatArray(original.size) { (original[it] - periodic[it]) * 40f }
            }
            "04-audio", "04-waveform", "04-fourier", "04-elastic" -> stationary.getValue(name.substringAfter('-')).copyOf()
            "04-waveform-elastic" -> {
                val a = stationary.getValue("waveform")
                val b = stationary.getValue("elastic")
                val difference = FloatArray(a.size) { 16f * (b[it] - a[it]) }
                listeningSequence(listOf(a, b, a, b, difference), 0.10)
            }
            "05-flute-cello", "05-trumpet-clarinet" -> {
                val names = name.substringAfter('-').split('-')
                BakedWaveformMorph.bake(instrumentPair(names[0], names[1]), WaveformMix.pair(0.5)).render(sampleRate)
            }
            "05-cello-voice" -> BakedWaveformMorph.bake(
                instrumentPair("cello", "voice"), WaveformMix.pair(0.5), relativePitch = true,
            ).render(sampleRate, baseHz = 261.626, residualGain = 0.18f)
            "05-sung-phrase", "05-cello-song" -> WaveformMorphMusic.render(name)
            "05-piano-prepared" -> pianoPreparationComparison()
            "05-piano-pitch-gap" -> pianoPreparationComparison(midi = PREPARED_A4, plainMidi = PLAIN_F4)
            "05-piano-score-pitch" -> pianoPreparationComparison(midi = PREPARED_A4, plainMidi = PLAIN_F4, midpointResidualGain = 0.18f, useScorePitch = true)
            "05-prepared-cello" -> preparedCelloComparison()
            "06-second" -> longSource(1)
            "06-linear-time", "06-dtw" -> {
                val reg = longRegistration(if (name == "06-dtw") 0.27 else 0.0)
                BakedWaveformMorph.bake(reg, WaveformMix.pair(0.5)).render(sampleRate)
            }
            "07-cello" -> surface("cello").periodic()
            "07-flute-residual" -> levelMatch(fluteRemainder(surface("flute")))
            "07-transfer", "07-lpc" -> residualTransfer(name == "07-lpc")
            "08-four-way" -> fourWayPath()
            "09-interior", "09-extrapolated" -> extrapolationClip(name == "09-extrapolated")
            "music-hammer-and-bow", "music-sung-strings", "music-octave-switches" -> WaveformMorphMusic.render(name)
            "music-marf-lanterns", "music-crosscurrent", "music-faultline",
            "music-remainder-orchard", "phase-field-fixed", "phase-field-composed" -> WaveformMorphLongScores.render(name)
            "row-straight", "row-vibrato", "row-auto", "row-landmarked-direct", "row-landmarked-elastic",
            "centre-flute-first", "centre-clarinet-first", "centre-shared" -> WaveformFollowupStudies.render(name)
            else -> error("Unknown waveform study clip: $name")
        }
        return samples.also { taper(it, 0, it.size, 0.012) }
    }

    fun renderWav(name: String, outPath: String) {
        val samples = clip(name)
        check(samples.all { it.isFinite() } && rms(samples) > 0.00001) { "Study $name produced no audible samples" }
        WavFloatArrayWriter.writeMono16(outPath, samples, sampleRate)
    }

    private fun onsetError(registration: WaveformRegistration): Double {
        val onsets = noteLengths.map { lengths -> lengths.runningFold(0.0) { total, length -> total + length + noteGapSeconds } }
        val firstDuration = longAudio[0].size.toDouble() / sampleRate
        return (1 until noteLengths[0].size).map { i ->
            val position = onsets[0][i] / firstDuration * (registration.timeRows - 1)
            val row = position.toInt()
            val mapped = mix(registration.sourceTimes(row)[1], registration.sourceTimes(row + 1)[1], position - row)
            abs(mapped - onsets[1][i])
        }.average()
    }

    private fun testPianoPitchGap() {
        val expected = patMidiToHz((PLAIN_F4 + PREPARED_A4) * 0.5)
        for (name in listOf("05-piano-pitch-gap", "05-piano-score-pitch")) {
            val audio = clip(name)
            val measured = (0..2).map { take ->
                val start = (take * (PIANO_TAKE_SECONDS + PIANO_GAP_SECONDS) * sampleRate).toInt()
                val sustained = audio.copyOfRange(start + sampleRate / 5, start + (sampleRate * 1.25).toInt())
                val frames = patF0Frames(sustained, sampleRate, minHz = 290.0, maxHz = 500.0, hop = sampleRate / 100)
                val voiced = frames.filter { it.voiced }.map { it.hz }.sorted()
                voiced.getOrElse(voiced.size / 2) { Double.NaN } to voiced.size.toDouble() / frames.size
            }
            println("$name: expected midpoint %.1f Hz; %s".format(Locale.ROOT, expected,
                measured.joinToString(" / ") { (hz, fraction) -> "%.1f Hz in %.0f%% voiced windows".format(Locale.ROOT, hz, 100 * fraction) }))
            if (name == "05-piano-score-pitch") {
                val (hz, fraction) = measured[1]
                check(abs(hz - expected) < 6.0 && fraction > 0.5) { "Piano midpoint was $hz Hz in $fraction voiced windows, expected $expected" }
            }
        }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        if (args.isNotEmpty()) for (name in clipNames) renderWav(name, "${args[0]}/$name.wav")
        val r = syntheticRecovery()
        check(r.warpError < 0.25 * r.shiftError && r.mapError < 0.035)
        println("01 Synthetic recovery: rotation-only RMSE %.4f, elastic %.4f, map %.4f cycles".format(Locale.ROOT, r.shiftError, r.warpError, r.mapError))
        val topology = topologyRows().map(::crossings)
        check(topology.first() != topology.last())
        println("02 Zero crossings across the blend: ${topology.joinToString()}")
        val dry = longAudio[0]
        val split = longSurfaces[0]
        val error = rmse(dry, split.reconstruct())
        val periodicError = rmse(dry, split.periodic())
        check(error < 1e-6 && periodicError < rms(dry) * 0.7 && split.cycleCount > 500)
        println("03 Source reconstruction: ${split.cycleCount} cycles, full RMSE %.8f, periodic-only RMSE %.4f, input RMS %.4f".format(Locale.ROOT, error, periodicError, rms(dry)))
        for (name in instruments + "voice") {
            val source = surface(name)
            check(source.cycleCount > 25)
            println("Input $name: %.2f s, %.1f Hz median, %.0f%% voiced windows".format(Locale.ROOT, source.durationSeconds, source.referenceHz, 100 * source.voicedFraction))
        }
        testPianoPitchGap()
        val time = longRegistration()
        val aligned = onsetError(time)
        val linear = onsetError(longRegistration(0.0))
        println("06 Mean onset alignment error: linear %.3f s, DTW %.3f s".format(Locale.ROOT, linear, aligned))
        val inside = extrapolationRow(0.65, 1.0)
        val outside = extrapolationRow(2.5, 2.2)
        val spectrum = FloatArray(2 * inside.size)
        val fft = FFT(inside.size)
        fft.realToComplex(inside, spectrum)
        fft.forward(spectrum)
        val firstInside = kotlin.math.hypot(spectrum[2].toDouble(), spectrum[3].toDouble())
        fft.realToComplex(outside, spectrum)
        fft.forward(spectrum)
        val firstOutside = kotlin.math.hypot(spectrum[2].toDouble(), spectrum[3].toDouble())
        val secondOutside = kotlin.math.hypot(spectrum[4].toDouble(), spectrum[5].toDouble())
        check(firstOutside < firstInside * 0.01 && firstOutside < secondOutside * 0.01)
        for (name in clipNames) {
            val samples = clip(name)
            check(samples.all { it.isFinite() } && rms(samples) > 0.00001)
            println("$name: %.3f s, RMS %.4f, peak %.3f".format(Locale.ROOT, samples.size.toDouble() / sampleRate, rms(samples), samples.maxOf { abs(it) }))
        }
        println("All nine waveform studies rendered")
    }
}

private fun taper(samples: FloatArray, start: Int, length: Int, seconds: Double) {
    val span = (seconds * WaveformMorphStudies.sampleRate).toInt().coerceAtMost(length / 2)
    for (i in 0 until span) {
        val gain = i.toFloat() / span
        samples[start + i] *= gain
        samples[start + length - 1 - i] *= gain
    }
}

private fun crossings(wave: FloatArray): Int = wave.indices.count {
    (wave[it] >= 0) != (wave[(it + 1) % wave.size] >= 0)
}

private fun rms(data: FloatArray): Double = sqrt(data.sumOf { it.toDouble() * it } / data.size)
private fun rmse(reference: FloatArray, estimate: FloatArray): Double =
    sqrt(reference.indices.sumOf { (reference[it].toDouble() - estimate[it]).pow(2) } / reference.size)

private fun renderExtrapolationSweep(): FloatArray {
    // At weight 2.5 all surviving harmonics are even. Sweep phase stretch here before
    // bringing the fundamental back with opposite polarity, then return to the first table.
    val times = doubleArrayOf(0.0, 1.0, 2.6, 4.5, 5.05, 6.4, 8.0, 8.2)
    val shapeWeights = doubleArrayOf(0.65, 1.1, 2.5, 2.5, 2.75, 4.8, 0.65, 0.65)
    val phaseStretches = doubleArrayOf(1.0, 1.3, 1.4, 6.4, 3.8, 2.9, 1.0, 1.0)
    val framesPerSecond = 160.0
    val fft = FFT(256)
    var segment = 0
    val tables = Array((times.last() * framesPerSecond).toInt() + 1) { row ->
        val second = row / framesPerSecond
        while (segment < times.lastIndex - 1 && second > times[segment + 1]) segment++
        val t = (second - times[segment]) / (times[segment + 1] - times[segment])
        val progress = t * t * (3.0 - 2.0 * t)
        val shape = mix(shapeWeights[segment], shapeWeights[segment + 1], progress)
        val stretch = mix(phaseStretches[segment], phaseStretches[segment + 1], progress)
        val cycle = WaveformMorphStudies.extrapolationRow(shape, stretch)
        val wave = bandlimit(cycle, fft)[5]
        val gain = (0.18 / rms(wave)).toFloat()
        FloatArray(wave.size) { wave[it] * gain }
    }
    val voice = object : Signal() {
        private var tablePosition = 0.0
        private var phase = 0.0

        override fun generate(output: FloatArray, numFrames: Int, ctx: SynthContext) {
            val tableStep = framesPerSecond / ctx.sampleRate
            val phaseStep = 165.0 / ctx.sampleRate
            for (i in 0 until numFrames) {
                val row = tablePosition.toInt().coerceAtMost(tables.lastIndex - 1)
                val a = periodicSample(tables[row], phase)
                val b = periodicSample(tables[row + 1], phase)
                output[i] = mix(a, b, tablePosition - row).toFloat()
                tablePosition = (tablePosition + tableStep).coerceAtMost(tables.lastIndex.toDouble())
                phase += phaseStep
                phase -= floor(phase)
            }
        }
    }
    return renderSignalsOffline(times.last(), voice, sampleRate = WaveformMorphStudies.sampleRate)[0]
}
