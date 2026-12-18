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

| setting                                         | before the retention fixes | after |
|-------------------------------------------------|----------|----------|
| default                                         | 63.3 MiB (N=10: 85 MiB) | 63.3 MiB |
| `AFIELD_COMPLETION_DELEGATES=8`                 | 43.6 MiB | 43.6 MiB |
| `AFIELD_SHARED_REPL_ENV=1`                      | 30.5 MiB | 26.6 MiB |
| both                                            | 10.9 MiB | 7.0 MiB |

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

### What kept disposed engines alive, and the fixes

The probe now has `AFIELD_REPL_FOOTPRINT_HPROF=<file>` to dump the live heap at the end. Shortest
paths from GC roots to every `KotlinInterface2` in the dump (weak `referent` edges skipped) named
these retaining chains. The probe's live keeper engine leads into the shared parts:

1. `K2ReplCompilationState.projectEnvironment` → `MockProject` → extension area →
   `PsiElementFinder` extension point → `FirJavaElementFinder` → the snippet `FirCliSession` of
   whichever engine compiled last → its `FirScriptCompilationComponent` → host configuration →
   compilation configuration → refine handler → that engine. Each compile registers its own
   session as the project's Java element finder and unregisters the previous one, so the last one
   stays. **Fix:** after each shared compile, `entered` unregisters `FirJavaElementFinder` (the
   next compile registers its own).
2. The keeper's snippet session → `FirIntersectionOverrideStorage` → `JavaClassMembersEnhancementScope`
   → `FirSignatureEnhancement.enhancementsCache` (the shared context's `FirEnhancedSymbolsStorage`)
   → another engine's `FirNamedFunctionSymbol` → its `FirSourceModuleData` → session → that engine.
   Java members enhanced for one engine's snippets went into a cache every engine shared.
   **Fix:** each engine gets its own `FirJvmSessionFactory.Context`, and so its own Java components.
3. Fix 2 built the context through its constructor, and the constructor makes a library
   `PackagePartProvider`. The environment keeps every provider it hands out (for
   `updateClasspath`), so each engine left ~2.5 MiB of `ModuleMapping`/`PackageParts` behind.
   A diff of class histograms across disposal rounds showed it. **Fix:** the context is allocated
   without its constructor, and the donor's fields (its package-part provider among them) are copied
   in, with new Java components.
4. Before any of these, `CliScriptConfigurationsProvider.cache` (refined configurations whose refine
   handlers are bound to the engine), found with the JFR old-object trace, is cleared on release.

After these fixes the dump holds only the keeper. Three disposal rounds of 50 engines plateau at
298 / 297 / 285 MiB, where they grew 136 → 300 → 392 → 536 MiB before.

### Concurrency

Shared compiles run on one dedicated thread (`SharedReplEnvironment.dispatcher`), and each takes
the global lock there. Boxes waiting for the environment suspend; they no longer park
`Dispatchers.Default` threads on the lock. `resolveTypesViaFir` (completion) takes the same lock
from whatever thread asks. If a compile is running it waits for it: a stall of up to one compile,
not a deadlock, because a compile never waits for another thread (its refinement handlers only
resolve Maven artifacts and read the document's published classes). A box that is not shared
waits for its document's shared Kotlin boxes to restore before it is given the compile thread, not
inside its refinement: waiting there, on the thread the shared boxes compile on, hung a document with
a shared box on open until each wait timed out (2026-12-17). The probe's
`AFIELD_REPL_FOOTPRINT_PARALLEL=1` builds and runs 50 engines at once. It passes in both modes:
the whole population takes 7 s with the flag off and 6 s shared.

With the flag off, an engine allocates no `Lease` and calls no `SharedReplEnvironment` code. The one
structural difference from main is that its `FirReplHistoryProviderImpl` lives in a field rather
than only in the host configuration: the same single object, reached the same way by the compiler.

### Results after the fixes

- Bare engines: 2.8 MiB per engine at N=250 (824 MiB used for 250 engines, against 5.8 GiB with the
  flag off), with builds at 85 ms per engine against 283 ms. At N=10 it is 8.7 MiB per engine,
  because the donor's warm-up is spread over fewer engines.
- Real boxes, N=40: 63.3 → 26.6 MiB per box, and 7.0 MiB with a completion budget of 8.
- All 17 smoke ids (16 K2 REPL tests and the probe) pass with the flags off, and also with
  `AFIELD_SHARED_REPL_ENV=1 AFIELD_COMPLETION_DELEGATES=2`. That includes `kotlin.engine-release.smoke`.

### Before turning it on by default

The probe and the smoke set pass, but they compile one-line snippets. These are still open:

- Compiles of different boxes are serialized. On a many-core machine, a document that starts many
  boxes at once may take longer to come up (the parallel probe was not slower, but its snippets are trivial).
- A donor keeps its document's class loader for the life of the JVM (one donor per document loader),
  so closing and reopening documents leaves a donor each time.
- Diagnostics that the environment itself reports, rather than a snippet, go to the donor's collector.
- It relies on compiler internals: `K2ReplCompilationState`'s constructor and field names, the
  `Context` fields, and the `moduleDataHistory` list. A compiler uplift can break it. The failure is
  loud (reflection throws when the engine is built), not silent.

My judgement: safe to try as an opt-in, but not yet as the default. It wants a week of real use
with large documents first, and a guard that the reflective fields still exist after each compiler uplift.

## Experiment 2: a budget of K1 completion delegates (`AFIELD_COMPLETION_DELEGATES=<n>`)

`CompletionDelegateBudget` (`src/jvmMain/kotlin/afield/runtime/kotlin/CompletionDelegateBudget.kt`),
off (`0`, no limit) by default; `-Dafield.kotlin.completionDelegates=<n>` is the same switch. Every
edit of a Kotlin box's `code` warms a K1 completion delegate, and the delegate passes to the box's
next engine, so a document keeps one per box it has edited. With a budget, only the `n` most
recently used delegates are kept: the least recently used is disposed, and that box's next edit or
completion builds it again (the intro compile, about a second, already off the keypress because an
edit warms it). It touches completion only, never run semantics.

Real boxes, N=40, budget 8: 63.3 → 43.6 MiB per box. With the shared environment as well: 10.9 MiB.

## The re-run growth was not a leak

Re-running one box 40 times had looked like +3.1 MiB per run with the flags off. That measurement
took its baseline before the re-run box existed, so it charged the box's own engine and completion
delegate (~63 MiB) to the re-runs. Measured properly (class histograms after 10 runs and after 60
runs of the same box, after GC), the heap fell by 43 MiB over the 50 runs with the flags off and by
2 MiB with both flags on. Re-running a box does not grow the heap.

## What would cut more

- Share the K1 completion delegates' environment the same way, or move completion to the K2 /
  Analysis API path so that the K1 delegate is not needed. It is now the larger half of a run box.
- Interning names was not tried. They are ~35 MB of 1.2 GiB, and sharing the session already
  removes the duplicates.
