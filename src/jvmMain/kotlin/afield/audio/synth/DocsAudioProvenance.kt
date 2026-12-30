package afield.audio.synth

import afield.audio.spatial.steamaudio.SteamAudioNatives
import java.io.File
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem

/*
FIELD_TEST
id: synth.docs.audio.provenance
runner: jvm-main
entrypoint: afield.audio.synth.DocsAudioProvenance
tags: [smoke, synth, audio, wav, docs, provenance, cpu]
timeoutSec: 900
expect:
  exitCode: 0
  stdoutContains:
    - "docs audio provenance audited"
*/

/**
 * An audit of every playable audio file the documentation publishes, by the family of code that
 * made it.
 *
 * [DocsAudioProvenance] re-renders the committed `.wav`s the fence sweep can reach through their producer and
 * correlates the two, so a figure the code no longer makes is found; [UNDERIVABLE] lists the ones it cannot reach. `DocsAudioProvenanceGuardTest` asserts the result.
 */

/**
 * Every playable audio artifact the documentation publishes, and what actually made it.
 *
 * `sound.md` was written from [DirtRender]'s KDoc, which says that "every audio figure in the
 * documentation" is [patVoice]. This file exists because that sentence had never been checked, and
 * checking it is the whole job: **it is not true.** A large share of the published corpus comes from
 * [DoughDspSoundDocs], which renders DSP primitives and never calls [patVoice] at all. See
 * [Origin] for the families the sweep actually found — four of them when this object was written,
 * and the count is not repeated in this sentence, because the first version of it said
 * "three" while [Origin] already declared four. `DocsAudioProvenanceGuardTest` pins the numbers; a
 * KDoc paragraph is the wrong place to keep one.
 *
 * There is also a live failure mode here, not a hypothetical one: `56b124131` had to repair two
 * published figures that the code had stopped producing. So the measurement that matters most is
 * not "which voice" but **"does the committed asset still match what its producer makes today"** —
 * [Finding.reproducibility] — and that check applies to every asset regardless of family.
 *
 * Two independent measurements per asset:
 *
 *  * [Finding.reproducibility] — the committed `.wav` decoded off disk, correlated against a fresh
 *    render through its declared producer. ~1 means the asset is what the code makes now. This is
 *    the `56b124131` property, and it is the one a docs build can silently break.
 *  * [Finding.standInSimilarity] — against a [patVoice] render of the same pattern, where the
 *    producer is pattern-shaped. `NaN` where the concept does not apply, which is correct rather
 *    than convenient: a plate reverb has no pattern to render a stand-in of.
 *
 * Anything the sweep finds that cannot be re-derived has to be named in [UNDERIVABLE] with a
 * reason. The guard asserts that list too, so it cannot grow unnoticed.
 */
object DocsAudioProvenance {

    /** Where the pages live, relative to the repository root. */
    val DOCS_DIR: File get() = File("public/docs")

    /**
     * How a published clip was made — by *family of producer*, not by guess.
     *
     * The distinction that matters for the docs is the first one against the other two: `bd` as a
     * 62 Hz sine is a stand-in for a drum, whereas a plate reverb ringing down is not a stand-in
     * for anything. Calling both "synthesised" flattens the only difference a reader cares about.
     */
    enum class Origin(val description: String) {
        /** [patVoice]: one oscillator, one lowpass, one envelope, standing in for a drum kit. */
        STAND_IN_SYNTH("the stand-in synth voice (patVoice) — a sine and filtered noise"),

        /** Real Tidal Dirt-Samples one-shots, mixed offline. */
        DIRT_SAMPLES("real Dirt-Samples one-shots"),

        /** Real samples where the library had the token, [patVoice] per event where it did not. */
        MIXED_SAMPLES_AND_STAND_IN("real Dirt-Samples plus the stand-in synth per unmatched event"),

        /** [DoughDspSoundDocs]: DSP primitives driven by real signals. Not a stand-in for a kit. */
        DOUGH_DSP("a DoughDSP primitive run on a real signal — not a drum stand-in at all"),

        /**
         * The dough *wasm* engine, driven by a pattern's events. Distinct from [DOUGH_DSP].
         *
         * A separate family rather than a reuse of [DOUGH_DSP], because the two share a name and
         * nothing else: [DoughDspSoundDocs] renders Field's own Kotlin ports of dough's primitives,
         * and this is the Strudel/superdough engine itself running inside GraalWasm.
         *
         * Its clips are **half a path**: [PatSpatialSoundDocs] publishes the mono source
         * [PatSpatialRoom] hands Steam Audio. The binaural output is [STEAM_AUDIO_HRTF].
         */
        DOUGH_WASM("the dough wasm engine driven by a pattern's events — a mono source, pre-HRTF"),

        /**
         * The dough wasm engine placed by Steam Audio's HRTF: [patSpatial]'s binaural output.
         *
         * The one family that needs a binary this repository does not carry (`libphonon`, from
         * `./gradlew fetchSteamAudioNatives`). [audit] re-renders it when [SteamAudioNatives] can
         * load and otherwise reports it [Finding.skipped] with the reason, as the Steam Audio tests
         * do; it never counts as reproduced without a render.
         */
        STEAM_AUDIO_HRTF("the dough wasm engine through Steam Audio's HRTF — binaural, head-tracked"),

        /**
         * A pinned Dirt-Samples one-shot through Steam Audio's direct path — distance, occlusion and
         * frequency-dependent transmission against scene geometry — then its HRTF, with a still
         * listener. No pattern and no dough. `SteamAudioScreenStudy`, steam_audio_scene.md. Like
         * [STEAM_AUDIO_HRTF] it needs libphonon, and is skipped, not passed, where that does not load.
         */
        STEAM_AUDIO_DIRECT("a Dirt-Samples one-shot through Steam Audio's occlusion, transmission and HRTF — binaural, still listener"),

        /** A Faust program compiled at runtime and rendered offline. See [SoundPathMap]. */
        FAUST("a Faust program compiled at runtime and rendered with no audio device"),

        /** The FM-1 synth's open-firmware simulator, a wasm module, rendered offline. See [FM1SoundDocs]. */
        FM1_SIM("the FM-1 synth's open-firmware simulator, run as WebAssembly with no audio device"),

        /**
         * A live recording of a real Sonic Pi, made by `SonicPiSoundDocs`.
         *
         * Not sample-reproducible: Sonic Pi schedules against its own clock and the capture starts
         * when the recorder does, so two takes of the same loop correlate weakly even when nothing
         * changed. [audit] reports it [Finding.skipped] with that reason and never as reproduced.
         */
        SONIC_PI("a live recording of a real Sonic Pi — not sample-reproducible"),

        /**
         * Vibration modes struck and summed: a drawn drum's (`EigendrumDocs`), a tiling's spring
         * network's (`PenroseSpectraDocs`), or a piano's stiff strings (`PianoDocs`, [Piano]: each
         * string mode a pair of decaying phasors, then a synthesised soundboard and room);
         * deterministic.
         */
        MODAL_SYNTHESIS("vibration modes, struck or bowed — a drum's, a spring network's, a piano's or a violin's — summed as damped sinusoids"),

        /**
         * Hann-windowed grains of a fixed three-harmonic sine, summed directly ([renderGrains] with
         * no source). No samples and no synth voice; deterministic. A grain set played from a
         * recording is classified by its source instead.
         */
        ADDITIVE_GRAINS("windowed three-harmonic sine grains summed directly — no samples, no synth voice"),

        /**
         * Speech from the tiny-voca ONNX model through [speak] ([SpeechSoundDocs]): a learned
         * source-filter vocoder, fetched into the ONNX model cache rather than committed. The
         * `drums` clip mixes that voice with its own word pattern on pinned Dirt-Samples one-shots,
         * and `sung` puts its envelope on an [Impulse] through [LpcVocoder]; the voice is the source
         * of both, so they are classified by it.
         */
        NEURAL_SPEECH("speech from the tiny-voca ONNX model, through speak(...)"),

        /** A public-domain reading, as recorded or with an instrument following it ([HearSoundDocs]). */
        RECORDED_VOICE("a public-domain recording of a reader, alone or with an instrument following it"),

        /** Pitch-synchronous waveform studies, using test cycles, recordings and Field’s instrument models. */
        WAVEFORM_MORPH("pitch-synchronous studies rendered from test cycles, recordings and Field instrument models"),

        /** Present in the tree, no producing code found. Must be in [UNDERIVABLE]. */
        UNDERIVABLE("no producing code found in the repository"),
    }

    /**
     * The renderer object named by a page's `audio-renderer=` attribute, and what it produces.
     *
     * [SoundRenderPathDocs] is absent: its figures each declare their own
     * [SoundRenderPathDocs.Voice], because it is the one producer that can emit more than one
     * family. It is resolved per figure in [originOf].
     */
    val ORIGIN_BY_RENDERER: Map<String, Origin> = mapOf(
        "afield.audio.synth.PatSoundDocs" to Origin.STAND_IN_SYNTH,
        // The mini-notation cards: strict patRenderStereoDirt from the pinned subset since 2026-10-09.
        "afield.audio.synth.PatMiniNotation" to Origin.DIRT_SAMPLES,
        // CaSoundDocs plays its CA rows through patRenderStereoDirt, strictly from the pinned subset.
        "afield.audio.synth.CaSoundDocs" to Origin.DIRT_SAMPLES,
        // PatSynthDocs drives patVoice through a PatSynthBank rendered block by block.
        "afield.audio.synth.PatSynthDocs" to Origin.STAND_IN_SYNTH,
        // patRenderStereo again, on a step mask that came out of an interaction-net reduction
        // rather than out of a cellular automaton: the same family as CaSoundDocs with a different
        // thing upstream of it. See chain_lambda_sound.md.
        "afield.audio.synth.LambdaSoundDocs" to Origin.STAND_IN_SYNTH,
        // patRenderStereo once more, on notes read out of the document's drawing by
        // notation.space and the loop chain_drawn_score.md shows (patTimed makes the pattern).
        "afield.audio.synth.DrawnScoreDocs" to Origin.STAND_IN_SYNTH,
        // patRenderStereo on notes whose pitch is the size of a point cloud morphing between two
        // strokes read from the drawing, paired by matchPoints. See chain_drawn_morph.md.
        "afield.audio.synth.DrawnMorphDocs" to Origin.STAND_IN_SYNTH,
        // patRenderStereo on the notes of playheads run along three strokes read from the drawing,
        // meeting at crossings (StrokePlayheads). See chain_drawn_score.md#playheads-along-strokes.
        "afield.audio.synth.StrokePlayheadsDocs" to Origin.STAND_IN_SYNTH,
        "afield.audio.synth.DoughDspSoundDocs" to Origin.DOUGH_DSP,
        // speak(...) on tiny-voca; see Origin.NEURAL_SPEECH. spectral_examples.md's speech section.
        "afield.audio.synth.SpeechSoundDocs" to Origin.NEURAL_SPEECH,
        // A LibriVox reading and a piano on its words' pitches. See spectral_examples.md.
        "afield.audio.synth.HearSoundDocs" to Origin.RECORDED_VOICE,
        // A SineOsc whose amplitude or frequency is a Functions.Fn, through FnSignal: the same
        // Kotlin signal graph DoughDspSoundDocs renders. See chain_fn_sound_roundtrip.md.
        "afield.audio.synth.FnSoundDocs" to Origin.DOUGH_DSP,
        // Pitch trackers and DSP primitives from the same Kotlin signal graph, run on a saw bassline,
        // pinned Dirt-Samples one-shots and a committed public-domain film clip. See
        // subharmonic_sound.md.
        "afield.audio.synth.SubharmonicSoundDocs" to Origin.DOUGH_DSP,
        // Five sounding figures of the Sound explainer, their signal graphs rebuilt from the figure boxes and
        // played with a fixed performance. See explainer_sound.md.
        "afield.audio.synth.ExplainerSoundDocs" to Origin.DOUGH_DSP,
        // Four signal graphs, each an evieve-family filter (Korg35, TptOnePole allpasses, TiltEQ,
        // Resonator) with a parameter driven by an oscillator through Param.mod. See spectral_examples.md.
        "afield.audio.synth.TptFilterDocs" to Origin.DOUGH_DSP,
        // A synthesized formant voice and its LPC envelope driving pulses, noise and saws. See spectral_examples.md.
        "afield.audio.synth.LpcDocs" to Origin.DOUGH_DSP,
        // The 101-phase SineLoom, with a smooth spacing morph and an ordinary Signal gate.
        "afield.audio.synth.SineLoomDocs" to Origin.DOUGH_DSP,
        "afield.examples.audio.WaveformMorphStudies" to Origin.WAVEFORM_MORPH,
        // Both of its figures are one Faust program rendered offline, so the family is the same at
        // eight voices and at one — the difference between them is voice allocation, not origin.
        "afield.audio.synth.FaustPolySoundDocs" to Origin.FAUST,
        // One Faust program each, rendered offline through FaustDsp/FaustNode; the dry clip is the
        // reverb's input on its own, Field's SawOsc pair, so it is Faust's page but not Faust's sound.
        "afield.audio.synth.FaustSoundDocs" to Origin.FAUST,
        "afield.audio.synth.FM1SoundDocs" to Origin.FM1_SIM,
        "afield.audio.synth.PatSpatialSoundDocs" to Origin.DOUGH_WASM,
        "afield.audio.synth.PatSpatialHeadTrackedDocs" to Origin.STEAM_AUDIO_HRTF,
        // The page's two placed patterns through patSpatial and Steam Audio, with a still listener.
        "afield.audio.synth.PatSpatialPlacementDocs" to Origin.STEAM_AUDIO_HRTF,
        // steam_audio_scene.md's clear and screened takes of one hi-hat through a wooden screen.
        "afield.examples.steamaudio.SteamAudioScreenStudy" to Origin.STEAM_AUDIO_DIRECT,
        // Boolean-network note streams played through the pinned Dirt-Samples subset, strictly:
        // no token falls back, so the family is the pure one. See boolean_network_music_examples.md.
        "afield.audio.synth.BooleanNetworkSoundDocs" to Origin.DIRT_SAMPLES,
        // A Petri net's emits() played through the pinned Dirt-Samples subset, strictly. See
        // chain_petri_sparks.md.
        "afield.audio.synth.PetriSparksDocs" to Origin.DIRT_SAMPLES,
        // A page net from petri_nets.md, its emits() played through the pinned Dirt-Samples
        // subset with strict = true: no synth voice, no fallback. See petri_nets.md.
        "afield.audio.synth.PetriSoundDocs" to Origin.DIRT_SAMPLES,
        // ORCA's own operators run in OrcaHeadless, each note voiced by a PatSynthBank of patVoice
        // voices — no samples anywhere on the path. See orca.md.
        "afield.audio.synth.OrcaSoundDocs" to Origin.STAND_IN_SYNTH,
        // Datalog event(...) rules (DlRhythm) as a Pat pattern through patRenderStereo/patVoice.
        // See datalog.md#rules-that-decide-when-notes-play.
        "afield.data.query.datalog.DatalogRhythmSoundDocs" to Origin.STAND_IN_SYNTH,
        // The same rules on Dirt folder names, through patRenderStereoDirt with strict = true.
        "afield.data.query.datalog.DatalogRhythmDirtDocs" to Origin.DIRT_SAMPLES,
        // forth_examples.md's step grids: every ForthField note is a PatSynthNote on a PatSynthBank of
        // patVoice voices. The Dirt scene is the same grid as a pattern through patRenderStereoDirt, strict.
        "afield.lang.forth.ForthStepsDocs" to Origin.STAND_IN_SYNTH,
        "afield.lang.forth.ForthStepsDirtDocs" to Origin.DIRT_SAMPLES,
        "afield.examples.sonicpi.SonicPiSoundDocs" to Origin.SONIC_PI,
        // A hand's track from a recorded body, read as notes and played by patRenderStereo on a
        // triangle patVoice. See chain_tracked_body.md.
        "afield.audio.synth.TrackedBodyDocs" to Origin.STAND_IN_SYNTH,
        // An evolved creature's touch-downs as a stacked pattern of pinned Dirt samples, through
        // patRenderStereoDirt with strict = true. See chain_creature_footfalls.md.
        "afield.audio.synth.CreatureFootfallSoundDocs" to Origin.DIRT_SAMPLES,
        // A five-part pat song as written, and the same mix transcribed by patTranscribeSong and played
        // back, both through patRenderStereo/patVoice. See audio_render_analysis.md#from-a-mix-back-to-pat.
        "afield.audio.synth.PatSongTranscriptionDocs" to Origin.STAND_IN_SYNTH,
        // Field's physically modelled piano (Piano), rendered offline: hammer, string modes,
        // soundboard, room. See sound.md#a-piano.
        "afield.audio.synth.PianoDocs" to Origin.MODAL_SYNTHESIS,
        // One strike of a meshed drum, rendered by DrumModes.render. See eigendrum.md.
        "afield.audio.modal.EigendrumDocs" to Origin.MODAL_SYNTHESIS,
        // A Penrose tiling's vertex graph as a spring network, struck at one vertex and rendered by
        // GraphModes.render, the same damped-sinusoid sum. See debruijn_tilings.md#striking-the-tiling.
        "afield.audio.modal.PenroseSpectraDocs" to Origin.MODAL_SYNTHESIS,
        // A bowed string into the modes of a violin body, rendered offline by BowedStrings. See bowed_strings.md.
        "afield.audio.synth.BowedDocs" to Origin.MODAL_SYNTHESIS,
        // A Dirt-Samples loop with its bytes shuffled, repeated and painted over. See files_as_pictures.md.
        "afield.media.image.ByteGlitchSoundDocs" to Origin.DIRT_SAMPLES,
    )

    /** The renderer a fence gets when it does not name one, matching `docs_hooks.py`. */
    const val DEFAULT_RENDERER = "afield.audio.synth.DoughDspSoundDocs"

    /**
     * Audio the site ships that the fence sweep cannot reach, and therefore cannot re-derive.
     *
     * An entry here is a **finding**, not an exemption granted for convenience — it is the shape
     * of the problem `56b124131` had to fix by hand, one step worse, because there is no producer
     * to compare against at all. The guard asserts this map exactly, so it cannot grow in silence.
     *
     * Found by sweeping every tracked file under `public/docs` for an audio stream, not just for
     * `audio=` fences: 98 `.mp4`/`.mov` files were probed and exactly one carries audio.
     */
    val UNDERIVABLE: Map<String, String> = mapOf(
        "assets/banner.mp4" to
            "the homepage banner loop (referenced from public/field4/assets/homepage-video.js, " +
            "not from any page fence). It carries a 49.5s AAC track, but the player sets both " +
            "the muted property and the muted attribute and exposes no controls, so the track " +
            "is inaudible by construction — published bytes rather than published sound. There " +
            "is no renderer for it: re-deriving it would mean re-performing a screen recording",
    )

    /** One `audio="…"` fence found on a page. */
    class PublishedAudio(
        /** Page path relative to [DOCS_DIR], e.g. `pattern_language.md`. */
        val page: String,
        /** Asset path as the fence wrote it, relative to the page. */
        val assetRef: String,
        val spec: String,
        val renderer: String,
        /**
         * The fence's `capture-profile`, when the clip was made on one platform's host
         * (`linux-nvidia`, `macos-*`). Some producers are deterministic on one platform and not
         * across platforms, so [audit] compares such a clip only where its profile's platform runs.
         */
        val captureProfile: String? = null,
        /**
         * True for a `video="…" video-audio-spec="…"` fence: [assetRef] is the mp4, and its audio
         * track is [spec] rendered by [renderer], muxed in by the docs runner after the recording.
         * The audit decodes that track out of the mp4 and correlates it with a fresh render.
         */
        val soundtrack: Boolean = false,
        /** The docs root [assetRef] is relative to; [DOCS_DIR] except for a test's scratch tree. */
        val docsRoot: File = DOCS_DIR,
    ) {
        /** The asset on disk. */
        val file: File get() = File(docsRoot, assetRef)

        /** A stable identifier for reports and for the guard's expected set. */
        val id: String get() = assetRef
    }

    /**
     * Every `audio="…"` fence on every page under [DOCS_DIR], including `reference/`.
     *
     * Mirrors `parse_runner_options` in `public/docs_hooks.py` closely enough to find the same
     * fences: the attribute block of a `*runner {…}` header, with `audio-spec` under any of the
     * spellings that file accepts.
     */
    fun scan(docsDir: File = DOCS_DIR): List<PublishedAudio> {
        val header = Regex("""```+[a-z_]*runner \{([^}\n]*)\}""")
        return docsDir.walkTopDown()
            .filter { it.isFile && it.extension == "md" }
            .sortedBy { it.path }
            .flatMap { page ->
                val relative = page.relativeTo(docsDir).path
                header.findAll(page.readText()).mapNotNull { match ->
                    val attrs = match.groupValues[1]
                    fun attr(vararg names: String): String? = names.firstNotNullOfOrNull {
                        Regex("""\b$it="([^"]*)"""").find(attrs)?.groupValues?.get(1)
                    }
                    val renderer = attr("audio-renderer", "audio_renderer", "audioRenderer") ?: DEFAULT_RENDERER
                    val soundtrackSpec = attr("video-audio-spec", "video_audio_spec", "videoAudioSpec")
                    val video = attr("video")
                    if (soundtrackSpec != null && video != null) {
                        return@mapNotNull PublishedAudio(
                            page = relative,
                            assetRef = normalise(relative, video),
                            spec = soundtrackSpec,
                            renderer = renderer,
                            captureProfile = attr("capture-profile", "capture_profile"),
                            soundtrack = true,
                            docsRoot = docsDir,
                        )
                    }
                    val audio = attr("audio") ?: return@mapNotNull null
                    PublishedAudio(
                        page = relative,
                        assetRef = normalise(relative, audio),
                        spec = attr("audio-spec", "audio_spec", "audioSpec", "sound", "scene").orEmpty(),
                        renderer = attr("audio-renderer", "audio_renderer", "audioRenderer") ?: DEFAULT_RENDERER,
                        captureProfile = attr("capture-profile", "capture_profile"),
                        docsRoot = docsDir,
                    )
                }
            }
            .toList()
    }

    /** Resolves an asset reference written relative to its page into a docs-root-relative path. */
    private fun normalise(page: String, ref: String): String {
        val dir = File(page).parent ?: return ref
        return File(dir, ref).path.replace("\\", "/")
    }

    /** The family a fence's audio should belong to, or null when nothing declares one. */
    fun originOf(published: PublishedAudio): Origin? = when (published.renderer) {
        "afield.audio.synth.SoundRenderPathDocs" ->
            when (SoundRenderPathDocs.figure(published.spec).voice) {
                SoundRenderPathDocs.Voice.STAND_IN -> Origin.STAND_IN_SYNTH
                SoundRenderPathDocs.Voice.DIRT_SAMPLES -> Origin.DIRT_SAMPLES
                SoundRenderPathDocs.Voice.MIXED -> Origin.MIXED_SAMPLES_AND_STAND_IN
            }

        // Also per figure, and for the same reason: the whole point of that page's comparison is
        // that one buffer is rendered through several *different* paths, so the renderer object
        // cannot name a single family. It reads the family off the figure's declared SoundPath.
        //
        // Two of the three are honestly *chains* — real Dirt one-shots, then a filter from another
        // path — and are classified by the processing rather than by the source, because the
        // processing is what the figure is about. The `standInSimilarity` column below says how
        // much of the dry input survived, which is the number that keeps that classification
        // honest. (The input was the stand-in synth until 2026-10-01.)
        "afield.audio.synth.SoundPathMap" ->
            when (SoundPathMap.comparison(published.spec).pathId) {
                "dirt-samples" -> Origin.DIRT_SAMPLES
                "signal-graph" -> Origin.DOUGH_DSP
                "faust" -> Origin.FAUST
                else -> null
            }

        // Per clip as well: three scenes sum synthetic grains, and `matched` granulates the first
        // pinned Dirt-Samples `arpy` one-shot, so the clip's source is a real sample.
        "afield.simulation.agents.GrainSetSoundDocs" ->
            if (published.spec == "matched") Origin.DIRT_SAMPLES else Origin.ADDITIVE_GRAINS

        // Five scenes are patterns through patRenderStereo on a patVoice; `held-pitch` is a SineOsc
        // under an ADSR whose pitch is a distribution parameter, rendered by renderSignalsOffline —
        // Field's Kotlin signal graph, the family FnSoundDocs is in.
        "afield.math.distribution.DistributionSoundDocs" ->
            if (published.spec == "held-pitch") Origin.DOUGH_DSP else Origin.STAND_IN_SYNTH

        else -> ORIGIN_BY_RENDERER[published.renderer]
    }

    // ── measurement ────────────────────────────────────────────────────────────────────────

    /** What the audit measured for one published asset. */
    class Finding(
        val published: PublishedAudio,
        val origin: Origin?,
        /** Correlation between the committed asset and a fresh render through its producer. */
        val reproducibility: Double,
        /** Correlation against a [patVoice] render of the same pattern, or `NaN` when N/A. */
        val standInSimilarity: Double,
        val frames: Int,
        val channels: Int,
        /**
         * The committed file's own sample rate, read out of its header.
         *
         * Not a constant, and it used to be one: the duration column divided by [PatSoundDocs.SR]
         * for every asset, so the eight 48kHz clips in the corpus — every `DoughDspSoundDocs` scene
         * and both `FaustPolySoundDocs` figures — were reported 8.8% longer than they are. An audit
         * printing a number it did not measure is the thing this file exists to stop.
         */
        val sampleRate: Int,
        val peak: Double,
        val rms: Double,
        /** Non-null when the asset could not be re-rendered at all, with the reason. */
        val failure: String? = null,
        /** Non-null when the producer needs a native this machine lacks, with the reason. */
        val skipped: String? = null,
    ) {
        val reproduces: Boolean get() = reproducibility >= REPRODUCIBILITY_FLOOR

        fun line(): String = buildString {
            append("%-46s".format(published.id))
            append(" %-26s".format(origin?.name ?: "UNKNOWN"))
            append(" R=%s".format(if (reproducibility.isNaN()) "  n/a " else "%.4f".format(reproducibility)))
            append(" S=%s".format(if (standInSimilarity.isNaN()) "  n/a " else "%.4f".format(standInSimilarity)))
            append(
                " %dch %.2fs@%dHz peak=%.3f rms=%.4f".format(
                    channels, frames / sampleRate.toDouble(), sampleRate, peak, rms
                )
            )
            if (failure != null) append("  !! $failure")
            if (skipped != null) append("  SKIPPED: $skipped")
        }
    }

    /**
     * The `os.name` prefix a docs capture profile runs on, mirroring `CAPTURE_PROFILE_PLATFORMS` in
     * `public/docs_hooks.py` (`linux-*` is Linux, `macos-*` is macOS); null for a profile with no
     * platform of its own.
     */
    fun profilePlatform(profile: String): String? = when {
        profile.startsWith("linux") -> "linux"
        profile.startsWith("macos") -> "mac"
        else -> null
    }

    /**
     * Re-renders [published] through its declared producer and measures it against the committed
     * asset.
     *
     * The producer is called reflectively via its `renderWav(String, String)` — the same contract
     * `docs_hooks.py` invokes over the backdoor — so this audit exercises the real production path
     * rather than a re-implementation of it.
     */
    fun audit(published: PublishedAudio, scratch: File): Finding {
        val origin = originOf(published)
        val committedFile = published.file
        if (!committedFile.isFile) {
            return Finding(
                published, origin, Double.NaN, Double.NaN, 0, 0, PatSoundDocs.SR, 0.0, 0.0,
                "asset missing on disk",
            )
        }
        // A soundtrack is judged on the track the mp4 actually carries, decoded back to PCM.
        val committedWav = if (published.soundtrack) {
            runCatching { decodeSoundtrack(committedFile, scratch) }.getOrElse {
                return Finding(
                    published, origin, Double.NaN, Double.NaN, 0, 0, PatSoundDocs.SR, 0.0, 0.0,
                    "could not decode the mp4's audio track: ${it.message?.take(160)}",
                )
            }
        } else committedFile
        val committed = readWav(committedWav)
        val peak = PatSoundDocs.peak(committed.mono)
        val rms = PatSoundDocs.rms(committed.mono)
        val channels = channelsOf(committedWav)

        if (origin == Origin.SONIC_PI) {
            return Finding(
                published, origin, Double.NaN, Double.NaN, committed.frames, channels,
                sampleRateOf(committedWav), peak, rms,
                skipped = "a live Sonic Pi recording; a fresh take is not expected to match sample for sample",
            )
        }

        val profilePlatform = published.captureProfile?.let { profilePlatform(it) }
        if (profilePlatform != null && !System.getProperty("os.name").lowercase().startsWith(profilePlatform)) {
            return Finding(
                published, origin, Double.NaN, Double.NaN, committed.frames, channels,
                sampleRateOf(committedWav), peak, rms,
                skipped = "captured under capture-profile=\"${published.captureProfile}\" on $profilePlatform; " +
                    "compared only there (Steam Audio's HRTF renders R=1.0 on one platform, 0.35-0.94 across them)",
            )
        }

        if ((origin == Origin.STEAM_AUDIO_HRTF || origin == Origin.STEAM_AUDIO_DIRECT) && !SteamAudioNatives.isAvailable) {
            return Finding(
                published, origin, Double.NaN, Double.NaN, committed.frames, channels,
                sampleRateOf(committedWav), peak, rms, skipped = SteamAudioNatives.describe(),
            )
        }

        val fresh = runCatching { renderThrough(published, scratch) }
        if (fresh.isFailure) {
            return Finding(
                published, origin, Double.NaN, Double.NaN, committed.frames, channels,
                sampleRateOf(committedWav), peak, rms,
                "could not re-render: ${fresh.exceptionOrNull()?.message?.take(160)}",
            )
        }

        val reproducibility = SoundRenderPathDocs.waveformSimilarity(committed, fresh.getOrThrow())
        val standIn = runCatching {
            when (published.renderer) {
                "afield.audio.synth.SoundRenderPathDocs" ->
                    SoundRenderPathDocs.waveformSimilarity(
                        committed, SoundRenderPathDocs.standInReference(published.spec),
                    )

                // The comparison figures share one dry render by construction — it is the *input*
                // to all three — so this column reads as "how much of the dry beat is left".
                "afield.audio.synth.SoundPathMap" ->
                    SoundRenderPathDocs.waveformSimilarity(committed, SoundPathMap.dryBeat())

                else -> Double.NaN
            }
        }.getOrDefault(Double.NaN)

        return Finding(
            published, origin, reproducibility, standIn, committed.frames, channels,
            sampleRateOf(committedWav), peak, rms,
        )
    }

    /** Suffixes the video sweep probes for an audio stream. */
    val VIDEO_EXTENSIONS = setOf("mp4", "mov")

    private val FFPROBE: String by lazy {
        File(afield.tools.docs.FFMPEG).resolveSibling("ffprobe").takeIf { it.canExecute() }?.path ?: "ffprobe"
    }

    /** True when ffprobe finds at least one audio stream in [file]. */
    fun hasAudioStream(file: File): Boolean {
        val process = ProcessBuilder(
            FFPROBE, "-v", "error", "-select_streams", "a", "-show_entries", "stream=index",
            "-of", "csv=p=0", file.path,
        ).redirectErrorStream(true).start()
        val out = process.inputStream.bufferedReader().readText()
        check(process.waitFor() == 0) { "ffprobe failed on $file: ${out.take(200)}" }
        return out.isNotBlank()
    }

    /**
     * Every video under [docsDir] that carries an audio stream, as docs-root-relative paths.
     *
     * This is the sweep the [UNDERIVABLE] KDoc describes, done on every run instead of once: a video
     * with sound must be either a declared soundtrack fence (and then [audit] re-derives it) or a
     * named [UNDERIVABLE] entry. Anything else is audio somebody muxed in by hand.
     */
    fun videosWithAudio(docsDir: File = DOCS_DIR): List<String> =
        docsDir.walkTopDown()
            .filter { it.isFile && it.extension.lowercase() in VIDEO_EXTENSIONS }
            .filter { hasAudioStream(it) }
            .map { it.relativeTo(docsDir).path.replace("\\", "/") }
            .sorted()
            .toList()

    /** Videos with sound that neither a soundtrack fence nor [UNDERIVABLE] accounts for. */
    fun undeclaredSoundtracks(docsDir: File = DOCS_DIR): List<String> {
        val declared = scan(docsDir).filter { it.soundtrack }.map { it.assetRef }.toSet() + UNDERIVABLE.keys
        return videosWithAudio(docsDir).filter { it !in declared }
    }

    /** Decodes [video]'s first audio stream to a 16-bit PCM WAV in [scratch]. */
    fun decodeSoundtrack(video: File, scratch: File): File {
        val out = File(scratch, "soundtrack-${video.nameWithoutExtension}-${System.nanoTime()}.wav")
        out.parentFile?.mkdirs()
        val process = ProcessBuilder(
            afield.tools.docs.FFMPEG, "-nostdin", "-v", "error", "-y", "-i", video.path,
            "-map", "0:a:0", "-c:a", "pcm_s16le", out.path,
        ).redirectErrorStream(true).start()
        val log = process.inputStream.bufferedReader().readText()
        check(process.waitFor() == 0 && out.isFile) { "ffmpeg could not decode $video: ${log.take(200)}" }
        return out
    }

    /** Calls `<renderer>.renderWav(spec, tmp)` reflectively and reads the result back. */
    private fun renderThrough(published: PublishedAudio, scratch: File): PatSoundDocs.Stereo {
        val instance = Class.forName(published.renderer).getDeclaredField("INSTANCE").get(null)
        val method = instance.javaClass.getMethod("renderWav", String::class.java, String::class.java)
        val out = File(scratch, "audit-${published.id.replace('/', '-')}")
        out.parentFile?.mkdirs()
        method.invoke(instance, published.spec, out.absolutePath)
        check(out.isFile) { "${published.renderer}.renderWav wrote no file" }
        return readWav(out)
    }

    /** The committed file's sample rate, out of its own header. The corpus is not all one rate. */
    fun sampleRateOf(file: File): Int =
        AudioSystem.getAudioFileFormat(file).format.sampleRate.toInt()

    /** Declared channel count of a WAV, before it is folded for measurement. */
    fun channelsOf(file: File): Int = AudioSystem.getAudioInputStream(file).use { it.format.channels }

    /**
     * Reads a 16-bit PCM WAV into the renderer's own shape.
     *
     * Mono is duplicated into both channels rather than rejected: [DoughDspSoundDocs] writes mono
     * and [PatSoundDocs] writes stereo, and the audit has to compare like with like across both.
     */
    fun readWav(file: File): PatSoundDocs.Stereo {
        AudioSystem.getAudioInputStream(file).use { stream ->
            val format = stream.format
            require(format.encoding == AudioFormat.Encoding.PCM_SIGNED) { "$file: not PCM_SIGNED" }
            require(format.sampleSizeInBits == 16) { "$file: ${format.sampleSizeInBits}-bit, expected 16" }
            val channels = format.channels
            require(channels in 1..2) { "$file: $channels channels" }

            val bytes = stream.readAllBytes()
            val frames = bytes.size / (2 * channels)
            val left = FloatArray(frames)
            val right = FloatArray(frames)
            val big = format.isBigEndian
            for (i in 0 until frames) {
                val base = i * 2 * channels
                left[i] = pcm16(bytes, base, big)
                right[i] = if (channels == 2) pcm16(bytes, base + 2, big) else left[i]
            }
            return PatSoundDocs.Stereo(left, right)
        }
    }

    private fun pcm16(bytes: ByteArray, at: Int, bigEndian: Boolean): Float {
        val lo = bytes[if (bigEndian) at + 1 else at].toInt() and 0xFF
        val hi = bytes[if (bigEndian) at else at + 1].toInt()
        return (((hi shl 8) or lo).toShort()).toFloat() / 32768f
    }

    // ── FIELD_TEST entry point ─────────────────────────────────────────────────────────────

    /** Audits the whole corpus and prints one line per asset. Writes no committed assets. */
    @JvmStatic
    fun main(args: Array<String>) {
        val scratch = File(System.getProperty("java.io.tmpdir"), "docs-audio-provenance").apply { mkdirs() }
        val published = scan()
        println("swept ${DOCS_DIR.path}: ${published.size} published audio fence(s)")
        println()

        val findings = published.map { audit(it, scratch) }
        findings.forEach { println("  " + it.line()) }
        println()

        findings.groupBy { it.origin }.toSortedMap(compareBy { it?.ordinal ?: 99 }).forEach { (origin, group) ->
            println("  ${group.size} x ${origin?.name ?: "UNKNOWN"} — ${origin?.description ?: "nothing declares a producer"}")
        }
        println()
        UNDERIVABLE.forEach { (id, reason) -> println("  UNDERIVABLE $id — $reason") }
        println()

        val broken = findings.filter { it.skipped == null && (it.failure != null || !it.reproduces) }
        broken.forEach { println("  PROBLEM ${it.line()}") }
        check(broken.isEmpty()) {
            "${broken.size} published audio asset(s) no longer match what their producer renders"
        }
        check(findings.none { it.origin == null }) {
            "unclassified audio: ${findings.filter { it.origin == null }.map { it.published.id }}"
        }

        val undeclared = undeclaredSoundtracks()
        check(undeclared.isEmpty()) {
            "video(s) with an audio track that no video-audio-spec fence or UNDERIVABLE entry accounts for: $undeclared"
        }

        println("docs audio provenance audited: ${findings.size} asset(s), ${UNDERIVABLE.size} underivable")
    }

    /**
     * A committed asset must still be what its producer renders.
     *
     * This is the `56b124131` guard generalised to the whole corpus. Measured across all fifteen
     * published clips: the lowest reproducibility is 1.0000 and so is the highest — every one is
     * bit-stable through peak normalisation and 16-bit quantisation, which is what a deterministic
     * offline renderer should do. 0.98 leaves room for a floating-point drift that changes nothing
     * audible, and none at all for a figure the code has stopped producing.
     */
    const val REPRODUCIBILITY_FLOOR = 0.98
}
