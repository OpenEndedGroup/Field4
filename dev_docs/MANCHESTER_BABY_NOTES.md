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

- `src/jvmMain/kotlin/afield/lang/emu/I8080.kt`: `I8080.assemble` (labels, EQU, ORG, DB/DW) and
  `I8080Machine` with an 88-SIO on ports 0/1 (`terminal`, `input`) and a memory write trace. All
  documented opcodes except `DAA`; no auxiliary-carry flag. Tested in `I8080Test.kt`.
- `SsemMachine.crt(trace = write)` outlines the written row and the STO row and joins them.
- The page's animation is a `frames {}` loop launched by the runner (`running.mp4`, 8 s at 20 fps);
  in 8 s the N = 36 search does not quite reach its STP.

## Open

- ZX Spectrum screen as an image, AY into the audio engine, CP/M: not started.
- The 8080 has no `DAA`/aux carry, so BCD programs and CP/M BIOS code that rely on them will fail.
