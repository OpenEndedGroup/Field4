# Machines that draw

<div data-field-transcript-gallery hidden></div>

What can you draw with a few stiff bars, some pins and a crank? This talk goes from a bent loop to a perfectly
straight line, then to legs that walk and a search for the machine that draws your own curve, and ends with machines you could cut out
and turn by hand.

[Open →](offline.html?file=assets/agent_transcripts/explainer_machines/metadata.edn)

Follow the talk figure by figure on this page. Each figure is a box in the document: you'll see its code and what it
draws, with the slide that uses it in the margin. **Open →** shows the whole document beside the page;
**Open in Field·4** imports an editable copy. To give the talk, run its `deck` box in Field's desktop app.
[Live figures beside prose](presentation_studio.md#live-figures-beside-prose) shows how to build a deck like this one.

## A crank and a pen

<figure class="field-margin-figure" markdown>
![The slide “A crank and a pen”: its prose on the left, and on the right an orange crank, a blue bar and a green bar, with a pen drawing a pink loop.](assets/explainer_machines/slides/crank.png)
</figure>

Turn a crank and its end goes round in a circle. Join a second bar to it, hold that bar's far end with a
third, and a pen on the middle bar draws something else. Four pivots and three bars make this:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_machines/four.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="8" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-machines-four" alt="An orange crank turns under a blue bar held at its far end by a green one. A triangle on the blue bar carries a pink pen, which goes round and round a narrow pink loop that crosses itself."}
import afield.geometry.kinematics.*

// Where the pivots are. Drag any of them and the bars are cut to fit.
var places =
    ["O" to vec(215, 265), "A" to vec(262, 225), "B" to vec(385, 130), "C" to vec(465, 265), "P" to vec(300, 85)]
        .toMap()

fun machine() = linkage {
    ground("O", places["O"]!!)
    ground("C", places["C"]!!)
    crank("A", about = "O", at = places["A"]!!)
    joint("B", "A", "C", at = places["B"]!!)
    pen("P", on = "A" to "B", at = places["P"]!!)
}

val ink = vec(1.0, 0.35, 0.45, 1.0)
var m = machine()
var path = m.trace("P")
var turns = 0.0
var held = false

// Pressing stops the crank. Moving a pivot builds the machine again around where everything is now.
fun drag(e: LinesDragEvent) {
    if (e.phase == LinesDragEvent.Phase.START) {
        held = true
        places = m.at(m.angleAt(turns)).places
    }
    if (e.handle != null) {
        places = places + (e.handle!! to vec(e.x, e.y))
        m = machine()
        turns = 0.0
        path = m.trace("P")
    }
    if (e.phase == LinesDragEvent.Phase.END) held = false
}

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    if (!held) turns += (now - last) / 4
    last = now

    val pose = m.at(m.angleAt(turns))
    path.color = ink
    path.thickness = 3.0
    lines(
        [path] + pose.drawing(width = 14.0),
        channel = "machine",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(100.0, 30.0, 420.0, 360.0),
        sizePanel = true,
        handles = pose.places.map { (name, p) -> LinesHandle.xy(name, p.x.d, p.y.d, radius = 14.0) },
        onDrag = ::drag,
    )
    markdown("crank", m.lock ?: "The crank goes all the way round.")
    delay(16) // sixty pictures a second is plenty
}
```

Every pivot is a handle. Drag the pen `P` first, then the pivot `B`, then the crank pin `A`. The crank waits while
you hold a pivot, and the bars are cut to fit wherever you put it. If you cut them so that they cannot reach all the way
round, the crank swings back and forth instead and the line under the drawing says which bars are too short.

A machine is written as a list of its pivots, each hung from the ones before it:

```diffstatic {data-lang=kotlin}
val machine = linkage {
    ground("O", 200, 260) // fixed to the page
    ground("C", 460, 260)
    crank("A", about = "O", length = 60) // turns about O
    joint("B", "A" to 160, "C" to 150) // where a bar from A meets a bar from C
    pen("P", on = "A" to "B", along = 0.3, off = 0.5) // fixed to the bar A–B
}
lines(machine.at(PI / 3).drawing() + machine.trace("P"))
```

[`at`](reference/graphics.md#linkage-kt--linkage--at) gives the pose for one crank angle, and
[`trace`](reference/graphics.md#linkage-kt--linkage--trace) the pen's whole path as an `FLine`. The two bars at `B` could
meet on either side, so a `joint` has a `side`; the machine stays on the side it was built on. Give a pivot a place
instead of lengths, `joint("B", "A", "C", at = vec(385, 130))`, and its bars are measured from where it sits. That is all the
dragging in these boxes does: it moves one place and builds the machine again.

## Every pen at once

<figure class="field-margin-figure" markdown>
![The slide “Every pen at once”: its prose on the left, and on the right a plate of 63 coloured holes with a thin curve for each.](assets/explainer_machines/slides/family.png)
</figure>

The pen could have been anywhere on the bar. Here the bar carries a plate with 63 holes in it, and every hole
draws its own curve:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_machines/family.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="12" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-machines-family" alt="A plate with 63 coloured holes rides on the moving bar. Each hole goes round its own thin curve: fat red and orange ovals near the crank, narrow green and blue loops in the middle, purple crescents at the far end. One green curve is drawn heavily."}
import afield.geometry.kinematics.*

var places = ["O" to vec(205, 285), "A" to vec(238, 260), "B" to vec(362, 185), "C" to vec(385, 290)].toMap()

// A plate riding on the bar A–B, drilled with 63 holes: 9 along the bar, 7 across it.
val holes = 7 { row -> 9 { col -> -0.3 + 0.2 * col to -0.35 + 0.2 * row } }.flatten()

fun machine() = linkage {
    ground("O", places["O"]!!)
    ground("C", places["C"]!!)
    crank("A", about = "O", at = places["A"]!!)
    joint("B", "A", "C", at = places["B"]!!)
    for ((k, hole) in holes.withIndex()) pen("hole $k", on = "A" to "B", along = hole.first, off = hole.second)
}

fun ink(k: Int, alpha: Double) = okhsl(20.0 + 38.0 * (k % 9), 0.9, 0.52 + 0.05 * (k / 9), alpha)

// Every hole's curve, all the way round. The chosen one is drawn heavily.
var chosen = 40
fun curves() =
    holes.indices.map { k ->
        m.trace("hole $k", pieces = 32).apply {
            thickness = if (k == chosen) 5.0 else 1.3
            color = ink(k, if (k == chosen) 1.0 else 0.75)
        }
    }

var m = machine()
var paths = curves()
var turns = 0.0
var held = false

fun drag(e: LinesDragEvent) {
    val pose = m.at(m.angleAt(turns))
    if (e.phase == LinesDragEvent.Phase.START) {
        held = true
        places = pose.places
        // A press away from the pivots picks the nearest hole.
        if (e.handle == null) chosen = holes.indices.minBy { pose["hole $it"].distance(vec(e.x, e.y)) }
    }
    if (e.handle != null) {
        places = places + (e.handle!! to vec(e.x, e.y))
        m = machine()
        turns = 0.0
    }
    paths = curves()
    if (e.phase == LinesDragEvent.Phase.END) held = false
}

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    if (!held) turns += (now - last) / 6
    last = now

    val pose = m.at(m.angleAt(turns))
    val pins =
        holes.indices.map { k ->
            val at = pose["hole $k"]
            fline { circle(at.x, at.y, if (k == chosen) 6.0 else 2.6, segments = if (k == chosen) 0 else 8) }
                .apply {
                    filled = true
                    color = ink(k, 1.0)
                }
        }
    val plate = polylineFrom([0, 8, 62, 54].map { pose["hole $it"] }, closed = true).apply {
        filled = true
        color = vec(0.36, 0.62, 0.86, 0.18)
    }
    lines(
        [plate] + paths + pose.drawing(width = 12.0, pen = null) + pins,
        channel = "family",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(20.0, 30.0, 455.0, 390.0),
        sizePanel = true,
        handles = ["O", "A", "B", "C"].map { LinesHandle.xy(it, pose.x(it), pose.y(it), radius = 14.0) },
        onDrag = ::drag,
    )
    delay(16)
}
```

Holes near the crank pin draw near-circles, because the crank pin does. Holes near the other end rock to and fro
along an arc, because that end swings about its fixed pivot. In between, one kind of curve turns into the other, by way of
beans, teardrops, figures of eight and curves with a sharp point. Press on the plate to pick a hole, and drag any of the four pivots to
change all 63 curves together.

A machine with its three moving bars joined like this is called a **four-bar linkage**, the fourth bar being the page.

## Nearly straight

<figure class="field-margin-figure" markdown>
![The slide “Nearly straight”: its prose on the left, and on the right two long bars joined by a short one, and beside them the wobble in the line they draw, a hundred times wider.](assets/explainer_machines/slides/watt.png)
</figure>

Is there a hole that draws a straight line? James Watt wanted one for his steam engine, whose piston went straight up and down while the
beam it pushed swung in an arc. His answer, in 1784, was to pit two arcs against each other. The two long bars
curve opposite ways, and half way between their ends the bends nearly cancel:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_machines/watt.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="10" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-machines-watt" alt="Two long bars rock up and down with a short one between them. The pen in the middle of the short bar runs up and down the straight middle stroke of a leaning figure of eight. Beside it the same stroke stretched a hundred times sideways is a stretched S."}
import afield.geometry.kinematics.*

// Two long bars from fixed pivots, and a short one between them with a pen half way along.
var short = 100.0
fun machine() = linkage {
    ground("O", 60, 200 - short / 2)
    ground("C", 400, 200 + short / 2)
    crank("A", about = "O", at = vec(230, 200 - short / 2))
    joint("B", "A", "C", at = vec(230, 200 + short / 2))
    pen("P", on = "A" to "B")
}

// How far the pen strays from the line x = 230 on its way from 60 above the middle to 60 below, with x stretched 100
// times.
fun stray() = m.poses(4000).filter { abs(it.y("P") - 200) <= 60 && abs(it.x("P") - 230) < 20 }
fun magnified() = fline {
    stray().forEachIndexed { i, p ->
        val x = 545 + 100 * (p.x("P") - 230)
        if (i == 0) moveTo(x, p.y("P")) else lineTo(x, p.y("P"))
    }
}

val ink = vec(1.0, 0.35, 0.45, 1.0)
val faint = vec(1.0, 1.0, 1.0, 0.35)
var m = machine()
var drawn = listOf<FLine>()
var says = ""

fun build() {
    m = machine()
    val eight = m.trace("P", whole = true).apply {
        color = vec(1.0, 0.35, 0.45, 0.4)
        thickness = 2.0
    }
    val stroke = m.trace("P").apply {
        color = ink
        thickness = 3.5
    }
    val straight = fline {
        moveTo(545, 125)
        lineTo(545, 275)
    }
        .apply {
            color = faint
            caption = LineCaption("the middle,", 545.0, 285.0, size = 20.0, anchor = "middle", color = vec(1, 1, 1, 1))
        }
    drawn = [
        eight,
        stroke,
        straight,
        magnified().apply {
            color = ink
            thickness = 2.5
            caption =
                LineCaption("100× wider", 545.0, 308.0, size = 20.0, anchor = "middle", color = vec(1, 1, 1, 1))
        },
    ]
    says = "Over 120 units the pen strays at most **${stray().maxOf { abs(it.x("P") - 230) }.f3}** from straight."
}

controlGroup {
    slider("short bar", 40.0, 220.0, initialValue = short) {
        short = it
        build()
    }
}
build()

val start = AnimationClock.nowSeconds()
loop {
    val pose = m.at(m.angleAt((AnimationClock.nowSeconds() - start) / 5))
    lines(
        drawn + pose.drawing(width = 13.0),
        channel = "machine",
        w = 640.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, -30.0, 640.0, 480.0),
        sizePanel = true,
    )
    markdown("line", says)
    delay(16)
}
```

The bright part of the line is what the pen draws as the machine rocks. The faint part is the rest of the curve, which the bars can reach
if the short bar is taken over to its other side at the end of the swing. On the right is the middle of the stroke with its width
stretched a hundred times. Make the short bar longer or shorter with the slider and the wobble changes, but it does not go away. Alfred Kempe
gave the reason in [a lecture on linkages](https://www.gutenberg.org/ebooks/25155) in 1876: "it is impossible to have such a curve partly straight and partly curved".

## Turning a circle inside out

<figure class="field-margin-figure" markdown>
![The slide “Why it is a line”: its prose on the left, and on the right a grey circle through the point F, and the straight pink line that P draws.](assets/explainer_machines/slides/why-a-line.png)
</figure>

An exact straight line took another eighty years, and it came from a piece of geometry. Fix a point F. Send every point Q to a partner P on the same ray from F, chosen so that
the two distances multiply to a constant: FQ × FP = k. Points close to F go far away, and far ones come close.

Let Q go round a circle, and watch P:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_machines/inversion.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="12" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-machines-inversion" alt="A white dot F, a grey circle with an orange dot Q going round it, and a pink circle that P goes round at the same time, always on the line from F through Q. The grey circle grows until it passes through F, and the pink one swells and flattens into a straight upright line."}
import afield.geometry.kinematics.*

// Q goes round the grey circle. P is on the ray from F through Q, placed so that FQ × FP is always k.
val f = vec(120, 190)
val k = 140.0 * 140.0
var centre = vec(255, 190)
var radius = 85.0
var touched = false

fun partner(q: Vec2) = f + (q - f) * (k / (q - f).lengthSquared())
fun onCircle(a: Double) = centre + vec(cos(a), sin(a)) * radius

// The path of P, leaving out what is far off the page.
fun path() = fline {
    var inside = false
    for (i in 0..720) {
        val p = partner(onCircle(2 * PI * (i + 0.5) / 720))
        val now = p.x.isFinite() && abs(p.x) < 900 && abs(p.y) < 900
        if (now) if (inside) lineTo(p) else moveTo(p)
        inside = now
    }
}

fun drag(e: LinesDragEvent) {
    touched = true
    if (e.handle == "centre") centre = vec(e.x, e.y)
    if (e.handle == "size") radius = max(12.0, abs(e.x - centre.x))
    // Close to passing through F, pass through F.
    val toF = centre.distance(f).d
    if (abs(toF - radius) < 5) radius = toF
}

val start = AnimationClock.nowSeconds()
loop {
    val t = AnimationClock.nowSeconds() - start
    // Until you take hold of it, the circle swells until it reaches F, waits there, and shrinks again.
    if (!touched) radius = 85.0 + 50.0 * (0.5 - 0.8 * cos(2 * PI * t / 12)).coerceIn(0.0, 1.0)
    val throughF = abs(radius - centre.distance(f)) < 1e-3
    val q = onCircle(t * 0.9)
    val p = partner(q)
    val grey = vec(0.62, 0.70, 0.80, 1.0)
    val ink = vec(1.0, 0.35, 0.45, 1.0)
    fun dot(at: Vec2, r: Double, c: Vec4, name: String) = fline {
        circle(at.x, at.y, r)
    }
        .apply {
            filled = true
            color = c
            caption = LineCaption(name, at.x + 10.0, at.y - 24.0, size = 18.0, color = vec(1, 1, 1, 1))
        }
    val circle = fline {
        circle(centre.x, centre.y, radius)
    }
        .apply {
            color = grey
            thickness = 3.0
        }
    val ray = fline {
        moveTo(f)
        lineTo(if (p.distance(f) > q.distance(f)) p else q)
    }.apply { color = vec(1.0, 1.0, 1.0, 0.4) }
    val grips =
        [centre, centre + vec(radius, 0)].map { at ->
            fline { circle(at.x, at.y, 6) }
                .apply {
                    color = grey
                    thickness = 1.5
                }
        }
    val dots = [dot(f, 6.0, vec(1, 1, 1, 1), "F"), dot(q, 7.0, vec(0.98, 0.56, 0.24, 1.0), "Q"), dot(p, 7.0, ink, "P")]
    val r = f + (centre - f) * 2.0
    val proof = MutableList(0) { fline {} }
    if (throughF) {
        proof +=
            fline {
                moveTo(f)
                lineTo(r)
                lineTo(q)
            }.apply { color = vec(1.0, 1.0, 1.0, 0.4) }
        proof += dot(r, 4.0, vec(1, 1, 1, 1), "R")
        proof += dot(partner(r), 4.0, vec(1, 1, 1, 1), "M")
    }
    lines(
        [
            path().apply {
                color = ink
                thickness = 3.0
            },
            circle,
            ray,
        ] + proof + grips + dots,
        channel = "inversion",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(85.0, -5.0, 455.0, 390.0),
        sizePanel = true,
        handles = [
            LinesHandle.xy("size", centre.x.d + radius, centre.y.d, priority = 1, radius = 14.0),
            LinesHandle.xy("centre", centre.x.d, centre.y.d, radius = 16.0),
        ],
        onDrag = ::drag,
    )
    markdown(
        "shape",
        if (throughF) "The circle goes **through F**, and P draws a straight line."
        else "The circle misses F, and P draws another circle.",
    )
    delay(16)
}
```

P goes round a circle too. As Q's circle swells towards F, P's circle swells much faster. When Q's circle passes *through* F,
Q comes as close to F as you like, P goes as far away as you like, and the only circle with room for that is a straight line. Take hold of the circle by its centre or its edge to move it yourself.

The reason is a pair of similar triangles. Let R be the point of Q's circle opposite F, and M the point where P's line crosses the line through F and R. Q sees
the diameter FR at a right angle, so the triangles FQR and FMP have the same angles, and FQ × FP = FR × FM. The right-hand side does not depend on Q. So M
stays put, and P is always on the line through M at right angles to FR.

## Exactly straight

<figure class="field-margin-figure" markdown>
![The slide “Exactly straight”: its prose on the left, and on the right a kite of bars holding a rhombus, whose far corner draws an upright pink line.](assets/explainer_machines/slides/peaucellier.png)
</figure>

So a machine that keeps FQ × FP constant, and takes Q round a circle through F, draws a straight line. Charles-Nicolas Peaucellier, an engineer in the French
army, found one in 1864:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_machines/peaucellier.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="10" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-machines-peaucellier" alt="A long narrow kite of blue and purple bars holds a rhombus. An orange crank swings one corner of the rhombus along a circle, and the opposite corner runs up and down a straight pink line."}
import afield.geometry.kinematics.*

// Seven bars: two of 200 from F, a rhombus of four 80s, and a crank of 74 from C that keeps Q on a circle.
var c = vec(170, 190)
fun machine() = linkage {
    ground("F", 96, 190)
    ground("C", c)
    crank("Q", about = "C", length = 74)
    joint("A", "F" to 200, "Q" to 80)
    joint("B", "F" to 200, "Q" to 80, side = Side.RIGHT)
    joint("P", "A" to 80, "B" to 80)
}

val ink = vec(1.0, 0.35, 0.45, 1.0)
var m = machine()
var path = m.trace("P")
var turns = 0.0

fun drag(e: LinesDragEvent) {
    if (e.handle == null) return
    // Within five units of the right place, go there.
    val to = vec(e.x, e.y)
    c = if (to.distance(vec(170, 190)) < 5) vec(170, 190) else to
    val next = machine()
    if (next.atOrNull(0.0) == null) return
    m = next
    path = m.trace("P")
}

val began = AnimationClock.nowSeconds()
loop {
    val pose = m.at(m.angleAt((AnimationClock.nowSeconds() - began) / 5))
    val q = pose["Q"] - pose["F"]
    val p = pose["P"] - pose["F"]
    val round = fline {
        circle(c.x, c.y, 74)
    }
        .apply {
            color = vec(0.98, 0.56, 0.24, 0.45)
            thickness = 2.0
        }
    val ray = fline {
        moveTo(pose["F"])
        lineTo(pose["P"])
    }.apply { color = vec(1.0, 1.0, 1.0, 0.4) }
    val names = [
        "F" to vec(-24, -20),
        "Q" to (p - q) * 0.3 + vec(-5, -20),
        "P" to vec(14, -8),
        "C" to vec(-6, -34),
        "A" to vec(-6, -30),
        "B" to vec(-6, 16),
    ].map { (name, by) ->
        fline { circle(pose.x(name), pose.y(name), 1) }
            .apply {
                color = vec(1.0, 1.0, 1.0, 0.0)
                caption = LineCaption(
                    name,
                    pose.x(name) + by.x,
                    pose.y(name) + by.y,
                    size = 16.0,
                    color = vec(1, 1, 1, 1),
                )
            }
    }
    lines(
        [
            round,
            path.apply {
                color = ink
                thickness = 3.5
            },
            ray,
        ] + pose.drawing(width = 13.0) + names,
        channel = "machine",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(-22.0, -10.0, 455.0, 390.0),
        sizePanel = true,
        handles = [LinesHandle.xy("C", c.x.d, c.y.d, radius = 18.0)],
        onDrag = ::drag,
    )
    markdown(
        "product",
        "FQ × FP = ${q.length().f1} × ${p.length().f1} = **${(q.length() * p.length()).f0}** · P is ${p.x.d.f3} across from F",
    )
    delay(16)
}
```

The four short bars make a rhombus, with Q and P at opposite corners. The two long ones hold its other corners, A and B, at equal distances from F, so F, Q and P are always in line.
Call the middle of the rhombus N. Then FQ is FN − NQ and FP is FN + NQ, and

FQ × FP = FN² − NQ² = (FN² + NA²) − (NQ² + NA²) = FA² − QA².

The last two are bars. They never change length, so neither does the product: 200² − 80² = 33600.

The crank makes Q's circle pass through F, because C is as far from F as it is from Q. Drag C away and the circle misses F: the straight line
bends into an arc of a very large circle. Push it back and it snaps straight.

## A leg

<figure class="field-margin-figure" markdown>
![The slide “A leg”: its prose on the left, and on the right a leg of eleven bars above the dots its foot leaves.](assets/explainer_machines/slides/leg.png)
</figure>

Straight is only one thing to want. Theo Jansen builds
[animals that walk along the beach](https://www.strandbeest.com/) on the wind, and what he wanted was a foot: flat along the ground while
it carries weight, then up and quickly forward for the next step. He found bar lengths that do it with one crank and no knees to control.

```diffstatic_runner {data-lang=kotlin video="assets/explainer_machines/leg.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="8" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-machines-leg" alt="A leg of eleven bars and two shaded triangles hangs from two fixed pivots, turned by a small orange crank. Its foot slides along a flat row of crowded pink dots, then swings back over an arc of spread-out grey ones."}
import afield.geometry.kinematics.*

// One leg of Theo Jansen's walking machines, from his published bar lengths. The page is three times his units.
val s = 3.0
val jansen = linkage {
    ground("O", 400, 130)
    ground("Y", 400 - 38 * s, 130 + 7.8 * s)
    crank("Z", about = "O", length = 15 * s)
    joint("X", "Z" to 50 * s, "Y" to 41.5 * s, side = Side.RIGHT)
    joint("W", "Z" to 61.9 * s, "Y" to 39.3 * s)
    joint("V", "Y" to 40.1 * s, "X" to 55.8 * s)
    joint("U", "V" to 39.4 * s, "W" to 36.7 * s, side = Side.RIGHT)
    joint("foot", "U" to 65.7 * s, "W" to 49 * s, side = Side.RIGHT)
    plate("Y", "X", "V")
    plate("W", "U", "foot")
}

// The same machine with its bars cut to fit wherever the pivots have been dragged.
fun rebuilt(at: Map<String, Vec2>) = linkage {
    ground("O", at["O"]!!)
    ground("Y", at["Y"]!!)
    crank("Z", about = "O", at = at["Z"]!!)
    joint("X", "Z", "Y", at = at["X"]!!)
    joint("W", "Z", "Y", at = at["W"]!!)
    joint("V", "Y", "X", at = at["V"]!!)
    joint("U", "V", "W", at = at["U"]!!)
    joint("foot", "U", "W", at = at["foot"]!!)
    plate("Y", "X", "V")
    plate("W", "U", "foot")
}

var m = jansen
var places = m.at(0.0).places
var turns = 0.0
var held = false
var steps = listOf<FLine>()
var says = ""

// The foot at 60 equal moments of a turn: pink while it is within 2 units of the ground, grey in the air.
fun footsteps() {
    val feet = m.poses(60).map { it["foot"] }
    val ground = feet.maxOf { it.y }
    val down = feet.map { it.y > ground - 2 * s }
    steps =
        feet.mapIndexed { i, p ->
            fline { circle(p.x, p.y, if (down[i]) 4.5 else 3.0) }
                .apply {
                    filled = true
                    color = if (down[i]) vec(1.0, 0.35, 0.45, 1.0) else vec(0.7, 0.75, 0.82, 0.8)
                }
        } +
            fline {
                moveTo(20, ground + 7)
                lineTo(660, ground + 7)
            }
                .apply {
                    color = vec(1.0, 1.0, 1.0, 0.4)
                    thickness = 2.0
                }
    says =
        m.lock
            ?: "The foot is on the ground for **${100 * down.count { it } / 60}%** of each turn, and lifts ${((ground - feet.minOf { it.y }) / s).f1} units."
}

fun drag(e: LinesDragEvent) {
    if (e.phase == LinesDragEvent.Phase.START) {
        held = true
        places = m.at(m.angleAt(turns)).places
    }
    if (e.handle != null) {
        places = places + (e.handle!! to vec(e.x, e.y))
        m = rebuilt(places)
        turns = 0.0
        footsteps()
    }
    if (e.phase == LinesDragEvent.Phase.END) held = false
}

footsteps()
controlGroup {
    button("Jansen's lengths") { down ->
        if (down) {
            m = jansen
            footsteps()
        }
    }
}

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    if (!held) turns += (now - last) / 4
    last = now
    val pose = m.at(m.angleAt(turns))
    lines(
        steps + pose.drawing(width = 13.0),
        channel = "leg",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(22.0, 5.0, 496.0, 425.0),
        sizePanel = true,
        handles = pose.places.map { (name, p) -> LinesHandle.xy(name, p.x.d, p.y.d, radius = 13.0) },
        onDrag = ::drag,
    )
    markdown("foot", says)
    delay(16) // sixty pictures a second is plenty
}
```

The dots are the foot at sixty equal moments of a turn. Where they crowd together along the bottom the foot is on the ground, moving slowly and evenly; where they spread out
it is swinging through the air. Drag a pivot a little and see how
much of the walk survives. **Jansen's lengths** puts it back.

The eleven lengths in the box and the offsets of the fixed pivot are the ones listed for [Jansen's linkage](https://en.wikipedia.org/wiki/Jansen%27s_linkage); which pivots each bar joins is from the
[planex2d example](https://planex2d.org/docs/examples/jansen-linkage.html).

## A walker

<figure class="field-margin-figure" markdown>
![The slide “A walker”: its prose on the left, and on the right three pairs of legs walking along the ground.](assets/explainer_machines/slides/walker.png)
</figure>

One leg cannot walk, since for part of each turn its foot is in the air. Put a mirror image of it on the other side of the same crank pin, then more pairs on the same axle with
their crank pins spread round the turn:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_machines/walker.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="10" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-machines-walker" alt="A creature of six many-coloured legs, three facing each way, walks along a line on the ground, leaving a pink dot where each foot comes down."}
import afield.geometry.kinematics.*

// Jansen's leg about an axle at (0, 0), in his units, y down.
val leg = linkage {
    ground("O", 0, 0)
    ground("Y", -38, 7.8)
    crank("Z", about = "O", length = 15)
    joint("X", "Z" to 50, "Y" to 41.5, side = Side.RIGHT)
    joint("W", "Z" to 61.9, "Y" to 39.3)
    joint("V", "Y" to 40.1, "X" to 55.8)
    joint("U", "V" to 39.4, "W" to 36.7, side = Side.RIGHT)
    joint("foot", "U" to 65.7, "W" to 49, side = Side.RIGHT)
    plate("Y", "X", "V")
    plate("W", "U", "foot")
}

var pairs = 3
var speed = 0.35

// Leg i of the pairs, with the crank at `angle`. Odd legs are the mirror image, on the same crank pin.
fun pose(i: Int, angle: Double): Pose {
    val a = angle + 2 * PI * (i / 2) / pairs
    return leg.at(if (i % 2 == 0) a else PI - a)
}
fun side(i: Int) = if (i % 2 == 0) 1.0 else -1.0
fun footX(i: Int, angle: Double) = side(i) * pose(i, angle).x("foot")
fun footY(i: Int, angle: Double) = pose(i, angle).y("foot")
fun lowest(angle: Double) = (0 until 2 * pairs).maxBy { footY(it, angle) }

var angle = 0.0
var x = 0.0
val prints: MutableList<Double> = []
var planted = -1

// The lowest foot stays where it is on the ground, so the body moves by as much as that foot moves back.
fun advance(by: Double) {
    val foot = lowest(angle)
    if (foot != planted) prints += x + footX(foot, angle)
    planted = foot
    x -= footX(foot, angle + by) - footX(foot, angle)
    angle += by
}

controlGroup {
    slider("pairs of legs", 1.0, 5.0, step = 1.0, initialValue = 3.0) {
        pairs = it.toInt()
        prints.clear()
        planted = -1
    }
    slider("turns a second", 0.0, 1.0, initialValue = speed) { speed = it }
}

val zoom = 2.3
var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    val turn = 2 * PI * speed * min(0.1, now - last)
    last = now
    repeat(8) { advance(turn / 8) }

    // The camera follows the body along, and the ground stays put, so the body rides up and down on its feet.
    val level = 330.0
    val height = footY(lowest(angle), angle)
    fun place(l: FLine, mirror: Double) = l.transform {
        vec(320 + zoom * mirror * it.x, level + zoom * (it.y - height), 0)
    }
    val machine =
        (2 * pairs - 1 downTo 0).flatMap { i ->
            val deep = 1.0 - 0.75 * (i / 2) / pairs
            pose(i, angle).drawing(width = 5.0, fade = deep).map { place(it, side(i)) }
        }
    val ground = fline {
        moveTo(10, level + 6)
        lineTo(630, level + 6)
    }
        .apply {
            color = vec(0.6, 0.65, 0.72, 1.0)
            thickness = 3.0
        }
    val ticks = fline {
        for (k in -3..3) {
            val at = 320 + zoom * (40 * (k + floor(x / 40)) - x)
            if (at < 20 || at > 628) continue
            moveTo(at, level + 8)
            lineTo(at - 8, level + 20)
        }
    }
        .apply {
            color = vec(0.6, 0.65, 0.72, 0.6)
            thickness = 2.0
        }
    val marks =
        prints.takeLast(60).map { p ->
            fline { circle(320 + zoom * (p - x), level + 6, 5) }
                .apply {
                    filled = true
                    color = vec(1.0, 0.35, 0.45, 1.0)
                }
        }
    lines(
        [ground, ticks] + marks.filter { it.center().x in 15f..625f } + machine,
        channel = "walker",
        w = 640.0,
        h = 375.0,
        framing = LinesFraming.fixed(30.0, 30.0, 580.0, 340.0),
        sizePanel = true,
    )
    delay(16)
}
```

The lowest foot is planted, and the body moves by as much as that foot moves back. The pink dots are where the feet came down. With one pair the body
dips and lurches. With three it glides, because another foot arrives before the last one starts to lift. This is a machine moved by its geometry alone:
nothing here weighs anything, and it cannot trip.

## Draw, and find the machine

<figure class="field-margin-figure" markdown>
![The slide “Your curve”: its prose on the left, and on the right a pale curve with the machine that comes closest to drawing it.](assets/explainer_machines/slides/finder.png)
</figure>

Now the other way round. Draw a closed curve on the page, and a search looks for the machine whose pen draws it:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_machines/finder.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="24" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-machines-finder" alt="A pale bean, then a pale figure of eight, then a pale heart. Over each, faint blue curves gather round it and a pink one jumps from one rough match to a closer one, with the three-bar machine that draws it turning all the while. A line of text counts the machines tried and gives the miss."}
import afield.geometry.kinematics.*

// Shapes to start from, about the middle of the page. `a` goes once round.
fun shape(n: Int = 120, at: (Double) -> Vec2) = fline {
    for (i in 0 until n) at(2 * PI * i / n).let { if (i == 0) moveTo(it) else lineTo(it) }
    close()
} + vec(320, 200)
val bean = shape { a -> vec(95 * cos(a) + 12 * cos(2 * a), 60 * sin(a) + 34 * cos(2 * a)) }
val eight = shape { a -> vec(110 * cos(a), 55 * sin(2 * a)) }
val heart = shape { a ->
    vec(5.6 * 16 * sin(a).pow(3), -5.6 * (13 * cos(a) - 5 * cos(2 * a) - 2 * cos(3 * a) - cos(4 * a)))
}
val star = shape(10) { a -> vec(sin(a), -cos(a)) * if ((a / PI * 5).roundToInt() % 2 == 0) 105 else 45 }

val shapes = [bean, eight, heart, star]

var curve = bean
// Every pivot has to stay on the page.
val page = Rect(20.0, 20.0, 600.0, 360.0)
var search = LinkageSearch(curve, within = page)
var steps = 0
var stepped = 0.0
var touring = true
val stroke: MutableList<Vec2> = []

fun find(target: FLine) {
    curve = target
    search = LinkageSearch(curve, within = page)
    steps = 0
}

controlGroup("shapes") {
    keys("bean", "eight", "heart", "star") { key, down ->
        if (down) {
            touring = false
            find(shapes[key])
        }
    }
}

// Draw on the page: when you let go, the search starts on your curve.
fun drag(e: LinesDragEvent) {
    touring = false
    if (e.phase == LinesDragEvent.Phase.START) stroke.clear()
    stroke += vec(e.x, e.y)
    if (e.phase == LinesDragEvent.Phase.END) {
        if (stroke.size > 8) find(polylineFrom(stroke.toList(), closed = true))
        stroke.clear()
    }
}

val began = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    // Seven seconds of looking, a little at a time, so that you can watch it.
    while (steps < 200 && stroke.isEmpty() && now - stepped > 0.035) {
        search.step(throws = 100)
        steps++
        stepped = max(stepped + 0.035, now - 0.1)
    }
    // Until you draw something, go on to the next shape three seconds after finishing this one.
    if (touring && steps == 200 && now - stepped > 3) find(shapes[(shapes.indexOf(curve) + 1) % 4])
    val fits = search.fits(if (steps < 200) 8 else 1)
    val best = fits.first()
    val pose = best.machine.at(best.machine.angleAt((now - began) / 4))
    val others = fits.drop(1).map { it.machine.trace("P", pieces = 40).apply { color = vec(0.5, 0.8, 1.0, 0.45) } }
    val drawing = if (stroke.size > 1) polylineFrom(stroke.toList()) else curve.copy()
    drawing.color = vec(1.0, 1.0, 1.0, 0.5)
    drawing.thickness = 9.0
    val found =
        if (stroke.isEmpty())
            others +
                best.machine.trace("P").apply {
                    color = vec(1.0, 0.35, 0.45, 1.0)
                    thickness = 3.0
                } +
                pose.drawing(width = 11.0)
        else []
    lines(
        [drawing] + found,
        channel = "page",
        w = 640.0,
        h = 400.0,
        framing = LinesFraming.fixed(0.0, 0.0, 640.0, 400.0),
        sizePanel = true,
        onDrag = ::drag,
    )
    markdown(
        "search",
        "${search.tried} machines tried · typical miss **${(100 * best.error).f2}%**, worst ${(100 * best.worst).f1}%",
    )
    delay(16)
}
```

The pale line is the curve asked for, pink is what the best machine so far draws, and the faint blue lines are the runners-up. Until you draw something it works through four shapes of its own, which the buttons bring back. The miss is the distance between
the two curves as a share of the curve's size. The search does two
things in turn. It throws dice: machines with random bars, each one's curve moved, turned and scaled onto yours as well as it will go. Then it takes one of the
closest and slides all its pivots and bars downhill at once, with [`leastSquares`](reference/math.md#leastsquares-kt--leastsquares), until it stops improving.

[`LinkageSearch`](reference/graphics.md#linkagesearch-kt-linkagesearch) does a little each time you call `step`, which is why you can watch it. Here `within` keeps every pivot on the page; without it the search has more machines to choose from and
usually gets closer. To have the answer in one go:

```diffstatic {data-lang=kotlin}
val fit = LinkageSearch(curve).run(steps = 300)
lines([curve] + fit.machine.trace("P") + fit.machine.at(0.0).drawing())
print("typical miss ${100 * fit.error}% of the curve's size")
```

### What it cannot draw

<figure class="field-margin-figure" markdown>
![The slide “What it cannot draw”: its prose on the left, and on the right eight pale shapes, each with a pink curve and a percentage.](assets/explainer_machines/slides/gallery.png)
</figure>

Three bars, two fixed pivots and a pen come to nine numbers. That is enough for many smooth curves and not for most shapes with corners. Here are eight targets, each with the best machine
the search found:

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_machines/gallery.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" wait="40" timeout="300" w="640" padding="12" embed=true name="explainer-machines-gallery" alt="Eight pale shapes, each with the best curve a machine can draw over it in pink. The ellipse, egg and drop are covered exactly. The figure of eight is lopsided, the heart has lost its tip, the triangle has round corners, and the square and star get a dented circle."}
import afield.geometry.kinematics.*

fun shape(n: Int = 120, at: (Double) -> Vec2) = fline {
    for (i in 0 until n) at(2 * PI * i / n).let { if (i == 0) moveTo(it) else lineTo(it) }
    close()
}
fun corners(vararg p: Vec2) = polylineFrom(p.toList(), closed = true)

val shapes = [
    "ellipse" to shape { a -> vec(50 * cos(a), 28 * sin(a)) },
    "egg" to shape { a -> vec(50 * cos(a), (34 + 9 * cos(a)) * sin(a)) },
    "drop" to shape { a -> vec(50 * cos(a), 40 * sin(a) * sin(a / 2)) },
    "eight" to shape { a -> vec(50 * cos(a), 26 * sin(2 * a)) },
    "heart" to
        shape { a -> vec(48 * sin(a).pow(3), -3 * (13 * cos(a) - 5 * cos(2 * a) - 2 * cos(3 * a) - cos(4 * a))) },
    "triangle" to corners(vec(0, -46), vec(50, 40), vec(-50, 40)),
    "square" to corners(vec(-42, -42), vec(42, -42), vec(42, 42), vec(-42, 42)),
    "star" to shape(10) { a -> vec(sin(a), -cos(a)) * if ((a / PI * 5).roundToInt() % 2 == 0) 50 else 21 },
]

val searches = shapes.map { LinkageSearch(it.second) }
var steps = 0
loop {
    // Each search does a little every frame, one after another, until all have had 300 goes.
    if (steps < 8 * 300) repeat(8) { searches[steps++ % 8].step() }

    val drawn: MutableList<FLine> = []
    for ((i, shape) in shapes.withIndex()) {
        val (name, target) = shape
        val best = searches[i].best
        val to = vec(72 + 140 * (i % 3), 62 + 148 * (i / 3))
        drawn +=
            (target + to).apply {
                color = vec(1.0, 1.0, 1.0, 0.35)
                thickness = 7.0
            }
        drawn +=
            (best.machine.trace("P") + to).apply {
                color = vec(1.0, 0.35, 0.45, 1.0)
                thickness = 2.0
                caption = LineCaption(
                    "$name  ${(100 * best.error).f1}%",
                    to.x.d,
                    to.y + 57.0,
                    size = 16.0,
                    anchor = "middle",
                    color = vec(1, 1, 1, 1),
                )
            }
    }
    lines(
        drawn,
        channel = "gallery",
        w = 460.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 0.0, 425.0, 443.0),
        sizePanel = true,
    )
    delay(16)
}
```

The percentage is the typical distance between the two curves, as a share of the shape's width. The ellipse and the egg are matched to within a
thousandth, and the drop very nearly, point and all. The figure of eight comes out lopsided. The heart keeps its notch and loses its tip.
The square and the star get a round compromise: their machines cannot turn a corner at every corner.

### The same curve, three machines

<figure class="field-margin-figure" markdown>
![The slide “Three machines, one pen”: its prose on the left, and on the right three small machines, blue, orange and green, holding one pink pen.](assets/explainer_machines/slides/three.png)
</figure>

Give the search a curve that a four-bar machine drew, and it finds a machine that draws it again, often a different one from the machine you started with. There is always another
to find. Samuel Roberts and Pafnuty Chebyshev each proved that
[every such curve has three machines](https://en.wikipedia.org/wiki/Cognate_linkage), and the three can be joined at the pen and run together:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_machines/three.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="10" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-machines-three" alt="Three small machines, blue, orange and green, share one pink pen and three white fixed pivots. As the blue one turns, all three move together and the pen goes round one pink curve."}
import afield.geometry.kinematics.*

var places =
    ["O" to vec(150, 270), "A" to vec(190, 245), "B" to vec(320, 190), "C" to vec(345, 300), "P" to vec(270, 110)]
        .toMap()

// How far along the bar A–B the pen is, and how far off it, as fractions of the bar.
fun along() = (places["B"]!! - places["A"]!!).let { it.dot(places["P"]!! - places["A"]!!) / it.lengthSquared() }.d
fun off() =
    (places["B"]!! - places["A"]!!)
        .let { b -> (places["P"]!! - places["A"]!!).let { p -> (p.x * b.y - p.y * b.x) / b.lengthSquared() } }
        .d

fun machine() = linkage {
    // The first machine.
    ground("O", places["O"]!!)
    ground("C", places["C"]!!)
    crank("A", about = "O", at = places["A"]!!)
    joint("B", "A", "C", at = places["B"]!!)
    pen("P", on = "A" to "B", along(), off())

    // The second is hung from it by a parallelogram O A P A2, and carries the same triangle as the first, turned and
    // scaled.
    joint("A2", "O", "P", at = places["O"]!! + places["P"]!! - places["A"]!!)
    pen("B2", on = "A2" to "P", along(), off())
    // The third, from the other end, by a parallelogram C B P A3.
    joint("A3", "C", "P", at = places["C"]!! + places["P"]!! - places["B"]!!)
    pen("B3", on = "A3" to "P", 1 - along(), -off())
}

// Where the third fixed pivot has to be: it sits on O–C as the pen sits on A–B.
fun third(): Vec2 {
    val d = places["C"]!! - places["O"]!!
    return places["O"]!! + d * along() + vec(d.y, -d.x) * off()
}

val colours = [vec(0.36, 0.62, 0.86, 1.0), vec(0.98, 0.72, 0.30, 1.0), vec(0.42, 0.78, 0.58, 1.0)]
var m = machine()
var path = m.trace("P")
var turns = 0.0
var held = false

fun drag(e: LinesDragEvent) {
    if (e.phase == LinesDragEvent.Phase.START) {
        held = true
        places = m.at(m.angleAt(turns)).places
    }
    if (e.handle != null) {
        places = places + (e.handle!! to vec(e.x, e.y))
        m = machine()
        turns = 0.0
        path = m.trace("P")
    }
    if (e.phase == LinesDragEvent.Phase.END) held = false
}

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    if (!held) turns += (now - last) / 5
    last = now
    val pose = m.at(m.angleAt(turns))
    val g = third()

    // One machine: two bars from the page, and a plate between them with the pen at its third corner.
    fun drawn(from: Vec2, a: String, b: String, to: Vec2, colour: Vec4) = [
        polylineFrom([pose[a], pose[b], pose["P"]], closed = true).apply {
            filled = true
            color = vec(colour.x, colour.y, colour.z, 0.3)
        },
        bar(from, pose[a], 9.0, colour),
        bar(to, pose[b], 9.0, colour),
        bar(pose[a], pose[b], 9.0, colour),
    ]
    val dots = [pose["O"], pose["C"], g].map {
        fline { circle(it.x, it.y, 6) }
            .apply {
                filled = true
                color = vec(1, 1, 1, 1)
            }
    }
    val pen = fline {
        circle(pose.x("P"), pose.y("P"), 7)
    }
        .apply {
            filled = true
            color = vec(1.0, 0.35, 0.45, 1.0)
        }
    lines(
        drawn(pose["O"], "A", "B", pose["C"], colours[0]) +
            drawn(pose["O"], "A2", "B2", g, colours[1]) +
            drawn(pose["C"], "A3", "B3", g, colours[2]) +
            path.apply {
                color = vec(1.0, 0.35, 0.45, 1.0)
                thickness = 3.0
            } +
            dots +
            pen,
        channel = "three",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(55.0, 45.0, 367.0, 315.0),
        sizePanel = true,
        handles = ["O", "C", "A", "B", "P"].map { LinesHandle.xy(it, pose.x(it), pose.y(it), radius = 14.0) },
        onDrag = ::drag,
    )
    markdown(
        "lengths",
        "From the third pivot: **${pose["B2"].distance(g).f3}** to orange, **${pose["B3"].distance(g).f3}** to green.",
    )
    delay(16)
}
```

Start from the blue machine. A parallelogram on each side of it carries its plate over to the orange and green machines, turned and
scaled. Their far ends are not fixed to anything in the code, yet both stay at a constant distance from one point on the page, the third white dot, so
a bar can be pinned there. Drag the pen or any pivot of the blue machine, and the other two rearrange themselves around the same curve.

## A machine you can build

Every bar so far has slid through its neighbours, as lines on a page can. Real bars are solid. They have to lie in layers, one in front of another, and the pins get in the
way as well: a pin that joins a bar in the first layer to one in the third stands in the path of anything in the second.
[`assemble`](reference/graphics.md#linkageassembly-kt--assemble) turns a machine into flat plates and pins, and works out which layer each plate goes in so that the crank can turn
without anything hitting anything.

This box draws the first machine on this page twice, as lines you can drag and as the thing you would build:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_machines/build.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="10" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-machines-build" alt="Above, the first machine drawn as lines, with an orange crank, a blue triangle carrying a pink pen, and a green bar. Below, the same machine as solid plates in front of a grey board, turning in step, with the pen following a pink loop on the board. A line of text says 2 layers, the fewest there can be."}
import afield.geometry.kinematics.*

// Where the pivots are. Drag any of them: the bars are cut to fit, and the layers are worked out again.
var places =
    ["O" to vec(215, 265), "A" to vec(262, 225), "B" to vec(385, 130), "C" to vec(465, 265), "P" to vec(300, 85)]
        .toMap()

fun machine() = linkage {
    ground("O", places["O"]!!)
    ground("C", places["C"]!!)
    crank("A", about = "O", at = places["A"]!!)
    joint("B", "A", "C", at = places["B"]!!)
    pen("P", on = "A" to "B", at = places["P"]!!)
}

var m = machine()
var ink: TriMesh? = null
var built: LinkageAssembly? = null
var works = false
var shown = m.at(m.start)
var says = ""
var second = false
var turns = 0.0
var held = false

// The pen is a rod that reaches the board. When the plates cannot be stacked, the last machine stays, faded.
fun build() {
    m = machine()
    val frame = if (second) LinkageFrame.BOTH else LinkageFrame.BACK
    try {
        built = m.assemble(width = 16, thickness = 5, pens = true, frame = frame)
        ink = tubeMesh(m.trace("P").transform { vec(it.x, -it.y, 0) }, radius = 1.0, sides = 6, samples = 400)
        works = true
        says = "**${built!!.layers} layers**, the fewest there can be. ${m.lock ?: ""}"
    } catch (e: LinkageUnbuildable) {
        works = false
        says = e.message!!
    }
}

fun drag(e: LinesDragEvent) {
    if (e.phase == LinesDragEvent.Phase.START) {
        held = true
        places = m.at(m.angleAt(turns)).places
    }
    if (e.handle != null) {
        places = places + (e.handle!! to vec(e.x, e.y))
        turns = 0.0
        build()
    }
    if (e.phase == LinesDragEvent.Phase.END) held = false
}

controlGroup {
    checkbox("a second board in front", second) {
        second = it
        build()
    }
}
build()

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    if (!held) turns += (now - last) / 5
    last = now
    val pose = m.at(m.angleAt(turns))
    lines(
        pose.drawing(width = 16.0),
        channel = "drawing",
        w = 420.0,
        h = 330.0,
        framing = LinesFraming.fixed(100.0, 30.0, 420.0, 330.0),
        sizePanel = true,
        handles = pose.places.map { (name, p) -> LinesHandle.xy(name, p.x.d, p.y.d, radius = 14.0) },
        onDrag = ::drag,
    )
    built?.let { b ->
        if (works || shown.machine !== b.machine) shown = b.machine.at(b.machine.angleAt(turns))
        three(name = "built", channel = "built", width = 560, height = 420) {
            for (p in b.pieces) {
                val glass = p.name == "front board"
                mesh(
                    p.mesh,
                    id = p.name,
                    wireframe = false,
                    style = if (works) ThreePartStyle.of(p.color) else ThreePartStyle.muted(),
                    opacity = if (glass) 0.15 else 1.0,
                    transform = p.at(shown),
                )
            }
            // What the pen has drawn on the board.
            val pink = ThreePartStyle.of(vec(1.0, 0.1, 0.17, 1.0))
            mesh(ink!!, id = "ink", wireframe = false, style = if (works) pink else ThreePartStyle.muted())
            fitTo(vec(180, -300, 0), vec(480, -60, 20))
            camera(yaw = 28.0, pitch = 24.0)
            studio(ground = false, grid = false)
        }
    }
    markdown("stack", says)
}
```

Drag the pivots and the plates are cut again and stacked again as you go. A bar with a pen off to its side becomes a triangular plate, the fixed pivots become posts standing on a board, and `pens = true` makes the
pen a rod long enough to reach the board. When no arrangement works, the text says which parts are in the way of each other and at what angle:
drag `C` until it is beside `O` to see it, then turn on the second board.

`width` and `thickness` are the size of a bar, in the same units as the machine. The gap between layers, the pins, the washers and the play in the holes follow from
those, or you can give each one yourself.

### Two legs, five layers

One leg of [the walker](#a-walker) comes to seven plates: two of its triangles are rigid, so each is cut as one piece. A pair of legs on one crank pin is thirteen:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_machines/legs.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="12" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-machines-legs" alt="Two solid legs of coloured plates and grey pins, mirror images of each other, step in turn below a small board. A short orange crank between them drives both."}
import afield.geometry.kinematics.*

// Two of Jansen's legs on one crank pin, three times his lengths. The second is the first one's mirror image.
val s = 3.0
val legs = linkage {
    ground("O", 400, 130)
    crank("Z", about = "O", length = 15 * s)
    for ((n, way) in ["" to 1, "'" to -1]) {
        val left = if (way == 1) Side.LEFT else Side.RIGHT
        val right = left.other
        ground("Y$n", 400 - way * 38 * s, 130 + 7.8 * s)
        joint("X$n", "Z" to 50 * s, "Y$n" to 41.5 * s, side = right)
        joint("W$n", "Z" to 61.9 * s, "Y$n" to 39.3 * s, side = left)
        joint("V$n", "Y$n" to 40.1 * s, "X$n" to 55.8 * s, side = left)
        joint("U$n", "V$n" to 39.4 * s, "W$n" to 36.7 * s, side = right)
        joint("foot$n", "U$n" to 65.7 * s, "W$n" to 49 * s, side = right)
    }
}
val built = legs.assemble(width = 13, thickness = 5)
println(built)

var apart = 0.0
controlGroup { slider("pull the layers apart", 0.0, 40.0, initialValue = apart) { apart = it } }

val start = AnimationClock.nowSeconds()
loop {
    val pose = legs.at(legs.angleAt((AnimationClock.nowSeconds() - start) / 6))
    three(name = "legs", width = 640, height = 440) {
        for (p in built.pieces) {
            // The pins stay where they are, and each plate slides forward along them.
            val placed = p.at(pose).also { it[14] += (p.layer * apart).toFloat() }
            mesh(p.mesh, id = p.name, wireframe = false, style = ThreePartStyle.of(p.color), transform = placed)
        }
        fitTo(vec(150, -400, 0), vec(650, -30, 40))
        camera(yaw = 24.0, pitch = 14.0)
        studio(ground = false, grid = false)
    }
}
```

They fit in five layers, and no arrangement has fewer. Slide the layers apart to see which plates share one. The crank is at the back, because its post cannot stick out through the bars that sweep over it, and
the four bars on its pin are stacked in front. The pin that holds them is the longest in the machine.

`assemble` looks for the fewest layers by trying every order it cannot rule out, and `isFewest` says whether it got to the end of them. Of the orders with that many layers
it keeps the one with the shortest pins.

### What cannot be stacked

If the two fixed pivots are close together and the bars are long, both of the bars on the page turn all the way round. Each sweeps over the other's
post, so each would have to be in front of the other:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_machines/boards.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="10" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-machines-boards" alt="A paragraph says that no order of the layers works on one board, and why. Below it an orange bar and a green bar go round and round between a grey board and a clear one, joined by a blue bar."}
import afield.geometry.kinematics.*

// Both bars on the page go all the way round, each sweeping over the other one's fixed pivot.
val machine = linkage {
    ground("O", 0, 0)
    ground("C", 50, 0)
    crank("A", about = "O", length = 110)
    joint("B", "A" to 100, "C" to 120)
}
val refused = try {
    machine.assemble(width = 14, thickness = 6)
    ""
} catch (e: LinkageUnbuildable) {
        e.message!!
    }
markdown("one board", refused)

val built = machine.assemble(width = 14, thickness = 6, frame = LinkageFrame.BOTH)
val start = AnimationClock.nowSeconds()
loop {
    val pose = machine.at(machine.angleAt((AnimationClock.nowSeconds() - start) / 6))
    three(name = "two boards", channel = "two boards", width = 640, height = 440) {
        for (p in built.pieces) {
            val glass = p.name == "front board"
            mesh(
                p.mesh,
                id = p.name,
                wireframe = false,
                style = ThreePartStyle.of(p.color),
                opacity = if (glass) 0.15 else 1.0,
                transform = p.at(pose),
            )
        }
        fitTo(vec(-130, -140, 0), vec(190, 140, 30))
        camera(yaw = 32.0, pitch = 24.0)
        studio(ground = false, grid = false)
    }
}
```

With a second board in front, one post can stand on each, and neither has to pass through the middle. `frame = LinkageFrame.BOTH` allows that.

Peaucellier's machine has a different trouble. At each end of its swing the rhombus folds flat and two of its pins would be in the same place. Give `assemble` a `swing` that stops
the crank a little short, and it goes into four layers. The message you get without one suggests how far the crank can go.

### Cutting it out

[`cutSheet`](reference/graphics.md#linkageassembly-kt--linkageassembly--cutsheet) lays the plates and spacers flat, each engraved with its layer and its pivots:

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_machines/sheet.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" wait="3" timeout="300" w="640" padding="12" embed=true name="explainer-machines-sheet" alt="White outlines of seven bars with round ends and a hole at each end, two small rings and a board with two holes, laid out in rows. Orange letters on each name its layer and its pivots, such as 3 F-B. Below is a list of six pins with their lengths."}
import afield.geometry.kinematics.*

// Peaucellier's seven bars. The rhombus folds flat at the ends of the crank's swing, so the crank stops short of them.
val machine = linkage {
    ground("F", 96, 190)
    ground("C", 170, 190)
    crank("Q", about = "C", length = 74)
    joint("A", "F" to 200, "Q" to 80)
    joint("B", "F" to 200, "Q" to 80, side = Side.RIGHT)
    joint("P", "A" to 80, "B" to 80)
}
val built = machine.assemble(width = 13, thickness = 3, swing = -1.1..1.1)

lines(
    built.cutSheet(kerf = 0.2, boards = true),
    channel = "sheet",
    w = 640.0,
    h = 313.0,
    framing = LinesFraming.fixed(-8.0, -8.0, 229.0, 112.0),
    sizePanel = true,
)
markdown(
    "pins",
    built.pins.joinToString("\n") {
        "- ${it.name}: ${it.length.f1} long${if (it.spacers > 0) ", with a spacer" else ""}"
    },
)
```

`kerf` is the width of the cut. Outlines grow by half of it and holes shrink by half, so the pieces come out the size you asked for. The sheet is a list of `FLine`s, so
[`drawToSVG`](reference/visualization.md#someskiko-kt--drawtosvg) makes a file of it for a laser cutter. For a 3D printer, write every plate, pin and board as its own `.stl`:

```diffstatic {data-lang=kotlin}
import java.io.File

built.saveStl(File("/tmp/peaucellier"))
```

Stack the plates from layer 1 up, with a washer between neighbours and a spacer ring wherever a pin crosses a layer without a plate. `assemble` keeps the parts from hitting each other. It
does not know how stiff they are: long thin bars on short pins will sag.

A machine found by a search can be built too: `LinkageSearch(curve).run(steps = 300).machine.assemble()`. Of the eight shapes in
[What it cannot draw](#what-it-cannot-draw), the machines for the heart, the square and the star need `frame = LinkageFrame.BOTH`. The others stand on one board.

## More bars

Nine numbers is a limit of this one machine, not of bars and pivots. In 1876 Kempe argued that there is a linkage for any piece of an algebraic curve, though
the machines his method builds are enormous, and
[the first complete proof](https://en.wikipedia.org/wiki/Kempe%27s_universality_theorem) came in 2002.
If the drawing matters more than the machine, [epicycles](spectral_geometry.md#fit-an-epicycle-to-an-fline) will match any closed curve as closely as you like,
by adding bars end to end, each turning at its own steady speed. They need a motor in every joint. A linkage has one crank.

??? aside "How the machines are checked"
    `LinkageTest` holds every bar to its length at a thousand crank angles, keeps Peaucellier's pen within a millionth of a unit of its line over a stroke of more than 300,
    checks 400 random machines against Grashof's rule for which cranks can turn, and follows parallelograms through the two moments in each turn when all their bars line up.
    `LinkageSearchTest` gives the search the curves of twelve known machines; it draws all twelve again with nowhere more than a tenth of a percent of the curve's size
    between them. `LinkageAssemblyTest` turns the plates and pins of seven built machines through their whole range and measures the gaps between the solids, which is a separate calculation from
    the one that chose the layers; it also moves plates to wrong layers and checks that both notice. The methods and their limits are in
    [`dev_docs/LINKAGES.md`](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/LINKAGES.md).

## Where to go next

- [Open the boxes on this page](agent_transcripts.md#explainer_machines) as one document.
- [A Machine Ties a Knot](chain_machine_knots.md) sets three bars and a crank to tracing a trefoil, then turns the paper under the pen to tie links of rope.
- [Physics](physics.md#rigid-bodies-in-the-plane) gives shapes weight and lets them fall, which is where a walker that can trip would start.
- [Moving parts and clearance](swept_clearance.md) measures how close one swinging or sliding solid comes to what is around it.
- [Hinged cubes](hinged_cubes.md) folds solid pieces about hinges in three dimensions.
- [Where is Mars?](explainer_mars.md) turns the wheels that astronomers used before bars and pivots, and finds out how far off they were.
- [Drawing with FLines](fline_examples.md) covers what you can do with a traced curve once you have it.
- [When patterns meet](explainer_moire.md#a-picture-that-walks) cuts the walker into strips, and a sheet of stripes makes it walk on paper.
- The [reference](reference/graphics.md#linkage-kt) lists everything a `Linkage` can tell you. `trace(name, whole = true)` follows a machine
  that locks through to the other half of its curve, and `range` says how far its crank can go.
- Things to try: put a second pen on Jansen's leg, at the knee; hang a joint from a pen, and make a machine with six bars; plot the curves of a leg whose crank pin is dragged slowly outwards;
  choose among the search's `fits(16)` by how evenly the pen moves, not only by where it goes.
