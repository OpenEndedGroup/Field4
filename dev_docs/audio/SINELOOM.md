# SineLoom: a continuous 101-phase source

`afield.audio.synth.SineLoom` follows the prose sineLOOM instrument description, not hardware source.
It is a free-running `Signal`: signed partials −50…50 surround a tuned root, and every voice owns a
continuous phase accumulator. Root, spacing, morph and selection changes change phase velocity or
gain, never reset phase. `selectPartials(...)` can mute and reselect voices; muted voices continue
advancing.

## One spacing law

`SineLoomLaw` is shared by the renderer, render-published snapshots and figures. For signed partial
`k`, root `f`, geometric ratio `r` and shape `m`:

```text
g = f * r^k
a = max(0, f + k * (f * r^50 - f) / 50)
frequency = (1 - m) * g + m * a
```

Non-finite controls and non-positive root/ratio make the law silent. Shape is clamped to 0…1. Partial
zero stays at the root and partial +50 stays at `f * r^50` throughout the morph. Arithmetic-side
non-positive voices are silent; a partially morphed voice uses the positive interpolated frequency
when one exists.

The default gain is `multiplier[k] / (1 + abs(k) * rollOff)`. Normalization is the sum of absolute
selected, positive-frequency base gains **before** the smoothstep Nyquist fade (unity through 85%
of Nyquist, zero from 98%). This bounds output as the selection changes without normalizing a faded
voice back into existence. Per-partial gain multipliers and initial phase offsets are copied at
construction.

`SineLoomSnapshot` is replaced only by `generate(...)`, after a real render. It contains one complete
cycle's controls, frequencies, post-normalization/post-fade gains, pre-fade normalization and audible
voice count. A display loop may read the latest snapshot but must never call `render(...)`: the audio
graph owns phase progression. The live transcript draws all stem positions and gains from the same
snapshot generation.

The bank has no built-in gate or filter. Compose it with existing operations, for example
`loom * adsr(...)` or `loom / Korg35(...)`.

## Deterministic documentation artifact

`SineLoomDocs` renders `public/docs/assets/sineloom/morph.wav`: eight seconds at 48 kHz, mono 16-bit
PCM, peak-normalized to 0.72 only at the WAV writer. Geometric spacing holds for two seconds, moves
with a smoothstep to arithmetic over five, then holds. An ordinary multiplied `Signal` supplies the
80 ms entrance and 120 ms exit gate. The offline block size is 256 samples. The bank evaluates its
frequency and gain law once at each block-end control target, then linearly interpolates phase
increments, gains and normalization across the block. Phase itself is never reset, and all mutable
render state remains owned by the audio thread.

Regenerate from a checkout with:

```bash
uv run --project . --group backdoor python tools/field_backdoor.py --json \
  --command 'run-jvm-main afield.audio.synth.SineLoomDocs'
```

`SineLoomDocsTest` renders the scene twice, requires exact float-sample equality, and compares the
committed WAV byte-for-byte with the normalized writer output. It decodes that WAV and measures
32,768-sample Hann FFT windows wholly inside the early and late holds. The assertions cover finite
samples, the unmoving root and partial +50, and partial +1 moving from `110 * 1.04` Hz to
`110 + (110 * 1.04^50 - 110) / 50` Hz. `DocsAudioProvenanceGuardTest` classifies the producer as
`DOUGH_DSP`; the executable fence and family counts, rather than prose totals, are authoritative.
On the 2026-12-26 revision run, the isolated first eight-second float render took 0.42 seconds,
down from 2.20 seconds before the block-rate law change. That timing excludes the second
determinism render, WAV encoding and spectrum analysis; it is a cost measurement, not a real-time
device-latency claim.

## Demo and figures

Replay `dev_docs/agents/transcripts/sineloom_partials.yaml`. The spacing-law box evaluates the shared
law at shapes 0, 0.5 and 1. The live box opens audio, exposes smoothed root/ratio/morph/roll-off
sliders, and draws the latest audio-published FLine snapshot. The measured-spectrum box renders the
same offline scene and plots early and late FFTs. Only the live box opens the audio device.
Re-launching it supersedes the old launch scope, replacing its audio patch and four slider
callbacks; stopping it releases the running patch.

The public explanation and playable artifact are integrated into
`public/docs/spectral_examples.md#sineloom-101-continuous-partial-spacings` rather than a separate
oscillator catalogue.
