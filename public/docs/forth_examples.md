# ForthField examples

ForthField is Field's Forth: a data stack and a dictionary of words that push and pop it. A
whole definition can fit on one line (`: sqr dup * ;`), and you can rewrite the dictionary while
the box is running. There are words for control flow, vec2 helpers and `FLine` drawing, plus a
reflection bridge for calling methods on JVM objects.

To get a ForthField box, run **Set Main Language: ForthField** on a parent box; its children then run ForthField rather than Kotlin. Every example below is ForthField you can paste into such a box.

## A tiny stack language

Every word transforms the stack. Read stack comments from left to right and the code becomes much easier to follow.

<!--
FIELD_TEST
id: docs.forth.basic-stack
runner: backdoor-box
tags: [docs, forth, stack]
timeoutSec: 45
waitSec: 1.0
expect:
  eventKinds:
    - set-output
  screenshot:
    kind: box
    padding: 16
-->
```diffstatic_runner {data-lang=forth screenshot="assets/forth_examples/basic_stack_and_words.png" alt="one output panel labelled stdout, holding a single line of green monospace on black: hypot^2 = 25.0" wait="1.0" capture="box" embed=true name="forth-basic-stack"}
:::static
: sqr ( n -- n2 ) dup * ;
: hypot2 ( x y -- d2 ) sqr swap sqr + ;

s"hypot^2 = " 3 4 hypot2 str str+ println
```

`: sqr ... ;` defines a new word. `dup` copies the top stack item, `*` multiplies the top two numbers, and `swap` flips the top pair so `hypot2` can reuse `sqr` on both inputs.

### What each line left on the stack

The editor keeps a record of what each line did the last time the box ran. Rest the cursor on a line
and the note beside it draws the data stack as that line left it, top uppermost, and names the words the
line defined; a run that failed marks the line it stopped on and the lines
it never reached. The note reads that record — resting on a line never runs it. The stack outlives a
run, so a box that wants a fresh one starts with `clear`. See
[Line notes](language_extensions.md#line-notes).

A run that finishes cleanly and prints nothing says what it left behind, rather than a bare `ok`: the
depth of the stack and its top values, the topmost in bold. An empty stack gets a plain `ok`. Both are
in this figure — the box has just been run, the strip under its last line is what the whole run left, and
the note is what line 6, `sq`, left, with `sq` having squared the 10 above it:

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" clip-selector=".monaco-editor-container" screenshot="assets/forth_examples/line_note_stack.png" transcript="assets/transcripts/line_notes_forth_setup.yaml" capture-box="line_notes_forth" padding="10" wait="0" timeout="240" embed=true hidden=true name="forth-line-note" w="560" alt="A seven-line ForthField box in the editor. Under its last line, s-quote done, a strip reads ok · <3> 3.0 100.0 done, with done in bold: what the whole run left. The caret rests on line 6, sq, and the note below draws the stack that line left as two cells, top uppermost and outlined: 100.0 above 3.0. Under the picture, in small muted type: line 6 · last run, just now."}
// Run the box and rest on line 6 through the keyboard, as a person would. The pane is sized to
// the figure, so the note (which sits at the pane's foot) stays beside the code it describes.
ui.openEditor("line_notes_forth")
ui.pause(700)
ui.waitForSelector(".monaco-editor", 15000.0)
ui.editorHeight(470)
ui.clickSelector(".monaco-editor .view-lines")
ui.pause(200)
ui.press("Alt+0")
ui.waitForSelector(".afield-forth-ok", 20000.0)
repeat(4) { ui.press("PageUp") }
ui.press("Home")
repeat(5) { ui.press("ArrowDown") }
ui.waitForSelector(".hoverlay-left .afield-line-note img", 20000.0)
ui.pause(800)
```

## Variables, strings, and output channels

ForthField variables are named storage cells. They are enough for counters, state machines, and launch-time animation state.

<!--
FIELD_TEST
id: docs.forth.output-channels
runner: backdoor-box
tags: [docs, forth, output]
timeoutSec: 45
waitSec: 1.0
expect:
  eventKinds:
    - set-output
  screenshot:
    kind: box
    padding: 16
-->
```diffstatic_runner {data-lang=forth screenshot="assets/forth_examples/variables_and_output_channels.png" alt="Two output panels: the one labelled output holds the sentence ForthField writes straight into a Field output area., and the one labelled debug holds count = 6.0" wait="1.0" capture="box" trim=true embed=true name="forth-output-channels"}
:::static
variable count
0 count !

1 count +!
2 count +!
3 count +!

s"ForthField writes straight into a Field output area." display
s"count = " count @ str str+ s"debug" display-channel
```

`display` writes to the default output channel. `display-channel` names the disclosure panel explicitly, which is enough to keep pretty output and debug output apart.

## Building an FLine directly

This is the smallest complete drawing workflow: make an `FLine`, add segments, style it, and leave it on the stack.

<!--
FIELD_TEST
id: docs.forth.stroke-ribbon
runner: backdoor-box
tags: [docs, forth, fline]
timeoutSec: 45
waitSec: 1.0
expect:
  eventKinds:
    - set-output
  screenshot:
    kind: box
    padding: 16
-->
```diffstatic_runner {data-lang=forth screenshot="assets/forth_examples/stroke_ribbon.png" alt="an output panel labelled lines holding one thick orange stroke on black. It falls in a shallow straight run from the upper left, turns at a corner about a third of the way across into a smooth curve down to a rounded minimum just past centre, then rises and turns at a second corner into a straight climb to the upper right" wait="1.0" capture="box" embed=true name="forth-stroke-ribbon"}
:::static
: stroke-ribbon ( -- f )
  fline
  0   0   moveto
  120 20  lineto
  160 90  210 90  260 20 cubicto
  320 0   lineto
  true  fline-stroked
  false fline-filled
  1.0 0.55 0.2 1.0 fline-color
  2.5 fline-thickness ;

stroke-ribbon
```

This example is close to SVG path construction. `moveto`, `lineto`, and `cubicto` build the geometry. The later `fline-*` words mutate style properties on the same object and push it back so the chain can continue.

## Vec2 helpers: geometry that arrives as points

The vector helpers are useful when geometry is already arriving as points rather than loose coordinates.

<!--
FIELD_TEST
id: docs.forth.vec2-zig
runner: backdoor-box
tags: [docs, forth, vec2, fline]
timeoutSec: 45
waitSec: 1.0
expect:
  eventKinds:
    - set-output
  screenshot:
    kind: box
    padding: 16
-->
```diffstatic_runner {data-lang=forth screenshot="assets/forth_examples/vec2_zig.png" alt="an output panel labelled lines holding a bright cyan zigzag of four straight segments on black: down from the upper left to a corner, up to the highest point near the middle, down to the lowest point, and up again to finish at the right edge at about the height it started" wait="1.0" capture="box" embed=true name="forth-vec2-zig"}
:::static
: zig ( -- f )
  fline
  0    0 vec2 fline-moveto-v2
  40  20 vec2 fline-lineto-v2
  80 -10 vec2 fline-lineto-v2
  120 25 vec2 fline-lineto-v2
  160 -5 vec2 fline-lineto-v2
  true  fline-stroked
  false fline-filled
  0.2 0.85 1.0 1.0 fline-color
  4.0 fline-thickness
  1.0 0.4 0.2 1.0 fline-node-color ;

zig
```

`fline-node-color` styles the current node rather than the whole line. Use it to mark a control point, an endpoint, or the last place a computation landed.

## Reflection: reaching a JVM class by name

The reflection bridge resolves a class by name, constructs it, and calls methods without leaving ForthField, which is how ForthField reaches anything the `fline-*` words do not already cover.

<!--
FIELD_TEST
id: docs.forth.reflection-fline
runner: backdoor-box
tags: [docs, forth, reflection, fline]
timeoutSec: 45
waitSec: 1.0
expect:
  eventKinds:
    - set-output
  screenshot:
    kind: box
    padding: 16
-->
```diffstatic_runner {data-lang=forth screenshot="assets/forth_examples/reflection_fline.png" alt="an output panel labelled lines holding one white stroke on black. It falls gently from the upper left to a shallow corner a quarter of the way across, rises gently to a second corner just past centre, then curves down to a rounded minimum and sweeps back up to the right edge" wait="1.0" capture="box" embed=true name="forth-reflection-fline"}
:::static
variable f
s"FLine" class-for @? newInstance f !

f @ 0   0   0   3 @?! moveTo drop
f @ 120 30  0   3 @?! lineTo drop
f @ 220 10  0   3 @?! lineTo drop
f @ 260 80  0  320 80  0  380 20  0  9 @?! cubicTo drop

f @ @? properties s"thickness" 3.0 2 @?! put
f @ @? properties s"color" 0.95 0.95 1.0 1.0 vec4 2 @?! put

f @
```

`@?` guesses what you mean. It looks for a public field of that name first, then for a method, preferring one with no arguments and otherwise taking the first whose argument count fits what is on the stack. So it can pick a different overload depending on how deep the stack is. A field holding `null` pushes nothing, which leaves the stack one shorter than you might expect. On a `Class`, `new` and `newInstance` construct an instance. When `@?` picks the wrong overload, use `@?!`, which takes the object and then the argument count from the top of the stack.

For styling, numeric and vector values are a good fit for reflected `properties.put(...)`. Boolean style toggles are better expressed with the dedicated `fline-*` words.

The class helpers are useful on their own:

```diffstatic {data-lang=forth}
s"FLine" class-for @? getName println
s"Vec3" class-for @? getName println
s"Fli" class-matches println
```

`class-for` takes a fully-qualified or a simple class name. If a simple name matches more than one class, the error lists candidates to choose from. `class-matches` takes a prefix and returns the fully-qualified names that start with it, which is how you find what a class is called; `class-help` prints a shorter version of the same list.

## Dictionary tools, recursion, and temporary stack storage

`words` shows the dictionary, `see name` prints a definition, and `forget name` removes a user-defined word when an experiment has gone stale.

```diffstatic {data-lang=forth}
: sqr dup * ;
words
see sqr
forget sqr
```

`recurse` means "run the word I am currently inside." Here it makes a small factorial. The base case leaves `1`; the recursive case keeps a copy of `n`, computes `(n-1)!`, then multiplies.

```diffstatic {data-lang=forth}
: fact ( n -- n! )
  dup 1 <= if
    drop 1
  else
    dup 1- recurse *
  then ;

5 fact println
```

The return stack is a second, temporary stack. Use it sparingly, mostly to park a value while the data stack is doing something else. `>r` moves to the return stack, `r@` copies back, and `r>` moves back.

```diffstatic {data-lang=forth}
: add-twice ( a b -- a+b+b )
  >r        \ save b away from the data stack
  r@ +      \ add a copy of b
  r> + ;    \ restore b and add it again

10 3 add-twice println
```

## `again`, diagnostics, and display helpers

`begin ... again` loops forever. In a launched box that is what you want, as long as the loop calls `frame` to hand each tick back to Field. In a box that runs once, leave the loop with `leave`.

```diffstatic {data-lang=forth}
variable n
0 n !

: count3
  begin
    1 n +!
    n @ 3 >= if leave then
  again ;

count3
n @ println
```

When something fails, ForthField errors include the current token, a stack snapshot, and the word call stack. For example:

```diffstatic_runner {data-lang=forth execution="launch" capture="editor" outputs="inline" expect-error=true screenshot="assets/forth_examples/error.png" wait="3" padding="10" timeout="180" embed=true name="forth-error" w="900" h="200" alt="The three-line ForthField box in Field's editor, with a red error marker naming the unknown word nope, the data stack holding 10, and the call stack inner inside outer."}
: inner nope ;
: outer 10 inner ;
outer
```

The error names the unknown word, shows that `10` was still on the data stack, and shows the path through `outer` into `inner`.

The small display vocabulary gives ForthField direct access to Field output areas without going through Kotlin:

<!--
FIELD_TEST
id: docs.forth.visualization-helpers
runner: backdoor-box
tags: [docs, forth, output, visualization]
timeoutSec: 45
waitSec: 1.0
expect:
  eventKinds:
    - set-output
  screenshot:
    kind: box
    padding: 16
-->
```diffstatic_runner {data-lang=forth screenshot="assets/forth_examples/visualization_helpers.png" alt="five stacked output panels from one Forth box. output holds the rendered sentence Hello from raw Forth HTML, this time as text rather than tags. progress is a blue bar filled most of the way, labelled 72.0% and 0.72 of 1.0. answer holds answer = 42.0 in bold. stack is a three-column table of depth, value and type: 0 16.0 Double, 1 9.0 Double, 2 4.0 Double, 3 1.0 Double. plot is a small chart of four blue bars climbing left to right" wait="1.0" capture="box" trim=true embed=true name="forth-visualization-helpers"}
:::static
s"<b>Hello from raw ForthField HTML.</b>" html

0.72 1.0 s"progress" bar
42 s"answer" watch

1 4 9 16
stack-display
plot-stack
```

`html` and `html-channel` send raw HTML. `watch` gives a named value its own output channel. `stack-display` shows the current stack as a table, and `plot-stack` turns numeric stack values into a quick bar chart.

## Extending the dictionary from Kotlin

The host bridge goes the other direction too. Kotlin can inject new words when ForthField should drive a renderer, a buffer, or some other JVM-side subsystem.

```diffstatic {data-lang=kotlin}
:::static
import afield.lang.forth.ForthInterpreter

val forth = ForthInterpreter()

forth.defineWord("append-vec4", "( buf x y z w -- buf )") {
    val w = popNum().toFloat()
    val z = popNum().toFloat()
    val y = popNum().toFloat()
    val x = popNum().toFloat()
    val buf = pop() as DynamicallyWriteable

    buf.append {
        put(Vec4(x, y, z, w))
    }

    push(buf)
}
```

With a real buffer object on the ForthField stack, the call site stays tiny:

```diffstatic {data-lang=forth}
0.0 1.0 0.0 1.0 append-vec4
1.0 0.0 0.0 1.0 append-vec4
0.0 0.0 1.0 1.0 append-vec4
```

The host keeps hold of the resource; ForthField only names it.

## Launch mode and `frame`

`frame` animates a launched ForthField box. The word below draws a line that turns a little each tick, and shows the tick count in a `debug` channel:

```diffstatic_runner {data-lang=forth video="assets/forth_examples/frame_spinner.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="6" fps="20" timeout="300" w="640" h="120" embed=true name="forth-frame-spinner" alt="Six seconds of the launched box. Its geom panel shows an FLine of 2 nodes: one pale blue line that starts falling to the right, flattens, and rises to the right as it turns, redrawn every tick. Under it the debug panel counts up, tick=7.0 near the start and tick=117.0 near the end."}
variable tick
variable line
0 tick !

: spinner ( -- )
  s"FLine" class-for @? newInstance line !

  line @ 0 0 0 3 @?! moveTo drop

  line @
  tick @ 0.05 * dup cos 120 *          ( x )
             swap sin 120 *            ( x y )
  0 3 @?! lineTo drop

  line @ @? properties s"thickness" 2.0 2 @?! put
  line @ @? properties s"stroked" true 2 @?! put
  line @ s"geom" display-channel

  s"tick=" tick @ str str+ s"debug" display-channel

  1 tick +!
  frame
;

spinner
```

Above is the box launched for six seconds. The `geom` panel scales each tick's line to fit, so the
turn shows as a changing slope, and the `debug` panel counts the ticks.

`frame` hands control back to Field, and the word starts again on the next tick, so keep anything that must last between ticks in variables, not on the stack.

## Each step is a program

Put a short Forth program in each cell of a step sequencer, and it can decide what to play each
time the sequence comes round. ForthField borrows that idea and a handful of words from
[Cagire](https://cagire.raphaelforment.fr), Raphaël Forment's Forth sequencer. Cagire's source is
at [git.raphaelforment.fr/BuboBubo/cagire](https://git.raphaelforment.fr/BuboBubo/cagire); like
Field, it is AGPL-3.0-or-later. For a sequencer grid where each cell is a one-letter operator
instead of a program, see [ORCA](orca.md).

`seq: name … ;seq` defines a grid. Each `|` ends a step and an empty step is a rest. Note names are
literals, so `c4` pushes 60 and `eb3` pushes 51, and `note` sounds one on the current step. Between
`<` and `>`, a step takes one item each time it comes round: the first pass plays the first item, the
second pass the second, and so on, wrapping. This grid has four steps. The first alternates through C,
E flat and G, and the third between G and C:

```diffstatic_runner {data-lang=forth screenshot="assets/forth_examples/steps_alternation.png" capture="box" open-outputs="true" wait="1.0" embed=true name="forth-steps-alternation" alt="A steps panel lists the six notes the twelve steps played, one per line with its step, cell and MIDI number: step 0 c4, step 2 g3, step 4 d#3, step 6 c4, step 8 g3, step 10 g3, all sine. Below it an audio panel shows the waveform over a player."}
120 bpm
seq: line  < c4 eb3 g3 > note | | < g3 c4 > note | ;seq
line 12 run-steps
line 12 render-steps
```

`line 12 run-steps` runs the first twelve steps and lists the notes they played in a `steps` panel.
`render-steps` renders them to a player in the box's `audio` panel. A step is a sixteenth note at
the tempo `bpm` sets. The log spells E flat as `d#3`, which is the same MIDI note:

```diffstatic_runner {data-lang=forth audio="assets/forth_examples/steps_alternation.wav" audio-spec="forth-steps-alternation" audio-renderer="afield.lang.forth.ForthStepsDocs" embed=true hidden=true name="forth-steps-alternation-audio"}
\ Offline-rendered by ForthStepsDocs.renderWav("forth-steps-alternation").
```

Inside a step, `<` opens an alternation only when its `>` is on the same line with no `if`, `do` or
definition between them, so `x 0 < if … then` in a step is still a comparison. Outside a step, `<` and
`>` are always the comparisons.

### A synth is a word

The voice words set up the note that `note` will play: `sine`, `saw`, `square` and `tri` choose the
oscillator, `lpf` sets a lowpass corner in Hz, `dur` how many seconds the note holds before it fades,
and `gain` its level. Every step starts with a plain sine; define a word to reuse another sound
across steps. Cagire writes `{ 110 saw 800 lpf out } synth`; in ForthField the same idea is a colon
definition:

```diffstatic_runner {data-lang=forth screenshot="assets/forth_examples/steps_synth_word.png" capture="box" open-outputs="true" wait="1.0" embed=true name="forth-steps-synth-word" alt="A steps panel lists six saw notes, each with lpf 900: c2 and c3 on steps 0 and 1, d#2 on step 3, c2 and c3 on steps 4 and 5, g2 on step 7. Below it an audio panel shows the three-second waveform, a cluster of decaying notes every half second, over a player."}
: acid  saw 900 lpf 0.08 dur ;
130 bpm
seq: bass  acid c2 note | acid c3 note | | acid < eb2 g2 bb2 > note ;seq
bass 8 run-steps
bass 24 render-steps
```

Six passes of the grid, with the last step walking E flat, G, B flat:

```diffstatic_runner {data-lang=forth audio="assets/forth_examples/steps_synth_word.wav" audio-spec="forth-steps-synth-word" audio-renderer="afield.lang.forth.ForthStepsDocs" embed=true hidden=true name="forth-steps-synth-word-audio"}
\ Offline-rendered by ForthStepsDocs.renderWav("forth-steps-synth-word").
```

The notes play through the same voice as Field's [pattern language](pattern_language.md): one
oscillator, a lowpass and a decay, without FM. Cagire's example makes an FM bell; here the `chime` is a
triangle held for half a second.

### Lists, `iter` and weighted choice

`[ … ]` gathers what its words push into a list. `iter` pushes how many times the grid has come round
to this step, and `index` takes that item of the list, wrapping, so `[ c5 e5 g5 b5 ] iter index note`
climbs the chord one pass at a time. `wchoose` takes a list of values and a list of weights and picks
one value, here C three times out of five:

```diffstatic_runner {data-lang=forth screenshot="assets/forth_examples/steps_chime.png" capture="box" open-outputs="true" wait="1.0" embed=true name="forth-steps-chime" alt="A steps panel lists four notes: step 0 c5 tri, step 2 g3 sine, step 4 e5 tri, step 6 g3 sine. Below it an audio panel shows six seconds of waveform: a steady bass under eight louder triangle notes that rise and fall, over a player."}
: chime  tri 0.5 dur 0.5 gain ;
90 bpm
seq: bells  chime [ c5 e5 g5 b5 ] iter index note | | 0.2 dur [ c3 g3 eb3 ] [ 6 3 1 ] wchoose note | ;seq
7 seed bells 8 run-steps
7 seed bells 32 render-steps
```

`seed` fixes the random draws, so the log and the player choose the same bass notes. Eight passes:

```diffstatic_runner {data-lang=forth audio="assets/forth_examples/steps_chime.wav" audio-spec="forth-steps-chime" audio-renderer="afield.lang.forth.ForthStepsDocs" embed=true hidden=true name="forth-steps-chime-audio"}
\ Offline-rendered by ForthStepsDocs.renderWav("forth-steps-chime").
```

`choose ( list -- x )` picks without weights. For your own arithmetic, `pass` and `step` push the
pass count and the step number.

### Samples, and the other synths

`sound ( name -- )` plays a named sound instead of a note. `render-dirt` turns the grid into a
pattern and plays it from the [Dirt-Samples](pattern_language.md) library, so `bd`, `hh`, `sn` and
`cp` are the drum samples:

```diffstatic_runner {data-lang=forth screenshot="assets/forth_examples/steps_dirt.png" capture="box" open-outputs="true" wait="1.0" requires="dirt-samples" embed=true name="forth-steps-dirt" alt="A steps panel lists eight steps: bd, hh, sn, hh, bd, hh, hh, hh. Below it an audio panel shows under three seconds of waveform, a sharp sample hit on every step, over a player."}
130 bpm
seq: kit  s" bd" sound | s" hh" sound | < s" sn" s" hh" s" cp" > sound | s" hh" sound ;seq
kit 8 run-steps
kit 24 render-dirt
```

Six passes, the third step going snare, hat, clap:

```diffstatic_runner {data-lang=forth audio="assets/forth_examples/steps_dirt.wav" audio-spec="forth-steps-dirt" audio-renderer="afield.lang.forth.ForthStepsDirtDocs" requires="dirt-samples" embed=true hidden=true name="forth-steps-dirt-audio"}
\ Offline-rendered by ForthStepsDirtDocs.renderWav("forth-steps-dirt").
```

`name n steps->pat` leaves that pattern on the stack: the first n steps as one cycle, repeating, with
each note's `note`, `gain` and `cutoff` written as the pattern language writes them. Whatever plays a
`pat` pattern plays it. Field's Pure Data boxes take no patterns, so a step grid cannot drive Pd yet.

### Running a grid live

In a launched box, `tick-steps` plays every step whose time has come, through Field's audio engine,
and lists its notes; `frame` hands control back to Field until the next tick:

```diffstatic {data-lang=forth}
seq: line  < c4 eb3 g3 > note | | < g3 c4 > note | ;seq
: play  line tick-steps frame ;
play
```

Redefine `line` while it runs and the next step plays the new program. Stopping the box stops the sound.

## When a definition misbehaves

Use `see name` to check that the word running is the definition you think it is, and read the error before adding prints: it already names the failing token, the stack and the chain of word calls.

Builtins and your own words share one dictionary, so `: dup ... ;` replaces the real `dup` for the rest of the run, with a warning in the output; `forget dup` brings the builtin back.

## See also

For a smaller instruction set and a view into its registers and RAM, try the
[Nano examples](nano_examples.md).
