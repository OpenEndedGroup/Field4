# Box code revision pass

How the published box code — transcripts, starting points, demos, lessons, docs fences — gets
checked and improved, and what an agent revising it is asked.

The compact authoring prompt is [Field box-code house style](BOX_CODE_HOUSE_STYLE.md).
This document holds the detailed revision and verification process.

## What is enforced (the gate)

Literal `getPropertyRaw("fragment")` (and other shader-stage) reads in box code now trip
the `raw-shader-property` rule. The checker asks for typed properties and leaves casts/guards
for review, rather than silently changing their semantics.

- `tools/check_box_idioms.py` flags, and with `--fix` rewrites, the idioms agents keep writing:
  a redundant `val renderer: Renderer = fromContext()` (the renderer box publishes
  `prop<Renderer>(renderer)`), `mesh.push.bindPushConstant("n", { e }) { throw ... }` instead of
  `mesh.n = { e }`, `Box.context.get()!!` (that is `thisBox`, and the box is the implicit
  receiver, so `thisBox.foo` is `foo`; it cannot be spelled `this`), and the spaced `// %-`
  marker. A box alias (`val owner = thisBox`) and a renderer copy in a box that starts coroutines
  are printed as notes: judgement calls for the pass below, not failures.
- Since 2026-12-07 it also enforces three of Marc's standing preferences:
  `qualified-math` (`kotlin.math.cos(x)` is `cos(x)`; skipped for non-constants in a block naming
  `Functions`, `FnRangeMath` or `SpreadsheetEvalHelpers`, whose members shadow the math names),
  `array-literal` (docs pages only, like `list-literal`: a one-line `val xs = doubleArrayOf(..)` is
  `val xs: DoubleArray = [..]`; argument positions are not reported), and `html-table` (a `<table`
  string fails; `idiom-ok: <rule>` in a block exempts it). The KDoc-generated `public/docs/reference`
  pages are exempt from all three. The whole-tree sweep that introduced them went from 349 / 43
  (+5 multi-line declarations converted by hand) / 8 findings to 0 / 0 / 0, across 133 files;
  nine swept boxes from different pages were re-run through the backdoor and all succeeded.
- It reads what git tracks: transcripts, each demo's sidecars, `build.yaml` / `verify.yaml` and
  `document.md` mirror, lessons, and docs fences. A demo's `backups/` and `operations.yaml` are
  history and are skipped. `--fix` on a demo also rewrites its `document.md` fences and digests;
  `./gradlew regenerateAgentDemos -Ponly=<demo>` then refreshes `metadata.edn`.
- `./gradlew checkBoxCodeCompiles` checks top-level transcripts through
  `DemoTranscriptExecSmokeTest`'s existing classification: `COMPILE_ONLY` compiles without
  evaluation, `EXECUTE` replays the transcript (later boxes may need evaluated declarations),
  and `KOTLINJS` compiles for its head. It does not check arbitrary sidecars, docs fences or GLSL.
- Landing runs both over the files the landing changes only (`AFIELD_GUARD_CHANGED_PATHS_FILE`),
  so the existing debt does not block anyone: touched corpus files must pass the idiom checker,
  and touched top-level transcripts must pass the compile/replay guard. Broader execution,
  GPU work and docs captures stay with the smoke catalog and the docs runner (the nightly).
- Whole tree: run either gate with `AFIELD_GUARD_CHANGED_PATHS_FILE` unset and no arguments.
  On 2026-11-27 (base `08b2dc2280`, load ~135) `checkBoxCodeFormat` took 27 s over 1203 files
  and found 0 to format, plus 132 `skipped ... ParseError` lines, which are non-Kotlin `code`
  (Clojure, Lua, Python, RemoteJS, morpho...) and are not failures. `checkBoxCodeCompiles` took
  29m54s over every transcript, with one red: `morpho_circuit_search`, a Runloop-watchdog stall
  of 30.0 s, not a compile error. It moved to `COMPILE_ONLY_HERE`. The earlier reports of ~70
  format and 31 compile failures were already fixed on `main`. The format gate is cheap enough to
  run on every landing; the compile gate costs as much as the smoke sweep, so it belongs in the
  nightly.

## Reading and following an example

Prefer inherited typed properties to `fromContext` when the graph already publishes the value.
Keep resource ownership explicit across asynchronous boundaries. Prefer `markdown` for prose and
measured tables, and FLines for small drawings; retain HTML when the example teaches DOM or needs
an interactive embed. Use collection literals when their element types remain clear.

A short example can legitimately delegate to a substantial helper. When it does, link the helper
class and the method doing the work to their actual reference entries, preferably from the nearby
explanation. Check both anchors. A class-only or source-file-only link does not explain which
operation the example relies on. Put the transformation the lesson teaches in the box: selecting
inputs, iterating, measuring and mapping results should be visible and editable. Name useful
intermediate values so a reader can inspect them. Fold output setup and keep ordinary library
algorithms, native operations and resource ownership behind their public APIs. A later reuse can
stay concise when its implementation is already taught in the same example.

Preserve default results while opening an example. Compare with its previous implementation,
exercise meaningful parameter changes and reruns, and recapture affected figures through the
docs runner. Inspect those captures. The [cellular-automaton pilot](EXAMPLE_MEAT_PILOT_20261113.md)
and the [corpus pass checkpoint](teaching_code_open_implementations/README.md) record this process.
Generated preambles remain owned by their generator.

## Census and rehearsal

`uv run --project . --group backdoor python tools/inventory_box_code.py --out build/box-code-revision/inventory`
reads tracked teaching sources and writes `report.md`, `targets.tsv` and `inventory.json`.
The manifest records box/property locations, content hashes, document groups, exact content
matches, language declarations, generated copies, inline fallbacks and historical exclusions.
Code in YAML fences and metadata-only properties is included. Review counts are occurrences,
not unique programs or promises that every docs snippet executes on its own.

The [first rehearsal](box_code_revision_pilot/README.md) records three review outcomes and real
runtime evidence, including an Alt-Enter declaration/assignment comparison. It also records
the limits of the current census and the verification needed before a larger pass.

The [second rehearsal](box_code_revision_batch_2/README.md) applies existing drawing helpers,
revises lifecycle and fragment comments, and records a formatter repair discovered by replay.

The [first helper-adoption batch](box_code_adoption_batch_1/README.md) starts the editing sweep
after helper implementation: four representative transcripts with native graphics, lifecycle,
mesh and Loris verification. Its checkpoint lists completed and deferred work explicitly.
The [second-pass checkpoint](box_code_second_pass/README.md) tracks addressed finding IDs and
remaining work as further batches land.

## Authoring shader boxes

Use Field's public box language rather than rebuilding it with reflection or persistence APIs.

- Publish inherited context with `prop(name) = value`, or `prop<T>(name)` when the
  [type has to be written](BOX_CODE_HOUSE_STYLE.md); use `@exported` for exported script values.
  A child then reads the value on its implicit box receiver. Prefer that to a cached
  `fromContext` lookup when an ordinary inherited property expresses the relationship.
- Shader sources already have typed inherited properties: `Box.vertex`, `Box.fragment`,
  `Box.compute`, `Box.task`, `Box.mesh`. Write `vertex` / `fragment` in the box, or
  `otherBox.fragment` when reading another shader box. Low-level `getPropertyRaw` casts,
  string dispatch helpers and repeated presence/type guards obscure this contract.
- Define an editable graphics pipeline with `moduleHere { ... }`. Put GLSL in the box's
  shader properties. The macro wires Reload Shader/Alt+R, Update Shader, generated push
  constants, buffers and documentation. Configure the target, sampler/texture resolver,
  blend/depth state inside the block; assigning shader source in that block is overwritten
  by the box's prepared source.
- Add short trailing `//` comments to push-constant members and shader buffer declarations,
  including units, packing and coordinate space. Field carries these comments into Kotlin
  completion. In Kotlin, comment buffer allocation and producer/consumer ownership near
  the allocation rather than leaving a bare byte count unexplained.
- Space the script into preparation, controls, rendering and cleanup. Comments explain
  units, frame ordering, state ownership and artistic intent, not a translation of each line.
  Use Field's formatter and inspect the result; formatting alone cannot add missing context.

For a document pipeline, the intended shape is:

```kotlin
val shader = moduleHere {
    +movie // target, video planes, sampler and depth/blend state
}
```

This is the `video_one` shape: shader properties live on that same box. Consumers should accept a `ModulePointer` or a configuration
hook so the box can own its pipeline; they should not force a document to construct a hidden
`Module`, copy its GLSL through raw property access, and manually install a reload button.

Direct `Module(parameters(...))` remains useful **inside reusable library implementations**,
particularly a pass graph that owns several differently sized RTTs. Keep that boundary clear.
`attachShader` is the adoption API for a module that must remain owned by such a library;
it is not a replacement for `moduleHere` when designing a new editable shader box.
The same distinction applies to `computeModuleHere` and `meshModuleHere`.

### Review before calling an example ready

Inspect its source, not only its screenshot: normal inherited properties; native shader macros
or an explained library boundary; documented push constants/buffers; useful whitespace and
comments; cleanup owned by the launch that created resources. Exercise the ordinary Reload
Shader action in the real document. A custom rerun/reload helper passing is not evidence that
Alt+R or generated Kotlin accessors work.

## Imports

A box is compiled with `intro` (`Boxes.kt`) prepended, so most imports agents write add nothing.
`analyzeBoxImports` (`afield/runtime/kotlin/boxImports.kt`) says of each import whether it is redundant,
unused, needed, or kept for want of evidence, and `formatBoxImports` removes the first two and sorts
the rest; nothing adds an import. Format Kotlin in the editor does this before ktfmt, and the editor
folds the remaining block (`importFolding.js`). For the corpus:

- `./gradlew formatBoxCode --args="--imports [--k2] <files>"` applies it with the other formatting;
- `./gradlew boxImportCensus --args="[--k2] [--out dir] [paths]"` changes nothing and reports every
  import's verdict, the imports boxes keep that the intro lacks (by name and by package), and for a
  package the class names that would clash with the intro and the boxes using them: the evidence for
  growing the intro, which is Marc's call.

`--k2` asks the code-use sidecar for resolution, which is the only evidence that can drop a star
import; it resolves Field's sources but no libraries, so library-heavy boxes keep their stars.

In the pass, imports are a deterministic step before ktfmt, compile-checked with everything else;
the agents never edit them.

## Proposed notes integration and review criteria

The proposed integration is a `code-review` note kind in `tools/docs_notes.py`; that note kind is
not implemented there. The separate first and second review sweeps did run, with their evidence in
[the second-pass checkpoint](box_code_second_pass/README.md). In the proposal, notes come from the checker
above and from a model's reading, and `revise` resolves them: one agent per file, and each
edited box must compile, and run where it can, before its note resolves. The model reading
starts from one question:

**Does this code live-code well?** Can a user quickly edit part of it, rerun all of it or one
fragment, and see the result soon? In particular:

- **Rerunnable.** Running it twice works without hand-unregistering whatever the first run
  registered. Cleanup comes from Field's lifecycle (`RunScope` ownership, a module replaced on
  re-run), not from a teardown block the user has to maintain.
- **Teach the normal API.** `setPropertyRaw` is an escape hatch, and almost always a code
  smell in teaching code. Declare a typed property with `prop(name) = value` or `prop<T>(name)`, assign it by name,
  and let children read the inherited property directly. Raw reads and writes need a specific
  reason to remain. Shortening a raw call is not a successful revision. If a normal task
  requires an escape hatch, report the missing API or convention as a helper idea.
- **The creative values are on top.** A number someone will want to change (a speed, a colour,
  a count) is a named value near the top of the box, or a control, and not a literal buried in
  a lambda deep inside the code.
- **Useful lines can run alone.** For a mutable control captured by running code, a compatible
  `var` redeclaration now updates older mutable backing fields in that Kotlin engine. This is
  implemented by `KotlinInterface2`; the [runtime verification](repl_variable_rebinding/README.md)
  covers retained closures, failed initializers, type changes and engine isolation. Use that
  declaration as the edit point. Immutable snapshots and delegated properties retain their own
  semantics. Show which later mapping or rendering lines need a rerun after an input changes.
  Judge an edit by the time to find the creative value, get feedback and rerun confidently;
  line count is only a clue.
- **Collection literals.** House style uses `[a, b, c]` where a collection literal can express
  the intended type, including list arguments, loop inputs and chained collection operations.
  Prefer it to `listOf(...)`; check inference/overloads in the actual box compiler. Keep a factory
  when its type, mutability or construction behavior is part of the example.
  Run `uv run python tools/check_box_idioms.py --collection-literals --paths <edited files>`
  for every batch; the ordinary landing default still excludes this deferred corpus debt.
- **Terse.** We are trying to convince the user that this is code they can a) discover, b) bear
  to type and c) bear to change. Ceremony counts against it: explicit types the context already
  supplies, defensive lookups of things that are inherited, null checks with nothing to recover
  from, wrapper lambdas around a single expression.
- **Fragments.** Never add a `//%-` break and never remove one; the author placed them. Where one
  is already there, a comment above it says why (what has to have run before the next fragment
  compiles, or which expensive setup the part being iterated on can rerun without).
- **Usually no alias for the box.** `val historyOwner = thisBox` is a smell, though not always
  wrong: where it only saves typing it goes, and so does the verbosity it brings —
  `historyOwner.foo` is `foo`, and where the box is an argument it is `thisBox`.
- **Commented where a reader would stop.** A short comment on what a longer chunk does (what
  the `loop` advances, why a cleanup is owned by the run), and nothing on a line that already
  says it.

Read `BOX_CODE_HELPER_IDEAS.md` first: its **Already in Field** section lists helpers to use
in place of hand-written loops (`breakNext()`, `data(...)`, `FLine.rect`, `structure[name]`,
generated push-constant properties), and its **Declined** section lists proposals not to make again.

The pass should also bring back ideas, as notes rather than edits, for **helpers and
conventions that remove typing**: a pattern that appears in many boxes and could be one call,
a preamble declaration that would make a lookup disappear, a default that would delete a line
from every box that uses it. These go to a human; they are API changes.

The pass edits code blocks only. When an agent finds that a transcript's `description:` (or a
docs page that embeds its code) disagrees with the code, or narrates history, it reports it, and
the run files it as a handoff, which joins the docs revision queue:

```bash
uv run python tools/docs_notes.py handoff "Fix <transcript>'s description: <what>" --scope project --from-page agent_transcripts.md --body-file -
```
