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

Use `macro undo <name>` to reverse supported operations:

```bash
uv run --project . --group backdoor python tools/field_backdoor.py --json --port 9477 \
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
- `launch`: **the primary execution verb** — launch code as a running job (renderer/compute/draw boxes are all launched); undo stops it. Kotlin-only launch groups use the awaited batch path. Mixed or non-Kotlin groups are dispatched individually and do not have that same first-frame guarantee. Like `execute`, a bare `launch` with no inline `code` runs the box's stored `code` (or named `property`). `launch` fails **loud**: if the target box is absent or its resolved property has no code, the run returns `success=false` with the reason in `errors`/`message`.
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
5. In example code, resolve `val renderer: Renderer = fromContext()` at top level before calling `start(...)` or launching suspend work.
6. Pass that renderer explicitly into async helpers that render or capture.

If a graphics example reports `must pass in a value for context parameter afield.graphics.vulkan.Renderer`, treat it as a broken parent-child setup or a renderer lookup that happened after coroutine context was lost. Fix the transcript topology or capture the renderer before `start(...)`; do not add sleeps or window-system screenshot fallbacks.

For renderer boxes, keep `start(renderer::run)` as the final expression of the launched code. Field uses the returned `Frames` object as the running job; adding logging or setup after `start(...)` can leave a constructed renderer whose frame counter never advances.

### Where the worked graphics examples are

This corpus holds the two *halves* of the topology rule, not a library of graphics techniques. For the techniques — cameras, compute shaders and compute particles, texturing, glTF, render-to-texture, ping-pong buffers, blur kernels, shader `#include` and Lygia, printf and texture-probe debugging, a GPU radix sort, Slang, DLA — read the `canonical_graphics` corpus, a snapshot of a real Field document with ~33 lessons that ran against a live renderer:

- `public/docs/assets/canonical_graphics/LESSONS.md` — the index: lesson name → Kotlin and shader files, the parent chain each lesson needs, and a reverse index from Field API symbol to the lessons that use it. Generated from the corpus and guarded, so it cannot drift from the boxes.
- `public/docs/afield_four_graphics.md` — the same curriculum as prose, with captured native-window images.

Those boxes are read-only reference: they are a saved document, not transcripts. Adapting one into a `create` + `connect` + `launch` transcript is the normal way to build a new graphics scene, and the parent chain recorded in the index is what the `connect` ops need to reproduce — several lessons are producer/consumer pairs (`5. RTT` renders into a texture that `5. draw rtt` samples), so connecting only to the renderer is not enough.

## Files

- `drawing_on.yaml`: optional native iPad drawing/voice head, with an editable plan preview and FLine endpoint response. The app, offline save-file reader and tests live in `native/field-drawingon/`. See `public/docs/drawing_on.md`.

- `stereo_rtt_composite.yaml`: desktop-first stereo cubes, resolution chart, editable per-eye-safe FXAA RTT, and optional OpenXR presentation. Launch 1, 2, 2b, 3, 4; the last box owns the render loop. See `public/docs/stereo_rtt_composite.md`.
- `field_vr_ide.yaml`: Field's live frontend in an OpenXR panel, with either-hand rays, two-grip resizing, pinch fallback, and headset keyboard/mouse input. The Quest 3 workflow is headset-tested. Launch 1 then 2; desktop preview is the default. See `public/docs/field_vr_ide.md`.

- `profiling_timeline.yaml`: three editable CPU/allocation workloads plus a capture box. Replay to
  get a checked, latched three-second capture in **Show Profiling Timeline**. Workers stop at the
  end; brush, zoom, inspect a resume, or explore JVM classes and sampled box lines in **Hot code**.
  Flip the vector box's `reuse` flag and
  relaunch the workloads to compare allocation with Field's in-place linalg operations.

- `macro_recorder_stamp.yaml`: the Macro Recorder's replay options from box code: `stamp` saves a
  macro (two `create`s and a `connect`, as the recorder writes them), `copies` replays it with
  `MacroReplayOptions(asCopy = true, offsetY = ...)` three times, `steps` replays it one operation
  at a time. Open the Macro Recorder afterwards to run, rename or delete it from the panel.
- `hello_display.yaml`: smallest useful blank-canvas transcript; creates one box, displays HTML, and can be undone.
- `spreadsheet_tour.yaml`: a bill kept as a spreadsheet in one box (`sheet { }`, Kotlin formulas, a quantity with units), priced by `tax` and `discount` variables in a second box that the formulas read with `box("...")["tax"]`. Run the Rates box, then the Bill box; change a rate and run Rates again, and the open sheet recomputes on the next frame (`public/docs/spreadsheets.md`).
- `actor_relay.yaml`: **boxes as actors** — five relays pass an `Int` token round a ring with `onMessage` and `send`; each hop report is a `Pair` no relay handles, so it climbs to their parent, Ring, which draws a sequence chart and then takes a `sendAndAwait` census it `check`s. Watch the send, ancestor and reply arcs on the canvas (`public/docs/funFeatures.md#actors-message-passing`).
- `nested_workshop.yaml`: **boxes inside boxes** — Workshop ⊃ Bench ⊃ two sketches via `connect … nested: true`; `size` and `sides` inherited through both levels, questions climbing out to Workshop, Plan reading `nested` / `nestedIn` back, and Workshop on two layers with a `layerFrames` position on each (`public/docs/funFeatures.md#nesting`, `layers.md`).
- `spreadsheet_constraints.yaml`: two sheets that solve for their cells with Ceres: a temperature sheet (`=free(100)` Celsius, `=free(212)` Fahrenheit, `B2 eq B1 * 9.0 / 5.0 + 32.0`) where editing either moves the other, and a rectangle held to `area eq 40` and `width le 6`. Run each box; then type into a variable cell (`public/docs/spreadsheets.md#solving-for-cells`).
- `ai4_iframe_hello.yaml`: one Field-served webpage in an output iframe, with a textbox and opt-in AI4 tools for inspecting and driving that live page. Run the host box after opening its starting point.
- `ai4_cold_reader.yaml`: one box registering `cold_read_page` (a docs page at a git revision, with numbered lines) and `report_stall` (one newcomer stall, appended as a JSON line to `build/cold_reader/stalls.jsonl`) so AI4 can cold-read a page; `tools/cold_reader_score.py` scores the stalls against a committed cold-reader ledger (`dev_docs/agents/AI4_COLD_READER.md`). Run the box, then ask its chat, or `agent-task` in the same backdoor invocation, to cold-read a page.
- `waveform_morph_studies.yaml`: nine CPU boxes for pitch-synchronous waveform analysis,
  elastic phase registration, dynamic time warping and audio resynthesis. Set `live = true`
  in box 08 and launch it to steer the note using its XY control. See `public/docs/waveform_morph.md`.
- `orca_hello.yaml`: ORCA in a box output (`orca()`), playing through a returned `PatSynthBank`, with `exposeTools()` so AI4 can read and write the grid. Compiled only: running it opens an audio device, and ORCA plays only in a browser; `run_ui_regressions.py --id orca-io` is its live check.
- `orca_jam.yaml`: one ORCA with four voiced channels and `exposeTools(about = ...)`: AI4 plays it with `orca_write`/`orca_look` while it runs, and its board and tempo follow the chat (`branchState`). Compiled only, like `orca_hello`.
- `orca_duet.yaml`: two ORCAs in one box, `lead` and `echo`, with a `frames { }` loop that copies lead's notes into echo's track and nudges lead's tune from echo's; ends with `synth + frames { }`, so launch it. Compiled only, like `orca_hello`; `OrcaHeadlessTest` runs the same exchange headless and fails if the transcript drifts from `OrcaSoundDocs`.
- `madp_line.yaml`: living strokes (`eachStroke { }` in `afield/ui/notation/StrokeSketch.kt`): each stroke drawn on the drawing layer becomes a `Stroke` with physics points, its own snapshotted code, a `draw { t -> }` drawn on the stroke layer, and a pattern played through `DoughLive.play`. A prism choir lead, five presets ported from the madp line demo (`dev_docs/madp/line.md`), and `draw for me`, which sends three strokes over the page's `notation-scene` message. Compiled only: it needs a page to draw on; `StrokeVerbsTest` and `DoughLiveTest` are its headless checks.
- `madp_ga.yaml`: the madp **GA** demo — interactive evolution of `ColorRpn` programs (`afield/lang/rpn/`, the demo's reverse-Polish colour language, pinned to its interpreter by `ColorRpnTest`) in an `evolveByEye` grid (`afield/study/search/EyeEvolution.kt`): two parents and seven children, click two tiles to breed. Four boxes: the starters, two pairs of the demo's example programs, and a numbers-only breeding rule. Pure CPU, executed. Design: `dev_docs/madp/ga.md`.
- `madp_chargrid.yaml`: the madp **charGrid** demo (`charGrid { }` / `charStream { }` in `afield/ui/output/CharGrid.kt`): box code SETs glyph indices, colours and per-cell CSS into a 40 × 25 grid shown in an output panel that pulls only changed cells; frame mode reruns the block each tick with `PREV`, stream mode runs one suspending program where every `SET` waits a tick; glyphs play dough through `Box.sound`. A plasma lead and six presets (10 PRINT, Life, rain, Glass, spinners, typewriter). Compiled only: the boxes loop until stopped and open the audio device; `CharGridTest` is the headless check. Design: `dev_docs/madp/chargrid.md`.
- `madp_score.yaml`: the canvas as a score (`playScore` / `score { }` in `afield/animation/motion/Score.kt`): a playhead box sweeps the canvas, each box it crosses draws into the lead box's canvas panel and plays dough through `Box.sound`, with `thisRMS` measured per box (`DoughLive.kt`). Ported from the madp score demo (`dev_docs/madp/score.md`). Compiled only: the lead returns a loop that runs until stopped and opens the audio device; `ScoreTest` and `DoughLiveTest` are its headless checks.
- `madp_tetra.yaml`: four CLIP embeddings as a tetrahedron. `mediaSlots { }` (`afield/ui/output/MediaSlots.kt`) holds the inputs (pictures or text, a tray of the CC0 photographs in `public/docs/assets/madp_tetra/`), `embeddingSimplex` (`afield/math/statistics/EmbeddingSimplex.kt`) turns their chord distances into 3D by classical MDS, and `simplexView` (`afield/graphics/three/SimplexView.kt`) draws them in `three { }` with labels, rank flags and a pair table. Ported from madp `tetra.html` / `tetra2.html` (`dev_docs/madp/tetra.md`). Compiled only: running it loads the CLIP towers; `onnx.clip.smoke` and `EmbeddingSimplexTest` are its checks.
- `hello_display_capture.yaml`: same as `hello_display.yaml` but paired with the backdoor capture-command chain (`wait-output` / `output` / `screenshot-box`) documented under "Capturing output and screenshots" — the worked example of capturing a macro's output and a cropped screenshot.
- `polytope_conway_demo.yaml`: one deliberately compact **polytope review box**. It marks two opposite cube faces with different height attributes, selects and applies `kis` only to those faces, converts the authoritative polygon faces to separate `FLine`s, and ends in the on-canvas `threeLines(...)` viewer. Orbit and hover the result; clicking a face reports its output id, transform role, source elements, and resolved height. Its inspection output also exercises the registered data-class visualizers for the transform and its polygon-to-triangle provenance.
- `polytope_conway_gallery.yaml`: the same algebra as **four small boxes, one question each** — the demo set `dev_docs/POLYTOPE_ALGEBRA.md` §6 asks for, and the loadable companion to `public/docs/polytope_examples.md`. (1) an editable Conway-expression contact sheet whose captions are read off the topology, so retyping the expression list rebuilds everything; (2) a topology-only dual whose missing coordinates are shown by two *real* caught exceptions before a realization policy is applied; (3) a selective **and** non-uniform `kis` whose deployed scalar is painted onto pickable output faces; (4) a realization before/after leaving the solver's own diagnostics as the box's final value. Each box names the one line to change. Pure CPU.
- `point_matching.yaml`: BSP-OT one-to-one matching (`matchPoints`, `BspOt2D` in
  `afield/stdlib/bspot.kt`) as three pure-CPU boxes, smallest first. `match_hello` draws a disc's
  600 points matched onto a ring beside the same lists paired by index; `square_to_heart` is a
  **launched** morph loop, matched beside unmatched; `million_pixels` matches every pixel of a
  1024 x 1024 square onto a million points in three discs and paints each pixel by its target.
  The two still boxes execute and the morph is launched for 90 frames and stopped.
- `paint_canvas.yaml`: three pure-CPU boxes that paint and draw FLines through
  `afield.graphics.paint.PaintCanvas` — three strokes that run a brush dry, a flow field of a few hundred
  blended strokes, and a pencil drawing with hatching and chalk. Needs `./gradlew buildPaintNative`;
  without it every box says so and stops.
- `ai4_paint_studio.yaml`: one box that makes the paint canvas a studio for AI4 — an
  `agentExtension` with twenty `paint.*` tools (among them named tools kept between requests, a
  knife, a rag, spatter, and watercolour and ink on paper), canvas and craft context, `/canvas`, `/palette`, `/tools` and
  `/gallery`, and the canvas and the kept tools as `branchState`, so a chat rewind restores both;
  and a Scribbler box whose
  `aiTool("scribble")` paints on the Studio's canvas. The transcript only runs the boxes; painting
  needs a person (or `agent-task --chat-box Studio`) and a provider.
- `stacksl_evolve_studio.yaml`: one box that makes a StackSL search toward a picture a world for
  AI4 — an `agentExtension` with `evolve_*` tools (step, look, propose, watchmaker, fit, configure,
  states, crossbreed, render, guide), context on the search, `/population` and `/sheet`, and the
  population as `branchState`, so a chat rewind rewinds the search and `evolve_crossbreed` can breed
  with a branch left behind. The transcript only runs the box, which renders the target and nothing
  else; searching needs a person (or `agent-task --chat-box Evolve`) and a provider.
- `syphon_bridge.yaml`: three boxes over `afield.io.syphon` (macOS) — list the Syphon servers on the
  machine, publish an animated picture as "Field pattern", and receive it back through Syphon into
  a `display`. Needs `./gradlew buildSyphonNative` (Xcode); compiled, not evaluated, by CI.
- `syphon_gpu.yaml`: a renderer, a RenderToTexture published with `followOnGpu` (GPU copy into an
  IOSurface, no readback) as "Field GPU", and a Syphon client drawn as a texture over the window.
- `stippling.yaml`: two pure-CPU boxes for `stippling.kt`. `stipple_hello` turns a shaded-sphere
  `Img` into 6000 evenly spaced dots in two statements; `stipple_relaxing` is a launched `loop { }`
  that shows the weighted random start beside one Lloyd step a frame, with `showSignals` plotting how
  far the dots moved.
- `evolving_water_bugs.yaml`: the creature genetic algorithm (`afield.simulation.creatures`) as two launched
  boxes. `water_bug` writes the water-surface `ContactModel` and the fitness in the box and draws the
  champion with its foot score; `ground_crawler` is the same evolution with a floor and gravity.
- `inertial_movement.yaml`: three pure-CPU `loop { }` boxes on interrupted motion, shortest first —
- `staged_project.yaml` — the staged-project starting place (`public/docs/staged_projects.md`): a level on a
  grid behind `level.inspect`/`level.edit`, blockout, traversal and placement stages with a "reachable loot"
  gate, the loot rule as a qualified source, and a corpus box that builds seeded variants with the same stages.
- `matrix_profile.yaml` — the matrix profile page's four boxes (`public/docs/matrix_profile.md`): motifs in a random walk, a malformed beat as a discord, `multiMatrixProfile` finding a gesture and its two channels out of four, and `contrastProfile` finding the shape only the positive examples share.
- `temporal_memory.yaml` — continuing a gesture (`public/docs/temporal_memory.md`): a lab notebook box, CMU modern dance remembered by the oracle (pose strip, signals by take, a live dancing figure), a slider takeover of two oscillators, a Timestral quantile fan, and the dance played five ways with Timestral judging. Boxes 5–6 need the Timestral worker installed.
- `keyframe_editor.yaml` — the keyframe editor page's four boxes: a curve played into a meter, one key of each type, an `onChange` overlay, and key types of its own written with `interpolant(...)`.
- `gesture_to_keyframes.yaml` — a gesture pad's take baked into linked x/y keyframe lanes with `bakeGesture`, and edited lanes sent back to the pad with `setTake`.
- `gesture_paint_replay.yaml` — a pen gesture pad's take (pressure and tilt kept) baked into x/y/pressure lanes and painted from them with `PaintCanvas.gesture(x, y, pressureLane = ...)`; a second box paints one take four ways to show what the recording drops.
  no Window, no Renderer, all **launched** rather than executed. `inertial_hello` is five
  declarations and a `showSignals` call: the least you can write and see `inertialTo` work.
  `inertial_vs_restarting` adds a `startAt` per frame, so the restarted arm and the re-solving one
  are one line apart. `movement_playground` chases an XY pad through `MovementState` on live
  sliders, against a ghost with the smoothing off. Worth copying for the shape as much as the
  subject: no `AtomicReference` (the Framer runs one coroutine at a time, so control callbacks and
  the loop share plain `var`s), `showSignals` for anything that is a signal over time and `FLine`s
  only for the path, which is geometry. The library is `afield/stdlib/movement.kt` and `inertialTo`
  in `afield/stdlib/interpolants.kt`.
- `studies_rings.yaml`: a study defined by one box and driven by two children: `rings` makes a `SourceFramesStudy` of its `rings` property and calls `registerStudyTools("Rings", …)`; `change it` publishes a SetNumbers revision per run (warmth flips) and shows it over its parent; `try things` sweeps the ring count and holds two variants unpublished. Pure CPU. Companion to `public/docs/studies.md`.
- `two_box_context.yaml`: creates two boxes, connects them, and runs child code that depends on graph context.
- `gp_instruments.yaml`: **Gaussian processes as tuning instruments** — a `GpOptimizer` fitting a curve's three dials to a target in thirty tries, a `GpPreference` A/B loop over a rosette driven by two buttons, and the same loop against a simulated judge whose favourite walks to its hidden ideal.
- `gp_drawing.yaml`: **Drawing with Gaussian processes**, to play with — a closed loop through six draggable pins (periodic kernel, no seam), four 1-D measurements with length-scale and noise sliders, and a 2-D field's mean, draws and standard deviation. Companion to `public/docs/gaussian_processes.md`.
- `graphics_renderer_launch.yaml`: creates the reusable `agent_graphics_context` renderer box, launches it with `start(renderer::run)`, prints `agent graphics renderer ready`, and waits three Runloop frames. Run this before child Field 4 graphics transcripts.
- `field_ui_browser_texture.yaml`: self-contained recursive graphics proof and puppet-browser starting point. A hidden Electron window opens the same Field document, transfers accelerated offscreen IOSurfaces into the JVM, and a Vulkan mesh samples the stable resident texture. The native window's mouse and keyboard control Chromium, `browserControl` publishes the full navigation/input/JavaScript/CDP interface for experimentation, and the launch performs a page-to-Field-to-JavaScript promise round trip. Start Field normally, then run the renderer box before the connected panel box.
- `youtube_mouse_keyboard_browser.yaml`: the direct desktop-input puppet-browser starting point. It opens a full YouTube watch page into a matching 1280×720 native window and routes that window's mouse motion/buttons/wheel plus physical keyboard, modifiers, and text input straight into Chromium. There is no OpenXR or controller stand-in: click the EU consent controls, use the search field, and operate the player as an ordinary browser. Electron keeps page audio live.
- `youtube_kaleidoscope.yaml`: the deliberately excessive native-compositing proof. It accepts the EU consent page and starts a real YouTube video through the puppet JavaScript bridge, then samples the fully composited Chromium tab across 224 independently animated Vulkan triangles. The vertex stage opens moving cracks; the fragment stage folds, mirrors and chromatically separates a different region of the browser texture in every shard. Its public walkthrough and live docs capture are in `public/docs/puppet_browser.md`.
- `webrtc_shader_jam.yaml`: the classroom shader jam. One box publishes a fragment shader with `webrtcSink` (an `ElectronRTTView` captured into WebRTC), the other shows `webrtcPublishers()` as buttons and samples the picked stream with `webrtcSource` on a quad in the renderer window. Uses aaaframe's ShaderTrinket network after `WebRTCNetwork.join(url)` (Field signs in through its own window and remembers the class), else Field's own relay, where the receiver shows its neighbour. Needs the Field Electron app; design and live checks in `dev_docs/WEBRTC_SOURCES_SINKS.md`, page `public/docs/webrtc.md`.
- `youtube_vr_browser.yaml`: the product-facing puppet-browser starting point. It opens a full YouTube watch page at 1280x720, maps it without distortion onto a 1.6m × 0.9m quad 1.7m ahead, and renders the scene once per eye. The OpenXR controller ray handles the EU consent screen and player controls, its thumbstick/trackpad scrolls, physical keyboard events remain available, and Electron keeps Chromium audio live. Without a headset, the same scene is mirrored side by side and the mouse stands in for the controller.
- `splat_sequence_streaming.yaml`: plays a directory of PlayCanvas `.compressed.ply` frames as 4D video — fifteen sources a frame in a ring around the viewer, decoded straight into one GPU buffer, with a scrubbable play head. Needs a graphics parent, so run `graphics_renderer_launch.yaml` first; needs your own frames, and says how to make them if the directory is missing.
- `splat_shader.yaml`: the madp splat-shader demo on Field's Gaussian-splat renderer — a renderer, a passthrough on the icosphere shell, six of the demo's per-splat GLSL inserts, one on each of its six procedural clouds, and scanlines on the committed ToyCar `.glb` (`SplatSet.fromGltf`, one disc per vertex). The gravity well box has the demo's trail mode on. Each box's compute tab is the insert between `#include "splat/insert"` and `#include "splat/end"`, handed to `SplatShader` (`afield/graphics/scene/fabricated/`), which runs it in a compute pass ahead of the depth sort so the sort sees the moved splats. Builds its own `Window` + `Renderer`; launching a box replaces the cloud showing. Capture with `native-screenshot <path> --uid splat_renderer`.
- `mega_texture_wall.yaml`: a directory of images as one instanced wall, behind a *real* virtual texture — the fragment shader measures its own screen footprint from the UV derivatives, asks for that resolution through a feedback buffer, and the CPU decodes, caches and evicts to serve it. The CPU is told nothing about the scene; fly in and the 15×7 base pages are replaced by full 1920×798 source frames ahead of you, fly out and they are evicted. Each arrival fades in over the page it replaces, or over the image's mean colour if it had none (`config.crossfadeFrames`). Worth reading for the *shape* as much as the subject: the wall's geometry is arithmetic on `gl_InstanceIndex` with no vertex buffer at all, the shaders are box properties with `{{ mega.all }}` interpolated into them, and the Kotlin is five lines plus a camera. Needs a graphics parent, so run `graphics_renderer_launch.yaml` first, and point the `folder(...)` line at your own images. Flip `showResidentLevel` in the fragment shader and reload (alt-r) to watch residency directly. The library is `afield/four/texture/mega/`.
- `afield_four_traditional_triangle.yaml`: creates a graphics child box for the stable backdoor graphics parent `agent_graphics_context` and draws a native Vulkan triangle.
- `variable_width_strokes_gpu.yaml`: the same shape of child box, drawing two swept-circle strokes (`sweptCircleStroke`) tessellated into one `Mesh`; the GPU figure on `public/docs/fline_examples.md`. Run `graphics_renderer_launch.yaml` first.
- `keyframe_autosweep.yaml`: a self-contained overnight sweep of a keyframe space — a renderer, a rig whose live state is ten `KeyframeScope` lanes, the sweep itself (twelve renders at ~8,300/hour, each a random blend of two or three saved keys, sometimes extrapolated past the hull), and a morning box that reads the archive back with no renderer at all. Every render leaves a directory holding a still, a short mp4, the blended key as ordinary key JSON, and a manifest of which keys went in at what weight. Builds its own `Window` + `Renderer`, so run it on its own rather than under `graphics_renderer_launch.yaml`. Companion page `public/docs/keyframe_autosweep.md`; the same layer with assertions on the pixels is `tools/run_field_tests.py --id keyframe.sweep.smoke`.
- `syphon_zero_copy_receive_smoke.yaml`: macOS, either Vulkan driver. `field_syphon_probe` publishes a known pattern from another process; `SyphonClient.texture()` imports the IOSurface without a copy, a shader samples it into a RenderToTexture, and the box checks exact pixels (colour order, orientation), a re-import on a size change, and zero CPU copies. Needs `./gradlew buildSyphonNative`. Prints `syphon-zero-copy PASS`; run it with `AFIELD_VULKAN_DRIVER=moltenvk` too.
- `iosurface_ring_roundtrip_smoke.yaml`: macOS, either Vulkan driver — both IOSurface paths end to end. `FieldRTTStreamer` renders a known colour into the real `field-encode` ring, the box checks each ring IOSurface on the CPU, then hands slot 0 to `MacExternalBrowserSurface` as a Mach port and checks the resident image. Builds its own `Window` + `Renderer`; needs `native/field-encode` built (`swift build -c release`). Prints `iosurface-ring PASS`. Run it once with `AFIELD_VULKAN_DRIVER=moltenvk` as well as on the default KosmicKrisp, since the two take different routes (`dev_docs/KOSMICKRISP.md`).
- `linalg_thumbnails_demo.yaml`: four blank-canvas boxes that evaluate a `vec2`, `vec3`, `mat3`, and `mat4`; on execute each box's output shows the terse text head plus the inline SVG thumbnail `ValueVisualizer` draws (auto-scaled arrow for vectors, isometric for `vec3`, diverging heatmap grid for matrices).
- `wfc_worked_example.yaml`: eight independent pure-CPU **Wave Function Collapse** boxes, one per section of `public/docs/wfc_examples.md` — hand-authored adjacency (`wfcRules { }`) with both phases pinned via `solveWithRetries`' `prepare` block, the simple-tiled model learned from a generated terrain image (printing the band histogram that shows the learned weights dropping the water bands, and the sand-boost that restores them), an eight-tile edge-socket circuit set, the overlapping model with and without the `forceTile` ground constraint, von Neumann vs Moore on diagonal stripes (473 breaks against 0), the collapse sampled through `step()` into `waveToImg` / `possibilityCountImg` frames, and both `FloatArray` paths (`sliceIntoUniqueTiles2D` / `sliceIntoOverlappingPatterns2D`) ending in iso-contour `FLine`s, and the solver's own inline `ToHTML` view of a 45%-collapsed solver beside a contradicted one (three one-pixel-per-cell panels — possibilities left, entropy in nats, tiles decided — each captioned with its colour scale). No Window, no Renderer; every box prints the numbers the docs page quotes.
- `alife_worked_example.yaml`: **spatial artificial life** as twenty boxes, two per section of `public/docs/alife_examples.md`. Ten measuring boxes, pure CPU, each printing the numbers the page quotes — Conway's Life against the glider's exact `(1, 1)` displacement and the R-pentomino's textbook peak, rule 90 against Pascal's triangle mod 2 from Kummer's theorem, a cyclic CA against its closed-form advance fraction, Gray–Scott's regimes separated by isoperimetric ratio with two controls that pattern not at all, Lenia's discrete limit bit-identical to the integer Life stepper, boids and Physarum against twins with one interaction switched off, DLA's mass dimension against an Eden cluster and a uniform sprinkle, the Koch snowflake's exact closure/length/area identities, and the three bridges out. Then a band of ten `*_moving` boxes: the same systems as time evolutions through `Box.animateEvolution`, each a schedule (steps, seconds, ramp) plus a way to draw the state, with the step counter burned into every frame. Those ten must be **launched**, not executed — a `Frames` that is only built never runs, so executing one is a compile check and nothing more. Each band is also on a layer of its own, `measure` or `moving` (both keep `default`), to solo in the layers panel. No `Window`, no `Renderer`; EXECUTE-bucket in `examples.demo-transcript.exec`.
- `dynamic_graph_systems_examples.yaml`: **time-varying point-and-edge systems** as six boxes, one per section of `public/docs/dynamic_graph_systems_examples.md`. Four measuring boxes, pure CPU, each printing the numbers the page quotes and `DynamicGraphSystemsTest` asserts — all six `DynamicGraphSystem`s over one 220-point disc separated by the exact fraction of their edges that close a triangle (0.0 % for flowline advection, 100 % for the local tangent fan and for alpha-event collapse) together with each system's peak weight against the shared ceiling; both decay laws against their closed forms at 1, 4 and 120 steps plus `ttl` expiring an edge that is still at its ceiling; hysteresis against an `rExit == rEnter` control arm that creates 1.80× as many edges and loses 7.9× as many; and a `minWeight` cut of 1.2 recovering exactly `[240, 22, 22, 22]` — the background mesh and the three co-moving clusters — with zero edges crossing a group boundary. Then two `animateEvolution` boxes, `dgs_breathing` and `dgs_morphogenesis`, which must be **launched**, not executed: a `Frames` that is only built never runs. The breathing one is the family's clearest demonstration — the cloud never moves, so every edge that appears is the anisotropic metric turning, and the control panel beside it has its clock pinned at zero and holds exactly 590 edges for all 420 steps. No `Window`, no `Renderer`; EXECUTE-bucket in `examples.demo-transcript.exec`.

- `autodiff_worked_example.yaml`: **automatic differentiation** as five pure-CPU boxes, one per layer of the AD stack. `autodiff_basics` differentiates one expression three ways that must agree (reverse-mode tape, second-order forward-mode `Dual2`, and a central-difference oracle) and plots f, f' and f'' from a single sweep, plus the exact 2x2 Rosenbrock Hessian. `autodiff_optimizers` walks the same Rosenbrock valley with SGD+momentum, Adam and L-BFGS and plots log10 loss - the line-searched method plunges past 1e-24 in ~42 iterations while the first-order ones are still crawling near 1e-3. `autodiff_fn_fit` is the Field-specific bridge: the SAME `fitGradient()` call once with the historic finite-difference gradient and once with `gradient = FnGradientMode.EXACT`, which re-interprets the `Fn` graph in AD arithmetic - same optimiser, lower RMSE, a quarter of the loss evaluations - and asks `exactFitRefusal` why a saw-based seed is refused. `autodiff_ik` solves inverse kinematics on a four-link `FLine` chain and shows the rest pose, the solved pose and a smoothness-penalised pose in three panels sharing one window. `autodiff_pack` packs twelve discs by descending a `relu(overlap)^2` hinge, before and after. No `Window`, no `Renderer`; EXECUTE-bucket in `examples.demo-transcript.exec`. Committed captures of all five box outputs live in `public/docs/assets/autodiff/`; the layer itself is documented in `dev_docs/autodiff.md`.
- `recstl_playground.yaml`: a one-stop, drag-in **RectSL playground**. Builds a "window + renderer" parent box and a child "recstl" box connected beneath it; the child compiles a `#rectsl` snippet, draws it live in the on-screen window, and publishes a `controlGroup("transport")` in its output area — `play`/`loop` checkboxes, a `speed` slider, and a `time` scrub slider. Edit the `rectsl` string and re-run the child to change it live; check `play` to loop it, or scrub `time` while paused to freeze on a frame. Requires a GPU/Vulkan window (like `threebox.yaml`); capture its window with a follow-on `native-screenshot <path>` (`--with-playwright`). Because it starts with `name:`/`operations:`, dropping the file onto a Field document is recognized as a transcript and run (write-then-run) — this is the intended "drag in to get started" path.
- `demo_document.yaml`: the showcase canvas behind the docs home page's film (`public/docs/demo_document.md`): connected and nested boxes, a three.js view, an editable FLine view, a renderer streaming into a box's panel (`ElectronRTTView`, frames only in Field's Electron app), a compute shader with a Field probe, a keyframe curve, inline visualizers, a time slider over cue boxes, and `notation` marks on the drawing layer. Requires a GPU/Vulkan window. `tools/feel_bench.py`'s `demo-document` scenario times its replay into a fresh document; `transcript.op` spans attribute the time per operation.
- `threebox.yaml`: self-contained capstone. One transcript builds a three-box particle system on a blank canvas — a renderer box (owns `Window` + `Renderer`, pumps the loop), a compute box (simulates particles into a `buffer_reference` buffer and probes speed via `{% property "fieldProbe" %}`, publishing the buffer as `prop<FrameBufferGroup>(outputPositions)`), and a draw box (reads `outputPositions` and renders). Requires a GPU/Vulkan window. Demonstrates cross-box property publish/read and the `await` barrier between the three launches; the transcript itself produces no image artifact (no screenshot step) — capture its native window with a follow-on `native-screenshot <path>` backdoor command (`--with-playwright`).
- `vision_metal_cube.yaml`: one device-facing box that publishes the animated indexed cube to
  Field4Vision's autonomous Compositor Services renderer. Open **Live Metal** in the visionOS app,
  run the transcript, and watch Field output for `vision-metal shader: Shader installed`. The program
  is retained and replayed when the native client connects, so the transcript may run before or after
  opening the immersive space. A visionOS device or simulator is required for the native image.
- `remotear_start.yaml`: the minimal Kotlin/JS RemoteAR starting place. It creates a KotlinJS
  language root and an editable child with the `// {{ remoteAR }}` profile, launches an asset-free
  animated cube after the runtime topology settles, demonstrates `onStart` / `onFrame` / `onStop`,
  and cleans up on relaunch or Stop. Open
  `/extensions/remote_ar/index.html?debug=1` on the browser or headset to see it.
- `visionos_start.yaml`: the matching Kotlin/JS visionOS starting place. It creates a KotlinJS
  language root and an editable child with the `// {{ visionmetal }}` profile, waits for the runtime
  topology to settle, updates named uniforms on the native compositor clock, and includes a complete
  editable Metal shader in the child's `fragment` property.
  Open **Live Metal** in Field4Vision to see it on a visionOS device or simulator.
- `spin_glass.yaml`: a five-box **2D Edwards-Anderson spin glass**, Vulkan-compute accelerated, on a blank canvas — a renderer box, a "metropolis update" compute box (checkerboard / red-black Monte Carlo over Ising spins with random `+/-J` or Gaussian bonds and cosine simulated annealing, updating in-place `buffer_reference` buffers it publishes as props), a "measure" compute box (probes `vec2(spin, energy)` for every site via `{% property "fieldProbe" %}`, so the stats card's x-mean is the magnetization and its y-mean the energy per spin), and a "lattice view" draw box (a fullscreen triangle whose fragment shader reads the shared spins buffer and colours each cell). Requires a GPU/Vulkan window. Demonstrates a red-black compute update split into two half-sweeps per frame with `computeBarrier()` between them and `computeBarrier(graphics = true)` publishing the finished sweep, per-frame simulation state advanced from a leading `computeTask` "tick", and a `renderer -> update -> measure -> view` publish/read chain. Produces no image artifact itself — capture its native window with a follow-on `native-screenshot <path>` backdoor command (`--with-playwright`).
- `lattice_boltzmann_cylinder.yaml`: a three-box **lattice Boltzmann wind tunnel** (renderer, `ShaderLatticeBoltzmannSystem` published as `lbm`, and a cylinder box drawing a solid disc, walls and dye/inlet stripes into the fluid's control texture). Sheds a von Kármán street within a minute or so. Requires a GPU/Vulkan window; capture it with `native-screenshot <path> --uid lbm_renderer`. Lessons 10/10b of `canonical_graphics` are the same two boxes.
- `fern_iterated_systems.yaml`: the madp **Fern** demo — a renderer and four iterated systems (Barnsley fern, launched; Lorenz attractor; flame-style IFS; Sierpinski triangle), each an `IteratedSystem` whose `compute` tab defines `initParticle` / `step` / `project` / `shouldDraw` / `color` / `pointSize` on top of `#include "points/system"`, plotted into a `PointAccumulation` (additive points, per-frame fade, tone map). Launching a system box replaces the one showing. Requires a GPU/Vulkan window; capture with `native-screenshot <path> --uid fern_renderer`. Design: `dev_docs/madp/fern.md`.
- `particles_sketchbook.yaml`: the madp **Particles** demo — a renderer and seven sketches (boids ribbon, launched; spring mesh; predator wake; bounce house; sine garden; pendulum bloom; vortex brush), each a `ParticleSketch` whose `compute` tab defines madp's hooks `spawn` / `eachPair` / `update` / `draw` on top of `#include "particles/sketch"` (forces, flocking, springs, collisions, links and overlays over a GPU neighbour grid), drawn into a `PointAccumulation` with a `1 - trail` fade. Drag in the renderer window to paint particles in. Launching a sketch box replaces the one showing. Requires a GPU/Vulkan window; capture with `native-screenshot <path> --uid particles_renderer`. Design: `dev_docs/madp/particles.md`.
- `madp_boids.yaml`: the **boids** page — a renderer and seven flocks (murmuration, launched; hawks; fireflies; ink; bait ball; two tribes; conga), each a `BoidSketch` whose code is the page's `flock({...})` spec (kinds, counts, speed limits, field of view, rules, looks) and whose `compute` tab defines `color(Boid)` on top of `#include "boids/flock"`, with `flowAngle` or the custom-rule hooks where a flock uses them. Rules are a GPU rule table walked over one neighbour list per boid; trails are each boid's 121-step history. Launching a flock box replaces the one showing. Requires a GPU/Vulkan window; capture with `native-screenshot <path> --uid boids_renderer`. Design: `dev_docs/madp/boids.md`.
- `gpu_physarum.yaml`: a four-box **GPU Physarum** on the public `TrailField` stigmergy field (renderer with a square window, a slime box building a two-species million-agent `ShaderPhysarumSystem` published as `physarum`, a weather box setting wind, half-life and jitter live, and a reset box). Interleaved amber and cyan transport networks form within a few hundred frames. Requires a GPU/Vulkan window; capture with `native-screenshot <path> --uid physarum_renderer`. Design: `dev_docs/GPU_STIGMERGY_FIELD.md`.
- `forest_fire.yaml`: a three-box **GPU forest fire** (renderer with a square window, `ShaderForestFireSystem` published as `fire`, and a fire-starter box keeping a red and a green ignition point lit). Two trains of ragged rings fill the forest and interleave within about a minute. Requires a GPU/Vulkan window; capture with `native-screenshot <path> --uid fire_renderer`. Lessons 11/11b of `canonical_graphics` are the same two boxes.

- `alife_script.yaml`: **a per-agent behaviour layer for ALife** — sequencing, waiting on simulation
  time, named phases, bounded concurrent sub-behaviours, and steering drives composed from whatever is
  active. Three pure-CPU boxes, a fixed clock and a seeded world, so a run reproduces across JVMs.
- `alife_walls.yaml`: **obstacles, swept collision and routing** for `alife_script`'s `ScriptWorld`.
  One barrier under three `WallResponse`s with the contact counts printed, routed against direct seek
  on a maze, and wall-following. Swept rather than discrete, because a discrete test lets a fast agent
  step through a thin wall between frames.
- `chart_clip.yaml`: **a figure that does not fit inside itself** — the same plot with `clip` on and
  off, and the bounds behind the difference read off the drawn geometry. A panel fits the geometry's
  own bounds, so anything outside the frame shrinks everything else rather than being cropped.
- `chart_primitive.yaml`: **`Chart`, the FLine plot primitive**, one box per thing it is for: one call,
  a DataFrame charting itself, marks that hover and click, and `Chart.expect` drawn as a band with the
  breaking data recoloured. Everything lowers to `List<FLine>` — glyph outlines and SVG, not a raster.
- `completion_rank_at_scale.yaml`: **ranking over the recorded 578-caret corpus**, calling the real
  classifier in process. Box 3 shells out to `tools/rank_weight_lab.py` and wants a spec file a jvmTest
  drops.
- `frame_history_reprojection.yaml`: **temporal reprojection with a debug view that can catch it being
  wrong** — four modes, of which "previous UV" is the only one that shows a constant offset and
  "availability" is the one whose thin red band proves the rule is running. Needs a GPU and a window.
- `keyframe_key_discovery.yaml`: **whether the keyframe browser can show you your own keys** — six
  keys from a real session, browsed under the pattern that session used (which finds two of six, and
  now says so) and under the default. No GPU; each box writes to a fresh temp dir.
- `logging_layer.yaml`: **channels, sinks and the three different rules that select on a channel**,
  read off the live `LogDispatcher`, `ConsoleMute` and `LogStream` rather than described. One word
  selects three different sets of lines, and box 3 makes a real subscriber prove it.
- `midi_clip.yaml`: **a Standard MIDI File written and read back**, plus what ports this machine can
  see and an audition through them. Pure CPU; no device needed to run it.
- `path_tracer_instrument.yaml`: **`display("output", tracer)`**, which until 2026-09-11 produced 376
  bytes of wrapper `<div>`. Six boxes including an integrator swapped live and put back. Needs a GPU.
- `path_tracing_emitters.yaml`: **two lamps in the dark**, with `emitterSampling` flipped every 256
  samples so the two estimators are always compared at the same budget. Needs a GPU.
- `path_tracing_medium.yaml`: **shafts of light through haze**, with `mediumDensity` cycling through
  four values over fixed geometry. Needs a GPU.
- `three_inspector_wall.yaml`: **the three.js output as an instrument** — ruler, section plane and
  explode slider on a wall detail. Its code is `fline_examples.md`'s captured fence, held equal by
  `ThreeInspectorDemoDriftTest` against the materialized sidecar. Promoted from
  `public/docs/assets/three_inspector_demo/metadata.edn` on 2026-10-02.
- `fline_hit_records.yaml`: **what a click on a figure returns** — `Box.inspect` on a wall of panels.
  Promoted from `public/docs/assets/fline_hit_records_demo/` on 2026-10-02.
- `sound_render_path.yaml`: **one beat, three ways of sounding it** — roll, synth stand-in, Dirt
  samples, the per-event fallback and the library search, the companion to `sound.md`. Promoted from
  `public/docs/assets/sound_render_path/` on 2026-10-02; the page's wavs and roll stay there.
- `learned_pen.yaml`: **the learned pen** — the starting point of `public/docs/learned_pen.md`.
  Six pure-CPU boxes on `afield.ai.learning.pen`: `continueWith`, `futuresWith` as small multiples, a
  launched `PenLine` writing on from an editable drawing panel, `Pen.setCell` on one memory cell, a
  launched tip magnifier with next-step ellipses, and a cell-colouring slider.
- `a_pen_that_sees.yaml`: **a pen that sees** — the starting point of `public/docs/a_pen_that_sees.md`.
  Seven pure-CPU boxes on the sensing pens (`PenSense`): what one sees, Michaux hatching and cracks against
  blind twins, a field of lines, the following/joins measures, and two launched drawing panels.
- `teaching_a_pen.yaml`: **teaching a pen** — the starting point of `public/docs/teaching_a_pen.md`.
  Seven pure-CPU boxes on the synthetic corpora and bundled pens: the corpora, each pen alone, one stroke
  in seven hands, the two-hands probe and held cells, a click-to-keep taste box, rounder, a corpus of your own.
- `stipple_sheet.yaml`: **the stipple transport sheet** — the companion to
  `stipple_transport.md`. Loads the committed two-image model and deforms particles and a lattice
  under transport-time, movie-time and step sliders. Pure CPU.
- `lp_curves.yaml`: **linear programs as curves** — the companion to `lp_curves.md`. Every LP route
  over one pentagon (central path, fan, primal-dual, PDHG, ellipsoid, simplex, cutting planes), and a
  launched box that turns the objective while the polygon breathes, and `lp_fan_map`, the fan as a map
  `x(θ, log μ)` drawn as a grid in an editable `threeLines` viewer: drag a corner and the grid is
  recomputed when the drag ends. Pure CPU.
- `lp_curves_3d.yaml`: **linear programs in three dimensions** — the companion to the "In three dimensions" section of `lp_curves.md`.
  A point cloud's hull as an `LpPolytope` with four routes to one vertex (central path, primal-dual,
  simplex along edges, PDHG), and a turning fan of central paths, both in `three { }`. Pure CPU.
- `madp_geometry.yaml`: **the madp geometry toolbox** — `3d.html` as a starting point. Models as
  recipes of triangles in `geometry { }` (`GeometryBuilder`), drawn in a studio-lit `three { }` view:
  ripple terrain, crystal bloom, lathe vessel, knot tube, an animated breathing sheet
  (`animateGeometry`), a fungal tree and a Menger sponge. Pure CPU.
- `frames_lifecycle.yaml`: **a frame loop, from start to cleanup** — the companion to
  `animation_time_model.md`. Runs until stopped, stops itself with `end()`, re-run replaces, and a
  fourth box the reader drives to see which of `.end { }` and `finally` each way of stopping reaches.
  Pure CPU. Moved up from `docs_capture/` on 2026-10-02 to become a starting point.
- `chamfer_everything.yaml`: **chamfer every edge, and find out where it breaks** — a drilled plate
  of bosses whose edges are read off its SolidCraft mesh (`SolidCraftMesh.edges()`), chamfered all
  at once (refused where an outside and an inside edge meet) and then outside-then-inside as two
  features (builds), beside a ladder of eleven parts timed three ways: one chamfer, two, and one
  fillet. Optional SolidCraft bridge; without it the boxes give the build command.
- `fillet_everything.yaml`: **fillet every edge, and check it** — a block rounded on all twelve edges
  at three radii against the closed-form volume of a rounded block (to ~1e-12), the drilled plate of
  bosses that one chamfer cannot take in one fillet, and eleven parts at 1 mm and at the largest
  radius each takes, found from SolidCraft's own refusal. The ladder runs in `go { }` with the
  evaluations off the main loop. Optional SolidCraft bridge; without it the boxes give the build command.
- `kolakoski_euclid.yaml`: **Kolakoski counts, Euclid places** — the word says how many hits a group
  gets, `bjorklund` says where inside it they sit. A flat bar of twelve onsets rolled against
  `euclid(12,24)` at the same density, the same rule run recursively as a branching tree whose level
  sizes are the word's own partial sums, and a `.wav` player pinned to the canvas through
  `customization`. Sample-backed through `showDirtAudio`; falls back to `patVoice` with no library.
- `renderer_browsing.yaml`: **the Vulkan renderer in `column(...)` and `tree(...)`** — a renderer box,
  a triangle module beneath it, and a box that opens the renderer: targets in draw order, modules
  with shaders, bindings and meshes, CPU span timings. GPU. See `dev_docs/INSPECTOR_EMBEDS.md`.
- `browse_embeds.yaml`: **the three inspector embeds**, one box each — `tree(...)` over a data class,
  a `DoubleArray`, a 5000-item list paged 200 rows at a time, object keys and a two-node loop;
  `column(...)`; a **launched** box whose list grows without a re-run; and `logs(...)` filtered to one
  channel. Pure CPU. See `dev_docs/INSPECTOR_EMBEDS.md`.
- `pattern_condense.yaml`: **the shortest way to write a rhythm down** — `patCondense` accepts a
  candidate only by re-parsing and playing it, which is why box 1 draws pairs rather than printing
  strings. Includes the loop closed from audio: samples in, `60(3,8)` out.
- `clojure_box_parity.yaml`: **Clojure boxes doing what Kotlin and Python boxes do**: an error marked
  on the line inside the `defn` that raised, a slider and checkbox whose handlers are Clojure fns or
  atoms, and `(context ...)` reading a parent's property and Kotlin variable. Compile-only here (the
  Kotlin root); `ClojureFieldCoreTest` runs the Clojure half.
- `remotejs_box_parity.yaml`: **RemoteJS boxes doing what Kotlin, Python and Clojure boxes do**:
  `print` and `console.log` beside their lines, an error marked inside the function that raised,
  `display`, a slider and a checkbox whose callbacks run in the browser head, output printed after
  the run, and a Stop that stops `launch(...)` loops. Needs the head the root opens; compile-only here.
- `python_box_parity.yaml`: **Python boxes doing what Kotlin boxes do** — an error marked on the line
  inside the function that raised, and a slider and checkbox whose callbacks are Python. Same JEP
  prerequisite as `python_cells`, and compile-only here for the same reason.
- `python_cells.yaml`: **Python cells under a Kotlin language root**. The root stays Kotlin — the
  toggle swaps a root's *children*. Needs an interpreter with JEP's native library found before Field
  started, which is why it is compile-only here.
- `read_only_session.yaml`: **read-only mode from the inside** — a `saved{}` counter that cannot count,
  and what the flag refuses rather than silently drops. The reason every demo folder says `--read-only`.
- `history_box_story.yaml`: **one box's code across every saved version** — four saved values of
  `sketch` for the history view's This Box list (row click selects a version, Restore puts back that
  property of that box only). Replay into a saving document, not `--scratch`; the waits are the autosave.
- `cuda_particles.yaml`: **a CUDA kernel moving particles that a Field mesh draws** from the same
  Vulkan buffer (`CudaVulkan.sharedBuffer`, `compile`, `run`, `everyFrame`), as in
  `public/docs/cuda.md`. Linux with an NVIDIA GPU, and NVRTC; COMPILE_ONLY in CI, while
  `cuda.interop.smoke` checks the CUDA side on a machine that has it.
- `controls_surface.yaml`: **a performer's control surface** from the `controlGroup` DSL (log-law
  slider, XY pad with keyboard nudges and reset, toggle, text, colour) feeding a live figure, and a
  slider whose callback rebuilds its own group mid-drag without dropping the drag.
- `certified_envelope.yaml`: **a bound no feature can slip between**. An hour-long signal with a
  10 ms glitch that the signal viewer's sampled envelope misses by 0.4956, the same viewer with its
  opt-in certified band (interval arithmetic over `FnFormulas`) catching it, `certifiedRange` with
  witnesses, and what refuses: a `fn { }` lambda, by name.
- `solidsl_inverse.yaml`: **a Solid you can differentiate**, and therefore solve. The exact gradient
  checked against central differences on the spot, an inverse fit recovering three badly-seeded
  parameters, and the failure mode that presents as a converged optimisation: a child swallowed under a
  hard `Union` is dead, because a pointwise `min` hands the whole derivative to whichever child is
  nearest.
- `shadertrinket.yaml`: ShaderTrinket (madp) as a starting point: `shadertoyHere` boxes whose `fragment` is `{{ shadertoy.image }}` plus a ShaderToy `mainImage`, drawing into a `shadertoyCanvas()` the window shows (`afield/graphics/shader/ShadertoyChannels.kt`); a Flat Rings lead, four presets, a camera box (`webcam()` as `iChannel0`), and the jam: Publish (`publishShadertoyCanvas`, over `webrtcPublish`) and Live Stream (`webrtcPublishers()` + `webrtcSource` as `iChannel2`). Compiled only: it opens a window, a camera and the Electron sink.
- `solidsl_gallery.yaml`, `mesh_repair_demo.yaml`, `mqtt_demo.yaml`, `oscquery_demo.yaml`,
  `sonicpi_pattern_demo.yaml`, `dmx_lighting_demo.yaml`, the seven `fieldml_*_demo.yaml`,
  `stacksl_gallery.yaml`, `stacksl_fit_demo.yaml`: generated by `DocumentToTranscript` from the demo
  documents of the same name under `public/docs/assets/`, so each page's demo is a starting point.
  The documents stay where they are, because their bundle and drift tests read them there;
  regenerate the yaml after editing one, then re-add the replay's `launch`/`await` ops.
  `fieldml_afield_four_demo.yaml` also carries a `fieldml-four-renderer` box its document lacks (the
  document expects a renderer from the session), copied from `fieldml_frames_demo`; keep it.
- `stacktrinket_feedback.yaml`: **StackSL with its own previous frame** — the madp StackTrinket
  demo as a starting point (`dev_docs/madp/stacktrinket.md`). A renderer, the pulse ring and six
  feedback presets, each a `stackSL` tab plus one `stackFeedback()` call
  (`afield/lang/stacksl/StackSLFeedback.kt`): a float16 ping-pong with the last frame bound as
  `state`, live edits, and a lowering panel. A jam box publishes its program with
  `webrtcPublish(feedback.picture, "stacktrinket")` and takes a classmate's WebRTC stream as
  `stackFeedback { input("remote", stream) }`, read by `sample1`. Compiled only (native window);
  `StackSLFeedbackTest` compiles all fifteen presets, an input and the fragment shaders to SPIR-V.
- `sorting_networks.yaml`: the four runner fences of `public/docs/sorting_networks_examples.md`,
  fold markers removed, one box each. Regenerate it when those fences change.
- `interaction_nets_lambda.yaml`: **λ-calculus on interaction nets**, three pure-CPU boxes. A term is
  compiled to a net, reduced by local rules, and read back, with every answer checked against a
  capture-avoiding substitution evaluator that shares nothing with it — 25 of 25 named closed terms
  agree, and agree under four different schedulers. One box draws a single reduction as five panels
  whose agent counts go *up* at the duplication rule, which is the whole argument for nets: copying is
  explicit work rather than something β hides. No window, no GPU, no setup. The library is
  `afield/stdlib/lambdaterms.kt` and `afield/stdlib/interactionnets.kt`; the write-up is
  `dev_docs/INTERACTION_NETS_LAMBDA.md`.
- `confluence_grid.yaml`: the same subject in **3D and twenty at once** — five terms by four
  `ActivationOrder`s, all reducing on one beat, in a Three.js viewer in the box's own output panel. One
  pure-CPU box. Strong confluence means a row's four cells take the same *number* of reactions and end
  on an isomorphic graph, so the demo has to lay them out by a structural invariant or the picture
  claims the opposite of the theorem: the final pose is a three-round Weisfeiler-Leman refinement and
  nothing in it reads a node id. Worth copying for two mechanics as much as for the subject — a box
  that animates with its own sleep loop rather than `frames { }` (which gets zero ticks without a
  `Window`/`Renderer`), and repeated `three(channel = …)` calls that stream geometry over the socket
  the first call opened instead of remounting the iframe.
- `four_summary_pyramid.yaml`: a **summarised quadtree over a raster** as one pass chain — three
  moving blobs, a 2x2 reduction pyramid that carries mergeable statistics rather than colour, and an
  overlay that draws each cell's centroid and 1-sigma covariance ellipse. A 2x2 reduction already
  *is* a complete quadtree, so the interesting part is what a cell carries: weight, value mean and
  variance, occupancy, and the spatial moments that give every cell an orientation and an
  anisotropy. Requires a GPU/Vulkan window. Its companion is `four_morton_quadtree.yaml`, and the
  measured version is `tools/run_field_tests.py --id four.quadtree-chain.smoke`.
- `four_morton_quadtree.yaml`: the same three planes of statistics produced from a **moving point
  set** instead of a raster — Morton codes, a sort, node ranges found by bracketing prefixes in the
  sorted array, and then literally the same reduction ladder. Worth reading for the two inversions a
  fragment chain forces: a sort becomes a rank-then-gather because a fragment shader cannot scatter,
  and boundary detection becomes a per-node binary search because it cannot scan or compact either.
  Rebuilt from scratch every frame. Requires a GPU/Vulkan window.

- `imgui_vr_panel.yaml`: **Dear ImGui as an in-VR panel**. A renderer box plus a child box that runs `ImGuiVrPanelDemo` (`afield.examples.four`): an ImGui panel rendered to a texture, mapped onto a world-space `ImGuiPanel` quad, drawn once per eye by `SideBySideStereoTarget`, packed side-by-side, and blitted to the window. The mouse drives the mock controller ray (a real controller in XR); the hit is converted to panel UV and injected into ImGui. On Windows/Linux the same packed image feeds a headset via `OpenXRHmdTarget.copySideBySideToEyes`; macOS previews on the desktop. Requires a GPU/Vulkan window — capture with a follow-on `native-screenshot <path>` (`--with-playwright`). Functional coverage of the pipeline is the `examples.four.imgui-vr-panel-smoke` FIELD_TEST.

## Verified in CI — the executing harness

Every transcript in this directory is exercised end-to-end by the FIELD_TEST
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

- `open_dlss_nr_cubes.yaml`: editable raster cubes/plane, optional native NR, grading and frame recorder.
- `open_dlss_nr.yaml`: optional Linux/NVIDIA native NR image study. An editable animated ink shader feeds source / NR / graded views at 768 × 768 each. The record clip child exports 180 consecutive GPU frames; the source and grade remain usable without weights. See `public/docs/open_dlss_nr.md`.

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

`loris_partial_explorer.yaml` contains complete async analysis/edit/resynthesis boxes and a
two-resolution comparison. It needs the opt-in `./gradlew buildLorisNative` executable, uses
committed public-domain film dialogue, and requires neither an audio device nor the ML server.
CI compiles its boxes without building/downloading Loris; native validation is separate.

Keep examples small and agent-useful:

- prefer stable ids over generated ids;
- use event waits such as `wait-output` where possible, and reserve fixed `wait` entries for launch-dependent timing;
- for native graphics, launch `graphics_renderer_launch.yaml` first, run `wait-native-renderer agent_graphics_context --frames 3`, and then launch child boxes;
- keep browser capture in the backdoor's capture commands (`wait-output` / `output` / `screenshot-box` / `native-screenshot`), run after the macro — never as macro ops;
- add a short comment in this README when an example depends on hardware, Vulkan, audio, or external services.
