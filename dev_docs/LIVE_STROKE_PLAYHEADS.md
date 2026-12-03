# Live stroke playheads: restroke measurements

`LiveStrokeVoice` (`src/jvmMain/kotlin/afield/audio/synth/LiveStrokeVoice.kt`), made by
`PlayheadTrack.liveVoice(...)`, loops a stroke playhead on the audio thread and sounds the
stroke's height as pitch. `StrokePlayheads.restroke` publishes an immutable path through one
volatile field; the audio thread takes it up at its next block, keeps the playhead fraction,
keeps the oscillator phase and glides log-frequency with a 30 ms one-pole.

Measured 2026-11-29 (48 kHz, 256-frame blocks, gain 0.3, MIDI 48..72):

| case | largest sample step around the swap | a sine's own bound (2πfA/sr at MIDI 72) | other |
|---|---|---|---|
| `LiveStrokeVoiceTest`: flat stroke at MIDI 48 redrawn flat at MIDI 72 | 0.0195 | 0.0206 | pitch 48 -> 72 by zero crossings within 3 Hz; rms = A/√2 within 0.005 |
| `StrokePlayheadsDocs.liveRestroke()` (FIELD_TEST `synth.stroke.playheads`): docs wave redrawn at 4 s | 0.0111 | 0.0224 | rms 0.212; heard vs drawn pitch within 0.39 semitones away from the swap |

Limits: the live voice is a continuous glissando, not the step/meeting sequencer; meetings,
probability and ratchets are still offline only. In the docs case the swap falls at the loop
start where both strokes share a height, so it is the unit test that exercises a 24-semitone jump.
