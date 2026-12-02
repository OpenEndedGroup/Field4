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

`AFIELD_REPL_FOOTPRINT_COMPLETION=true` also warms each engine's completion delegate.

## Results (2026-12-02, main 7d0e291537, 16 GiB max heap, macOS arm64)

| N  | retained per engine | build per engine |
|----|---------------------|------------------|
| 1  | 21.0 MiB            | 805 ms           |
| 10 | 22.3 MiB            | 362 ms           |
| 50 | 24.1 MiB            | 245 ms           |

Bare engines, no box bootstrap and no completion delegate, so a real box costs at least this.
250 boxes at 24 MiB is ~6 GiB before any box's own data, which is consistent with the
8 GB heap exhaustion reported at ~250 code boxes (nightly report 2026-12-01, N1201-2).

What dominates at N=50 (1.2 GiB retained by 50 engines):

- Deserialized Kotlin library metadata: `ProtoBuf$Type` 130 MB, `SmallSortedMap$1` 81 MB,
  `FieldSet` 48 MB, `ProtoBuf$Function`/`$ValueParameter`/`$Annotation*`/`$TypeParameter`
  ~110 MB, plus much of the `byte[]` (309 MB) and `Object[]` (142 MB). Each engine's FIR library
  session deserializes the stdlib and Field's own class metadata again.
- Per-engine jar-file-system indices: `FastJarVirtualFile`, `ZipEntryDescription`,
  `ByteArrayCharSequence` ~29 MB, i.e. the classpath index rebuilt per environment.
- Names (`FqName`, `FqNameUnsafe`, `Name`) ~35 MB, duplicated per session.

Snippet history and script variables are negligible for a one-line snippet.

## What would cut it, and why it was not done here

- **Share the library FIR session / deserialized metadata across REPL states.** This is the
  dominant cost, but `K2ReplCompiler.createCompilationState` builds its own environment and
  library session per call; sharing needs compiler-internal surgery (a shared
  `FirSession` for libraries plus per-engine source sessions), with risk around classpath
  changes (`@DependsOn`, Maven jars joining the shared loader) that currently re-fix each engine.
- **Drop the compiler state of idle boxes and rebuild lazily.** Unsafe as is: the
  compilation state holds the FIR history of earlier snippets, which later snippets in the same
  box resolve against; rebuilding would require replaying the box's snippets.
- **Share the jar index** (`FastJarFileSystem`) across environments: smaller (~0.6 MiB/engine)
  and still internal.

The measurement is the deliverable of this pass; no runtime change was made.
