# Docs audio provenance: what is checked, and to what tolerance

Every `audio="…"` fence in `public/docs` claims a producer. Two guards make those claims
load-bearing rather than decorative. This note holds the method and the measurements;
`public/docs/sound.md` keeps only what a reader of that page needs, which is that the
*"Voice: …"* captions cannot silently drift.

## `SoundProvenanceGuardTest` — the three clips on `sound.md`

`SoundRenderPathDocs` declares a `Voice` per figure. The guard reads `public/docs/sound.md`
itself, pairs each audio fence with its figure, and requires:

- every fence names a figure the renderer knows, and every figure appears on the page exactly
  once — a figure with no fence is dead code, a fence with no figure cannot render;
- the figure's declared `Voice.pageLabel` appears **verbatim within `NEARBY_CHARS` after its
  fence**, so a reader can see the caption and the player at the same time. This is the
  assertion that stops the prose and the code drifting apart;
- no two `Voice` values share a label, or the check above proves nothing;
- the committed `.wav` is decoded and correlated against a fresh stand-in render of the same
  pattern.

### The correlation figures, and that they are printed rather than asserted

A figure claiming the stand-in must match it; one claiming samples must not; a mixed figure's
fallback events must be audibly present. As last read off the page these measured:

| figure claims | measured correlation against a stand-in render |
|---|---|
| the stand-in | 1.0000 |
| real Dirt-Samples (the sample-backed events of two figures) | 0.0565 and 0.1588 |
| mixed — fallback events present | 0.8074 |

**These four values are printed by the run, not asserted by it.** The assertion is against
`DocsAudioProvenance.REPRODUCIBILITY_FLOOR`, not against these numbers, so they carry no guard
and no timestamp; treat them as the last observation rather than as a contract. This is why they
are here and not in the page's prose.

The correlation deliberately needs no sample library: `patRenderStereo` is in the source tree, so
a CI box with no 400MB third-party download still catches the day a "real drums" figure becomes
bursts of white noise. A reader would not, because the caption under it would go on saying
samples. What it cannot do is verify that a sample-backed asset came from the Tidal library
*specifically* — it verifies that it did not come from the synth, which is the failure mode the
fallback creates.

## `DocsAudioProvenanceGuardTest` — every clip in the docs

The same question asked of the whole corpus, on every build. It sweeps every page for `audio=`
fences, re-renders each asset through the same `renderWav(name, path)` contract the docs build
drives over the backdoor, and correlates the result against the committed bytes.

- **Nothing ships unclassified.** `EXPECTED_FENCE_COUNT` is pinned, so a new clip fails the build
  until somebody states which family it belongs to.
- **Every committed clip still matches what its producer renders today** — bit-stable through
  peak normalisation and 16-bit quantisation. This is the assertion that catches a published
  figure whose producing code changed underneath it. `56b124131` is the last time two of them had
  to be repaired by hand.
- **The undeliverable list is pinned by key and by reason**, so it cannot become a place to put
  problems unnoticed. An entry needs a reason over 40 characters, and its asset must still exist.
  It holds `assets/banner.mp4`.

The corpus audit prints its whole table: `run_field_tests.py --id synth.docs.audio.provenance`.

### The family counts, and the only place they are written down

`DocsAudioProvenanceGuardTest` asserts both the total and the per-family split:

| family | pinned count |
|---|---|
| `STAND_IN_SYNTH` | 41 |
| `DIRT_SAMPLES` | 6 |
| `MIXED_SAMPLES_AND_STAND_IN` | 1 |
| `DOUGH_DSP` | 9 |
| `FAUST` | 3 |
| `DOUGH_WASM` | 2 |
| **total (`EXPECTED_FENCE_COUNT`)** | **62** |

This table is a transcription of the assertion and has itself been stale: it read 37 and 51 from
2026-09-16 until 2026-09-21, while the guard asserted 40 and 54, and read 7 and 54 again after
`chain_fn_sound_roundtrip.md` moved the guard to 9 and 56 (corrected 2026-09-29, with
`chain_drawn_score.md`'s clips), and moved to 6 and 62 on 2026-10-01, when the
`sound_paths.md` comparison's input and the four new `boolean_network_music_examples.md` clips
became real Dirt-Samples. Read the test, not this table,
when the two disagree.

`sound.md` no longer restates any of it. It states the one thing a reader listening to the site
acts on — that two thirds of the audio is the stand-in — and cites this note for the rest.

## Open

- **The census went stale three times on `sound.md` and once here**, and nothing catches it. It was
  re-measured on 2026-09-16 by `bd64dcdad` against 51 across eight pages, having read "forty-three
  clips across five pages" — and a concurrent pass that same night independently corrected it to 49
  across seven, which was *also* wrong by the time it was written, because `pat_spatial.md` had just
  added the `DOUGH_WASM` family. Two passes, one night, two different wrong answers to a question
  the guard already knows the answer to. The table above then sat at 51 for five more days.

    **The guard does not read those numbers off any page**, so a copy anywhere goes stale the next
    time `EXPECTED_FENCE_COUNT` moves. On 2026-09-21 the copy on `sound.md` was deleted rather than
    re-synchronised, which removes the recurrence there; this note's table is the remaining copy and
    is marked as a transcription above. An assertion that scrapes it against the family map is still
    the cheap fix.
- **"All of them currently score 1.0000" is printed, not asserted.** The page carried this as a
  count — "all forty-one", corrected to "all fifty-one" by `bd64dcdad` — and the count was the
  third number in the same paragraph with nothing behind it. The assertion is against
  `REPRODUCIBILITY_FLOOR`; the tally of how many currently sit at 1.0000 is output. The sentence is
  gone from the page rather than corrected again.
- **`marf.md` has no clip, and the figures on it are geometry.** A `MarfReader`'s output is a
  control signal rather than a note stream, so the clip worth having is one voice whose gain, pan
  and filter are three readers over one bank. That needs a registered offline renderer for the
  control-signal path, which does not exist. Moved here from the page on 2026-09-20: which
  renderers the docs build happens to have is not something a reader of `marf.md` acts on.

## Soundtracks in docs videos (`video-audio-spec`)

A `video="…"` fence may carry `video-audio-spec="<scene>"` with `audio-renderer`. After the
frame-synchronous recording, `ensure_video` in `public/docs_hooks.py` renders the scene through
the same `renderWav` backdoor path as an `audio=` fence, then muxes it with ffmpeg as AAC 192k
from t=0, padded with silence or cut to the video's duration. The recording restarts the box at
frame zero and steps `AnimationClock` 1/fps per frame, so an animation timed from
`AnimationClock.nowSeconds()` lines up with sample 0.

`DocsAudioProvenance.scan` reads these fences as `PublishedAudio(soundtrack = true)` with the mp4
as the asset; `audit` decodes the mp4's audio track and correlates it with a fresh render, under
the same `REPRODUCIBILITY_FLOOR`. `videosWithAudio` probes every docs `.mp4`/`.mov` with ffprobe,
and `undeclaredSoundtracks` (asserted in `main` and in `DocsAudioProvenanceGuardTest`) fails on
any video with audio that neither a soundtrack fence nor `UNDERIVABLE` accounts for.

Measured on the first one, `chain_drawn_score/playheads-timeline.mp4` (2026-11-28): video and
audio streams both 16.500 s; decoded track vs `stroke-playheads.wav` correlates 1.0000 at lag 0
and 0.149 at ±1024 samples, so the alignment is sample-exact rather than merely close. At
t = 8 s the frame's beat bar is exactly half full (beat 16 of 32). The first 10 ms peak at 0.56
against an overall RMS of 0.126 is the beat-0 strike in the source WAV, not a mux click.

The negative control (`a hand-muxed soundtrack is rejected`) muxes a different clip into a copy
of that video: undeclared, the sweep flags it; declared under the real scene, the audit refuses
it on correlation.
