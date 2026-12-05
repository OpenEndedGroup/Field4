# Agent Transcript Corpus

This directory is a small, curated corpus of `OperationTranscript` YAML macros for agents. These are examples to copy, run, and adapt when automating Field documents through the backdoor.
For the consolidated testing strategy, start with `dev_docs/testing/TESTING_STRATEGY.md`.

Server macros are the one semantic-automation layer: they change Field state — boxes, properties, frames, graph connections, execution, launch, stop, and undo. Capture (screenshots, output-event collection) is a transport concern, so it lives in the backdoor's own commands (`wait-output`, `output`, `screenshot-box`, `native-screenshot`), run *after* the macro against the boxes it created. The backdoor never grows a second durable op language of its own.

## Running One

From the repository root:

```bash
uv run --project . --group backdoor python tools/field_backdoor.py --json --port 9477 \
  --command 'macro write agent_hello_display --file dev_docs/agents/transcripts/hello_display.yaml' \
  --command 'macro run agent_hello_display'
```

For multi-box construction macros, run without `--selection`. The macro runner maps the first source box to a selection target, which is useful for single-box edit macros but not for blank-canvas construction. These corpus files use stable box ids intentionally.

Use `macro undo <name>` to reverse supported operations in the same session. For an automatic
scratch session, put the write, run and undo commands in one invocation:

```bash
uv run --project . --group backdoor python tools/field_backdoor.py --json --port 9477 \
  --command 'macro write agent_hello_display --file dev_docs/agents/transcripts/hello_display.yaml' \
  --command 'macro run agent_hello_display' \
  --command 'macro undo agent_hello_display'
```

## Capturing output and screenshots

Capture is not a macro op. Run the macro, then chain the backdoor's own capture commands against the boxes it created (referenced by their stable ids). Use `--with-playwright` so the automation browser is attached before capture, making display output visible to the screenshot step:

```bash
uv run --project . --group backdoor python tools/field_backdoor.py --json --with-playwright --port 9477 \
  --command 'macro write agent_hello_display_capture --file dev_docs/agents/transcripts/hello_display_capture.yaml' \
  --command 'macro run agent_hello_display_capture' \
  --command 'wait-output agent_hello_display_capture --kind display --contains "hello from OperationTranscript"' \
  --command 'output agent_hello_display_capture --kind all' \
  --command 'screenshot-box agent_hello_display_capture build/agent-transcripts/hello-display.png --padding 18'
```

`wait-output` blocks until the box emits matching output; `output` returns the collected events in the JSON result; `screenshot-box` writes a cropped PNG (`--no-pan` / `--no-open-outputs` tune the framing). For native graphics windows use `native-screenshot <path>` instead. Run `wait-output` before `screenshot-box` when the shot should include rendered display output — a `macro run` reply can arrive before the browser has painted the output panel.

## Supported Macro Ops

These are `OperationTranscript` ops, applied by `macro run` server-side. `dev_docs/agents/OPERATION_TRANSCRIPT.md` is the canonical vocabulary; the most useful ops for this corpus:

- `create`: create or revive a box by stable id, set `name`, `frame`, and optional `properties`.
- `delete` / `tombstone`: tombstone a box; undo revives it.
- `edit` / `set` / `set-string`: set text-like properties with `from` and `to`.
- `move` / `frame` / `set-rect`: update a box frame.
- `connect` / `disconnect`: change parent-child graph topology.
- `execute`: run a code fragment once through the awaited execution path (output is captured into the run result). If the op carries no `code`, it falls back to the box's stored `code` (or the `property` you name), so a `create` that sets code followed by a bare `execute` runs that stored code.
- `launch`: **the primary execution verb** — launch code as a running job (renderer/compute/draw boxes are all launched); undo stops it. A launch group starts boxes in order and awaits each setup verdict: Kotlin uses the batch path and other runtimes use their execution verdict. Like `execute`, a bare `launch` with no inline `code` runs the box's stored `code` (or named `property`). `launch` fails **loud**: if the target box is absent or its resolved property has no code, the run returns `success=false` with the reason in `errors`/`message`.
- `stop`: stop a running job.
- `wait`: sleep for `millis`, `ms`, or `seconds`; `frames` waits for real `Runloop.frame` advancement.
- `await` / `sync` / `settle` / `wait-pending`: the implemented Field-state barrier. It advances `Runloop` frames until no box reports a currently executing fragment, accounts for tracked launch startup, then settles extra frames. Write `wait: pending`. Runtime-specific work that Field does not track still needs an explicit event wait; the transcript layer does not invent acknowledgements.
- `save` / `save-document` / `save-as`: persist the current (transient) document's live boxes to a `metadata.edn` document at `path` (aliases: `to`, `fn`, `document`). Tombstoned boxes and the synthetic root are excluded; box preambles are regenerated in the snapshot. Awaits the background write (30s cap) so the document folder exists on disk when the op returns. This is how an agent turns an assembled scene into a loadable document.

Capture (screenshots, output collection) is **not** a macro op — it is done with the backdoor's own commands after the macro runs. See "Capturing output and screenshots" above.

## Graphics Topology Rule

Field 4 examples get their `Renderer` from graph topology, not from global state. The renderer box must be launched first, and each graphics example box must be connected as a child of that renderer box before it runs.

Use this sequence for new graphics automation:

1. Run `graphics_renderer_launch.yaml`.
2. Wait for renderer liveness with `wait-native-renderer agent_graphics_context --frames 3`.
3. Create the example box with a stable id.
4. Connect `agent_graphics_context` as parent and the example box as child.
5. Before calling `start(...)` or launching suspend work, capture the inherited renderer with `val r = renderer`.
6. Pass `r` explicitly into async helpers that render or capture.

If a graphics example reports `must pass in a value for context parameter afield.graphics.vulkan.Renderer`, treat it as a broken parent-child setup or a renderer lookup that happened after coroutine context was lost. Fix the transcript topology or capture the renderer before `start(...)`; do not add sleeps or window-system screenshot fallbacks.

For renderer boxes, keep `start(renderer::run)` as the final expression of the launched code. Field uses the returned `Frames` object as the running job; adding logging or setup after `start(...)` can leave a constructed renderer whose frame counter never advances.

### Where the worked graphics examples are

This corpus holds the two *halves* of the topology rule, not a library of graphics techniques. For the techniques — cameras, compute shaders and compute particles, texturing, glTF, render-to-texture, ping-pong buffers, blur kernels, shader `#include` and Lygia, printf and texture-probe debugging, a GPU radix sort, Slang, DLA — read the `canonical_graphics` corpus, a snapshot of a real Field document with ~33 lessons that ran against a live renderer:

- `public/docs/assets/canonical_graphics/LESSONS.md` — the index: lesson name → Kotlin and shader files, the parent chain each lesson needs, and a reverse index from Field API symbol to the lessons that use it. Generated from the corpus and guarded, so it cannot drift from the boxes.
- `public/docs/afield_four_graphics.md` — the same curriculum as prose, with captured native-window images.

Those boxes are read-only reference: they are a saved document, not transcripts. Adapting one into a `create` + `connect` + `launch` transcript is the normal way to build a new graphics scene, and the parent chain recorded in the index is what the `connect` ops need to reproduce — several lessons are producer/consumer pairs (`5. RTT` renders into a texture that `5. draw rtt` samples), so connecting only to the renderer is not enough.

## Finding an example

Browse the [agent transcript gallery](../../../public/docs/agent_transcripts.md) for the maintained
catalogue, descriptions, prerequisites and runnable starting points. The YAML files here are the
source for those starting points. For graphics, use the topology sequence above and the
[canonical graphics lessons](../../../public/docs/assets/canonical_graphics/LESSONS.md).

## Verified in CI — the executing harness

Every transcript in this directory is classified by the FIELD_TEST
`examples.demo-transcript.exec`
(`src/jvmMain/kotlin/afield/examples/DemoTranscriptExecSmokeTest.kt`, run with
`python3 tools/run_field_tests.py --id examples.demo-transcript.exec`). **"Shipping a demo
transcript" now means its box bodies actually execute (or compile) in CI, not merely that the
`code` string round-trips.** This exists because on 2026-07-18 `fn_differentiable_fit_demo.yaml`
shipped with two compile errors in its box body (`Domain(...)` unresolved; an ambiguous `plot(...)`)
and merged — nothing in CI ran the box Kotlin. (`OperationTranscriptMacroSmokeTest` only *applies*
ops and diffs the `code` string.)

The harness classifies each transcript into exactly one of three buckets. The sets in
`DemoTranscriptExecSmokeTest.kt` are the only enumeration — this file used to list their members and
went stale, so read them there:

- **EXECUTE** (pure-compute; no `Window`/`Renderer`): replayed in full through the real
  `OperationTranscript.runMacro` path — the same path an agent uses — and asserted to emit **zero
  error-kind output** and `run.success`. A box compile error does not throw and does not clear
  `run.success`; it surfaces only as an output line with `kind == "error"`, which the harness scans
  for.
- **COMPILE-ONLY** (open a GLFW `Window`/`Renderer`, or a box that depends on a running renderer's
  published context — unsafe to spin a render loop headless in unattended CI): the box graph is built
  with the real create/connect apply path, then each box's Kotlin `code` is run through the real
  macro expander (`applyMacros`), the real preamble machinery (`checkPreambleAndExecute` — which only
  evaluates property-delegate declarations, never a `Window`) and the real K2 compiler
  (`compileSnippetAndWait`) **with evaluation skipped**. This still catches the fn-fit class of error
  (unresolved refs, ambiguous overloads). GLSL shader properties (`vertex`/`fragment`/`compute`) are
  not Kotlin and are not compiled here — they are exercised by the graphics render smokes.
- **KOTLINJS** (the box body is Kotlin for a browser or visionOS head, not JVM Kotlin): compiled
  through the real `KotlinToJsCompiler` via the head profile the box's `// {{ marker }}` selects — the
  identical path a live box takes — and asserted to carry no error diagnostics.

**Adding a demo:** drop the `*.yaml` here, then add its `name` (the file's stem) to exactly one of
`EXECUTE`, `COMPILE_ONLY` or `KOTLINJS` in `DemoTranscriptExecSmokeTest.kt`. An unclassified
transcript fails the test on purpose. Choose EXECUTE when the boxes are pure compute and safe to run
to completion headless; choose COMPILE-ONLY when a box constructs a `Window`/`Renderer` or launches a
render loop; choose KOTLINJS when the body is shipped to a head.

Then **write its entry on the public index**, `public/docs/agent_transcripts.md`, under the section
whose `verified-by` marker matches the bucket you chose. `checkAgentTranscriptIndex` fails the build
until you do, and the classification you pick here is what it checks the page against — see
`dev_docs/agent_transcript_index.md` for the contract and for why that page is hand-written rather
than generated.

## Starting points and the docs gallery

Each transcript here is also **materialized into an openable Field document** so it can surface as a
"Starting point" on the welcome screen (and its search) and in the public
[Agent transcript gallery](../../../public/docs/agent_transcripts.md). The materializer
(`src/jvmMain/kotlin/afield/examples/AgentTranscriptMaterializer.kt`) builds each transcript's box
graph with the structural ops only (no `launch`/`execute`, so no GPU) and saves a pristine document
into `public/docs/assets/agent_transcripts/<name>/`. Transcripts stay the single source of truth —
**never add a `save` op to a transcript** to make this happen; the materializer performs the save out
of band, and its output is deterministic (an async-injected empty `preamble` is stripped, and the
per-launch `history_metrics.edn` is dropped) so the committed bundle does not churn.

The materialized documents are committed. Regenerate them after changing a transcript:

```bash
uv run --project . --group backdoor python tools/field_backdoor.py --json \
  --command 'run-jvm-main afield.examples.AgentTranscriptMaterializer --arg '"$PWD"'/public/docs/assets/agent_transcripts'
```

The FIELD_TEST `examples.agent-transcripts.materialize` re-materializes to a temp dir and **fails if
the committed bundle is out of date** — or absent entirely — so a transcript edit without a regenerate
is caught in CI. `./gradlew checkAgentTranscripts` is the same guard inside `check`.

### Publishing the frozen outputs

After materialization, the normal incremental docs build discovers new eligible transcripts and
captures their output areas for the gallery's offline viewer. Existing unchanged captures are
reused, so adding one scene does not require replaying the corpus. Eligibility comes from the
execution classification above; native scenes can reuse real retained docs captures.

Follow [Adding a transcript: the routine path](../../OFFLINE_PUBLICATION.md#adding-a-transcript-the-routine-path)
for the authoring, capture, verification and landing checklist. That guide also covers broad
refactors, focused recaptures and diagnosing a scene that remains code-only.

### Documentation pages for a starting point

A top-level `docs:` list names the one or two documentation pages someone with the document open
should read next. Each item is a page relative to `public/docs/`, optionally with a heading anchor,
plus an optional one-sentence `why`:

```yaml
docs:
  - page: drawing_and_notation.md#reading-a-region
    why: "How box code reads the marks inside a region."
```

The materializer writes each item as a docs-redirect guide, `guides/<page>.md`, titled by the page's
H1 (and the section's heading when there is an anchor). The document's Guides panel lists it under
**Documentation** and opens it in the docs pane (`dev_docs/frontend/DOCUMENT_GUIDES.md`). A page or
anchor that does not exist fails materialization, so renaming a page means updating the transcripts
that point at it. Leave `docs:` out rather than listing a page that only mentions the topic.

A transcript that is *not* a self-contained scene makes a broken starting point, so it is listed in
`AgentTranscriptMaterializer.EXCLUDE` and no document is generated for it. Its index entry then must
not offer an `Open ↗` link, and should say in prose why it is agent-only; the index guard checks both
directions.

## Growth Rules

Keep examples small and agent-useful:

- prefer stable ids over generated ids;
- use event waits such as `wait-output` where possible, and reserve fixed `wait` entries for launch-dependent timing;
- for native graphics, launch `graphics_renderer_launch.yaml` first, run `wait-native-renderer agent_graphics_context --frames 3`, and then launch child boxes;
- keep browser capture in the backdoor's capture commands (`wait-output` / `output` / `screenshot-box` / `native-screenshot`), run after the macro — never as macro ops;
- state hardware, Vulkan, audio, and external-service prerequisites in its public gallery entry.
