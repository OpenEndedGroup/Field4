# Docs runner: GPU and UI captures

Use `diffstatic_runner` fences to capture real Field execution. Fence attributes are documented in
[the runner reference](../public/docs/diff-player.md); server lifecycle and capture commands are in
[the backdoor reference](agents/FIELD_BACKDOOR.md). For runner modes and capture ownership see
[capture freshness](docs_capture_staleness.md).

```sh
FIELD_DOCS_RUNNER_MODE=strict uv run --project . --group docs \
  python tools/build_zensical_docs.py --page <page-stem>
```

## Principle

A capture exercises the real code or it does not exist. Do not synthesize, mock, hardcode or substitute
a different implementation to make a capture look right. Fix the feature or capture mechanism, or
omit the capture and explain the limitation. Inspect the actual image or video, not just its build
verdict. A retained capture is evidence from the environment that made it, not evidence that the
current host ran it.

## Choose the surface

- **GPU computation:** `graphics-context=true` creates a renderer parent; capture the actual
  readback or output card. A compute-only window can be black because compute draws no pixels.
- **Native graphics:** `capture="native-window"` captures the renderer. With `video=`, the runner
  uses `record-native` to film that native surface, not the browser window.
- **Box or editor output:** use `capture="box"` or `capture="editor"`; video uses the browser
  recorder. For a live output use `execution="launch"` and wait for its real readiness condition.
- **Editor UI:** `capture="ui"` runs a Kotlin `drive` script with `ui` in scope. Use
  `ui.openEditor(id)`, `ui.press`, `ui.clickSelector`, `ui.waitForSelector` and `ui.shotClip` to
  interact with the real page; add `graphics-context=true` when the UI depends on a renderer.
  Poll for an observable result rather than guessing how long a cold compilation takes.

A renderer is inherited through the box graph. Attach the example beneath the renderer and capture
`val r = renderer` before asynchronous work. Do not block the render thread waiting for a GPU frame.
The [worked graphics lessons](../public/docs/assets/canonical_graphics/LESSONS.md) provide runnable
examples of the normal box API.

### A film that opens on its picture

A `capture="ui"` film records everything its script does. Put a line `// the film starts here` in the script, and what
comes before it (opening an editor, sizing it, waiting for a render) runs first and is not recorded.

A film that loops has to end where it began, and it begins up to half a second before the script's first statement.
`ui.filmStartNanos()` gives that moment as a `System.nanoTime()`. `tour_gpu_graphics.md` uses it to stop after exactly
one turn.

### A long listing a box prints

Text of more than a screenful is unreadable as a picture. Add `text="assets/page/x.glsl" text-from="box:channel"` to
a still's fence, and the same run also saves the code blocks (`<pre>`) that box shows in that channel. A static fence
with `captured-text="assets/page/x.glsl"` then shows the text, selectable, in the page or inside a folded `???` block;
`functions="a,b"` picks single functions out of it. `closures_on_the_gpu.md` does this for a scene's shader.

### The source of a transcript's box

When a figure comes from a transcript, show the code that made it with a static fence that names the box:
`transcript-text="../../dev_docs/agents/transcripts/x.yaml" box="uid" property="compute"` (`code` when `property` is
absent). `from="text"` and `until="text"` pick a run of lines by what the first one, and the one after the last, contain.
The build fails when the box or the text is gone. `field_probes.md` does this for its line counts.

## Prerequisites and retained captures

Build native docs prerequisites with `./gradlew buildDocsNativePrerequisites` when required. Hardware
capture profiles such as `linux-nvidia`, `macos-electron` and `electron` retain their committed
assets when the supported profile is not selected or available; missing retained media is an error.
Component-owned captures may require separate tools or hardware. Their ownership and commands are in
[`docs_capture_owners.json`](docs_capture_owners.json). Never replace an unavailable GPU result with
a CPU stand-in. The [NVIDIA audit](RAY_TRACING_AUDIT.md) describes feature checks and real ray-tracing
capture commands.

Incremental mode can continue after ordinary capture failures; strict and always modes stop by
default. A continued build and a retained old file do not prove the new capture succeeded, and a
failed capture may be omitted from the built page. Read the failure summary and repair the cause;
use `never` only to render HTML from existing assets, not as evidence of execution. Verification
environment failures are reported separately and leave verification incomplete.

The capture digest includes the contents of referenced macro files and the renderer transcript,
not just their names. Direct source references are included, but the cache is not a complete
transitive dependency graph: declare additional `capture-sources` or recapture when an indirect
input changes. Protected profiles still require their supported host.

## Debugging

1. Reduce the case to one fence and its actual shader/source-box inputs.
2. Read `.field-backdoor/logs/*.jsonl` for the execution verdict, compiler diagnostics and the
   exact box; a PNG existing on disk does not prove that run made it.
3. Wait for renderer frames, output, or a DOM condition instead of a fixed delay. If a probe's
   provider suppresses an exception, exercise its steps individually to locate it.
4. Check push-constant names and reflected accessor order: attach the mesh/module before binding
   generated accessors. `ssboSizer` returns `Int?`. Put shader extension directives before
   declarations that depend on them.
5. For video inspect decoded frames. Keep scratch pages and generated files out of the committed
   corpus.

The earlier investigation of a compute-and-draw box's null-cast and its retracted causal diagnosis,
old capture workarounds and original experiments remain in Git. Its 2026 symptom was not rechecked
as part of that investigation and should not be treated as a current prohibition:

```sh
git show 369df6e11bf3:dev_docs/DOCS_RUNNER_GPU_CAPTURES.md
```
