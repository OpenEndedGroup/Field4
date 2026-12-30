# Bowed strings: how the model was checked

`BowedStrings` and its parts live in `src/jvmMain/kotlin/afield/audio/synth/Bowed*.kt`; the reader's page
is `public/docs/bowed_strings.md`. This page keeps the measurements and the traps.

## How to measure it

`bowOneString(string, speed, force, position, ...)` in `BowedMeasure.kt` runs one string, its body and the
bow, and returns a `BowedRun`. It judges the last part of the run, after the start-up:

- `slipsPerPeriod`, `slipFraction` (share of the period with the hair sliding), and `slipWidth`, the width
  of the velocity dip at half its depth. Ideal Helmholtz motion has a dip as wide as the bow's distance
  from the bridge, β. `slipWidth` is the one to compare with β. The contact slides for longer, because the
  corner is rounded and arrives over a stretch of time.
- `motion`: `Helmholtz`, `ManySlips`, `Raucous` or `Sliding`, from the slip count and the periodicity.
- `cents` from the note asked for: how fast the first harmonic of the bridge force turns against that note.

`started = true` begins in Helmholtz motion and asks whether the bow can keep it. That is the question
Schelleng's limits answer. `started = false` begins from rest and is harsher near the bridge.

## Numbers

Violin G string (45.1 N, 2.79 g/m), bow at 0.2 m/s, 96 kHz steps, unless it says otherwise.

| What | Value | Over |
| --- | --- | --- |
| `slipWidth` at β = 0.13 | 0.127 to 0.129 (Curve), 0.117 to 0.126 (Thermal) | forces 0.3, 0.4, 0.5 N |
| `slipWidth` at β = 0.08 | 0.073 to 0.096 (Curve), 0.071 to 0.072 (Thermal) | the same |
| `slipFraction` at β = 0.13 | 0.164 to 0.174 | both laws, the same |
| Heavy border of the note region | about 0.5 to 0.7 of Schelleng's maximum | 24 × 24 map, 0.02 to 4 N, β 0.02 to 0.24 |
| Step rate 48 to 384 kHz | slip fraction within 0.005, pitch within 1.5 cents | one bow |
| Flattening near the top | 89 cents at 0.9 N, β = 0.13 | one bow, torsion on |
| Pitch error of the notes `play` makes | median 2.9 cents, 86 of 100 within 5, worst 9.2 (Curve); median 2.0, 96 of 97 within 5, worst 9.4 (Thermal) | MIDI 55 to 88 × velocity 0.2, 0.6, 1, the clean ones |
| Light finger at the middle (`touch` 0.5) | fundamental 40 dB to −16 dB, octave 44 to 47 dB | four strings, 2 s apart |
| Cost | 6 to 7% of one M-series core offline | blocks of 128 and 512 |
| `load` live, audio engine, zero gain | 0.14 to 0.16 | machine busy with other builds |

### Choosing the force of a note

`noteForce` is K·Z·v/β. Each K was tried from rest at velocities 0.2, 0.6 and 1 on MIDI 55 to 88 (102 notes, one
string and body, 0.6 s), counting the notes that do not end in Helmholtz motion:

| K, at β = 0.13 | 0.3 | 0.4 | 0.5 | 0.6 | 0.7 | 0.8 |
| --- | --- | --- | --- | --- | --- | --- |
| Curve | 43 | 33 | 13 | 7 | 3 | 4 |
| Thermal | 4 | 6 | 9 | 11 | 8 | 6 |

So K is 0.7 for the Curve and 0.3 to 0.4 for Thermal, where the slower-starting high K also runs up to 26
cents out. β from 0.10 to 0.15 was tried as well, and nothing did better for both laws than 0.13. The notes that still
slip twice a period, over 0.8 s: 74 and 85 at velocity 1 (Curve); 87 and 88 at most velocities (Thermal).

## Traps

- **Hold the bow's force over the step; don't kick.** Applying friction as an impulse at the step's edge
  gives a false equilibrium in which the string is stuck for good above about 0.6 N. The mode's exact
  response to a constant force over the step (`holdRe`, `holdIm`), with friction solved for the velocity
  at the step's end, has no such state.
- **β at a simple fraction is a bad default.** At 1/9 the modes with a node there are not driven, and more notes
  start badly than at 0.13.
- **Sympathetic strings can make a note quieter.** A D bowed on the G with the open D free is 7 dB quieter
  after the bow lifts than without it: the open string takes the energy. Test sympathy by string energy
  (`energies`), not by output level.
- **A drawn body is far livelier than a plate.** With unit "ears" and 0.12 kg it peaked at five times full
  scale and hit the limiter. `BowedBody.drawn` scales what is heard by 0.3 and weighs 0.4 kg.
- **A harmonic's leftover peaks can belong to another string.** After the finger lands on the middle of the G, 588 Hz
  stays and decays over seconds. It is the open D's second mode.
- **The film guard wants visible change.** `corner.mp4` at 3 s a trip and 30 fps was refused as "nearly a
  still": the lines are thin. 2 s a trip at 15 fps passes.
- **A cancelled Gradle client leaves its daemon queueing.** Interrupting a `./gradlew` that is waiting for a machine
  slot leaves the daemon waiting with this checkout's lock. Ending only the `machine_loads.py hold` helper
  makes that daemon run the tests with no slot. Stop the daemon first, by pid, after checking its working
  directory is your own.

## Not modelled

Bow width, a compliant stick, bouncing, the second plane of vibration, a measured body. Torsion uses cello D
values (speed ratio 5.2, impedance ratio 3.0, Q 34) for all four strings. The thermal law follows Woodhouse and
Galluzzo's 2025 fit; its heat balance is this code's own reduction to six exponentials.
