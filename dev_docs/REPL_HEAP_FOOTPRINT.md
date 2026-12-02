# Kotlin REPL heap footprint per code box

Every Kotlin code box gets its own `KotlinInterface2`, which owns a `K2ReplCompilationState`
(its own FIR sessions and `KotlinCoreEnvironment`). This page records what one costs.

## Method

`afield.runtime.kotlin.ReplHeapFootprintProbe` (smoke id `kotlin.repl-heap-footprint.probe`):
one keeper engine warms the shared compiler application, then for each population N the probe
builds N engines, runs `val x = i; x + 1` in each, keeps them alive, and compares used heap after
six `System.gc()` calls with the baseline. The last population's class histogram
(`DiagnosticCommand gcClassHistogram`, in-process) is printed.

```
AFIELD_REPL_FOOTPRINT_N=1,10,50 uv run --project . --group backdoor python tools/run_field_tests.py --id kotlin.repl-heap-footprint.probe
```

`AFIELD_REPL_FOOTPRINT_COMPLETION=true` also warms each engine's completion delegate. Each engine
also runs `x * 10` and checks that it sees its own `x`, and engine 0 compiles a type error that
must come back as a diagnostic. After each population is disposed the heap is measured again
(`leftPerEngine`). `AFIELD_SHARED_REPL_ENV=1` and `AFIELD_COMPLETION_DELEGATES=<n>` turn on the
two experiments below; the probe inherits them from the environment of `run_field_tests.py`.

Real code boxes are measured through the backdoor: one `meter` box that runs
`System.gc()` six times and prints the least used heap, then N boxes each running
`val x = i; x + 1`, then `meter` again (scripts were in the nightly worktree's `.nightly-tmp/`
as `boxes.sh`, `rerun.sh` and `hist.sh`; each is a single `field_backdoor.py` invocation with
`new-box` / `run @last --value ...` commands on a fresh port). A real box pays the box
bootstrap (star imports) and, because the backdoor's `run --value` sets `code`, the K1
completion delegate that every `code` edit warms (`Server.kt`, `warmCompletionAsync`).

Prior measurement: on 2026-10-10 an idle house host held 118 `KotlinInterface2` engines for 126
boxes in 9 GB, about 75 MB per box that had run (memory note `house-host-heap-per-box-compilers`).


## Results (2026-12-02, base main 7d0e291537, 16 GiB max heap, macOS arm64)

### Bare engines (`ReplHeapFootprintProbe`), default settings

| N   | retained per engine | build per engine |
|-----|---------------------|------------------|
| 1   | 21.0 MiB            | 805 ms           |
| 10  | 22.3 MiB            | 362 ms           |
| 50  | 24.1 MiB            | 245 ms           |
| 100 | 23.7 MiB            | 334 ms           |
| 250 | 22.3 MiB (5.8 GiB used) | 283 ms       |

With the completion delegate warmed: 55.8 MiB (N=10) and 49.8 MiB (N=50) per engine.

What dominates at N=50 (1.2 GiB retained by 50 engines):

- Deserialized Kotlin library metadata: `ProtoBuf$Type` 130 MB, `SmallSortedMap$1` 81 MB,
  `FieldSet` 48 MB, `ProtoBuf$Function`/`$ValueParameter`/`$Annotation*`/`$TypeParameter`
  ~110 MB, plus much of the `byte[]` (309 MB) and `Object[]` (142 MB). Each engine's own FIR
  library session deserializes the stdlib's and Field's class metadata again.
- Jar-file-system indices per environment: `FastJarVirtualFile`, `ZipEntryDescription`,
  `ByteArrayCharSequence` ~29 MB.
- Names (`FqName`, `FqNameUnsafe`, `Name`) ~35 MB, duplicated per session.

Snippet history and script variables are negligible for a one-line snippet.

### Real code boxes through the backdoor, N=40 (per box, delta of the `meter` box)

| setting                                         | per box  |
|-------------------------------------------------|----------|
| default                                         | 63.3 MiB (N=10: 85 MiB) |
| `AFIELD_COMPLETION_DELEGATES=8`                 | 43.6 MiB |
| `AFIELD_SHARED_REPL_ENV=1`                      | 30.5 MiB (N=10: 24.5 MiB) |
| both                                            | 10.9 MiB |

Every run box held one K2 engine and one K1 completion delegate (class histogram at N=40: 45
`KotlinInterface2`, 41 `KotlinInterface`). So a run box costs about twice a bare engine, and the
second half is the completion delegate.

All 83 backdoor commands returned `ok` in each setting.

## Experiment 1: one shared K2 environment (`AFIELD_SHARED_REPL_ENV=1`)

`SharedReplEnvironment` (`src/jvmMain/kotlin/afield/runtime/kotlin/SharedReplEnvironment.kt`), off by
default; `-Dafield.kotlin.sharedReplEnvironment=true` is the same switch. Engines with the same base
loader, compile classpath, compiler options and implicit receivers build their
`K2ReplCompilationState` from the constructor, around one donor state's `KotlinCoreEnvironment`,
module-data provider, shared FIR library session and session-factory context. Each engine keeps its
own compilation and host configuration, snippet history (`FirReplHistoryProviderImpl`), message
collector and evaluator. No compiler fork change was needed.

Three things had to be worked round:

1. The REPL's FIR extension captured the donor's host configuration, and so the donor's history
   provider, when the environment was made. The donor's provider is `SharedReplEnvironment.Router`,
   which forwards to the history of the engine compiling now. So every compile and every
   `resolveTypesViaFir` on a shared environment holds one global lock (`entered`): compiles of
   different boxes no longer run in parallel.
2. The module-data provider's `moduleDataHistory` is one list, and every new snippet module takes all
   the snippet modules in it as friends. So between compiles the list holds only library modules,
   and `entered` puts this engine's own snippet modules back for the length of its compile.
3. On dispose, two shared caches still reached the engine (found with the probe's JFR old-object
   trace): `CliScriptConfigurationsProvider.cache` (refined configurations whose refine handlers
   are bound to the engine) and the Java enhancement cache of the shared
   `FirSharableJavaComponents`. `release` clears both, and they refill lazily.

Results:

- Bare engines: 25.2 → 2.1 MiB per engine at N=50, 2.2 MiB at N=250 (686 MiB for 250 engines
  against 5.8 GiB). Builds are faster (173 vs 283 ms per engine at N=250). With completion warmed:
  50.0 → 25.6 MiB.
- Real boxes, N=40: 63.3 → 30.5 MiB per box.
- Per-engine semantics: the probe's own-`x` check and the diagnostic check pass for every engine.
  15 of the 16 K2 REPL smoke tests pass with the flag on, among them variable rebinding, snippet
  declarations, rerun compile cache, bootstrap gate, shadowed names, Wither and spare engines.

What blocks making it the default:

- `kotlin.engine-release.smoke` check C fails with the flag on: a disposed K2 engine (and its K1
  delegate) stays reachable. The two caches above were cleared and it is still reachable; the next
  retainer was not found. Disposed bare engines leave about 2–2.6 MiB each in shared mode,
  against nothing in default mode (three rounds of 50 at N=50: 136 → 300 → 392 → 536 MiB).
- Re-running one real box 40 times grows the heap 3.7 MiB per run with the flag on, but also
  3.1 MiB per run with it off. The re-run growth is a separate leak on main (the 2026-10-10
  note's "one box re-run until OOM"), not caused by this experiment.
- Compiles are serialized across boxes.
- A donor keeps its document's class loader for the life of the JVM (one donor per document loader).
- Diagnostics the environment itself reports (not per snippet) go to the donor's collector.

## Experiment 2: a budget of K1 completion delegates (`AFIELD_COMPLETION_DELEGATES=<n>`)

`CompletionDelegateBudget` (`src/jvmMain/kotlin/afield/runtime/kotlin/CompletionDelegateBudget.kt`),
off (`0`, no limit) by default; `-Dafield.kotlin.completionDelegates=<n>` is the same switch. Every
edit of a Kotlin box's `code` warms a K1 completion delegate, and the delegate passes to the box's
next engine, so a document keeps one per box it has edited. With a budget, only the `n` most
recently used delegates are kept: the least recently used is disposed, and that box's next edit or
completion builds it again (the intro compile, about a second, already off the keypress because an
edit warms it). It touches completion only, never run semantics.

Real boxes, N=40, budget 8: 63.3 → 43.6 MiB per box. With the shared environment as well: 10.9 MiB.

## What would cut more

- Find the last retainer of a disposed engine in shared mode (start from the probe's JFR trace,
  `AFIELD_REPL_FOOTPRINT_TRACE=1`, with several rounds so leaked objects dominate the sample).
- Share the K1 completion delegates' environment the same way, or move completion to the K2 /
  Analysis API path so the K1 delegate is not needed.
- Find the existing ~3 MiB-per-re-run growth of one box.
- Not tried: interning names. They are ~35 MB of 1.2 GiB, and sharing the session removes the
  duplicates anyway.
