# Song transcription (`patTranscribeSong`) — findings

Code: `src/jvmMain/kotlin/afield/audio/synth/PatSongTranscription.kt`; tests:
`src/jvmTest/kotlin/afield/audio/synth/PatSongTranscriptionTest.kt`; page:
`public/docs/audio_render_analysis.md#from-a-mix-back-to-pat`; demo:
`dev_docs/agents/transcripts/pat_song_transcription.yaml`. Method after Toaster
(toaster.locust.lol), no code seen.

Findings worth keeping (2026-12-11):

- **YIN is the wrong bass tracker inside a mix.** On a G2 saw under a kick and a C-major pad it
  reported C2 (two-thirds of 98 Hz, the mix's common period) on every step. The strongest *local*
  spectral maximum in the bass register, on a low-passed copy, recovers the line exactly. Local
  maxima only: a 62 Hz kick's skirt otherwise wins at the register's floor bin.
- **A pad fills bass rests with its virtual root** unless a note needs real bass-band energy (gate
  at 0.2 of the loudest step).
- **Step 0 needs "before = silence"**, or a downbeat kick is lost (clamped windows compared a window
  with itself).
- Normalising band rises by the 90th percentile instead of the maximum did not help dense hats and
  broke snares on Dirt samples (snare F 1.00 -> 0.40); reverted.
- Measured: round trip on Field voices, every part F 1.00; Dirt bd/sd/hh under synth bass F 1.00;
  `public/docs/assets/audio_render_analysis/pat-dirt-study.wav` with tempo given: kick 0.96, snare
  1.00, hat P 1.00 / R 0.26. Untold, its tempo reads 120 vs a true 96/192 — the 120 prior beats a
  5:4 relation. The Sonic Pi recording (`audio_ai_muscriptor/source.wav`) gives 133 BPM, no chords,
  plausible but unverifiable kick/snare.

Open: dense hats (onset rising from a tail), tempo octave/5:4 errors, downbeat, live microphone
windowing (only offline windows exist), lead lines.
