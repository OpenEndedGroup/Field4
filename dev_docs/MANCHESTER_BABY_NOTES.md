# Manchester Baby (SSEM) in Field — notes

From scout card f03b894fe615 (emuStudio, approved 2026-12-07). Nightly 2026-12-10.

## Why not emuStudio in-process

- emuStudio (github.com/emustudio/emuStudio, RELEASE-0.50) is **GPL-3.0**, compatible with Field's AGPL-3.0+.
- Only `net.emustudio:emulib` (plugin API), `edigen` and `cpu-testsuite` are on Maven Central.
  The CPU/memory/device/compiler plugins (`plugins/cpu/ssem-cpu`, `plugins/compiler/as-8080`, ...)
  ship only inside the release `emuStudio.zip` (11 MB; the download crawled at ~15 kB/s that night)
  and are connected through emuStudio's application context. Hosting them means vendoring jars by
  hand, which the pinned-dependency build does not support.
- emuStudio's SSEM stores words bit-reversed (its dispatch table numbers functions 0 JMP, 1 SUB,
  2 LDN, 3 CMP, 4 JPR, 6 STO, 7 STP); Field's core uses the 1948 numbering (bits 13–15, LSB first:
  0 JMP, 1 JRP, 2 LDN, 3 STO, 4/5 SUB, 6 CMP, 7 STP), so binaries are not interchangeable.

## What exists

- `src/jvmMain/kotlin/afield/lang/emu/Ssem.kt`: `Ssem.assemble`, `Ssem.disassemble`, `SsemMachine`
  (`step`, `run`, `writes`, `lastWriteTo`, `listing`, `crt`).
- `src/jvmTest/kotlin/afield/lang/emu/SsemTest.kt`; the highest-factor search of 2^18 takes 3,407,874
  instructions (Kilburn's 1948 run: about 3.5 million).
- Page `public/docs/manchester_baby.md`, transcript `dev_docs/agents/transcripts/manchester_baby.yaml`.

## Open

- Animated CRT while running (redraw `crt()` between `step()` batches from a frame loop).
- Altair 8800 / 8080 + terminal, ZX Spectrum screen, AY into the audio engine: not started. A
  Field-native 8080 core is a few hundred lines; the emuStudio route needs the jar-vendoring
  decision above first.
