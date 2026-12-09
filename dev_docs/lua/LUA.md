# Lua (LuaJIT) in Field — mechanics, measurements, traps

Added 2026-09-30. User-facing page: `public/docs/lua.md`. Loadable scene and welcome-screen starting
point: `dev_docs/agents/transcripts/lua_demo.yaml`, materialized into
`public/docs/assets/agent_transcripts/lua_demo/` (open **lua_demo** from the welcome screen, or with the
backdoor `macro write lua_demo --file dev_docs/agents/transcripts/lua_demo.yaml`, then `macro run lua_demo`).
It went into the corpus by `dev_docs/GUARD_CORPORA.md`'s "adding one transcript" list: `EXECUTE` in
`DemoTranscriptExecSmokeTest` (only the Kotlin root is executed, and it needs no LuaJIT), an entry on
`public/docs/agent_transcripts.md`, the bundle, and 13 completion-corpus rows. The branch left the
generated table in `dev_docs/GUARD_CORPORA.md` alone, because another branch that night owned it;
`tools/guard_corpora.py --write` regenerated it when the two landed together.

## Pieces

| file | what |
| --- | --- |
| `src/jvmMain/kotlin/afield/lang/lua/LuaNative.kt` | `LuaLibrary` (locate: `-Dafield.lua.library`, `AFIELD_LUA_LIBRARY`, Homebrew `/opt/homebrew/lib`, `/usr/local/lib`, Linux lib dirs; `describe()` says `brew install luajit`) and `LuaNative`: FFM downcalls for ~35 functions of the Lua 5.1 C API, and one upcall stub (`dispatchStub`) for every Kotlin function. No wrapper library. |
| `src/jvmMain/kotlin/afield/lang/lua/LuaState.kt` | one `lua_State`: lock, marshalling, `run`/`load`/`call`, `runGuarded` (budget + line recording), `tick`, `callGuarded`, `close`. |
| `src/jvmMain/resources/afield/lua/prelude.lua` | the Lua half of the API (`print`, `display`, `box` proxies, `field.named`, `line`/`lines`, `slider`/`checkbox`, `spawn`/`wait`, the guard/recorder hook, the message handler, completion). |
| `src/jvmMain/kotlin/afield/lang/lua/LuaLanguage.kt` | `LuaExecution` (main language `lua`, code_language `Lua` → Monaco's stock `lua` grammar), the box handlers, line notes via `LastRunNotes`, completion. |
| `src/jvmTest/kotlin/afield/lang/lua/` | `LuaStateTest` (13), `LuaBoxTest` (12) and `LuaCatalogTest` (2), every native test an `Assume` on `LuaLibrary.isAvailable`, so without LuaJIT they are *skipped*, not passed. 27/27 passed, 0 skipped on 2026-09-30. |
| `src/jvmMain/kotlin/afield/lang/lua/LuaCatalog.kt`, `src/jvmMain/resources/afield/lua/lua-stdlib.txt`, `lua-field.txt` | completion signatures: 146 Lua 5.1/LuaJIT functions and 34 Field ones, one `signature \| doc` a line. `LuaCatalogTest` holds both to a live state with the prelude in both directions (180 live = 180 catalogued). |
| `tools/field_languages.py`, `tools/build_zensical_docs.py` | `lua` needs a language root; `requires="luajit"` is a docs native prerequisite. |

## Lifecycle

One `lua_State` per box, opened on first run and kept across runs (a box accumulates, like Datalog and
Python). It is owned by `box.runScopes.parent` as `ReleasePolicy.KEYED`, so stop leaves it and
retirement (delete, document close) closes it — `LuaBoxTest.theBoxsStateClosesWhenTheBoxRetiresAndNotOnStop`.
Leaving the language (`applyRuntimeToggle`'s `onDetach`) closes it too. Each run happens inside a
`RunScope` as a Kotlin box's does (run: `RUN_STRAND`, superseding the last; launch: its strand;
fragment: ambient), so a slider callback registered from Lua is `ACCUMULATING` and does not pile up.
`LuaState.openStates` / `liveHandlers` count states and handlers for leak tests.

All box Lua runs on the main Runloop thread (`inMain`); slider callbacks hop there too. The lock in
`LuaState` is belt and braces for tests.

## Sound

A Lua box sequences; Field's pattern voice sounds it. `play(seq, opts)` turns a Lua list (numbers MIDI
notes, `false`/`"~"` rests, nested lists divided steps; `field.mini` does the conversion) into
mini-notation and hands `pat(…)` to `patSynth`, registered with `FieldAudioEngine.shared().register(audio(launch))`.
Lua never renders a sample: the patSynth feeder schedules ahead, and the engine thread renders the
bank (AGENTS.md §5 — nothing samples the graph from the Runloop). The registration and feeder are
claimed by the executing `RunScope` as `RUNNING`: the census showed `liveRunning 2` on the sequencer box
while playing and `0` after `stop`. `hush()` and a second `play` replace what the box plays.
`field.render` is `patSynthRenderStereo` — the same bank rendered offline block by block — shown as a
player in the `sound` panel, optionally written as a `.wav`, and measured (`frames`, `seconds`, `peak`,
`rms`, `crossings`).

Measured (`LuaBoxTest.aSequenceBuiltInLuaIsHeardAtThePitchesItNamed`): `{60, 64, 67, 72}` built in Lua,
sine voice, decay 0.15, 0.5 cps, is heard by zero crossings at 260.0 / 330.0 / 395.0 / 525.0 Hz against
261.6 / 329.6 / 392.0 / 523.3 (asserted within 2%); `field.render{69}` writes a one-second stereo wav and
counts 439 crossings a second, peak 0.21, rms 0.150. **Trap:** `PatSoundDocs.estimateHz` read those same
renders an octave or two low (130.8, 65.7, 65.4 Hz) — use zero crossings on a sine voice instead. With a
long decay (2 s) consecutive notes overlap and crossings go wrong too (348 for 392 Hz).

## Traps

- **A Lua error must never unwind through a Java frame.** LuaJIT raises by unwinding to the nearest
  `lua_pcall`. An upcall (a Kotlin `Handler`) that raised — directly, or by touching a table whose
  metamethod raises — would unwind across FFM upcall frames. So: `dispatch` catches everything and
  returns `false, message`; the prelude's `checked` wrapper raises at the caller's line (level 2 from a
  non-tail wrapper — `LuaStateTest` pins the line). Marshalling inside an upcall uses only `lua_rawget`,
  `lua_next`, `lua_rawgeti`. Every call from Kotlin is a `lua_pcall` under `__field_msgh`, so nothing
  reaches the panic handler (which would `abort()` the JVM).
- **A compiled loop never calls a count hook.** Measured (`LuaStateTest.aCompiledLoopEscapesTheCountHook`):
  a count hook every 1000 instructions fires 30000 times over 1e7 loop turns interpreted and **0** times
  once `jit.on()`. The first version of the runaway test, JIT on, hung the test JVM in `lua_pcall`
  (jstack). Box code runs on the main thread, so a hot `while true do end` would freeze Field for good.
  Hence the JIT starts **off** in every state (`jit.off()` in the prelude) and the count-hook guard
  works; `jit.on()` is the opt-in. Interpreted vs compiled on this machine: 0.25–0.49 s vs 0.05–0.10 s
  for 3e7 turns, about 5×.
- The budget is read by the hook as it runs, not when the run starts, so `field.budget = 1` at the top
  of a chunk applies to that chunk (the first cut read it up front; the live runaway box ran 5 s).
- Hooks are recorded per function for line counts: Lua also reports a line event when a call returns
  into a line, so a line is counted only when its own function moves onto it. Consequence: a loop on
  one line counts once, and a statement that spans lines and calls a function (`spawn(function() … end)`)
  can count twice. Known, not fixed.
- Recording is bounded (50000 hook events per run), after which the run continues unobserved and the
  first unrecorded line says so. `AFIELD_LUA_LINE_NOTES=0` turns it off.
- `lua_tolstring` converts a number in place (and confuses `lua_next`); `toKotlin` checks the type first.
- Error lines: `box.displayError(message, "code", execute.line + chunkLine)` — `Execute.line` is 0-based and the
  chunk line 1-based, the same sum Pd uses. Verified live: `print(t.missing.field)` on line 3 is marked on
  line 3; the runaway loop on line 4 of its box on line 4. Errors are painted after the run's output.
- A box made outside a document has no `root` (`inside` is `lateinit`); `findBox`/`named` fall back to the
  connected graph, and tests link boxes by editing `children`/`parents` directly (`connect` needs a session).
- Driving a slider from Playwright needs `window.updateFieldSlider(el, v, {send: true})`; without `send`
  it only moves the knob.

## Verification, 2026-09-30

Backdoor on port 9721, a fresh replay of the corpus `lua_demo.yaml`, every box run one at a time
(final run: `.nightly-tmp/final2-outputs.txt` in that night's worktree): root (`LuaJIT at
/opt/homebrew/lib/libluajit-5.1.dylib`), hello (`hello from LuaJIT 2.1.1774896198`, `x is 42`), this box
(twice: `run 1`, `run 2`), drawing (PNG checked), wave (launched, PNG checked, stopped), spawned (launched:
four ticks 0.5 s apart, `done`), an error (line 3), runaway (stopped after 1 s, line 4), jit
(`interpreted 0.264 s, compiled 0.048 s: 5x`), accumulates (then the fragment `greet("Field")` →
`"hello, Field"`; `x * 2` on hello → 84), controls (slider moved to 85 → circle redrawn, orange pixels
24612 → 110272), sequencer (`notes 65 64 64 77 57 64 60 77`, `2 s, peak 0.47, rms 0.139`, the player PNG
checked, census `liveRunning 2` → `0` on stop), line notes (hello's recorded notes, `x = 42` on line 4).
`DemoTranscriptExecSmokeTest` filtered to `lua_demo`: PASS, applied=26. The docs page's ten captures came
from `FIELD_DOCS_RUNNER_MODE=always|incremental --page lua.md`, each opened.

## Editor captures: pane height and the caret (fixed 2026-09-30, found by the human)

lua.md's first editor figures were a whole pane tall (box.png, error.png, spawn.png: 2440 device px
for 4–8 lines) and lost their first letter (`box` read `ox`). Both were general, not Lua's:

- A line note is drawn at the foot of the editor pane, screenshot prep makes the pane 840–1200 CSS px,
  and the clip keeps the note (a note is part of what the editor shows). Every Lua run leaves a note,
  so every Lua editor figure was pane-sized; any language whose runs leave notes would be. Fix:
  `fitEditorPaneToContentAndNote` in `src/jsMain/kotlin/afield/app/client/Main.kt`, on the `editorOnly` capture
  path only and only when a note is visible, shortens the pane to text + output zones + note + 36 px and
  relayouts Monaco before clipping — `ui.editorHeight(px)` done automatically. Live: pane 1200 → 327
  CSS px, figure 2440 → 702 px. `EditorCaptureHeightTest` holds every committed editor figure to
  600 + 120 px per fence line (with a negative control on the 2440/4 case).
- Field's caret is a red block, and a capture holds it solid (1617a1e95, 09-28); after a run it sits at
  line 1, column 1 and covered that glyph. The capture now also draws the caret `line-thin` and restores
  the editor's own style afterwards. Pd's `typo.png` (09-28) shows the same covered first glyph; it and
  any editor figure captured since 09-28 would change on recapture.
- A trap on the way: after editing Main.kt, `compileKotlinJs` failed with the K2 JS backend's
  "IrClassSymbolImpl is unbound. Signature: kotlin/Unit" — an incremental-cache fault, not the code:
  `./gradlew compileKotlinJs --rerun` built it cleanly.

### Recaptured on AC, 2026-09-30

The docs runner refused every capture while the machine was on battery (the power gate in
`tools/verification_environment.py`); on AC, `FIELD_DOCS_RUNNER_MODE=incremental --page lua.md` with the
six editor PNGs deleted regenerated them and the new `completion.png` (regenerated=7, failures=0).
Device-pixel heights, before → after: box 2440 → 478, error 2440 → 722, spawn 2440 → 824, hello 440 → 440,
runaway 394 → 394, jit 532 → 532 (those three showed no note, so were never pane-tall). Every one now has
a thin caret and its first glyph visible. `completion.png` is 1544×504 (2×): play, pairs, pcall, print
with their signatures, the package table under OTHER, and play's help in the panel.
`EditorCaptureHeightTest` now checks 18 figures (the six Lua ones were absent from its first run's 12
only because they had been deleted for this recapture; the old pane-tall ones, 2440 px against an
allowance of 1080–1440, would have failed it).

## Limits recorded in the 2026-09-30 pass

- That pass reached sound through the pattern voice (no DSP graph or Pd bridge from Lua), and did
  not use LuaJIT's `ffi`. The later norns host adds another sound path, described below.
- At that time Lua was not a `StdlibReferenceGenerator` source root. The current generator includes
  `src/jvmMain/kotlin/afield/lang/lua/`.
- Windows/Linux discovery paths are written and untested.

## Page audit, 2026-10-24

Every claim on `public/docs/lua.md` was checked against the prelude, `LuaLanguage.kt` and a probe
document of 16 Lua boxes run through the backdoor (port 9621, LuaJIT 2.1.1788856981, Homebrew).
Measured: `print` joins with tabs; `display(html)` alone goes to channel `output`; a missing property
is read from a parent (`box.mainLanguage` -> `lua`); a Lua list/map/function written to a property
reads back as a table/table/function; a Kotlin `Vec3` reads as the string `"(1.0, 2.0, 3.0)"`;
`children`, `parents`, `id`, `code_language` are read-only; two boxes do not share globals (calling a
function defined in another box fails with `attempt to call global`); running a box that defines
`update` prints `(launch the box to run update(dt) every frame)`; `play` returns `true` with a device
open; `field.render({60}, {wave="sine"})` measures 261.5 crossings/s; `require` searches LuaJIT's
`package.path`. Not driven through the backdoor: running a selection (the backdoor has no fragment
command; source: `LuaState.run(asExpression)`).

Added to the page: `display(html)`, `field.box`, `field.describe`, `field.clock`, `Line.stroke`,
`lines` options `channel`/`fit`, `spawn(fn, ...)` arguments, slider/checkbox defaults, `play`'s return,
`attack`/`channel`/`show` options, how non-plain Kotlin values cross, `require`. Fixed: an error from a
box-property write caught with `pcall` read `field:120: ...` (the prelude's `__newindex`); `box_get`
and `box_set` now raise at level 3 (`LuaBoxTest.aReadOnlyPropertyIsALuaErrorOnTheLineThatWroteIt`).
Not documented, deliberately: the `base` voice option (an internal base frequency).

## The norns host, 2026-11-19

`require "norns"` (`src/jvmMain/resources/afield/lua/norns.lua`, Kotlin half
`afield/lang/lua/NornsHost.kt`, tests `NornsHostTest`, public section `lua.md#a-norns-host`, demo
`dev_docs/agents/transcripts/norns_demo.yaml`). Asked for because the idea scout keeps finding norns
scripts; first targets were scout cards e9b02c6aa308 (noiz virus) and 4bb033218ffe (anima).

**Shape.** Everything API-shaped is Lua: params, controlspec, clock, metro, util, musicutil, tab,
grid/arc (SVG in the box's `grid`/`arc` panels), the lifecycle. Kotlin owns only what Lua cannot:
the screen (Java2D onto an 8-bit grey `BufferedImage`, quantised to 16 levels as norns quantises its
cairo surface for the OLED) and the sound (`NornsSound`, a `StereoNode` with PolyPerc voices and six
softcut voices). The prelude hands the `norns_*` raw handlers to `norns.lua` alone and puts it in
`package.preload`; `LUA_MODULES` in `LuaLanguage.kt` is the whitelist of shipped modules.

**One scheduler, two clocks.** norns.lua keeps its own clock/metro scheduler instead of using the
prelude's `spawn`, so the same script runs live (one Field-spawned task steps it to wall-clock time
each frame) and offline: `norns.render` steps virtual time from one due event to the next and calls
`norns_advance(t)` before each, so Kotlin renders the audio up to exactly that event and an
`engine.hz` lands on the sample its `clock.sync` asked for. Wake times are computed from the task's
scheduled time, not the time it ran, so sync stays on the beat grid.

**Sources and licences (checked 2026-11-19).** noiz virus: github.com/SPIKE-the-Percussionist/noiz_virus;
anima: github.com/om-i-god/anima. `gh api repos/<r>/license` is 404 for both and neither README states
a licence, so nothing of theirs is committed: the demo's "fetch the scripts" box clones them into
`~/.afield/norns/code/`, and their screens are not used as docs figures.

**Traps.**
- norns is Lua 5.3, LuaJIT is 5.1. noiz virus fails to load on `//` (floor division, 7 uses). The host
  rewrites `a // b` to `math.floor((a) / (b))` with a token-level pass (left operand = the run of
  `* / %`-joined terms before it, right = one term), on files, includes and `require`d modules.
  Bitwise operators are not translated; none of the two scripts uses them. `luajit -bl` on each file
  is the quick check for other 5.3-only syntax.
- A selection run into a launched Lua box used to bump the run generation and silently end the frame
  loop (the screen froze after `norns.enc(2, 5)`). Fixed in `runLua`: a non-launch fragment keeps the
  generation.
- noiz virus ignores keys while its splash derezzes; a K2 at 1.0 s after skipping the splash at 0.5 s
  did nothing. The demo presses K2 at 3 s.

**Measured (offline renders, 48 kHz, from the demo boxes).** orbits, 8 s: peak 0.39, 104 onsets, the
tempo 110 → 140 after E2 +30 and the cutoff at its floor after E3 −60, as the script's params report.
noiz virus, 12 s: silent until the K2 at 3 s, then rms 0.01–0.04 per half second, strongest partials
111, 293 and 176 Hz at 4, 7 and 10 s, peak 0.13; screens at 0.2 s (the NoiZ Temple splash, from
`screen.display_png`), 6 s (SARS-CoV-2 reading AGG) and 12 s (Ebola, after E1 +3, reading in reverse).
anima, 10 s: peak 0.29, notes every quarter beat from 3 s. Live (backdoor, port 9951): orbits
launched, `norns.enc(2, 60)` and `norns.key(2, 1)` as a fragment changed the screen to bpm 170 /
stopped, and a pointer press on the `K2` key in the `controls` panel set it playing again. noiz virus
launched live: after two K2 presses it was reading SARS-CoV-2 at position 121, with its grid and arc
drawn in their panels. Live audio went to `FieldAudioEngine` but was not listened to.

**Not done.** Other engines (only PolyPerc); softcut filters, fades, phase polls and voice-to-voice
routing; reverb/compressor; MIDI out (Field has MIDI, `midi.connect` is a stub); clicking the virtual
grid/arc (driven from code only); norns' bitmap fonts (Java's sans serif stands in, a little wider);
the params menu; Lua 5.3 bitwise operators.
