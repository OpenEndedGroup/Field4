# Live studies: what made them hard, and what was fixed before doing more

> Historical review from 2026-09-26. The examples, tool ownership, packaging checks and open
> work described below have since changed. For the current packager guard see
> `tools/test_conversation_demos.py`; verify other claims against current source and docs.

Written 2026-09-26, after building "Talking a shader into existence" (StackSL) on top of "Talking a
function into existence", and before doing the same for RectSL. Everything below was hit while
building, recording or documenting those two; each item names where it bit.

## How it looks from the outside

**Starting a study takes a ritual.** The StackSL page asks a reader to download a zip, unzip it into
the workspace, open it, launch the window box, run the tools box (in that order), select the program
box and press command/ctrl-4. The function page is the same minus the window. Both pages also carry
the warning "rerun the tools box in the document you want to chat with", because the last tools box
run wins for every open document.

**Live coding from scratch took three boxes and two shader files.** A person who wanted to type
`uv fbm palette` and see it needed a window box (8 lines), a live box (13 lines plus two shader files
carrying the `{{ stack.auto.program }}` template), and a program box. A person who wants an assistant on that
program also needs the 140-line tools box. None of these is discoverable; there is no "StackSL box".
Field's own idiom for a small language, the main-language root (Forth, Nano, FieldML, Morpho, ...),
is not offered for StackSL or RectSL.

**The editor does not tell the truth about StackSL.** `stacksl.js` shows warnings from its own
JavaScript re-analysis. The real compiler's errors ("shadows a built-in", unknown word, a definition
that leaves two values) appear only in study tool results, so a person typing in the program box
sees a window that silently keeps the last program that compiled.

**The card is a wall.** For the recorded aurora it shows 95 sliders labelled `k0`..`k94`, and 9 of its
13 stage tiles are the same psychedelic ramp: a line that ends in a store (`>name`) leaves only the
program's input on top, so the tile shows the input. The same property made the first stage
comparison in the tiles session vacuous (now flagged). Colour literals are three unlabelled sliders.

**The tools are boilerplate in the document.** 140 lines (StackSL) and 198 lines (function) of request
classes and registrations are copied into every document, held equal across copies by generator
scripts. Their descriptions drifted (three still said "CPU reference" after the GPU path landed), and
the Kotlin is compiled by nothing (`AgentDemoRegistrationTest.UNVERIFIED`). The extension story the
pages tell, "a document can teach the assistant a new tool", is real, but it does not need every
default tool pasted into every document to be told.

## How it feels to an agent

**Tools are global by name.** `AgentToolExtensions` keys registrations on the tool's simple name, so
two open study documents fight over `InspectStackSLStudy`. `ToolExecutionContext` carries the
document but not the box the conversation was about, so a tool could not scope itself to "the program
you are talking about".

**The window dies between invocations.** A named document opened by the backdoor, with no browser
page attached, detaches when the client disconnects, and `SessionInformation.cleanup()` disposes
every renderer it owns. Each recorded turn had to relaunch the window. The relaunch then reports
`ok:false`, because the Vulkan loader's informational log arrives on the box's error channel, so
every launch needed `--no-fail-on-error` plus `wait-native-renderer` as the real check.

**GPU evidence has a thread trap.** `StackSLGpuRasterizer` waits for a frame that the main thread
draws; called on the main thread it silently falls back to the CPU and blocks the thread. The card
did exactly that until its render moved to the viewer's own thread.

## What it costs on disk

Every sidecar is written twice: as its file and as a `#afield/file-inline` copy inside
`metadata.edn`, and both get backups. The AI4 chat history is a sidecar carrying every image as
base64, so the aurora document's 4.6 MB chat was rewritten into `metadata.edn` on each save: 127 MB
of `backups/` for five turns. A long agent session on one document is a disk problem.

## What it costs to publish

Each demo grew its own recorder, person-action driver, capture script, packager, transcript renderer
and document generator (five scripts for StackSL, four for functions), all near copies. Their
`--check` modes were gated by nothing until `tools/test_stacksl_conversation.py`; the function
packager's check is failing on `main` today (`conversation.css` drifted from the renderer's CSS).
Opening a recorded example needs "copy the folder into your workspace first", because continuing the
conversation writes into it.

## What to fix, in order

1. Scope tools: `ToolExecutionContext` learns the focused document, box and property; registrations
   may carry a scope, and dispatch picks the registration whose gate passes.
2. StackSL as a main language: children of a StackSL root run as StackSL, with the real compiler's
   diagnostics, a live preview in the box's output, and, under a window, the program live in that
   window. The live box and its shader files move into the library.
3. Study tools as library code, registered once and offered when the conversation is focused on a
   study box. Documents shrink to the window and the program; a document still adds its own tools
   in a few lines. The same for the function study.
4. Opening a study document starts it (window `autorun`), so the reader's steps are "open, talk".
5. Truthful editing: compiler diagnostics for a definition that does not leave one value and for a
   mark named `x`/`y`/`z`/`w`; the editor shows the real compiler's errors.
6. A card a person can read: stage tiles show the value a store line stored; knobs grouped under the
   line and comment they belong to; colours as colours.
7. Storage: large sidecars are referenced from `metadata.edn` rather than inlined.
8. Automation: the loader log is not an error; the backdoor can keep a document's window alive.
9. One conversation-demo toolkit for recording, acting, capturing, packaging and checking, used by
   both existing demos and gated in `checkPythonTools`.
10. Then RectSL, built on all of the above from the start.

## Done, 2026-09-26

1. `ToolExecutionContext.focus` (`Tools.kt#ToolFocus`), set by AI4 for a box chat and by the
   backdoor's `focusBox`; `AgentToolExtensions.register(…, scope, …)` with dispatch to the newest
   registration whose gate passes (`AgentToolExtensionsTest#twoDocumentsKeepTheirOwnToolOfTheSameName`).
2. `StackSLPrograms.kt#installStackSLLanguage`: StackSL main language, `StackSLExecution`
   (diagnostics on lines, follow edits, run = check in) and `StackSLLive` (the live window binding).
3. `StackSLStudyTools.kt` and `FunctionStudyTools.kt`: library tools gated on the focus, one study per
   box under `studies/<box id>` (`SourceStudy.kt#BoxStudies`), guides served by `StackSLStudyGuide`
   and `FunctionStudyGuide`, "Make a Function Study". The four StackSL documents and both function
   documents lost their tools and live boxes; the StackSL starter is two boxes.
4. The StackSL window and program autorun; a function study draws its viewer when the document opens.
5. `StackSLStudy.diagnose`, including a targeted message for a mark named after a lane
   (`StackSLStudyTest#aMarkNamedAfterALaneIsExplained`); the runtime reports on lines as you type.
   Unbalanced definitions are reported by `diagnose`, not yet by the compiler itself.
6. `StackSLOutline.stageProgram`: store lines show and compare the value stored; the card groups
   knobs under their line's comment, offers colour swatches, and reaches every number.
7. `saving.kt#referencesSidecar`: chat histories and sidecars over 256 KB are referenced from
   `metadata.edn`; the function example's `metadata.edn` went from 1.4 MB to 11 KB.
8. `Instance.kt`: only error/warning/printf Vulkan messages reach a box; `AgentOpenDocument.keepRunning`
   keeps a document's windows between automation invocations; `run`/`launch` follow a box's
   `default_property`.
9. `tools/conversation_demo.py` (record, act, pages, zips, checks) replaced five near-duplicate
   scripts; `tools/test_conversation_demos.py` gates both demos (the function packager's drift is
   fixed).

## RectSL, built on the above — 2026-09-27

"Talking a scene into existence" (`public/docs/rectsl_conversation.md`) took the new pieces as they
were: a `rectSL` box property (sidecar `.rectsl`, Monaco language `rectsl`), "Set Main Language:
RectSL" (`RectSLPrograms.kt`), fifteen library tools gated on the focus (`RectSLStudyTools.kt`), a
card, one study per box, a two-box starter that opens by itself, and the conversation toolkit for
recording, acting, capturing and packaging. Three sessions were recorded against the running window.

What building it turned up, and what was fixed rather than worked around:

- **RectSL could not say where anything was.** Its tokens carried no positions, so a problem had no
  line and a rectangle no source. The tokenizer now records offsets, the evaluator the token it
  failed on, and the scene each node as it is made (`RectSLSource.kt#compileRectSLWithSource`): the
  editor marks problems on their lines, and Trace, Timeline and Compare name each rectangle's line.
- **"+y renders downward" was false.** A memory from before the readback fix of 2026-08-28 said so,
  and a docs page named the fit figure's rows upside down because of it. `rectsl.study.gpu-agreement`
  now pins +y up on the GPU, in the window and in the CPU reference.
- **Linear-light blending made faint things loud.** The first recorded turn's 2.5% glows came out as
  maroon boxes, because the sRGB window blends in linear light. The study and the window now draw
  into an 8-bit target and blend on the typed values, as the RectSL gallery and design tools do; the
  smoke pins a 3% wash. The first turn was recorded again.
- **The analysis counted off-wall rectangles as visible**, so a scene whose rectangles had all left
  looked full and `MostlyBlank` could not fire (`RectSL.kt#FrameSemanticMetrics`). Its overlap
  warning also fired on every backdrop and every composed object; the study recounts it between
  objects of comparable size.
- **A page that attached late had no card** — the "not done" item above, which also broke the
  recorder's card clicks. `BoxStudies.show` remembers each card and replays it to a page attaching
  to a live document. A card drawn before its window existed said "CPU reference" for good; it is
  now redrawn once the window is up, and fallback frames are no longer cached.
- **The recorder relaunched a window but not the program in it**; it now starts the study box too.
- **Exports wrote a PNG per frame** and ran at two frames a second; they stream raw frames to ffmpeg.
- **Image captions printed times to three significant figures**, so 17.933 s read "18.0".
- **Alt-key property switching was matched by position** (`BootstrapMonacoInit.kt`); inserting `msl`
  had moved Alt-P and Alt-D down a property. It is by name now.

Not done: `box.display` from library code still needs the box to have run (library code uses
`BoxStudies.show`); only study cards are replayed to a late page, not box outputs in general; the
StackSL compiler itself still prunes an unbalanced definition's surplus silently; the RectSL editor
extension's own diagnostics stay lexical, beside the runtime's real ones.

## Second pass — 2026-09-27

The same questions again, with all three studies landed. This time the evidence was a from-scratch
attempt in a live Field — a new document, a new box, **Set Main Language: RectSL**, a child, run —
and a count over every recorded tool call (`conversations/tool-io/`, 32 turns across the three
studies).

**From scratch still took Kotlin.** A RectSL or StackSL root drew nothing until a box above the scene
held eight lines of window Kotlin, and a scene with no window said nothing about it: its run reported
success and the "no window" answer was swallowed. In the attempt, running that window box — command-return,
the first thing a person tries — left its window at frame 0, where launching it drew. The docs'
"From scratch" section was three steps long because of this, and every starter document carried the
Kotlin.

**Nothing pointed from the picture back to the program.** Trace answers "which line made this" for
the model, as an image; a person had no way to ask it of the window. The score session's third
request was exactly that question, and it cost the model a Trace to answer something a click could
have.

**Most of every Inspect was the knob list.** A RectSL Inspect was 11.6k characters, 8k of them knobs
as JSON objects; a StackSL one 16.8k, 11.3k knobs; and every StackSL edit, patch or number change sent
the whole list again (12–13k per call). The models called Inspect first in every turn and used a
knob index twice in 32 turns.

**The timeline could not be read.** The lanterns' 872 raw events — every part of every lantern
entering, leaving, touching the sky and passing each star — were one line each. Reading them grouped
showed the page's own claim was wrong: the lantern is nine rectangles, not eleven.

**Smaller edges:** a knob after `->fps 30` on the line above was labelled "argument 2 of 2" (the 30
was counted); the backdoor's `screenshot-window`, `editor-open` and `record-*` opened `code` rather
than a box's own property, so a scene's editor came up empty in every capture; the function study
refused a blank revision (`Unknown revision `), which the recorded model sent, where the other two
studies read it as current. A Kotlin compiler exception in the same recording (a local `fun` inside
`with(Functions) { … }`) no longer reproduces.

What changed:

1. **A language root opens its own window** (`LanguageRoots.ensure`): a RectSL or StackSL root with no
   Kotlin gets a `Window` and `Renderer` in its `window`/`renderer` properties when a scene beneath it
   starts, its render loop running as the root's job. Stopping the root or closing the window stops
   the scenes in it; running one reopens it. A root with Kotlin of its own is left to it, and a scene
   that has no window after three seconds says why. The eight starter and example documents lost their
   window Kotlin.
2. **Make a RectSL Scene / Make a StackSL Program** (`LanguageRoots.adopt`): the selected box goes
   beneath a root of that language — made just above it if there is none — gets a starter if it is
   empty, is marked autorun, and starts. With **Make a Function Study** already there, all three
   studies start with one command. The StackSL starter is no longer an empty program.
3. **The editor and the window point at each other** (`RectSLWindowLinks`): the rectangles the RectSL
   editor's line makes — with a group's parts and an array's copies — are outlined in the window, and a
   click on a rectangle puts the editor on its line. A StackSL window can be held at one stage from the
   card, or follow the editor's line (`StackSLLive.wanted`). Every study's Inspect reports the line the
   person's cursor is on (`BoxStudies.personAt`), so "this one" names a line for the model too.
4. **Knobs are one line each** (`k7 L9:32 0.22 keyframes of track four-beats: time`) and edits report a
   count; the timeline names each object once — entering with its first part and leaving with its last,
   touching only objects of comparable size, recurring happenings folded — so the lanterns' 872 events
   are seven lines.
5. The knob count, the backdoor's default property, and the function study's blank revision are fixed.
6. **A run applies the box's language first** (`server/executing.kt#inItsLanguage`). The recorder
   found it: launching a scene the moment its document opened ran the RectSL as Kotlin
   (`Expecting an element`), because the topology watcher had not yet given the scene its language;
   the old window-first recorder had only hidden it by waiting. RectSL and StackSL runs also register
   as running (`currentRunningStates`), so the renderer teardown that follows a closed window stops
   them — it had not seen them — and an autostart no longer supersedes a run already under way.

The lanterns session gained a fifth turn to test the last claim with a model: the person's cursor on
the flame's line (`04a-cursor`), then "make this one glow a little warmer". The model's Inspect
reported the person at line 36, it changed that line's colour and nothing else, and its comparison
showed a dot at each flame (`RectSLConversationExamplesTest#theLanternsThisOneWasTheLineThePersonWasOn`).

Not done, still: the StackSL compiler's silent pruning of an unbalanced definition (the study's
`diagnose` reports it; changing the compiler would refuse programs elsewhere that rely on it); the
window's click reaches `pick` through GLFW, which no automation here can drive without moving the
person's real pointer, so everything after the click was checked by calling `pick` from a box and
GLFW's delivery of the click is untested; run versus launch for a hand-written window box — the
case the language roots now avoid — is unchanged and not understood; and the first attempt at the
cursor action, on a browser page that had just loaded, left the server's record of the selection
empty, so Inspect reported no `personAt`. A second attempt on the same page worked, and the cause of
the first was not found.

### Completion, and what a line shows — 2026-09-27, validating the docs

Trying the StackSL page by hand, `pale` completed to nothing. Both languages' runtimes answered
Field's `complete` request with an empty stub, and the editors' hand-written word tables, which
completion fell back to, had drifted from the compilers: StackSL's described 159 of 314 words, with
`palette`, `fbm3`, `min` and `max` among the missing, and neither offered aliases. They are now
answered on the server from each compiler's own vocabulary and the cheatsheet-derived words guide
(`StackSLVocabulary`, `RectSLVocabulary`), as every other language with a runtime already was.

The per-line pictures the studies render — StackSL stages, RectSL scenes built up line by line — are
now offered back to the editor through a language-neutral registry, `afield.ui.output.LineNotes`, and a
`line-note` request: the completion popup shows the note for the line it opened on, and the note beside
the cursor shows it as the cursor rests. Any language can register a provider for its property.


### The card's controls — 2026-09-27, from the first hand validation

Three notes on the StackSL card. It drew the CPU reference still beside the live preview, labelled "the
model's evidence"; that still is already in the model's replies, and the card now draws it only when the
program does not translate to WebGL. Its sliders were bare `<input type=range>`s; both cards now use
Field's own slider control (`buildSliderHtml` with `send = false`, which `sliders.js` announces as a
`field-slider-input` event rather than sending), and RectSL's time scrubber is one too. And a label such
as `k5 0.2 · 6:1` gave the number twice (the value was beside it) and a line:column no one could read.

A label now says what turning the number changes. StackSL's compiler records the operand each literal
was first taken as (`StackSLDanglingWire.consumedAs`: `mix amount`, `smoothstep high`, `multiply b`),
which is exact, and caught a real reading error the first time it ran: in `uv fbm 0.35 0.9 smoothstep`
the 0.9 is the value tested, not the upper edge. But an animated program is mostly scaling and offset,
and the aurora read as a column of `multiplies`. So the fast model names every knob of a program in
one request, given the program with its comments and each knob's line, spelling and operand
(`KnobNames`); the aurora's 95 came back as `hem drift speed`, `ridge noise y scale`, `horizon
gradient curve`. The operand is the label until the names arrive and stays on the tooltip. Names are
kept by the program's shape (its text with the numbers blanked), so keeping a number never asks again,
and are stored beside the study's revisions, so a demo carries them — which is how the docs captures
show them without a model call. The model's Inspect lists each knob with the same name in brackets, so
the model and the person can both say "the drift speed".

Clicking a label selects the number in the editor (`select-and-edit-box` now takes a column range, and
focuses the editor), so typing replaces it; a line's heading goes to the line.

A RectSL docs capture once hung, never replying to `run` on the lanterns document. Field's half-second
running heartbeats stopped with it, so it looked like the main thread stalling. It passed on the retry,
and on two more lanterns runs under a watchdog set to dump the threads if it recurred (it did not), so
it is not understood. Both the scene's autostart and the `run` had started, and neither had reported,
when the heartbeats stopped. That is the evidence to look for if it happens again.

### Keys on the card — 2026-09-27

The first step of a bridge to the keyframer: **Capture these numbers as a key** saves every knob as a
`KeyframeScope` key (`StudyKeys`, in the study's `keys/`, with `.versions` history), and the card
applies a key or blends between two, in the browser, so the preview follows the drag. Keys are
addressed by knob index plus the program's shape — the same shape the knob names use — so a key
survives **Keep** (numbers change, shape does not) and is offered, disabled, once the text around the
numbers changes. Inspect lists each key with what it would change. The keys render client-side, so
capturing one does not rebuild the card and lose the sliders' unkept positions. Not yet done: sweeps
over keys as variants, a model tool that captures or proposes keys, and animating one number (RectSL
first, whose source already has keyframe quotes).

### StackSL inside someone else's shader: `stack.auto` numbers — 2026-09-27

Steps 1 and 2 of bringing the study's help to embedded StackSL. A slot's numbers compile into a
uniform block of its own (`StackAutoNumbers`: `foo_numbers`, `foo_live` plus 128 numbers, guarded so
an untouched slot reads its literals), so they turn without a recompile. The block is an ordinary
module uniform, so `module.foo_numbers`, keyframe structure targets and the new
`KeyframeScope.stackAutoNumbers(module, "foo")` lanes all drive the same live values, and the box's
**stack.auto numbers** card (`StackAutoCard`) drags them in the real window with the whole host shader.
Its layout is fixed because Field's in-place pipeline update refuses any uniform-block change; a
blank slot declares the same block, since binding a program to a blank slot is the common first update.
Full reloads carry values over (`ModuleRebuild`). The first live run drew black: uniform memory
starts uninitialised, so `foo_live` is now written 0 as modules make their structures. **Render this
function alone** is the separate debugging view, on the study's frame and input.

Not done yet: line notes and completion inside the Kotlin string (step 4), writing numbers back when
the program is built rather than written out (step 3 needs a real region map), observing the host's
own output (step 5), and a model-facing study for a slot (step 6). Ray-tracing stages keep baked
numbers.

Step 4, the same day: completion and line notes inside the Kotlin string (`EmbeddedStackSL`). A string
is StackSL when it starts `#stacksl` or is assigned to one of the box's slot names (`.program =`), found
in the text as typed, so help does not wait for a run. Completion routes through the existing
`complete` request for `code`; line notes through `LineNotes` for `code`, drawn alone on the study's
frame. Checked in a browser: `pal` inside `module.program = """…"""` offers `palette` with its
cheatsheet entry, and the smoothstep line's note shows its stage on the GPU. The editor still colours
a slot's string as Kotlin unless it has the `#stacksl` header: the client does not know slot names.
Also fixed on the way: `computeModuleHere` gave a compute uniform block a graphics `ModulePointer`
accessor, so `module.<block>` did not resolve on a compute module.

### RectSL parity sweep — 2026-09-28

A sweep against the StackSL study and the function study found RectSL level on the shared machinery
and behind on these, now closed. Knob labels are corrected from the evaluator's own record of which
word popped each literal (`RectLangVm.onLiteralTaken`, `RectSLCompiled.takenBy`), keeping the token
guess where it already names that word ("into ->x via *"); numbers in a `material` quote are labelled
by StackSL's compiler. Inspect lists up to 400 knobs, not 80. SetNumbers refuses values the reader
cannot hold. Export estimates from a timed frame and has a `maxMinutes` budget. Trace probes a wall
point. The card can pin the window to a line, or have it follow the editor's. `#rectsl` strings in
Kotlin complete and have line notes (`EmbeddedRectSL`). The page has an "Adding a tool of your own"
section, backed by a new `rectsl.study.document-tool` smoke. The score, tide, ink and tiles demos have
stored knob names; both Knobs tools report them.

Two real bugs came out of it. The RectSL capture hang was a deadlock: `RectSLPrograms.viewer` and
`study` held the box's monitor while resuming the study, which renders on the window's GPU and waits
for a frame the main thread draws, while the main thread, finishing the run's verdict, waited for that
monitor in `ExecutionReports`. Both languages now make their study and card under a private per-box
lock. And the `field-slider-input` event added with the card's Field sliders fired for every slider
whenever controls were laid out, so the RectSL card sent a preview of the unchanged scene that then
held the window (pins and editor edits alike were ignored) and the StackSL card counted every slider
as turned. Only a drag, or a page's own `window.updateFieldSlider`, announces a move now.

### Step 5, the end result: where a module is drawn — 2026-09-28

`afield.graphics.vulkan.ModuleDestinations` finds every place a renderer draws a module, by walking what it draws
— each window's main pass, every target its `others` and `preTargets` reach, and the headset — and
compares by identity; nothing had to be told where the module went. `capture` reads the window's
swapchain (the whole window) or the render-to-texture's first attachment (`readPixelsAsync`; render
targets are made readable by default), as displayed. The numbers card's **Show it in your shader**
uses it; window captures are scaled to 1024 on the long side (a Retina window is 4112 × 2524). Checked
live with one box in the window and one in an off-screen 512 × 512 render target: both captured,
with the host shader's own vignette, and a `uv y` gradient comes out the same way up in both.
Render targets are readable by default (`colorTransferSrc = true`) and nothing in the codebase
turns that off, so "an unreadable target" does not arise. What the walk cannot read — a ping-pong
(it swaps its images each frame, so attachment 0 is not reliably this frame), a stereo or multi
ping-pong target, one drawn by some other path, a module drawn nowhere yet — is covered by
`ModuleDestinations.renderDisposable`: the module drawn once more into a pooled readable target
matched to its pipeline, for one frame. Checked on a ping-pong feedback module: the capture shows the
trail, so it sampled the real previous frame. Not done: compute modules (they write buffers; the
GPU-probe harness is the way in) and the headset.

### Step 6, a study for a slot — 2026-09-28

`StackAutoSlotStudy` (with `StackAutoStudyTools`) is the StackSL study's loop for one `stack.auto` slot
inside a box's own shader, offered to a conversation on the box's `code` when it has bound slots:
Inspect (program, the host GLSL lines that declare and call the slot, where the module is drawn,
knobs with operands and names, keys, history), Edit and Patch (checked as "compiles into this slot",
bound live through the module's `module.slot` setter, written back into the Kotlin string when it sits
there verbatim — the reply says when it does not), SetNumbers (live through the block, kept only on
request), Sweep (one number at several values, each captured in the real shader, then put back),
Observe and Restore. Every picture is `StackAutoView.inShader`; the alone view is secondary. The card
and the tools now share `StackAutoView`. Checked live in a window: the tools are offered on `code` and
not on `fragment`; a sweep of the zoom returned three real in-shader pictures; a patch inverting the
palette's input was bound, written into the code, captured, and restored as a new revision. A probe
run as box code on the main thread got no in-shader pictures — a capture waits for a frame the main
thread draws — which is why the tools run off it; the study's publishing is injectable so tests can
run without a module or a main thread.
