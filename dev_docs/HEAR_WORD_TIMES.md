# Word times for a recording: notes

User page: `public/docs/spectral_examples.md`, "A recording's words". Code:
`src/jvmMain/kotlin/afield/audio/synth/Hear.kt` (`hear`, saved times), `Speech.kt` (the `Speech` it
returns), `python/fieldvoice/word_worker.py` (the model), `src/jvmMain/kotlin/afield/ai/models/PythonWorker.kt`
(the process, shared with push-to-talk). Tests: `HearTest`, `tools/test_word_worker.py`, both with a
stand-in for the model. Measured 2026-12-26 on an Apple-silicon Mac (MPS).

## The model

[Cohere Transcribe 2 Nano](https://huggingface.co/CohereLabs/cohere-transcribe-2.0-nano), Apache-2.0,
912 MB, revision `d99838e261282b5198596c33d7a106ca66230ff0`. It is native to `transformers` from 5.27
(`cohere_asr_v2`), so no repository code runs. Beside its decoder the encoder has two small heads: a CTC
head that says which word piece is being spoken (80 ms frames) and a boundary head (10 ms) that sharpens
the start and end of each word. `processor.align_word_timestamps(text, logits, ...)` takes any text, so
aligning a known text needs only the encoder.

The packages are the `hear` group of `pyproject.toml`. Locking it moved the shared `transformers` pin from
5.25.0 to 5.27.1, which the `track` group also uses.

## How a given text is placed

1. Encode the recording. Align the text by CTC with a **free class** before its first word and after its
   last, which accepts any speech at a log-probability of -2 a frame. This finds where the text is said.
2. If that leaves more than half a second at either end, cut the recording there (half a second of margin),
   encode the cut and call `align_word_timestamps` on it.
3. If the text's labels fit with a mean probability under 0.35, say that the text does not match.

Without the free class, the first word of a poem lands in the reader's announcement of the title and
stretches from there to the second word.

Traps:

- **Normalise over the text's own labels and the blank, never the whole vocabulary.** The CTC head is
  trained only on alignment, and some classes (id 8834, for one) outscore everything on every frame. Over
  the full vocabulary every fit is 0.00.
- The free class's cost matters at one end only: at 0 it took the last words of one quiet reader. Results
  are the same from -1 to -3.
- A single short line looked up inside a long recording can start its first word too early. Give `hear`
  everything said between the first word and the last, then `clip`.
- A short clip fits a wrong text better than a long one does (table below), so 0.35 catches the wrong
  file, not a wrong word.

## How well

Truth is `speak(...)`, whose word times are the durations its model was given: 32 clips (16 sentences in
F2 and M2), 424 words, 121 s. Absolute error in ms, each model run alone.

| | start p50 | p75 | p90 | p95 | p99 | max | end p50 | end p95 | words not matched | ms a clip |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `hear(path, text)` | 11 | 27 | 40 | 49 | 71 | 199 | 13 | 62 | 0 | 177 |
| `hear(path)` | 11 | | | 49 | 70 | 81 | 12 | 61 | 8 | 272 |
| Whisper large-v3-turbo, word times | 51 | | 164 | 228 | | 363 | 54 | 172 | 10 | 704 |
| Whisper large-v3-turbo, text only (push-to-talk) | | | | | | | | | | 417 |

Whisper is `mlx-whisper` with `word_timestamps=True`; its starts are early by a median 51 ms, ours by 10.
Synthetic speech is clean and evenly read, so this is the easy case: read it as a comparison of the two
and a floor for a real voice. The 34 readings below have no ground truth. In six of them the two modes
disagreed about the first word, and the level of the recording sided with the given text each time;
transcribing had started the word up to 1.6 s early, in the pause before it.

A 95 s reading takes about 1.5 s to align and 1.2 s to transcribe. The model starts in 2 to 3 s.

Fit of a text to a recording: at least 0.55 for the right text over 34 readings of the poem, and at least
0.62 (median 0.91) over the 32 clips. For a wrong text, at most 0.25 on the readings, and a median of 0.23
but up to 0.58 on the clips.

Transcribing invents words for a nonsense poem ("slithy toad stood", "Kalua Kalay", "O Frabjer's day"),
which is why the page aligns "Jabberwocky" instead.

## Recordings in the docs

All from the [LibriVox](https://librivox.org) collection of 34 readings of "Jabberwocky", public domain,
at archive.org item [`jabberwocky_librivox`](https://archive.org/details/jabberwocky_librivox). Each
`.words.json` beside them is the real model's output (`keep = true`).

`public/docs/assets/spectral_examples/jabberwocky_carroll_cs_64kb.mp3` is the archive's file unchanged.
`jabberwocky_readers/*.mp3` are its line "The jaws that bite, the claws that catch!", cut from each
reader's 64 kb file without re-encoding (`ffmpeg -c copy`).

| reader | file | sha1 of the archive's file |
| --- | --- | --- |
| Cori Samuel | `cs` | `bf64fdab805133255d99492f9e810c0533132efe` |
| Alan Davis Drake | `add1` | `b4612c4e0303fb68b1d7d03fd88394e13dc775d0` |
| Annie Coleman | `apc` | `7102b5ed20aa59be3a37051635e7ba5977251236` |
| Julian Jameson | `jcj` | `a8460b98072b424ae7d8089106d78d2f8a96283e` |
| Glenn Hallstrom | `gmh` | `3a51047e0eb9c4034a775040d3d2d0f0650e67dc` |
| Catherine Eastman | `ce` | `7edd6c56b44da2bc5dfb20522eee269e7fdbc573` |

## A decoder bug this found

`AudioDecoder` skipped its resampler when a file was already at the asked rate and channel count, although
an MP3 decodes to planar floats whatever its rate. Mono files at their own rate failed with
`newLimit > capacity`. It now converts whenever the samples are not already 16-bit interleaved.

## Still to do

`hear_lettering.mp4` was captured with the frame 625 units high, which clips the feet of the last word,
"Bandersnatch!". The page's code now has 660. The recapture was refused on a battery at 35%. On AC power,
delete the film and run
`FIELD_DOCS_RUNNER_MODE=incremental uv run --project . --group docs python tools/build_zensical_docs.py --page spectral_examples.md`,
then remove this section.
