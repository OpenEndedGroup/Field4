# Logo in a Box

Logo is the language with the turtle in it. Seymour Papert, Cynthia Solomon, Wally Feurzeig and
colleagues made it in the late 1960s for children to think with, and a great many people wrote
their first program in it: `repeat 4 [fd 100 rt 90]`, and there was a square. In Field the turtle walks
in a box's output, and the line it leaves behind is an `FLine` that Kotlin can pick up.

```diffstatic_runner {data-lang=logo video="assets/logo/flower.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="11" fps="20" real-time=true timeout="300" w="820" h="80" embed=true name="logo-flower" alt="A small triangular turtle walks out petal after petal from the middle of the panel, each petal a different color, until twelve of them make a flower that runs once round the color wheel."}
to petal :size
  repeat 2 [
    repeat 60 [fd :size rt 1]
    rt 120
  ]
end

to flower :size
  repeat 12 [
    setpc hue 30 * repcount
    petal :size
    rt 30
  ]
end

setspeed 500
flower 2.5
```

`fd` is forward, `rt` is right turn, `setpc` sets the pen's color and `hue` is a color some degrees
round the color wheel. `to petal` teaches Logo a new word, which is then used like any other.

## Making a Logo box

Set a box's Main Language to **Logo** (the command palette's *Set Main Language: Logo*) and the
boxes connected under it are Logo boxes. The root itself stays Kotlin.

**Launch** a Logo box to watch: the turtle walks at 300 units a second, or whatever `setspeed` says,
and turns ten degrees in the time it takes to walk one,
until the program ends or you stop the box. **Run** it and the whole drawing appears at once; a program
that never ends shows how it begins, its first ten seconds, and a note to launch it. Both
start with a clean sheet and one turtle in the middle, facing up. **Running a selection** clears
nothing, so select `fd 50` to push the turtle on by hand, or `sum 3 4` to see `7`.

Procedures and variables stay in the box from one run to the next, as they always did in Logo.
`erall` forgets them.

The sheet is 400 units by 300 with `0 0` in the middle and y going up. When the turtle walks off
it, the view grows. `setscreen` fixes the size instead, and then `wrap` brings a turtle that leaves by one
edge back at the other.

## The language

Logo has almost no punctuation. A procedure's inputs follow its name, with no parentheses or commas,
and Logo knows where they stop because it knows how many each procedure takes. `sum` takes two and `print`
takes one, so this can only be read one way:

```diffstatic_runner {data-lang=logo screenshot="assets/logo/words.png" capture="editor" outputs="inline" wait="2" padding="10" timeout="180" embed=true name="logo-words" w="900" h="420" alt="A Logo box. print sum 3 sum 2 1 prints 6, print (sum 3 2 1) prints 6, print plural &quot;wug prints wugs, print first [the quick fox] prints the, and print [1 + 2] prints 1 + 2."}
print sum 3 sum 2 1
print (sum 3 2 1)      ; parentheses let sum take as many as you like

to plural :word
  output word :word "s
end
print plural "wug

print first [the quick fox]
print [1 + 2]          ; a list is not evaluated
```

A quote mark in front of a word, `"wug`, means the word itself. A colon, `:word`, means the value of the variable
with that name. A bare `word` is a procedure to run. That is why the variable and the
procedure called `word` get along in `plural`: `output word :word "s` runs one on the other.

`+ - * / = < > <= >= <>` go between their inputs, bind in the usual order, and bind tighter than any procedure
name: `sqrt 4 * 4` is 4. `;` starts a comment. Capitals don't matter.

Square brackets make a list, and nothing in a list runs until something runs it. That is
all `repeat 4 [fd 100 rt 90]` is: a procedure given a number and a list. `if`, `for`, `forever` and
`map` work the same way, and you can keep a list of instructions in a variable, build one, or take one apart with
`first` and `butfirst`.

### Quotes, colons, and changing a variable by name

`make` takes the *name* of a variable, so a procedure can be handed a name and change whatever it
belongs to. Scope in Logo is dynamic: while a procedure is running, the procedures it calls can see
its local variables and change them. `changezero` has no `zero` of its own, so it finds
`myadd`'s, and 3 + 4 comes to 10.

```diffstatic_runner {data-lang=logo screenshot="assets/logo/scope.png" capture="editor" outputs="inline" wait="2" padding="10" timeout="180" embed=true name="logo-scope" w="900" h="560" alt="A Logo box with two examples. increment &quot;x turns 5 into 6, and print :x prints 6. myadd 3 4, whose local variable zero is changed by the procedure changezero, prints 10."}
to increment :var
  make :var (thing :var) + 1
end

make "x 5
increment "x
print :x

to myadd :a :b
  local "zero
  make "zero 0
  changezero 3
  output :a + :b + :zero
end

to changezero :n
  make "zero :n
end

print myadd 3 4
```

`thing "x` is `:x` spelled out, for when the name is itself in a variable. These examples are from the
post that made us want this, [I'm in love with the Logo](https://hitogata.neocities.org/Logo).

## Watching it think

Put `showstack` in a program and a **program** panel opens under the drawing while it runs. On the left is
the procedure the turtle is in, with the word it has got to lit up. On the right are the calls that led there, with
the value each one's variables have now.

```diffstatic_runner {data-lang=logo video="assets/logo/tree.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="16" fps="20" real-time=true timeout="300" w="820" h="80" embed=true name="logo-tree" alt="A turtle draws a green tree branch by branch, always the leftmost first. In the program panel the word being run is lit in the text of tree, and the list of calls grows to six, each with a smaller size than the last, then shrinks as the turtle backs down each branch."}
to tree :size
  if :size < 12 [stop]
  fd :size
  lt 28 tree :size * 0.72
  rt 56 tree :size * 0.72
  lt 28 bk :size
end

showstack
setpc "forest
setspeed 400
pu setpos [0 -140] pd
tree 80
```

Each `tree` draws a branch, draws two smaller trees on the end of it, and walks back to where it
began. The last part matters: `lt 28 bk :size` undoes the call's own turns and steps, so whoever called it
finds the turtle where they left it.

The dragon curve is two copies of itself at a right angle, one of them turned the other way.
Eleven levels of that fit in six lines:

```diffstatic_runner {data-lang=logo video="assets/logo/dragon.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="10" fps="20" real-time=true timeout="300" embed=true name="logo-dragon" w="820" h="80" alt="A turtle draws a dragon curve in orange, folding back on itself in square steps while the view widens to hold it. In the program panel below, the lit word jumps about the text of dragon and the calls list grows and shrinks, until the curve is complete and it says finished."}
to dragon :level :turn
  if :level = 0 [fd 6 stop]
  dragon :level - 1 90
  rt :turn
  dragon :level - 1 -90
end

showstack
setpc "orange
setspeed 2000
dragon 10 90
```

Here `round 2` beside a call says that it is that call's second time through, for the reason in
[the next section](#a-procedure-whose-last-act-is-to-call-itself).

Field's tests draw the dragon a second way, from its L-system rules, with Logo and with
[the L-system turtle](alife_examples.md#the-turtle-walking), and compare the two point by point.

### A procedure whose last act is to call itself

`spiral` never stops, and never runs out of room: a call that is the last thing a procedure does takes
its caller's place rather than waiting on top of it.

```diffstatic_runner {data-lang=logo video="assets/logo/spiral.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="10" fps="20" real-time=true timeout="300" w="820" h="80" embed=true name="logo-spiral" alt="A turtle spirals outwards in nearly square turns, each a little longer than the last, its color drifting round the color wheel. The square corners slowly twist, and the view widens to keep up."}
to spiral :length
  setpc hue :length
  fd :length
  rt 89
  spiral :length + 1
end

setspeed 3000
spiral 1
```

Change `89` to `91`, `121` or `144` and launch it again.

## Changing a program while it runs

A launched program looks its procedures up each time it calls them. So edit `spiral` while the turtle is
drawing, select the procedure from `to` to `end`, and run the selection: the turtle takes the new
version up at its next step, from where it stands. The same goes for a variable, by running a new `make`, and for
the turtle itself, by running `rt 45` or `setpc "red`.

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1200x760" hide-toasts=true video="assets/logo/live.mp4" macro-file="../../dev_docs/agents/transcripts/docs_capture/logo_live.yaml" capture-box="logo_spiral" fps="15" padding="0" wait="0" timeout="180" embed=true hidden=true name="logo-live" alt="Field's editor beside a running Logo box. A turtle spirals out in nearly square turns. The number after rt is changed from 89 to 121, the procedure is selected and run with Alt+Enter, and the turtle carries on from where it is in triangles; changed again to 91, it goes back to squares."}
ui.openEditor("logo_spiral")
ui.eval(
    """
    const c = document.querySelector(".monaco-editor-container")
    Object.assign(c.style, {width:"600px", height:"750px", top:"0px", right:"0px", left:"auto", bottom:"auto", transform:"none"})
    window.globalEditor.layout()
    return true""".trimIndent(),
)
ui.clickSelector(".monaco-editor")
ui.keypressDisplay(true)
ui.press("Alt+ArrowUp")
ui.pause(1500)
ui.eval(
    """
    const box = [...document.querySelectorAll(".box")].find(b => b.uid === "logo_spiral")
    const api = [...box.querySelectorAll("*")].find(e => e.__disclosureAPI).__disclosureAPI
    for (const id of api.ids()) api.open(id)
    return true""".trimIndent(),
)
ui.pause(3000)
for (angle in ["121", "91"]) {
    // Select the number, type another, then select the whole procedure and run it.
    ui.eval(
        """
        const editor = window.globalEditor
        const line = editor.getModel().getLinesContent().findIndex(l => l.includes("rt ")) + 1
        const text = editor.getModel().getLineContent(line)
        editor.setSelection({startLineNumber: line, startColumn: text.indexOf("rt ") + 4, endLineNumber: line, endColumn: text.length + 1})
        editor.focus()
        return true""".trimIndent(),
    )
    ui.pause(700)
    ui.typeSlowly(angle, 160)
    ui.press("Escape")
    ui.pause(400)
    ui.eval(
        "window.globalEditor.setSelection({startLineNumber: 1, startColumn: 1, endLineNumber: 6, endColumn: 4}); return true",
    )
    ui.pause(500)
    ui.press("Alt+Enter")
    ui.pause(3500)
}
```

`text "spiral` gives a procedure as a list and `define` makes one from a list, so a program can do
the same to itself.

## Several turtles

`tell [0 1 2 3]` hatches four turtles and talks to all of them. `each` has every one run a list by itself,
with `who` giving its number, and `launch` starts a list running alongside everything else. `ask 2 [pos]` puts
a question to one turtle and goes back to the others. `distance` and `towards` take a turtle's number as well as a
position, which is all a chase needs:

```diffstatic_runner {data-lang=logo video="assets/logo/chase.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="7" fps="20" real-time=true timeout="300" w="820" h="80" embed=true name="logo-chase" alt="Four turtles start at the corners of a square, each walking straight at the next. Their four colored lines curve inwards as four matching spirals and meet in the middle, where the turtles say got you!"}
to chase :who
  if (distance :who) < 6 [say "|got you!| stop]
  seth towards :who
  fd 2
  chase :who
end

setscreen 300 300
tell [0 1 2 3]
each [
  pu
  rt 90 * who fd 140 rt 90 fd 140
  pd
  setpc hue 90 * who
]
setspeed 80
each [launch [chase modulo who + 1 4]]
```

Speeds are real: four turtles at 80 units a second stay level, and one told `setspeed 100` gains on the rest. The
timing doesn't depend on how fast the computer is, so running the box gives the same picture as
watching it.

`say` puts a word in a bubble beside the turtle, and `said 0` is whatever turtle 0 last said. Here the
rabbits graze until they hear the fox:

```diffstatic_runner {data-lang=logo video="assets/logo/fox.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="14" fps="20" real-time=true timeout="300" w="820" h="80" embed=true name="logo-fox" alt="An orange fox turtle hunts three white rabbit turtles round a sheet that wraps at its edges. When it closes on one it says yum, and any rabbit near it says eek! and turns away."}
to nearest :these
  local "best
  make "best first :these
  foreach bf :these [if (distance ?) < (distance :best) [make "best ?]]
  output :best
end

to hunt
  local "prey
  make "prey nearest [1 2 3]
  turnto towards :prey 6
  say ifelse (distance :prey) < 60 ["yum] ["||]
  fd 3
  hunt
end

to graze
  ifelse (said 0) = "yum [run_away] [say "|| rt (random 31) - 15 fd 1]
  graze
end

to run_away
  say ifelse (distance 0) < 60 ["eek!] ["||]
  turnto (towards 0) + 180 10
  fd 3
end

to turnto :heading :most
  local "by
  make "by (modulo :heading - heading + 180 360) - 180
  if :by > :most [make "by :most]
  if :by < -:most [make "by -:most]
  rt :by
end

setscreen 600 300
wrap
tell [0 1 2 3]
pu
each [setpos list (random 600) - 300 (random 300) - 150 rt random 360]
tell [1 2 3]
setpc "white
setspeed 130
each [launch [graze]]
tell 0
setpc "orange
setspeed 150
launch [hunt]
```

`mousepos` is where you last pressed or dragged on the drawing, so
`forever [seth towards mousepos fd 2]` is a turtle that comes when it's called.

## Logo and the rest of the document

### A slider on a variable

`slider "angle 0 120 25` puts a slider in the box's output and makes `angle` a variable that follows
it, from 0 to 120 and starting at 25. In a launched program the turtle sees each change as it
happens. In one that has finished, moving the slider runs it again and the drawing changes under
your hand.

```diffstatic {data-lang=logo}
slider "angle 0 120 25
slider "shrink 0.5 0.75 0.7

to tree :size
  if :size < 6 [stop]
  setpensize :size / 14 + 0.5
  fd :size
  lt :angle tree :size * :shrink
  rt 2 * :angle tree :size * :shrink
  lt :angle
  pu bk :size pd
end

ht
setpc "salmon
pu setpos [0 -120] pd
setspeed 2000
tree 80
```

```diffstatic_runner {data-lang=kotlin capture="ui" region="box" capture-box="logo_slider" video="assets/logo/slider.mp4" fps="15" macro-file="../../dev_docs/agents/transcripts/docs_capture/logo_slider.yaml" hide-toasts=true padding="8" wait="0" timeout="180" embed=true hidden=true name="logo-slider" alt="The Logo box's two sliders, angle and shrink, over a salmon-colored tree. The angle slider is dragged to the right and the branches spread until they fold into nested right angles, then back until they close up into a narrow tree. Then shrink is dragged, and the tree gets smaller and larger."}
fun drag(slider: Int, vararg stops: Double) {
    // Where the thumb is, then the track's left edge and width.
    val at =
        ui.eval(
            """
        const v = document.querySelectorAll("[data-slider-id] .field-slider-visual")[$slider]
        const t = v.querySelector(".slider-thumb").getBoundingClientRect()
        const b = v.getBoundingClientRect()
        return [t.x + t.width / 2, t.y + t.height / 2, b.x, b.width].join(",")""".trimIndent(),
        )
    val (x, y, left, wide) = at.toString().trim('"').split(",").map { it.toDouble() }
    ui.moveMouse(x, y)
    ui.mouseDown()
    var from = x
    for (stop in stops) {
        val to = left + wide * stop
        repeat(40) { i ->
            ui.moveMouse(from + (to - from) * (i + 1) / 40, y)
            ui.pause(40)
        }
        from = to
        ui.pause(500)
    }
    ui.mouseUp()
    ui.pause(300)
}

ui.eval(
    "return window.fieldBackdoorPrepareBoxScreenshot({ uid: 'logo_slider', openOutputs: true, expectOutputs: 'panel' });",
)
ui.waitForSelector("[data-slider-id] .field-slider-visual .slider-thumb", 15000.0)
ui.pause(2500)
drag(0, 0.75, 0.1, 0.25)
drag(1, 0.2, 0.8)
ui.pause(700)
```

### Taking the drawing to Kotlin

`logoLines` on a Logo box is everything its turtles have drawn, as a list of `FLine`s: one for each time the pen
touched down or changed color or width. They are copies, with y going down like the rest of Field's 2D output, and
yours to change. With the dragon above in a box called `dragon`, this Kotlin box cuts its line into overlapping strands and thickens
them along the way:

```diffstatic {data-lang=kotlin}
val dragon = named("dragon")
if (dragon.logoLines.isEmpty()) dragon.logo.run(dragon.code!!)

// One FLine of 1,025 points, cut into overlapping strands.
val curve = dragon.logoLines.first()
val points = curve.nodes.map { it.to }
lines(
    points.windowed(40, 8).mapIndexed { i, run ->
        fline {
            run.forEachIndexed { k, p -> if (k == 0) moveTo(p) else lineTo(p) }
            color = vec(1.0, 0.3 + i / 200.0, 0.2, 0.35)
            thickness = 1.0 + 4.0 * i / 124.0
        }
    },
    w = 400.0,
    h = 300.0,
    fitToSize = true,
    sizePanel = true,
    framing = LinesFraming.fixed(-75.0, -150.0, 312.0, 234.0),
)
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/logo/dragon-kotlin.png" capture="box" open-outputs="true" trim=true wait="2" timeout="180" embed=true hidden=true name="logo-dragon-kotlin" macro-file="../../dev_docs/agents/transcripts/docs_capture/logo_with_kotlin.yaml" capture-box="kt_edit" alt="The dragon curve drawn by the Kotlin box in overlapping strands, thin and dim red at one end, thick and yellow at the other."}
// The Kotlin box above, once it has taken the dragon's line.
```

`box.logo` is the Logo itself: `named("dragon").logo.run("fd 100")` pushes the turtle on,
`logo["angle"] = 40` sets a variable and `logo["angle"]` reads it.

### Borrowing from Kotlin

`boxprop "ink` reads the box's property `ink`, looking up through its parents as Field's inherited
properties do. A Kotlin box can lend a turtle its color and speed that way. This one, launched, keeps changing both:

```diffstatic {data-lang=kotlin}
prop(ink) = vec(1.0, 0.4, 0.2, 1.0)
prop(pace) = 200.0

loop {
    val t = AnimationClock.nowSeconds()
    ink = vec(0.6 + 0.4 * sin(t * 2), 0.6 + 0.4 * sin(t * 2 + 2), 0.6 + 0.4 * sin(t * 2 + 4), 1.0)
    pace = 220.0 + 180.0 * sin(t * 1.3)
    delay(16)
}
```

and this Logo box under it draws with them:

```diffstatic {data-lang=logo}
to star
  setpc boxprop "ink
  setspeed 40 + boxprop "pace
  fd 150
  rt 145
  star
end

setpensize 2
star
```

```diffstatic_runner {data-lang=kotlin video="assets/logo/lent.mp4" capture="box" open-outputs="true" duration="10" fps="20" real-time=true wait="1" timeout="180" embed=true hidden=true name="logo-lent" macro-file="../../dev_docs/agents/transcripts/docs_capture/logo_with_kotlin.yaml" capture-box="logo_lent" alt="A turtle draws a five-pointed star again and again, each time turned a little further round, while its color changes along the way and it speeds up and slows down."}
// The Logo box above, with the Kotlin box running over it.
```

A Kotlin color arrives as `[red green blue]` out of 100, which is what `setpc` takes; numbers, words and lists come over as
themselves. `setboxprop "name value` goes the other way.

## When it goes wrong

An error names the word and marks its line, with the procedure it was in. A near miss gets a
suggestion.

```diffstatic_runner {data-lang=logo screenshot="assets/logo/error.png" capture="editor" outputs="inline" expect-error=true wait="2" padding="10" timeout="180" embed=true name="logo-error" w="900" h="240" alt="A five-line Logo box. Under line 2, repeat 4 [foward :size rt 90], a red band reads: I don't know how to foward (did you mean forward?) in square."}
to square :size
  repeat 4 [foward :size rt 90]
end

square 100
```

A recursion that never ends stops at ten thousand calls deep and says so, and what was drawn stays:

```diffstatic_runner {data-lang=logo screenshot="assets/logo/runaway.png" capture="editor" outputs="inline" expect-error=true wait="3" padding="10" timeout="180" embed=true name="logo-runaway" w="900" h="260" alt="A Logo box whose tree procedure has no stop rule. A red band reads: tree has called itself 10,000 deep without stopping, so it was stopped. It needs a stop rule, like if :size less than 1 stop."}
to tree :size
  fd :size
  lt 30 tree :size / 2
  bk :size
end

tree 100
```

`catch "error [ … ]` runs a list and carries on after an error in it, and `error` then says what it was.

A `forever`, or a procedure whose last act is to call itself, can go on without end, and that is not a mistake. Run stops
such a program after twenty million steps and shows the first ten seconds of its drawing, or its first 20,000 points if they
come sooner, with *Launch it to watch it keep going* in the corner.
A selection stops after two million steps, with an error.

## Every word Logo knows

The names are Berkeley Logo's, and mean what [its manual](https://people.eecs.berkeley.edu/~bh/usermanual)
says. Several have two: `forward` and `fd` are the same procedure. Completion in the editor says what
each does as you type.

| Kind | Words |
| --- | --- |
| Turtle motion | `forward` `fd` · `back` `bk` `backward` · `right` `rt` · `left` `lt` · `setpos` · `setxy` · `setx` · `sety` · `setheading` `seth` · `home` · `arc` · `circle` |
| Where the turtle is | `pos` · `xcor` · `ycor` · `heading` · `towards` · `distance` · `mousepos` · `buttonp` `button?` |
| Pen and screen | `penup` `pu` · `pendown` `pd` · `setpencolor` `setpc` · `setpensize` · `hue` · `pencolor` `pc` · `pensize` · `pendownp` `pendown?` · `filled` · `label` · `setlabelheight` · `showturtle` `st` · `hideturtle` `ht` · `shownp` `shown?` · `clean` · `clearscreen` `cs` · `setbackground` `setbg` · `background` `bg` · `setscreen` · `window` · `wrap` · `fence` |
| Time | `setspeed` · `speed` · `wait` · `instant` · `timer` |
| Several turtles | `tell` · `ask` · `each` · `who` · `turtles` · `launch` · `stopall` · `say` · `said` |
| Field | `slider` · `boxprop` · `setboxprop` · `showstack` · `hidestack` |
| Printing | `print` `pr` · `show` · `type` |
| Words and lists | `word` · `list` · `sentence` `se` · `fput` · `lput` · `first` · `last` · `butfirst` `bf` · `butlast` `bl` · `item` · `count` · `pick` · `reverse` · `remove` · `remdup` · `iseq` · `rseq` · `member` · `uppercase` · `lowercase` · `char` · `ascii` · `gensym` · `array` · `setitem` · `listtoarray` · `arraytolist` |
| Tests | `equalp` `equal?` · `notequalp` `notequal?` · `lessp` `less?` · `greaterp` `greater?` · `lessequalp` `lessequal?` · `greaterequalp` `greaterequal?` · `emptyp` `empty?` · `wordp` `word?` · `listp` `list?` · `arrayp` `array?` · `numberp` `number?` · `memberp` `member?` · `substringp` `substring?` · `beforep` `before?` · `and` · `or` · `not` · `true` · `false` |
| Numbers | `sum` · `difference` · `product` · `quotient` · `minus` · `remainder` · `modulo` · `int` · `round` · `abs` · `sqrt` · `power` · `exp` · `ln` · `log10` · `sin` · `cos` · `arctan` · `pi` · `random` · `rerandom` |
| Names and procedures | `make` · `name` · `local` · `localmake` · `thing` · `namep` `name?` · `names` · `procedures` · `procedurep` `procedure?` · `definedp` `defined?` · `primitivep` `primitive?` · `text` · `define` · `copydef` · `erase` `er` · `ern` · `erall` · `pprop` · `gprop` · `remprop` · `plist` |
| Control | `run` · `runresult` · `repeat` · `forever` · `repcount` · `#` · `?` · `if` · `ifelse` · `test` · `iftrue` `ift` · `iffalse` `iff` · `for` · `dotimes` · `while` · `until` · `do.while` · `do.until` · `stop` · `output` `op` · `ignore` · `catch` · `throw` · `error` |
| Templates | `map` · `map.se` · `filter` · `reduce` · `foreach` · `cascade` · `apply` · `invoke` |

Procedures can have optional inputs, as in Berkeley Logo: in `to star :size [:points 5]`,
`star 100` has five points and `(star 100 7)` has seven. A last input written `[:rest]` takes any that are left over.

Not here: files, workspaces, macros, `readlist` and the keyboard, and flood `fill` (use `filled`, which fills
the shape a list of instructions walks round).

## Where to go next

- Open the [Logo starting point](agent_transcripts.md#logo_demo) for all of these in their own boxes.
- [I'm in love with the Logo](https://hitogata.neocities.org/Logo) is the post that started this, and says why the
  language is worth loving.
- Brian Harvey's [Computer Science Logo Style](https://people.eecs.berkeley.edu/~bh/v1-toc2.html)
  is free to read, and is the best next step in the language itself.
- [The turtle, walking](alife_examples.md#the-turtle-walking) draws plants and curves from rewriting rules, with a turtle that only follows letters.
- [PostScript in a Box](postscript.md) and [Forth](forth_examples.md) are Field's other old languages that draw.
- [FLine examples](fline_examples.md) covers what to do with a line once the turtle has left it.
