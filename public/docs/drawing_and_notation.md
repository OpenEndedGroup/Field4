# Drawing and Notation

Press ++alt+d++ and the canvas becomes a drawing surface. Press it again and you are back with the boxes.

The drawing surface is [Excalidraw](https://excalidraw.com), the open-source whiteboard
([source on GitHub](https://github.com/excalidraw/excalidraw)), running inside Field over your
boxes. Its pens, shapes, arrows, text, toolbar and shortcuts are all there. Field starts with
Iosevka text, crisp lines and square corners; use the sloppiness and font controls if you prefer
the hand-drawn look. Your drawing stays where you put it, pans and zooms with the canvas, and is
saved with the document.

Your code can read the drawing and write to it. Every stroke is data a box can ask about, and every box can draw.

![Field with the drawing layer switched on: Excalidraw's toolbar across the top of the window, over a score drawn by a box's code, blue rectangles, a red pen-stroke glissando, a green level line and an orange playhead, with the box that drew them to the left](assets/chain_drawn_score/hero.png)

## Drawing

++alt+d++ switches the mouse and keyboard to the drawing; ++alt+d++ again gives them back to the boxes. While the drawing has them, Excalidraw's own keys work: `p` for the pen, `r` rectangle, `o` ellipse, `a` arrow, `l` line, `t` text, `e` eraser, and space-drag or two fingers to pan. Pinch to zoom, and the boxes zoom with you.

When drawing mode is off, your marks remain visible and clicks reach the boxes underneath. You
can also attach marks to boxes so they move together:

 * Draw an arrow from one box to another and it follows both when you drag them.
 * Use **Anchor Drawing to Boxes** in the command palette to attach selected marks to the boxes
   underneath. With nothing selected, it anchors every mark sitting on a box.

## A box that listens

Make a box and name it `listen`. It waits for you to draw. Each time you finish a pen stroke, it reads the stroke as an [`FLine`](fline_examples.md), draws a green copy of it offset to one side, and reports how long the stroke was:

```diffstatic {data-lang=kotlin}
notation.onStroke { s ->
    val line = s.toFLine()
    notation("echo") {
        stroke = "#2f9e44"
        stroke(line.byOffsetting(36f))
    }
    markdown("heard", "a stroke of ${s.points.size} points, ${s.length.toInt()} long")
}
```

A second box, named `tell`, draws an arrow from itself to the first. `thisBox.named("listen")` finds the box called `listen` in this document. The arrow's ends sit on the two boxes' edges, so dragging either box takes the arrow with it:

```diffstatic {data-lang=kotlin}
val listen = thisBox.named("listen")
notation {
    stroke = "#1971c2"
    arrow(from = thisBox, to = listen, label = "tells")
}
```

Run both, press ++alt+d++, pick the pen and draw. When you lift the pen, a green copy of your stroke appears beside it, and `listen` reports the stroke's size:

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1400x560" clip="0,0,1400,380" hide-toasts=true screenshot="assets/drawing_and_notation/listen.png" transcript="assets/transcripts/notation_listen_setup.yaml" padding="0" wait="0" timeout="120" embed=true hidden=true name="notation-listen" alt="The drawing layer switched on over two boxes, 'listen' and 'tell', joined by a blue arrow labelled 'tells'. A pale wave drawn with the pen runs across the canvas below them, a green copy of it runs alongside, and the listen box's output reports the stroke's point count and length."}
/*
The boxes come from the setup transcript. Switch the drawing layer on, as Alt-D does, take
the pen, and draw a wave with the mouse: a real stroke, which the listen box hears once it is
finished.
*/
ui.eval("window.toggleDrawingLayer(); return window.drawingLayerState()")
ui.waitForSelector("#field-drawing-layer .excalidraw", 15000.0)
var ready = ""
for (i in 0 until 60) {
    ui.pause(250)
    ready =
        ui.eval(
                """
                const s = window.drawingLayerState()
                const tools = document.querySelector("#field-drawing-layer .App-toolbar")
                const shown = !!tools && tools.getBoundingClientRect().width > 0
                return (s && s.active && shown) ? "ready" : "waiting"
                """.trimIndent(),
            )
            .toString()
    if (ready.contains("ready")) break
}
check(ready.contains("ready")) { "the drawing layer's toolbar never showed" }
ui.eval("window.drawingLayerSetTool('freedraw'); return 'ok'")
ui.pause(300)
fun x(k: Int) = 380 + k * 9.0
fun y(k: Int) = 270 + 70 * sin(k / 9.0)
ui.moveMouse(x(0), y(0))
ui.mouseDown()
for (k in 1..70) {
    ui.moveMouse(x(k), y(k))
    ui.pause(12)
}
ui.mouseUp()
var echoed = ""
for (i in 0 until 80) {
    ui.pause(250)
    echoed =
        ui.eval(
                """
                const els = window.drawingLayerScene()
                return els.some(e => !e.isDeleted && e.customData && e.customData.fieldKey === "echo") ? "echoed" : "waiting"
                """.trimIndent(),
            )
            .toString()
    if (echoed.contains("echoed")) break
}
check(echoed.contains("echoed")) { "the listen box never answered the stroke" }
ui.eval("window.drawingLayerSetTool('selection'); return 'ok'")
ui.pause(1200)
```


Everything else on this page builds on those two moves: code that draws, and code that reads what you drew.

## Drawing from code

`notation { }` draws. Everything a block makes belongs to the box that ran it, so running the box again replaces those marks rather than adding to them. Marks you drew by hand are never touched.

```diffstatic_runner {data-lang=kotlin screenshot="assets/drawing_and_notation/draw.png" capture="window" embed=true open-outputs="false" clip="0,0,1060,500" w="180" h="50" wait="3.0" timeout="90" name="notation-draw" alt="A box circled in blue, an arrow labelled 'points here' leading to a rectangle labelled 'a region', and a green wave, all drawn on the canvas by the box's code"}
notation {
    stroke = "#1971c2"
    ellipse(frame.x - 16, frame.y - 16, frame.w + 32, frame.h + 32)
    rect(560, 110, 260, 150, label = "a region")
    arrow(vec(frame.x + frame.w + 24, frame.y + 30), vec(550, 180), label = "points here")
    stroke((0..60).map { k -> vec(560 + k * 7.0, 400 + 50 * sin(k / 6.0)) }, stroke = "#2f9e44")
}
markdown("marks", "${notation.mine.size} marks drawn")
```

Inside the block, `frame` is still the box's own frame, its position and size on the canvas, which is how the ellipse circles the box. `label =` writes text on a shape, and `notation.mine` is the list of marks this box owns.

The block can make a `rect`, `ellipse`, `diamond`, `text`, `line`, `arrow`, `stroke` (a freehand stroke, from points or an `FLine`), or an Excalidraw frame with `frame(name, x, y, w, h)`, a named region that holds other marks; the call with arguments makes one, the bare `frame` is the box's. `arrow(from = thisBox, to = otherBox)` puts the ends on the two boxes' edges, and they stay there when either box moves. Give a block a key, `notation("overlay") { … }`, to keep a second set of marks that is replaced on its own.

A stroke can carry pen pressure, as one drawn with a tablet pen does: `stroke(line, pressure = { t -> 0.2 + 0.8 * t })` gives the pressure, 0 to 1, as a function of how far along the stroke the pen is. `mark.pressures` reads it back, from code-drawn and hand-drawn strokes alike, and [Drawn Strokes Become Paint](chain_drawn_paint.md) paints with it.

Marks made inside a `frame(name, x, y, w, h) { }` block belong to that frame, so Excalidraw clips them to it and drags them with it, and `notation.inside(frame)` finds them. Marks made inside `group { }` are grouped the way ++cmd+g++ groups them: select one and you have them all. `name =` gives a mark a label that code can find it by with `notation.named(...)`. Shapes take a `fillStyle` (`"solid"`, `"hachure"`, `"cross-hatch"`, `"zigzag"`) and an `opacity`, and the block's `roughness` and `dashed` set how the lines after them are drawn:

```diffstatic {data-lang=kotlin}
notation {
    roughness = 0.0
    frame("score", 560, 180, 480, 240) {
        rect(620, 220, 120, 30, name = "C5", fill = "#1971c2")
        rect(740, 300, 180, 30, name = "E4", fill = "#2f9e44", fillStyle = "cross-hatch")
    }
    group {
        ellipse(80, 500, 60, 40, fill = "#c2255c", opacity = 60)
        diamond(150, 495, 60, 50, fill = "#c2255c", opacity = 60)
    }
}
```

Any mark, hand-drawn or not, can be changed or removed:

```diffstatic {data-lang=kotlin}
val m = notation.named("tempo")!! // a mark labelled "tempo"
notation.edit(m) {
    stroke = "#e03131"
    text = "tempo 96"
}
notation.anchor(m, thisBox) // it now follows this box
notation.delete(m)
```

## Reading the drawing

`notation` is the whole drawing, seen from the box that asks:

```diffstatic {data-lang=kotlin}
for (m in notation.marks) println("${m.kind} ${m.label} at ${m.bounds}, over ${m.box?.name}")

notation.strokes // just the pen strokes; also .arrows .lines .texts .shapes .frames
notation.over(thisBox) // marks sitting on this box
notation.arrowsTo(thisBox) // arrows that end on it
notation.selected // what is selected in the drawing right now
```

Each mark knows its shape, position, colours and label (listed in the [Reference](#reference)), in the same canvas coordinates a box's `frame` uses, and `toFLine()` turns it into an `FLine` for everything Field can do with geometry.

## Listening to the drawing

A box can listen for finished strokes, arrows, text, or any change to the drawing:

```diffstatic {data-lang=kotlin}
notation.onStroke { s ->
    println("a stroke of ${s.points.size} points, over ${s.box?.name ?: "nothing"}")
}
notation.onText { t -> println("you wrote '${t.text}'") }
notation.onChange { edit -> println("${edit.added.size} added, ${edit.removed.size} removed") }
```

A handler runs once the stroke is finished, not while it is being drawn. Running the box again replaces its handlers, and stopping the box removes them. Changes a box makes itself do not call it back.

Press ++cmd+t++ and choose the `drawing-listener` [template](templates.md#templates-that-come-with-field)
to start with an `onStroke` handler you can edit.

## Letting the drawing fall

`notation.gravity()` turns the drawing into things with weight. Every rectangle, ellipse, diamond, text and pen stroke becomes a solid body, an arrow bound to a shape becomes a rope, and the drawing layer moves as they fall, swing and pile up. Return its `run()` from a box and the drawing falls for as long as the box runs:

```diffstatic {data-lang=kotlin}
notation.gravity().run()
```

Here is a drawing to drop. Make two boxes called `fall` and `weight`, with `notation.gravity().run()` in `fall`. In a third box run the code below to draw a flowchart hanging from a nail and a pile of shapes suspended in mid-air. The hatched rectangle named `floor` will catch the falling shapes, and the last arrow hangs `weight` from `fall`.

```diffstatic {data-lang=kotlin}
notation {
    roughness = 1.0
    rect(20, 640, 1360, 22, name = "floor", fill = "#868e96", fillStyle = "hachure")

    // a flowchart, hanging from a nail at (820, 40)
    val idea = rect(900, 90, 140, 60, label = "idea", fill = "#e8590c", fillStyle = "solid")
    val plan = rect(1060, 170, 140, 60, label = "plan", fill = "#1971c2", fillStyle = "solid")
    val build = diamond(1180, 250, 150, 90, label = "build?", fill = "#2f9e44", fillStyle = "solid")
    val ship = ellipse(1230, 380, 130, 70, label = "ship", fill = "#c2255c", fillStyle = "solid")
    arrow(vec(820, 40), idea)
    arrow(idea, plan)
    arrow(plan, build)
    arrow(build, ship)

    // a loose pile
    for (k in 0 until 5) {
        val x = 330 + k * 70.0
        rect(x, 260 - k * 30.0, 60, 40, fill = "#d0bfff", fillStyle = "solid")
        ellipse(x + 10, 340 - k * 20.0, 46, 46, fill = "#ffd8a8", fillStyle = "solid")
    }
    text("notes", 700, 300, size = 36)
    stroke((0..40).map { k -> vec(160 + 70 * cos(k * 0.157), 420 + 50 * sin(k * 0.157)) }, stroke = "#e03131")

    // a box hanging from a box
    arrow(from = thisBox.named("fall"), to = thisBox.named("weight"))
}
```

Launch `fall` and the drawing comes down:

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1400x700" video="assets/drawing_and_notation/gravity.mp4" fps="7" hide-toasts=true transcript="assets/transcripts/notation_gravity_setup.yaml" padding="0" wait="0" timeout="180" embed=true hidden=true name="notation-gravity" alt="A hand-drawn diagram over the canvas falls under gravity: the four-step flowchart swings down from its nail on a chain of arrows, the purple blocks and orange balls tumble onto the hatched floor and pile up, the word 'notes' and the red loop drop among them, and the weight box swings on its arrow beneath the fall box."}
/*
The boxes come from the setup transcript, and the diagram is already drawn. Switch the drawing
layer on and off, as Alt-D does, then launch `fall` and watch.
*/
ui.eval("window.toggleDrawingLayer(); return window.drawingLayerState()")
ui.waitForSelector("#field-drawing-layer .excalidraw", 15000.0)
ui.pause(1500)
ui.eval("window.toggleDrawingLayer(); return window.drawingLayerState()")
ui.pause(500)
thisBox.named("fall")!!.begin() // from here, so that no editor opens over the picture
ui.pause(6500)
```

Try drawing and deleting marks while the box runs. How a mark behaves depends on what you drew.

- A shape, a piece of text or a closed pen stroke is a solid of that outline; an open stroke or line is a chain of thin bars. A pen stroke drawn from one mark to another is a rope between them.
- Text inside a shape, or on an arrow, rides along with it.
- An arrow bound to a shape at either end is a [rope](#arrows-as-ropes) from that point, the length of the line you drew. An end bound to nothing is a nail where it was drawn, so `arrow(vec(820, 40), idea)` hangs `idea` from that point. Delete an arrow while the drawing falls and whatever it held drops.
- An arrow between two boxes, `arrow(from = a, to = b)` or one drawn by hand from box to box, hangs the boxes themselves: their frames move. The box running `gravity()` does not fall. Drag either box and it goes with your hand; when you stop, it swings from there.
- A mark you lock in the drawing layer's toolbar, one pinned from code with `notation.pin(mark)`, or one named or labelled `floor` or `ground` stays put, and things land on it and hang from it. With none of those, an invisible floor sits a little below the lowest mark.
- A mark you draw while the box runs falls too, half a second after you finish it.

Marks collide with each other, including two that share a rope. Moving marks lose a little speed to the air, so a swing dies down and the pile comes to rest.

Stopping the box puts the whole drawing, and any box it moved, back where it was. To keep the settled pile, call `notation.freeze()` while the box is still running. You can do this from another box or by running that line as a fragment in the same box. `notation.restore()` puts everything back without stopping the box.

`gravity()` takes `gravity` (in m/s², at 100 canvas units to the metre; try 2.0 for the Moon), `floor` (the y of the invisible floor), `bounce` (0 is dead, 1 is a superball), `friction`, `boxes = false` to leave boxes alone, and `restoreOnStop = false` to leave the drawing where it lands when the box stops. `breakAt` makes the ropes [breakable](#arrows-as-ropes). While things move, every frame sends the whole drawing to each window, so a drawing of more than 150 marks is written every second frame (more than 300, every third, and so on); `every = n` sets that yourself. Once everything has been still for a second, nothing is sent until the drawing changes.

### Arrows as ropes

An arrow hangs along the line you drew. Draw a straight one between two posts and it is taut; draw a curved one and it has that much slack to sag with. From code, `via` gives the points an arrow bends through on its way:

```diffstatic {data-lang=kotlin}
notation {
    val left = pin(rect(320, 230, 26, 80))
    val right = pin(rect(800, 230, 26, 80))
    arrow(left, right, name = "hammock", via = [vec(420, 400), vec(573, 440), vec(726, 400)])
    rect(500, 120, 130, 70, label = "crate")
}
```

`pin` holds the two posts where they are drawn. When the crate falls it lands in the arrow, and the arrow takes its shape from what is lying in it. A rope can also run over things. Below, an arrow joins a heavy mark to a light one over a round peg, and the heavy one pulls the light one up. The lamp hangs from a stroke of the pen:

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1400x700" video="assets/drawing_and_notation/ropes.mp4" fps="7" hide-toasts=true transcript="../../dev_docs/agents/transcripts/drawing_ropes.yaml" padding="0" wait="0" timeout="180" embed=true hidden=true name="notation-ropes" alt="A hand-drawn scene falls under gravity: a crate, a ball, a diamond and the word 'catch!' drop into a slack arrow strung between two posts, which sags to hold them; a heavy red block sinks to the floor and draws a small purple one up to a round peg; and an orange lamp swings on a pen stroke below a beam."}
/*
The boxes and the drawing come from the setup transcript. Switch the drawing layer on, as Alt-D
does, then launch `fall` and watch.
*/
ui.eval("window.toggleDrawingLayer(); return window.drawingLayerState()")
ui.waitForSelector("#field-drawing-layer .excalidraw", 15000.0)
ui.pause(1500)
ui.eval("window.toggleDrawingLayer(); return window.drawingLayerState()")
ui.pause(500)
thisBox.named("fall")!!.begin() // from here, so that no editor opens over the picture
ui.pause(8500)
```

Ropes pass through each other, through the marks they are tied to, and through any mark they were drawn across. They rest on everything else.

While the drawing falls, `notation.tension(mark)` says how hard a rope is pulling, in newtons. The rope's own weight is left out, so an empty one reads 0:

```diffstatic {data-lang=kotlin}
notation.tension(notation.named("hammock")!!)
```

A mark weighs what its area says it does: a square 100 units on a side pulls with 9.8 newtons when it hangs still. Give `gravity` a `breakAt` and a rope that pulls harder than that snaps, dropping what it held:

```diffstatic {data-lang=kotlin}
notation.gravity(breakAt = 20).run()
```

The drawing above is the [drawing_ropes](agent_transcripts.md#drawing_ropes) starting point. It has a box called `pull` that plots the tension in two of its ropes as they catch and swing.

To drop shapes your code makes, rather than marks in the drawing, see [Rigid bodies in the plane](physics.md#rigid-bodies-in-the-plane).

## A long tradition

Artists and composers spent much of the twentieth century pulling notation apart, and most of what they found is useful here.

Kandinsky's *Point and Line to Plane* (1926) treated the elements of a drawing as things with properties you could name and measure. In the 1950s composers took the hint. Morton Feldman's *Projection 1* (1950) gives the cellist boxes on a grid: time runs left to right, three rows say high, middle or low, and the pitches themselves are left open. Earle Brown's *December 1952* is a page of horizontal and vertical rectangles that can be read in any direction. Stockhausen's *Studie II* (1954) was published as a score of overlapping rectangles, each a band of frequencies over a stretch of time.

John Cage came closest to the idea behind this page. *Fontana Mix* (1958) is a kit of sheets with curved lines, transparencies of points, a grid and a straight line. The performer lays them over one another, draws a line from a point inside the grid to a point outside it, and measures where that line crosses the curves. The measurements become the piece. The score is read by intersection.

Others built machines to do the reading. Daphne Oram's Oramics drew sound on strips of 35mm film for photocells to follow, and Iannis Xenakis's UPIC (1977) turned drawings made on a tablet into sound. The traffic ran the other way too: Fluxus event scores and Sol LeWitt's wall drawings are instructions, text that makes the work when someone follows it.

Field sits in the middle of all this. A box can draw, which is LeWitt's direction, and a box can read what you drew, which is Cage's, in the same document while both are running.

## Reading by intersection

Draw a score, then lay a vertical line across it at beat 2: wherever the line crosses a mark, that mark is sounding at beat 2, at the pitch where they meet. A horizontal line does the same for one pitch, giving the beats at which something passes through it. Reading a drawing this way, by cutting it with a line, also makes a drawn line a value over time, the freehand counterpart of placing keys in [the keyframe editor](keyframe_editor.md). `notation.space` names a region and says what its axes mean. The region can be a frame, a box, or a rectangle:

```diffstatic {data-lang=kotlin}
val score = notation.space("score", x = 0.0..8.0, y = 84.0..48.0) // eight beats; MIDI 84 at the top
score.vertical(2.0) // everything at beat 2, as hits sorted by pitch
score.horizontal(66.0) // every place something passes F#4, as beats
score.events // every mark as an event: start, end, and the pitch it starts and ends on
```

A cut returns hits. A stroke crosses it at points, so a line that doubles back gives two hits, two voices at once. A shape or a text covers a stretch of it, a `span`, so a rectangle in a piano roll gives the pitches it covers. Each hit also says how far along its stroke it is (`along`), how fast the stroke is rising there in the space's units (`slope`, which for a score is semitones per beat), and, for a pen stroke, how hard the pen was pressing (`pressure`).

### Fontana Mix

*Fontana Mix* is a kit of overlaid sheets: the performer draws a straight line from a point inside a grid to a point outside it and measures where it crosses a set of curves. Here is that kit drawn by code: six curves, a grid, a point, and the straight line from the point inside the grid to one outside it. The box cuts the curves with the line and reports where the line meets each one:

```diffstatic_runner {data-lang=kotlin screenshot="assets/drawing_and_notation/fontana.png" capture="window" embed=true open-outputs="false" clip="0,0,1060,510" w="180" h="50" wait="3.0" timeout="90" name="notation-fontana" alt="Six coloured curves across a frame labelled 'fontana mix', a grey grid and point, a straight line from the point to the frame's corner, and the box's readout listing where the line crosses four of the curves"}
val colors = ["#e03131", "#1971c2", "#2f9e44", "#f08c00", "#9c36b5", "#0c8599"]
notation {
    frame("fontana mix", 260, 30, 780, 460)
    for (i in 0 until 6) {
        val curve = (0..48).map { k -> vec(280 + k * 15.4, 80 + i * 66 + 45 * sin(k / 5.0 + i * 1.9)) }
        stroke(curve, name = "curve ${i + 1}", stroke = colors[i])
    }
    rect(520, 170, 200, 170, name = "grid", stroke = "#868e96")
    ellipse(580, 230, 10, 10, name = "point", fill = "#868e96")
    line([vec(585, 235), vec(1010, 470)], name = "the line", stroke = "#1e1e1e")
}
val line = notation.named("the line")!!
val crossings = notation.intersect(line.start!!, line.end!!).filter { it.mark.name!!.startsWith("curve") }
markdown("readings", crossings.joinToString("  \n") { "${it.mark.name}: %.2f along the line".format(it.value) })
```

In the starting point below, you draw that line yourself with `l`, and the box reads it each time you move it.

### Projection 1

Feldman's grid, read as events. Time runs across the frame and the three rows are high, middle and low. Each rectangle is a note, and the box reports when it starts, how long it lasts, and which row it is in:

```diffstatic_runner {data-lang=kotlin screenshot="assets/drawing_and_notation/projection.png" capture="window" embed=true open-outputs="false" clip="0,0,1080,300" w="180" h="50" wait="3.0" timeout="90" name="notation-projection" alt="A frame labelled 'projection' divided into three rows, with four blue rectangles in different rows, and the box's readout of each rectangle's beat, length and register"}
notation {
    stroke = "#868e96"
    frame("projection", 260, 30, 800, 240)
    for (row in 1..2) line([vec(260, 30 + row * 80), vec(1060, 30 + row * 80)])
    fill = "#1971c2"
    rect(300, 42, 120, 56)
    rect(500, 122, 200, 56)
    rect(740, 202, 80, 56)
    rect(900, 42, 120, 56)
}
val score = notation.space("projection", x = 0.0..10.0, y = 3.0..0.0) // ten beats; three rows
fun register(v: Double) = when {
    v >= 2 -> "high"
    v >= 1 -> "middle"
    else -> "low"
}
markdown(
    "events",
    score.events
        .filter { it.mark.kind == MarkType.RECTANGLE }
        .joinToString("  \n") {
            "beat %.1f for %.1f, %s".format(it.start, it.duration, register(it.value))
        },
)
```

### A crescendo

A hairpin is a good thing to cut. A vertical line crosses its two sides once each, and the gap between the crossings is how loud it is at that moment: nothing at the point, most at the mouth. It makes no difference whether the hairpin is one pen stroke drawn as a `<` or two separate lines, because the box reads the spread of everything the cut meets.

The hairpin below is drawn by code with a little wobble in it. In your own document you draw it with the pen:

```diffstatic_runner {data-lang=kotlin screenshot="assets/drawing_and_notation/crescendo.png" capture="window" embed=true open-outputs="false" clip="0,0,1080,330" w="180" h="50" wait="3.0" timeout="90" name="notation-crescendo" alt="A red hand-drawn crescendo hairpin opening to the right inside a frame labelled 'dynamics', and the box's readout of the hairpin's width at each beat as a dynamic marking from niente to ff"}
notation {
    frame("dynamics", 260, 30, 800, 200)
    val hand = { i: Int -> 2.5 * sin(i * 2.3) + 1.5 * sin(i * 0.7) } // a hand is not a ruler
    val hairpin =
        (0..60).map { i ->
            val k = if (i <= 30) i else 60 - i // out along the top, back along the bottom
            val side = if (i <= 30) -1 else 1
            vec(1020 - k * 23.0, 130 + side * (75 - k * 2.5) + hand(i))
        }
    stroke(hairpin, name = "hairpin", stroke = "#e03131")
}
val dynamics = notation.space("dynamics", x = 0.0..8.0, y = 0.0..1.0)
val markings = ["niente", "pp", "p", "mp", "mf", "f", "ff"]
markdown(
    "dynamics",
    (0..7).joinToString("  \n") { beat ->
        val ys = dynamics.vertical(beat.toDouble()).filter { !it.isSpan }.map { it.value }
        val gap = if (ys.size >= 2) ys.max() - ys.min() else 0.0
        "beat $beat: %.2f %s".format(gap, markings[(gap / 0.75 * 6).roundToInt().coerceIn(0, 6)])
    },
)
```

Draw two hairpins, or a diminuendo after the crescendo, and the same reading code reads them.

## The starting point

Open [drawing_notation](agent_transcripts.md#drawing_notation) from the welcome screen's starting points. It has the ideas on this page as six boxes you run and then draw against: `draw`, `read`, `listen`, `projection 1`, `fontana mix` and `crescendo`. Or [browse it in the offline viewer](offline.html?file=assets/agent_transcripts/drawing_notation/metadata.edn). The offline viewer draws the drawing layer under the boxes too: [this small document](offline.html?file=assets/offline_viewer_demo/metadata.edn) has a drawing written by its `sketch` box, and notes on every box.

[notation_elements](agent_transcripts.md#notation_elements) draws every kind of mark from code, reads a score, and calls each part of the API once in a box called `audit`, which prints one line per call.

## Reference

| | |
| --- | --- |
| `notation.marks` | every mark, back to front; also `.strokes` `.arrows` `.lines` `.texts` `.shapes` `.frames` `.mine` |
| `notation["id"]`, `notation.named("x")` | one mark, by id or by label |
| `notation.over(box)`, `.arrowsFrom(box)`, `.arrowsTo(box)` | marks in relation to a box |
| `notation.near(point, r)`, `.inside(rect)` | marks by position |
| `notation { … }`, `notation("key") { … }` | draw marks this box owns |
| `frame(name, x, y, w, h) { … }`, `group { … }` | marks that belong to a frame, marks grouped together; `mark.frame`, `mark.groups`, `notation.inside(frame)`, `notation.grouped(m)` read them |
| `arrow(a, b, via = […])` | an arrow that bends through the points given |
| `notation.gravity().run()`, `.freeze()`, `.restore()` | let the drawing fall, keep it where it fell, put it back |
| `notation.tension(m)`, `notation.pin(m)` | how hard a rope pulls, in newtons; hold a mark still while the drawing falls (`pin(m)` inside `notation { … }`) |
| `notation.edit(m) { … }`, `.delete(m)`, `.anchor(m, box)` (or `m.anchorTo(box)`), `.clear()` | change marks; the editor sets `stroke`, `fill`, `fillStyle`, `strokeStyle`, `dashed`, `roughness`, `opacity`, `text`, position and size |
| `mark.points`, `mark.pressures`, `mark.pressuresAlong(n)` | a stroke's points and its pen pressure, per point or evenly spaced; [painted](chain_drawn_paint.md) |
| `notation.onStroke`, `.onArrow`, `.onText`, `.onChange` | react to what people draw |
| `notation.vertical(x)`, `.horizontal(y)`, `.intersect(a, b)` | cut the canvas |
| `notation.space(region, x = …, y = …)` | a region with its own axes; the region is a name, a mark, a box or a rect, and the mark that defines it is not read as a note |
| `space.vertical(t)`, `.horizontal(v)`, `.events`, `.between(t0, t1)`, `.sounding(t)` | read it |
| `mark.kind`, `.bounds`, `.points`, `.stroke`, `.fill`, `.label`, `.box`, `.fromBox`, `.toBox`, `.toFLine()`, `.yAt(x)`, `.xAt(y)` | one mark; `points` are in canvas coordinates, and `label` is the mark's own text, the text written inside it, or a name given from code |

!!! note "Colours"
    Field shows the drawing in Excalidraw's dark theme, which draws every colour through an inversion. A colour given from code is stored adjusted for it, so greys, greens and blues appear as asked, and `stroke` and `fill` read back the colour you gave. The default ink, `#1e1e1e`, still follows the theme, so it shows light on dark. Warm and pale colours (`#e03131`, `#ffec99`) lie outside what the inversion can show and appear duller or shifted.

The drawing is one scene per document, kept in the document's root box. When code and a hand change it at the same moment, both changes are kept.

Next on the Tour, [The Documentation Browser](completion_doc_browser.md) shows how to find out what calls like these do without leaving the editor.

## Where to go next

To use canvas strokes as program inputs, see [A Drawn Score, Heard](chain_drawn_score.md)
for a score or [Drawn Strokes Become Paint](chain_drawn_paint.md) for pressure-sensitive brushes.

Pass a stroke's points to a stick drawn through [marbled ink](marbling.md#with-your-own-hands).

To hang and break ropes your code makes, see [Ropes and cloth that push back](physics.md#ropes-and-cloth-that-push-back).

Use [Drawing on iPad](drawing_on.md) to bring pen input from a tablet into a Field document.
