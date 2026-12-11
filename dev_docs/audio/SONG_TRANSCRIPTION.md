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
  `public/docs/assets/audio_render_analysis/pat-dirt-study.wav` (a Field render through real Dirt samples, drums only, not a recording) with tempo given: kick 0.96, snare
  1.00, hat P 1.00 / R 0.26. Untold, its tempo reads 120 vs a true 96/192 — the 120 prior beats a
  5:4 relation. The Sonic Pi recording (`audio_ai_muscriptor/source.wav`) gives 133 BPM, no chords,
  plausible but unverifiable kick/snare.

Open: dense hats (onset rising from a tail), tempo octave/5:4 errors, downbeat, live microphone
windowing (only offline windows exist), lead lines.

Round 2 (2026-12-11, judged "continue"):

- **One onset detector.** The private flux envelope and band energy moved into
  `PatOnsetDetection.kt` as `patSpectralFluxEnvelope`, `patBandEnergy`, `patBandRise`,
  `patDetectMixOnsetSamples` and `patEstimateGridTempo`. `patDetectOnsetSamples` gained
  `onsetStrength` (a ready-made strength curve) and `refine` (off in a mix: the 5%-of-peak walk-back
  lands 30 ms early under a sustained bass). The plain energy difference fired every 30 ms on a saw
  bass, and a twice-differenced high band every 25 ms. Spectral flux fixed both.
- **Tempo by grid fit.** Every candidate from 60 to 200 BPM is scored by how close the onsets land to
  its sixteenth grid (Gaussian kernel, 0.1 step). The answer is the slowest candidate within 0.98 of
  the best. `pat-dirt-study.wav` with no hint went from 120 (autocorrelation, 5:4 error) to 191.99,
  the octave of 96: at 96 its hats are thirty-seconds, so 192 is the slowest sixteenth grid that holds
  them. Pinned at 192, not 96. Flux placed at the window centre read onsets 8 ms early; three
  quarters in is right.
- **Hats: no improvement.** Recall is 0.26 before and after. Above 7 kHz the file is a continuous
  wash (peaks every 4–8 ms at 30–50% of the loudest). A 512-sample high band dropped recall to 0.01
  and broke snares; percentile scaling broke snares (F 0.40). Both were reverted.
- Capture `public/docs/assets/audio_render_analysis/song_real_dirt.png` shows the real file: kick
  (one extra) and snare match, and 9 of 32 hats come back.

Round 3 (2026-12-11):

- **Relabelled.** `pat-dirt-study.wav` is a Field render through real Dirt samples (7.5 s, drums
  only), the easy case, not a recording.
- **Octave fixed.** `patEstimateSongTempo` reads a grid faster than 140 BPM as half the tempo with
  twice the steps per beat (`PatSongTempo.stepsPerBeat`). The study file is now 96.0 BPM at eight
  steps a beat, and its parts score the same as at 192 (kick 0.96, snare 1.00, hat recall 0.26).
- **No key without chords.** When every bar's chord is N, the key is `no key`. The study file used to
  say E minor.
- **A real track.** "hiphop1 85BPM C#min" by Jghoffman418, CC BY 4.0
  (https://freesound.org/people/Jghoffman418/sounds/710123/). Freesound's original download needs a
  login, so the asset is the anonymous HQ preview MP3, converted to 32 kHz mono WAV (1.4 MB; credit in
  `freesound-710123-hiphop1-85bpm.credit.txt` beside it). Untold tempo 85.02 against the stated 85.
  Key C# major against the stated C# minor: right tonic, wrong mode. Snare on 2 and 4 from bar 5,
  none before. There is no ground truth for the kicks and hats. The transcription has not been
  compared with the track by a human listener; demo box 4 plays both.
- No ccMixter, FMA or Wikimedia full band track with a stated BPM and an anonymous download turned up
  in one search pass. This beat is a produced loop, not a band recording.

Round 4 (2026-12-11):

- Two runner-captured clips sit beside the round trip, written and heard. `PatSongTranscriptionDocs`
  (Origin.STAND_IN_SYNTH in DocsAudioProvenance; the guard now expects 220 fences and 32 stand-in
  synth fences) renders the page's mix, then `patRenderSong(patTranscribeSong(mix))`. Written: 4.05 s,
  RMS 0.266. Heard: 4.00 s, RMS 0.267. Each is about 700 KB.
- `sd(k4)` in an emitted snare line is not a bug. `(k4)` is Field's documented Kolakoski extension
  (TidalPatterns.kt `Kolakoski`), which `patCondense` uses when it is shorter. It parses in Field, and
  the condenser checks it against Field's own parser. It is not Strudel notation, so emitted code that
  uses it will not paste into Strudel.
