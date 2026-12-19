# Lua in a Box

[Lua](https://www.lua.org) is the scripting language inside monome norns, Renoise, Reaper, LÖVE and
Defold. Field runs it through [LuaJIT](https://luajit.org), Mike Pall's implementation of Lua 5.1,
loaded straight into Field's own process. A Lua box can print, show HTML in its output, read and
write its own properties and other boxes', and draw lines, and a launched Lua box gets an
`update(dt)` every frame, the way a LÖVE game or a norns script does. [Mojo boxes](mojo.md) draw,
make sliders and run `update` with the same names, compiled to machine code.

## Installing LuaJIT

Field does not ship LuaJIT. On a Mac:

```diffstatic {data-lang=bash}
brew install luajit
```

On Debian or Ubuntu, `apt install libluajit-5.1-2`. Field looks in Homebrew's and the usual Linux
library directories; `AFIELD_LUA_LIBRARY` (or `-Dafield.lua.library`) points it anywhere else. Until
it is installed, a Lua box says so and says how to install it, and the rest of Field does not notice.

## Making a Lua box

Set a box's Main Language to **Lua** (the command palette's *Set Main Language: Lua*) and the boxes
connected under it are Lua boxes. The root itself stays Kotlin. Run a Lua box the way you run any
other box: the whole box, or a selection. A selection that is a single expression is shown with its
value, so selecting `x * 2` and running it answers `84`.

```diffstatic_runner {data-lang=lua screenshot="assets/lua/hello.png" capture="editor" outputs="inline" requires="luajit" wait="3" padding="10" timeout="180" embed=true name="lua-hello" w="900" h="220" alt="A four-line Lua box in Field's editor: local greeting = 'hello from ' .. field.version, print(greeting), x = 6 * 7, print('x is', x). Below the code, the box's output reads 'hello from LuaJIT 2.1' followed by a version number, and then 'x is' and 42 separated by a tab."}
local greeting = "hello from " .. field.version
print(greeting)
x = 6 * 7
print("x is", x)
```

Each Lua box has a Lua of its own, made the first time it runs and kept until the box is deleted or
stops being a Lua box. Globals survive from one run to the next, so a box can define a function in
one run and call it from a selected line in the next. Two Lua boxes never share globals.

To start from a working pair, press ++cmd+t++ and insert the `lua-cell` [template](templates.md#templates-that-come-with-field): a Lua root and one Lua box under it.

## What a Lua box can reach

`box` (also `field.box`) is the box the code is in. Its properties are read and written by name, a missing one is read
from the nearest parent that has it, the way Field's inherited properties are, and `box.children`
and `box.parents` are lists of boxes. `field.named(name)` finds another box in the document.

```diffstatic_runner {data-lang=lua screenshot="assets/lua/box.png" capture="editor" outputs="inline" requires="luajit" wait="3" padding="10" timeout="180" embed=true name="lua-box" w="900" h="240" alt="A Lua box that increments box.counter, prints 'this is box' followed by the box's name and 'run 1', then prints its frame's width and one line per parent box."}
box.counter = (box.counter or 0) + 1
print("this is", tostring(box), "run", box.counter)
print("my frame is", box.frame.w, "wide")
for _, parent in ipairs(box.parents) do print("a parent:", parent.name) end
```

Values cross as plain data: Lua numbers, strings and booleans become Kotlin `Double`, `String` and
`Boolean`, a table with keys `1..n` becomes a list, any other table a map, and `box.frame` is a table
with `x`, `y`, `w` and `h`. A box stored in a property, `box.friend = field.named("drums")`, is the
box itself on the Kotlin side, and a Lua function stored in one comes back as that function. Any other
Kotlin value, a `Vec3` or an `FLine`, arrives in Lua as its text: a Kotlin `vec(1.0, 2.0, 3.0)` reads
as the string `"(1.0, 2.0, 3.0)"`. Assigning `nil` removes a property. `children`, `parents`, `id` and
`code_language` are read-only; writing one is an error on that line.

`print` writes to the box's output, with its arguments separated by tabs as Lua's own `print` does,
and `display(channel, html)` puts HTML into one of the box's output panels; `display(html)` alone
uses the panel called `output`. `field.describe(value)` gives a value back as a line note shows it
(`{1, 2, 3}`, `a table of 5 entries`), and `field.clock()` is wall-clock seconds, for timing.

## Drawing

`line()` starts a line and its methods add to it: `moveTo`, `lineTo`, `cubicTo`, `close`, `rect`,
`circle`, and `color(r, g, b, a)`, `width(w)`, `fill()` and `stroke(false)` for its style. Each returns the line, so they
chain. `line{{x, y}, …}` is a polyline through those points. `lines(...)` draws any number of them in
the box's `lines` panel, and a table at the end sets its size (`w`, `h`), another panel
(`channel = "sketch"`), or `fit = true` to scale the drawing to that size.

```diffstatic_runner {data-lang=lua screenshot="assets/lua/drawing.png" capture="box" open-outputs=true trim=true requires="luajit" wait="3" wait-output=true wait-output-kind="display" timeout="180" embed=true name="lua-drawing" w="820" h="80" alt="The lines panel of a Lua box: twenty-four spokes from a common centre, alternately long and short, shading from blue on the right through grey on the left to orange as they turn, under a filled yellow circle at the centre, inside a thin grey rectangle."}
local shapes = {}
for k = 0, 23 do
  local a = k * math.pi / 12
  local r = (k % 2 == 0) and 130 or 80
  shapes[#shapes + 1] = line()
    :moveTo(200, 150)
    :lineTo(200 + r * math.cos(a), 150 + r * math.sin(a))
    :color(k / 23, 0.45, 1 - k / 23)
    :width(3)
end
shapes[#shapes + 1] = line():circle(200, 150, 42):color(1, 0.8, 0.2, 0.9):fill()
shapes[#shapes + 1] = line():rect(20, 20, 360, 260):color(0.6, 0.6, 0.6):width(1)
lines(shapes, {w = 400, h = 300})
```

As in all of Field's 2D output, y grows downwards.

## Every frame: `update`, `spawn` and `wait`

**Launch** a Lua box, rather than running it, and after the chunk has run Field calls its global
`update(dt)` once a frame, with the seconds since the last one, until the box is stopped. This draws a
travelling wave:

```diffstatic_runner {data-lang=lua screenshot="assets/lua/wave.png" execution="launch" capture="box" open-outputs=true trim=true requires="luajit" wait="3" wait-output=true wait-output-kind="display" timeout="180" embed=true name="lua-wave" w="820" h="80" alt="The lines panel of a launched Lua box: a light-blue sine wave, two full cycles across the panel, caught at one moment of its travel."}
local t = 0
function update(dt)
  t = t + dt
  local l = line()
  for i = 0, 100 do
    local x, y = i * 4, 100 + 60 * math.sin(i / 8 + t * 3)
    if i == 0 then l:moveTo(x, y) else l:lineTo(x, y) end
  end
  lines(l:color(0.3, 0.8, 1):width(2), {w = 400, h = 200})
end
```

`spawn(fn)` runs a function as a coroutine alongside `update`, resumed once a frame, and `wait(s)`
inside it pauses it for that many seconds, or a single frame when `s` is left out. Arguments after
the function, `spawn(fn, a, b)`, are passed to it. A launched box with
no `update` stops by itself when its last spawned function returns.

```diffstatic_runner {data-lang=lua screenshot="assets/lua/spawn.png" execution="launch" capture="editor" outputs="inline" requires="luajit" wait="4" padding="10" timeout="180" embed=true name="lua-spawn" w="900" h="300" alt="A Lua box that spawns a function printing tick 1 to tick 4 with half a second between them, then done. Its output lists the four ticks, each with the Field frame it happened on, and then done."}
spawn(function()
  for i = 1, 4 do
    print("tick", i, "frame", field.frame())
    wait(0.5)
  end
  print("done")
end)
```

Running (rather than launching) a box that defines `update` or spawns a function says it needs a
launch. Stopping the box ends `update` and drops its spawned functions, but its globals stay.

## Sliders

`slider(label, min, max, initial, fn)` puts a slider in the box's `controls` panel and calls `fn`
with its value each time it moves; it returns `initial`, so the first drawing and every later one can
go through the same function. `checkbox(label, initial, fn)` is the same for a checkbox. The callback
runs in the box's Lua, on Field's main thread, under the frame budget. Leaving out `initial` starts
a slider halfway between `min` and `max` and a checkbox unchecked.

```diffstatic_runner {data-lang=lua screenshot="assets/lua/slider.png" capture="box" open-outputs=true trim=true requires="luajit" wait="3" wait-output=true wait-output-kind="display" timeout="180" embed=true name="lua-slider" w="820" h="80" alt="A Lua box's output: a controls panel with one slider, RADIUS, at 40, and below it a lines panel with a filled orange circle centred in a thin grey rectangle."}
local function draw(r)
  local frame = line():rect(0, 0, 300, 200):color(0.5, 0.5, 0.5):width(1)
  lines(frame, line():circle(150, 100, r):color(1, 0.5, 0.2):fill(), {w = 300, h = 200})
end
draw(slider("radius", 5, 90, 40, draw))
```

## Sound

A Lua box can decide the notes and let Field's pattern voice play them, much as a norns script
sends notes to its engine. A sequence is a list: a number is a MIDI note, `false`
or `"~"` a rest, and a nested list a step divided (`{60, {64, 67}, false, 72}`). A string is taken as
[mini-notation](pattern_language.md) as it stands.

`play(sequence, options)` loops it through the same voice a Kotlin box's `patSynth(pat(…))` uses,
until the box stops or plays something else, and returns whether an audio device is open; `hush()`
stops it. `field.render(sequence, options)`
renders the same voice offline, shows it as a player in the box's `sound` panel, and returns what it
measured: `frames`, `seconds`, `peak`, `rms`, and `crossings`, the upward zero crossings a second.
Both take `cps` (cycles a second, 1 unless given), `wave` (`sine`, `saw`, `square`, `triangle`,
`noise`), `attack`, `decay`, `sustain` and `gain`, and `field.render` also `cycles`, a `wav` path to
write, `channel` for another panel and `show = false` to measure without showing a player.

```diffstatic_runner {data-lang=lua screenshot="assets/lua/sound.png" capture="box" open-outputs=true trim=true requires="luajit" wait="3" wait-output=true wait-output-kind="display" timeout="180" embed=true name="lua-sound" w="820" h="80" alt="The sound panel of a Lua box: an audio player labelled 64 60 67 74 57 64 60 79, the sequence the Lua made, over a two-second waveform whose texture changes at each quarter-second step, with play controls beneath."}
local scale = {0, 3, 5, 7, 10}
local notes = {}
for i = 1, 8 do notes[i] = 57 + scale[(i * 3) % #scale + 1] + (i % 4 == 0 and 12 or 0) end
local heard = field.render(notes, {cps = 0.5, wave = "triangle", decay = 0.3})
print(string.format("%s: %.0f s, peak %.2f, rms %.3f", field.mini(notes), heard.seconds, heard.peak, heard.rms))
```

`crossings` is a quick check that the voice played the pitches you asked for: MIDI 60 rendered with
`wave = "sine"` crosses zero about 260 times a second.

## A norns host

[norns](https://monome.org/docs/norns/) runs scripts that draw on a 128×64 screen, read three keys
and three encoders, and play an engine. `require "norns"` gives a Lua box the same script API, so a
norns script runs in Field: the box's `init`, `redraw`, `key`, `enc` and `cleanup`, and the norns
libraries they call, `screen`, `params`, `clock`, `metro`, `util`, `musicutil`, `controlspec`,
`tab`, `engine`, `softcut`, `grid` and `arc`.

Write the script in the box itself. `norns.reset()` at the top clears whatever the last run left
(parameters, clocks, metros). `norns.render{…}` runs `init`, `redraw`, and the clocks and metros
in simulated time for as many seconds as you give it, with the keys and encoders in `events`
pressed and turned at the times you specify. The `norns` panel shows the last screen and `sound`
plays the rendered audio. The call returns `seconds`, `peak`, `rms` and `onsets`, measured from
the sound.

```diffstatic_runner {data-lang=lua screenshot="assets/lua/norns.png" capture="box" open-outputs=true trim=true requires="luajit" wait="4" wait-output=true wait-output-kind="display" timeout="180" embed=true name="lua-norns" w="820" h="80" alt="A Lua box's output with two panels. The norns panel is a black 128 by 64 screen shown four times larger: five grey orbits round a white dot, a planet on each orbit, two of them bright, and beside them the words orbits and bpm 140. The sound panel below is a six-second player whose waveform is a run of short plucked notes."}
local norns = require("norns").reset()
local musicutil = require "musicutil"
engine.name = "PolyPerc"
local scale = musicutil.generate_scale(48, "Dorian", 3)
local planets = {}

function init()
  params:add_number("tempo", "tempo", 40, 240, 110)
  params:set_action("tempo", function(v) params:set("clock_tempo", v) end)
  params:bang()
  for i = 1, 5 do planets[i] = { r = 6 + i * 5, a = i, steps = i + 2, at = 0, lit = 0 } end
  clock.run(function()
    while true do
      clock.sync(1 / 4)
      for i, p in ipairs(planets) do
        p.at, p.a = (p.at + 1) % p.steps, p.a + math.pi / (p.steps * 2)
        if p.at == 0 then engine.hz(musicutil.note_num_to_freq(scale[i * 2])); p.lit = 3 end
      end
    end
  end)
  metro.init(function() redraw() end, 1 / 15):start()
end

function redraw()
  screen.clear()
  screen.level(2)
  for _, p in ipairs(planets) do screen.circle(40, 32, p.r); screen.stroke() end
  screen.level(15); screen.circle(40, 32, 2); screen.fill()
  for _, p in ipairs(planets) do
    screen.level(p.lit > 0 and 15 or 6)
    screen.circle(40 + p.r * math.cos(p.a), 32 + p.r * math.sin(p.a), 2); screen.fill()
    p.lit = math.max(0, p.lit - 1)
  end
  screen.level(10); screen.move(80, 12); screen.text("orbits")
  screen.level(4); screen.move(80, 30); screen.text("bpm " .. params:get("tempo"))
  screen.update()
end

function enc(n, d) if n == 2 then params:delta("tempo", d) end end

local heard = norns.render { seconds = 6, events = { { 2, "enc", 2, 30 } } }
print(string.format("%.0f s, peak %.2f, %d onsets", heard.seconds, heard.peak, heard.onsets))
```

Launch the box with `norns.start()` in place of `norns.render` and the script runs live: its clocks
follow the wall clock, its sound goes to Field's audio engine, its screen redraws in the `norns`
panel whenever it calls `screen.update()`, and K1 to K3 and the two directions of E1 to E3 are keys in
its `controls` panel. Running a selection such as `norns.enc(2, 5)` or `norns.key(3, 1)` in the
launched box turns or presses them from code; `norns.grid_key(x, y, z)` and `norns.arc_delta(ring, d)`
do the same for the virtual grid and arc, which draw in their own panels.

`norns.run(path)` loads a script from a file and starts it, and `norns.render{script = path, …}`
renders it. The script's folder is its home, as it is on norns: `include("lib/foo")` finds
`lib/foo.lua` beside it and `norns.state.path` names the folder. norns runs Lua 5.3 and Field's Lua
is LuaJIT's 5.1, so the host rewrites 5.3's floor division, `a // b`, as it loads a file and adds
5.3's `table.unpack`, `table.move`, `math.tointeger` and `math.type`. `screens = {{t, path}, …}`
writes the screen as a PNG at each time given, `wav` writes the sound and `png` the last screen.

[noiz virus](https://github.com/SPIKE-the-Percussionist/noiz_virus), which reads real viral genomes as
note sequences, and [anima](https://github.com/om-i-god/anima), a phyllotaxis sequencer, both run
this way. Open the [norns_demo starting point](agent_transcripts.md#norns_demo) from the welcome screen.
Its boxes fetch the scripts from their authors' repositories (neither states a licence that lets
Field ship it), then run and render them beside our little example above. In noiz virus, the synth,
screen, genome reader, parameters and clock all run. Its reverb sends, softcut filters and fades,
and MIDI output are stubbed.

What the host covers:

| norns | in Field |
| --- | --- |
| `init`, `redraw`, `key`, `enc`, `cleanup` | called as norns calls them; `cleanup` by `norns.stop()` and at the end of a render |
| `screen` | drawing, paths, text, `text_extents`, `peek`, `display_png`, `aa`, 16 levels; the font is Java's sans serif at the size asked, not norns' bitmap fonts; `translate`, `rotate`, `save`, `restore` and images are accepted and do nothing |
| `params`, `controlspec` | numbers, options, controls, tapers, triggers, binaries, files, text, separators and groups, with `set`, `get`, `delta`, `string`, actions and `bang`; `clock_tempo` sets the tempo; no menu, and `read`/`write` do nothing |
| `clock` | `run`, `sleep`, `sync`, `cancel`, `get_beats`, `get_tempo`, `get_beat_sec`, `transport` callbacks; internal clock only |
| `metro` | `init`, `start`, `stop`, `free`, counted and free-running |
| `util`, `musicutil`, `tab` | the common functions; musicutil's scale list, by name |
| `engine` | PolyPerc: `hz`, `amp`, `pw`, `release`, `cutoff`, `gain`, `pan`; another engine's commands are silent and listed by `norns.coverage()` |
| `softcut` | six voices on two 60-second buffers: `enable`, `buffer`, `level`, `pan`, `rate`, `loop`, `loop_start`, `loop_end`, `position`, `play`, `rec`, `rec_level`, `pre_level`, level and rate slew, `buffer_clear*`, `buffer_read_mono`/`stereo`; recording takes the engine through `audio.level_eng_cut`; filters, fades and phase polls are accepted and do nothing |
| `audio` | `level_eng`, `level_cut`, `level_eng_cut`, `file_info`; the reverb, compressor, monitor and tape do nothing |
| `grid`, `arc` | one virtual 16×8 grid and one four-ring arc, drawn in the box's output and pressed from code |
| `midi`, `crow`, `osc`, `hid` | accepted and silent |

When trying a new script, use `norns.coverage()` to find the stubbed calls it made and any calls
Field could not handle.

## Errors

An error is marked on the line it happened on, after whatever the run printed first:

```diffstatic_runner {data-lang=lua screenshot="assets/lua/error.png" capture="editor" outputs="inline" expect-error=true requires="luajit" wait="3" padding="10" timeout="180" embed=true name="lua-error" w="900" h="260" alt="A four-line Lua box. Under line 3, print(t.missing.field), a red band reads: attempt to index field 'missing' (a nil value). The box's output below holds the one line printed before it: before the error."}
local t = {}
print("before the error")
print(t.missing.field)
print("never printed")
```

A run that is still going after `field.budget` seconds (5 unless the box sets it) is stopped with an
error on the line it had reached, and so is one frame of `update` that takes longer than
`field.frameBudget` (1 second). Box code runs on Field's main thread, so without this a loop that
never ends would freeze Field until it was killed.

```diffstatic_runner {data-lang=lua screenshot="assets/lua/runaway.png" capture="editor" outputs="inline" expect-error=true requires="luajit" wait="4" padding="10" timeout="180" embed=true name="lua-runaway" w="900" h="200" alt="A three-line Lua box that sets field.budget = 1 and then loops forever. Under line 3, while true do n = n + 1 end, a red band reads: ran for more than 1 s without finishing, so it was stopped (a loop that never ends?)."}
field.budget = 1
local n = 0
while true do n = n + 1 end
```

## The JIT starts off

LuaJIT's speed comes from compiling hot loops to machine code, and compiled code never calls the hook
that notices a run has gone on too long. So in a Lua box the compiler starts **off**, and the
interpreter, which LuaJIT also makes fast, runs everything. `jit.on()` turns the compiler on for that
box's Lua, for code you trust to finish: a loop that never ends, once compiled, cannot be stopped.

```diffstatic_runner {data-lang=lua screenshot="assets/lua/jit.png" capture="editor" outputs="inline" requires="luajit" wait="4" padding="10" timeout="180" embed=true name="lua-jit" w="900" h="220" alt="A Lua box that times the same thirty-million-step loop twice, once with the JIT off and once after jit.on(). Its output gives both times in seconds and how many times faster the compiled loop was."}
local function work(n) local s = 0 for i = 1, n do s = s + i % 7 end return s end
local t0 = os.clock(); work(3e7); local interpreted = os.clock() - t0
jit.on()
t0 = os.clock(); work(3e7); local compiled = os.clock() - t0
jit.off()
print(string.format("interpreted %.3f s, compiled %.3f s: %.0fx", interpreted, compiled, interpreted / compiled))
```

## Line notes

Rest the cursor on a line of a Lua box that has run and its [line note](language_extensions.md#line-notes)
says what the line came to on the last run: the value of each name it assigned (`x = 42`), how many
times it ran when that was more than once, `defined twice` for a function, where a failed run stopped,
and which lines it never reached. Recording costs something for each line the top level runs, up to a
limit, after which the run goes on unwatched. `AFIELD_LUA_LINE_NOTES=0` in Field's environment turns
it off.

## Completion

Completion offers Lua's keywords and the globals the box's Lua has defined, the members of a table
after `name.` (so `string.` lists the string library and `field.` Field's own), a line's methods, and
after `box.` the box's properties. A library function comes with its signature under its name and a
line on what it does in the panel beside, for Lua 5.1, LuaJIT and the functions Field adds. Here the
popup is open on `p` inside a loop, where Field's `play` sits beside Lua's own `pairs`, `pcall` and `print`:

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" clip-selector=".afield-suggest" screenshot="assets/lua/completion.png" transcript="assets/transcripts/lua_completion_setup.yaml" padding="6" wait="0" timeout="180" embed=true hidden=true name="lua-completion" alt="Field's completion popup in a Lua box at the prefix p. Under FUNCTIONS: play, pairs, pcall and print, each with its signature in grey underneath — play(sequence, [options]), pairs(t), pcall(f, ...), print(...) — and under OTHER the package table. The panel to the right reads: play(sequence, [options]) — loops a sequence through Field's pattern voice until the box stops: {cps=, wave=, decay=, sustain=, gain=}."}
// The setup transcript runs the Lua box once, because completion reads the box's live lua_State.
ui.eval(
    "window.localStorage.removeItem('field.suggest.recency.v1'); var s=document.createElement('style');s.textContent='.tick_text{display:none !important}';document.head.appendChild(s);return 'setup';",
)
ui.openEditor("lua_completion")
ui.pause(900)
ui.waitForSelector(".monaco-editor", 15000.0)
ui.clickSelector(".monaco-editor")
ui.pause(300)
ui.press("Control+A")
ui.type("local notes = {60, 64, 67}\nfor i, n in ipairs(notes) do p")
ui.pause(400)
// Escape first: typing does not open the popup, and opening it once on the finished text is the
// only way to be sure the request the figure shows is the one for the caret the figure shows.
ui.press("Escape")
ui.pause(200)
ui.press("Control+Space")
ui.waitForSelector(".afield-suggest-row", 20000.0)
ui.pause(1400)
```

## The demo scene

Everything on this page is also in one Field document: a Kotlin root, the Lua boxes from this page and
a Kotlin box that reads their line notes. Browse it here, read-only, box by box. To run it, open
lua_demo from the welcome screen's starting points.

<iframe
  src="offline.html?file=assets/agent_transcripts/lua_demo/metadata.edn"
  title="Lua demo, offline viewer"
  style="width:100%; height:640px; border:1px solid #444; border-radius:8px; background:#111;"
  loading="lazy"></iframe>

[Open ↗](offline.html?file=assets/agent_transcripts/lua_demo/metadata.edn)

## Limits

LuaJIT's own `ffi` library is present, but nothing on this page is built on it. `require` searches
LuaJIT's usual `package.path` (`./?.lua`, then Homebrew's and `/usr/local/share/lua/5.1/`), so a
pure-Lua module installed there loads. A Lua box reaches only
what Field's
[Lua prelude](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/resources/afield/lua/prelude.lua)
defines, so its sound goes through the pattern voice, or through the norns host's PolyPerc and
softcut, rather than a DSP graph of its own.
