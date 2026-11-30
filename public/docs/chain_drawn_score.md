# A Drawn Score, Heard

Draw a score on Field's canvas and turn it into sound. Here the score is made of rectangles, a
pen stroke and a level line. `notation.space` reads the drawing with time across and pitch up; a
dozen lines of box code decide what the marks mean and build a pattern to play.

We'll render that pattern to a `.wav`, then analyse its onsets and pitches and put them next to
the original drawing.

The score on this page is drawn by code, but a rectangle you draw by hand in the same frame is read
the same way. Here is the score in Field with the drawing layer switched on:

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" hide-toasts=true viewport="1400x560" clip="0,0,1400,560" screenshot="assets/chain_drawn_score/hero.png" transcript="assets/transcripts/drawn_score_hero_setup.yaml" padding="0" wait="0" timeout="120" embed=true hidden=true name="chain-drawn-score-hero" alt="Field with the drawing layer switched on: Excalidraw's toolbar across the top of the window, over the score frame with its blue piano-roll rectangles, the red glissando and its label, the green held note and the orange playhead, and the box that drew them to the left."}
// The marks come from the setup transcript's box. Switching the drawing layer on is what Alt-D
// does; with it on, Excalidraw owns the mouse and keyboard and shows its toolbar.
ui.eval("window.toggleDrawingLayer(); return window.drawingLayerState()")
ui.waitForSelector("#field-drawing-layer .excalidraw", 15000.0)
var ready = ""
for (i in 0 until 60) {
    ui.pause(250)
    ready =
        ui.eval(
                """
                const s = window.drawingLayerState()
                const tools = document.querySelector("#field-drawing-layer .App-toolbar")
                const shown = !!tools && tools.getBoundingClientRect().width > 0
                return (s && s.active && shown) ? "ready" : "waiting: active=" + (s && s.active) + " toolbar=" + shown""".trimIndent(),
            )
            .toString()
    if (ready.contains("ready")) break
}
check(ready.contains("ready")) { "the drawing layer's toolbar never showed: " + ready }
ui.pause(800)
```

## The score, and a playhead through it

`drawnScore()` draws a frame named "score", seven blue rectangles as a piano roll, a red glissando
rising over two beats, a green held note with a hand's wobble in it, and a text label. The box then
declares the frame a score, eight beats across and MIDI 84 down to 48, and cuts it with a vertical
line at beat 4½, in the middle of the glissando:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_drawn_score/score.png" capture="window" embed=true open-outputs="false" clip="0,0,1080,470" w="180" h="50" wait="3.0" timeout="90" name="chain-drawn-score-score" alt="A frame labelled 'score' holding seven blue rectangles in a rising and falling piano roll, a red curve climbing steeply through the middle, a green level line to its right and an orange vertical playhead crossing the red curve, beside the box's readout of the cut and the notes read"}
notation { drawnScore() }
val score = notation.space("score", x = 0.0..8.0, y = 84.0..48.0) // eight beats; MIDI 84 at the top
val playhead = 4.5
notation("playhead") {
    stroke = "#f08c00"
    line([score.toWorld(playhead, 85.0), score.toWorld(playhead, 47.0)])
}

:::fold what the playhead cuts, and every note the score reads as
val cut = score.vertical(playhead).filter { !it.isSpan }
val notes = score.notes()
val from = { kind: MarkType -> notes.count { it.event.mark.kind == kind } }
markdown(
    "reading",
    (cut.map { "at beat $playhead: ${it.mark.name}  \nMIDI %.2f, rising %.1f/beat".format(it.value, it.slope) } +
            "${notes.size} notes: ${from(MarkType.RECTANGLE)} from  \nrectangles, ${from(MarkType.STROKE)} from strokes")
        .joinToString("  \n"),
)
:::endfold
```

A cut returns a hit per crossing, with the pitch there and the slope, in semitones per beat. The
playhead crosses the glissando and nothing else: the rectangles either side of it end at beat 4 and
start at 6, and the playhead does not cross itself.

## From a reading to a pattern

`score.events` gives every mark in the frame, where it starts and ends in beats, and the pitch
at each end. The box decides what those marks mean as music, and you can change its interpretation.
This reading makes three decisions:

* A **rectangle**, or a **stroke that stays level**, is one note: from its left edge to its right, at
  its pitch. "Level" is its two ends within half a semitone, so the held note's wobble does not make
  it a glissando.
* A **stroke that moves** is cut with `score.vertical(t)` every eighth of a beat, and the pitch at
  each cut sounds until the next. The voice holds one pitch per note, so the drawn glissando plays as
  a run of short notes. Pen pressure at the cut, where the stroke recorded any, is the note's gain.
* **Text, frames and arrows** are labels, not notes. The "gliss." inside the score is an event, and
  it is skipped.

`patTimed` turns the notes into a pattern. The whole x range is one cycle, so `cps` is the tempo:
eight beats at a quarter of a cycle a second is 120 beats a minute.

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_drawn_score/read.png" wait="3" capture="box" open-outputs="true" w="1180" h="460" padding="18" timeout="90" name="chain-drawn-score-read" embed=true alt="A piano roll of the score as read, one cycle of eight beats: the rectangles as long notes, the glissando as a rising run of short steps, and the held note"}
notation { drawnScore() }
val score = notation.space("score", x = 0.0..8.0, y = 84.0..48.0) // eight beats; MIDI 84 at the top
val glideStep = 0.125 // how finely a moving stroke is read

val notes = mutableListOf<TimedNote>()
for (e in score.events) {
    val kind = e.mark.kind
    if (kind == MarkType.TEXT || kind == MarkType.FRAME || kind == MarkType.ARROW) continue // labels, not notes
    if (e.end <= e.start) continue // no width, no time
    val moving = (kind == MarkType.STROKE || kind == MarkType.LINE) && kotlin.math.abs(e.endValue - e.value) > 0.5
    if (!moving) { // a rectangle, or a level line: one note
        notes += TimedNote(e.start, e.end, e.value)
        continue
    }
    var t = e.start // a glissando: cut it every glideStep
    while (t < e.end - 1e-9) {
        val hit = score.vertical(t).firstOrNull { it.mark.id == e.mark.id && !it.isSpan }
        if (hit != null) notes += TimedNote(t, minOf(t + glideStep, e.end), hit.value, hit.pressure ?: 1.0)
        t += glideStep
    }
}
val tune = patTimed(notes, beats = 8.0)
showPatRollOf("read" to tune, title = "the score, read", subtitle = "${notes.size} notes", cycles = 1, pitched = true)
```

It plays through `patVoice`, a simple synth voice (one triangle oscillator, an envelope and a
lowpass):

```diffstatic {data-lang=kotlin}
val voice = patVoice(wave = PatWave.TRIANGLE, decay = 0.004, sustain = 0.4)
val audio = patRenderStereo(tune, cycles = 2, cps = 0.25, voice = voice)
```

The voice is short and detached: each note holds for 40% of its length and its tail is gone 16 ms
later, so the glissando's steps are separate strikes you can count, and so the onset detector
further down can find each one. Two cycles:

```diffstatic_runner {data-lang=kotlin audio="assets/chain_drawn_score/drawn-score.wav" audio-spec="drawn-score" audio-renderer="afield.audio.synth.DrawnScoreDocs" embed=true hidden=true name="chain-drawn-score-audio"}
// Offline-rendered by DrawnScoreDocs.renderWav("drawn-score").
```

[`DrawnScoreDocs.interpret`](reference/patterns.md#drawnscoredocs-kt--drawnscoredocs--interpret) is the same loop, which the later boxes on this page call. The same
reading also ships as `score.toPattern()`, for when its defaults are what you want.

## The same drawing, read another way

Nothing in the drawing says the y axis is continuous MIDI. Snap every note to C minor pentatonic
and the glissando stops being a chromatic smear and becomes a run through the scale. A step that
lands on the pitch the last one did is held rather than struck again:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_drawn_score/pentatonic.png" wait="3" capture="box" open-outputs="true" w="1180" h="460" padding="18" timeout="90" name="chain-drawn-score-pentatonic" embed=true alt="Two piano rolls of the same drawing, one above the other: the reading as drawn, and the same notes snapped to C minor pentatonic, where the glissando becomes fewer, longer steps through the scale"}
notation { drawnScore() }
val notes = DrawnScoreDocs.interpret(notation.space("score", x = 0.0..8.0, y = 84.0..48.0)) // the loop above

val minorPentatonic = setOf(0, 3, 5, 7, 10) // C Eb F G Bb
val inScale = (24..108).filter { it % 12 in minorPentatonic }
val snap = { midi: Double -> inScale.minBy { kotlin.math.abs(it - midi) }.toDouble() }
val tuned = mutableListOf<TimedNote>()
for (n in notes.map { it.copy(note = snap(it.note)) }) {
    val last = tuned.lastOrNull()
    if (last != null && last.note == n.note && last.end == n.start)
        tuned[tuned.size - 1] = last.copy(end = n.end) // same pitch: hold it
    else tuned += n
}
showPatRollOf(
    "read" to patTimed(notes, beats = 8.0),
    "C minor pentatonic" to patTimed(tuned, beats = 8.0),
    title = "one drawing, two readings",
    subtitle = "${notes.size} notes, then ${tuned.size}",
    cycles = 1,
    pitched = true,
)
```

The pentatonic reading, two cycles:

```diffstatic_runner {data-lang=kotlin audio="assets/chain_drawn_score/drawn-score-pentatonic.wav" audio-spec="drawn-score-pentatonic" audio-renderer="afield.audio.synth.DrawnScoreDocs" embed=true hidden=true name="chain-drawn-score-pentatonic-audio"}
// Offline-rendered by DrawnScoreDocs.renderWav("drawn-score-pentatonic").
```

Other readings are as short. Rectangle height could be loudness, or the size of a chord; the slope
at a cut could be articulation, a steep line struck hard; a mark's `stroke` colour could pick the
voice. Each is a change to the loop, not to the drawing.

## Listening back

The box below plays the first reading again from its own drawing, then takes the audio apart.
`PatSoundDocs.onsetPeaks` finds the strikes without being told where they are. YIN finds the pitch
of every note over the part of it that is held. The plot is YIN's pitch against the pitch of the
note drawn at that instant, frame by frame. The steps of the glissando are the staircase in the
middle, and the table is the measurement:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_drawn_score/heard.png" wait="8" capture="box" open-outputs="true" w="1180" h="300" padding="18" timeout="120" name="chain-drawn-score-heard" embed=true alt="Two traces of MIDI pitch against seconds over two cycles, the drawn pitch and the heard pitch lying on top of each other through the piano roll, the sixteen-step glissando staircase and the held note, above a table of onset and pitch errors"}
notation { drawnScore() }
val notes = DrawnScoreDocs.interpret(notation.space("score", x = 0.0..8.0, y = 84.0..48.0)) // the loop above
val sampleRate = 44100
val beats = 8.0
val cycles = 2
val cps = 0.25
val onsetTolerance = 0.030 // seconds: allow the detector's window to lead the strike
val voice = patVoice(wave = PatWave.TRIANGLE, decay = 0.004, sustain = 0.4)
val audio = patRenderStereo(patTimed(notes, beats = beats), cycles = cycles, cps = cps, voice = voice)
val mono = audio.mono
val secondsPerBeat = 1.0 / cps / beats
val onsets = PatSoundDocs.onsetPeaks(mono, threshold = 0.05).map { it.start.toDouble() / sampleRate }
val frames = patF0Frames(mono, sampleRate, minHz = 220.0, maxHz = 900.0)
val measured =
    (0 until cycles).flatMap { cycle ->
        notes.map { note ->
            val start = (cycle * beats + note.start) * secondsPerBeat
            val hold = (note.end - note.start) * secondsPerBeat * voice.sustain
            val onset =
                onsets.minByOrNull { abs(it - start) }?.takeIf { abs(it - start) <= onsetTolerance } ?: Double.NaN
            // Use only voiced frames wholly inside the held portion, away from its edges.
            val pitches =
                frames
                    .filter { frame ->
                        val a = frame.startSample.toDouble() / sampleRate
                        val b = (frame.startSample + frame.spanSamples).toDouble() / sampleRate
                        frame.voiced && a >= start + 0.004 && b <= start + hold - 0.002
                    }
                    .map { it.midi }
                    .sorted()
            val midi = if (pitches.isEmpty()) Double.NaN else pitches[pitches.size / 2]
            DrawnScoreDocs.Heard(note, start, onset, midi)
        }
    }
val heard = DrawnScoreDocs.Listening(measured, onsets.size, frames)
notation.clear() // read and played: take the marks down so they do not lie over the plot

:::fold plot it, and compare it with the published clip's reading
val trace = heard.trace()
showSignals(
    "drawn" to trace.map { it.third },
    "heard" to trace.map { it.second },
    x = trace.map { it.first },
    title = "pitch, drawn and heard",
    xTitle = "seconds",
    yTitle = "MIDI",
    channel = "pitch",
)
// The .wav above is rendered from a document the renderer draws for itself; this is the same reading.
val same = DrawnScoreDocs.sceneNotes("drawn-score") == notes
markdown(
    "measured",
    """
| | |
|---|---|
| notes scheduled, two cycles | ${heard.scheduled} |
| onsets detected, not told where | ${heard.onsetsDetected} |
| onsets within 30 ms of a note | ${heard.matchedOnsets} |
| worst onset error | ${heard.maxOnsetErrorMs.f1} ms |
| notes with a voiced pitch | ${heard.pitched} |
| worst pitch error | ${heard.maxPitchError.f3} semitones |
| the published clip reads the same notes | $same |
""",
    width = 1000,
)
:::endfold
```

Every note is found and every pitch is where the reading put it, including the glissando's steps,
whose pitches fall between semitones. The pentatonic reading measures the same way. The onset
error comes from the detector: `onsetPeaks` reports the start of the 12 ms window that first rises,
and that window starts before the strike.

!!! note "Leave silence between strikes you want detected"

    `onsetPeaks` re-arms only when the level falls below half the level of the window that
    triggered it. That window sits low on the attack, so a legato voice whose notes barely dip
    between steps can hide most of a glissando's strikes. A detached voice, with true silence
    between notes, is found every time.

## Playheads along strokes

The score above is read by one playhead sweeping left to right. Another way to play a drawing
gives every stroke its own playhead, which travels along the stroke itself. This follows
[anima](https://llllllll.co/t/anima/75862), a norns and Grid sequencer that grew out of Crim's
Animator. Each stroke is a track, and its playhead has its own pass time, direction, step clock,
probability and ratchet. The tracks change only when two playheads *meet*. Here that means both
pass the same crossing of their strokes within a beat of each other. At a meeting, each of the two
applies its own action: `wave` transposes up a fourth, `rise` doubles or halves its rate, and `arc`
turns round. Two LFOs per track can move gain, note length or probability between meetings, and
each can be frozen. `rise`'s length LFO freezes at beat 16.

`threeStrokes()` draws three crossing strokes named `wave`, `rise` and `arc`. The box reads them
back from `notation.strokes`, runs 32 beats and marks every meeting on the drawing:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_drawn_score/playheads.png" capture="window" embed=true open-outputs="false" clip="0,0,1080,470" w="180" h="50" wait="3.0" timeout="90" name="chain-drawn-score-playheads" alt="A frame labelled 'anima' holding three crossing strokes, a blue wave, a red rising line and a green arc, with an orange circle at each place two playheads met"}
notation { threeStrokes() }
val strokes = notation.strokes.filter { it.name != null }.associate { it.name!! to it.points }
val tracks = StrokePlayheadsDocs.tracks(strokes) // the three tracks and their settings
val run = StrokePlayheads(tracks, MeetingRule.Crossing(windowBeats = 1.0), seed = 4).run(beats = 32.0)
notation("meetings") {
    stroke = "#f08c00"
    for (m in run.meetings) ellipse(m.where.x - 14.0, m.where.y - 14.0, 28.0, 28.0)
}

:::fold the meetings
markdown(
    "meetings",
    (run.meetings.map { "beat %.2f: %s meets %s".format(it.beat, it.a, it.b) } +
            "${run.notes.size} notes, ${run.meetings.size} meetings")
        .joinToString("  \n"),
)
:::endfold
```

The notes are `TimedNote`s, so they play through `patTimed` and the same detached voice as the
score above. The piano roll shows the three tracks: the wave moving up a fourth at each of its meetings (and back down past the octave at the third), and the rising line's steps closing up and opening out as its rate changes:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_drawn_score/playheads-roll.png" wait="3" capture="box" open-outputs="true" w="1180" h="460" padding="18" timeout="90" name="chain-drawn-score-playheads-roll" embed=true alt="Three piano rolls over 32 beats, one per track: the wave's steps moving up a fourth at two meetings and folding down an octave and more at the third, the rising line's steps closing up and opening out as its rate changes, and the arc's paired ratchet strikes"}
notation { threeStrokes() }
val run = StrokePlayheadsDocs.run(StrokePlayheadsDocs.readStrokes(thisBox))
val rolls =
    ["wave", "rise", "arc"].map { name ->
        name to
            patTimed(
                run.notes.filter { it.track == name }.map { TimedNote(it.start, it.end, it.note, it.gain) },
                beats = 32.0,
            )
    }
showPatRollOf(
    *rolls.toTypedArray(),
    title = "three playheads",
    subtitle = "${run.meetings.size} meetings",
    cycles = 1,
    pitched = true,
)
```

All three, 32 beats at 120 beats a minute:

```diffstatic_runner {data-lang=kotlin audio="assets/chain_drawn_score/stroke-playheads.wav" audio-spec="stroke-playheads" audio-renderer="afield.audio.synth.StrokePlayheadsDocs" embed=true hidden=true name="chain-drawn-score-playheads-audio"}
// Offline-rendered by StrokePlayheadsDocs.renderWav("stroke-playheads").
```

The same 32 beats as a moving timeline, with the clip above as its soundtrack. Each dot is a playhead
and swells when its track strikes; a ring flashes where two playheads meet; the bar along the
bottom counts the beats, with a tick at every meeting. The box re-runs the sequence with frames
every fortieth of a beat (the notes and meetings are the same) and draws the frame for the
animation's clock on every Field frame:

```diffstatic_runner {data-lang=kotlin video="assets/chain_drawn_score/playheads-timeline.mp4" video-audio-spec="stroke-playheads" audio-renderer="afield.audio.synth.StrokePlayheadsDocs" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="16.5" fps="20" timeout="300" w="1000" embed=true name="chain-drawn-score-playheads-timeline" alt="The three strokes, blue wave, red rising line and green arc, with a dot moving along each; the dots pulse as their tracks strike, orange rings flash and spread where two dots pass the same crossing, and a bar along the bottom fills through the 32 beats with ticks at the meetings"}
notation { threeStrokes() }
val strokes = StrokePlayheadsDocs.readStrokes(thisBox)
val seq = StrokePlayheads(StrokePlayheadsDocs.tracks(strokes), MeetingRule.Crossing(windowBeats = 1.0), seed = 4)
val run = seq.run(beats = 32.0, frameEvery = 1.0 / 40)
val secondsPerBeat = 0.5 // 32 beats in 16 seconds, as the clip plays them
notation.clear()

val startedAt = AnimationClock.nowSeconds()
loop {
    val beat = (AnimationClock.nowSeconds() - startedAt) / secondsPerBeat
    lines(
        StrokePlayheadsDocs.timeline(run, strokes, minOf(beat, 32.0)),
        framing = LinesFraming.fixed(240.0, 20.0, 840.0, 460.0),
    )
    frame()
}
```

To check that the changes really come only at meetings, the box below renders each track on its
own. It finds the onsets and pitches with the same detectors as above, without being told the
notes. For `wave` it takes each heard pitch minus the step's untransposed pitch, which gives the
transposition the audio actually played. That trace changes only at the yellow meeting lines:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_drawn_score/playheads-heard.png" wait="8" capture="box" open-outputs="true" w="1180" h="300" padding="18" timeout="120" name="chain-drawn-score-playheads-heard" embed=true alt="A step trace of the wave's heard transposition in semitones against beats, which changes only at the yellow vertical lines marking meetings, above a table of onsets and pitches found for each track"}
notation { threeStrokes() }
val run = StrokePlayheadsDocs.run(StrokePlayheadsDocs.readStrokes(thisBox))
val heard = StrokePlayheadsDocs.listen(run)
val wave = heard.first { it.track == "wave" }
val shift = StrokePlayheadsDocs.heardTranspositions(run, wave)
val beats = run.notes.filter { it.track == "wave" }.map { it.start }
notation.clear()

:::fold plot it, and the table
showSignals(
    "heard transposition" to shift,
    x = beats,
    marks = run.meetings.map { "%s/%s".format(it.a, it.b) to it.beat },
    title = "wave: transposition heard, meetings marked",
    xTitle = "beats",
    yTitle = "semitones",
    channel = "heard",
)
markdown(
    "measured",
    "| track | notes | onsets found | within 30 ms | pitched |\n|---|---|---|---|---|\n" +
        heard.joinToString("\n") { "| ${it.track} | ${it.scheduled} | ${it.onsetsDetected} | ${it.matchedOnsets} | ${it.pitched} |" },
    width = 1000,
)
:::endfold
```

`restroke(name, points)` replaces a track's stroke and keeps its playhead at the same fraction of
the way along, so you can redraw a stroke while the sequence runs and it carries on from where it was.
The crossings are recomputed, and the meetings follow the new drawing.

### Playing live, and redrawing as it plays

Everything above is rendered ahead of time. For a playhead you can play with, ask a track for its
`liveVoice` and give it to `audio(...)`. The voice loops along the stroke on the audio thread for
as long as the patch plays, one pass every `passBeats` at the tempo you give it, and sounds the
stroke's height as pitch: the top of the frame is `highMidi`, the bottom `lowMidi`. The track keeps
hold of its voice, so `restroke` on the sequence redraws what you hear as well as the simulation.
The new stroke is handed to the audio thread, which takes it up at its next block with the playhead
at the same fraction of the way along. The oscillator runs on without a break and its pitch glides
to the new height in about 30 ms, so a restroke is heard as a quick glide, never a click. Box code
can read `voice.position` to draw the playhead; it is the place the audio thread last reported.

```diffstatic {data-lang=kotlin}
notation { threeStrokes() }
val wave = StrokePlayheadsDocs.tracks(StrokePlayheadsDocs.readStrokes(thisBox)).first { it.name == "wave" }
val seq = StrokePlayheads([wave], MeetingRule.Crossing(windowBeats = 1.0))
val voice = wave.liveVoice(top = 40.0, bottom = 440.0, bpm = 120.0)
controlGroup {
    checkbox("redrawn") { on ->
        seq.restroke(
            "wave",
            if (on) StrokePlayheadsDocs.redrawnWave() else StrokePlayheadsDocs.strokes().getValue("wave"),
        )
    }
}
audio(voice, gain = 0.5f)
```

To check the swap, the box below renders the same voice block by block, as the audio engine does,
for eight seconds, and redraws the wave four seconds in so that it swings twice as far. It reads
the pitch back from the audio every 20 ms and plots it over the pitch the stroke's height asks for.
The two traces lie on each other on both sides of the restroke. The table gives the largest step
between two samples around the swap next to the most a sine at the voice's top pitch can move in
one sample, which it stays under:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_drawn_score/playheads-live-restroke.png" wait="4" capture="box" open-outputs="true" w="1180" h="300" padding="18" timeout="120" name="chain-drawn-score-playheads-live-restroke" embed=true alt="Two pitch traces in semitones over eight seconds, the pitch heard in the live voice and the pitch the stroke asks for, lying on each other; a yellow line at four seconds marks the restroke, after which both swing twice as far; below, a table of the largest sample step at the swap against the sine's bound, the level and the pitch error"}
val live = StrokePlayheadsDocs.liveRestroke()

:::fold plot it, and the table
showSignals(
    "heard" to live.heard,
    "drawn" to live.drawn,
    x = live.seconds,
    marks = ["restroke" to live.restrokeAt],
    title = "the live wave, redrawn at 4 s",
    xTitle = "seconds",
    yTitle = "MIDI pitch",
    channel = "heard",
)
markdown(
    "measured",
    "| restrokes taken | largest sample step at the swap | a sine's bound | rms |\n|---|---|---|---|\n" +
        "| %d | %.4f | %.4f | %.3f |".format(live.swaps, live.maxJump, live.jumpBound, live.rms),
    width = 1000,
)
:::endfold
```

## Drawing your own

Open [drawn_score](agent_transcripts.md#drawn_score) from the welcome screen's starting points: `score`, `read`, `play`,
`pentatonic` and `listen back`, run in that order. `play` holds the reading loop from this page, so
that is the box to change. Then press ++alt+d++ and draw into the frame: `r` for a rectangle (a note),
`p` for a pen stroke (a glissando if it moves, a held note if it does not). Run the boxes after
`score` again, and they read what you drew along with what the code drew.

A frame you make yourself with Excalidraw's frame tool works too, once you rename it "score".

## Where each piece is documented

* [Drawing and Notation](drawing_and_notation.md) for the drawing layer, `notation { }`, and reading
  by intersection.
* [Patterns & Rhythm](pattern_language.md) for the event model the score becomes.
* [A Cellular Automaton You Can Hear](chain_ca_sound.md) is the nearest chain: a different thing
  upstream of the same pattern and the same voice.
* [A Function, Played and Read Back](chain_fn_sound_roundtrip.md) for the pitch detector, and the
  delay in how it reports time.

- Interpreting and checking a drawn score:
  [`DrawnScoreDocs`](reference/patterns.md#drawnscoredocs-kt-drawnscoredocs) —
  [`listen`](reference/patterns.md#drawnscoredocs-kt--drawnscoredocs--listen),
  [`pentatonic`](reference/patterns.md#drawnscoredocs-kt--drawnscoredocs--pentatonic),
  [`sceneNotes`](reference/patterns.md#drawnscoredocs-kt--drawnscoredocs--scenenotes).
