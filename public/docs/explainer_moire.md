# When patterns meet

<div data-field-transcript-gallery hidden></div>

Lay one sheet of stripes on another and something appears that is on neither of them. This talk says why, uses it to
measure a tenth of a millimetre and to make a tiny drawing enormous, and ends with a printed picture that walks.

[Open →](offline.html?file=assets/agent_transcripts/explainer_moire/metadata.edn)

Follow the talk figure by figure on this page. Each figure is a box in the document: you'll see its code and what it
draws, with the slide that uses it in the margin. **Open →** shows the whole document beside the page;
**Open in Field·4** imports an editable copy. To give the talk, run its `deck` box in Field's desktop app.
[Live figures beside prose](presentation_studio.md#live-figures-beside-prose) shows how to build a deck like this one.

## Two sheets of lines

<figure class="field-margin-figure" markdown>
![The slide “Two sheets”: its prose on the left, and on the right two sheets of upright stripes, the top one turned a little, with wide dark bands across them.](assets/explainer_moire/slides/sheets.png)
</figure>

Here are two sheets with the same upright lines on them. The top one turns a few degrees to and fro, and broad bands swing and
stretch across it:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_moire/sheets.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="13" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-moire-sheets" alt="A sheet of dark stripes on cream paper with a smaller striped sheet on top. As the top sheet turns by a few degrees, level dark bands cross it, crowding together when it is turned further and spreading out as it comes back into line."}
// Two sheets with the same lines on them. Drag the top one anywhere, or turn it by its orange knob.
val pitch = 10.0
var place = vec(280, 240)
var turn = 3.0
var top = true
var touched = false

val paper = vec(0.97, 0.95, 0.90, 1.0)
val ink = vec(0.09, 0.10, 0.16, 1.0)

// Upright lines, each half as wide as the space it has, then turned about the middle of the sheet.
fun sheet(middle: Vec2, degrees: Double, w: Double, h: Double) = fline {
    val along = vec(-sin(degrees * PI / 180), cos(degrees * PI / 180))
    val across = vec(along.y, -along.x)
    val n = (w / pitch / 2).toInt()
    for (k in -n until n) {
        val at = middle + across * ((k + 0.5) * pitch)
        moveTo(at - along * (h / 2))
        lineTo(at + along * (h / 2))
    }
}
    .apply {
        color = ink
        thickness = pitch / 2
    }

fun knob() = place + vec(cos(turn * PI / 180), sin(turn * PI / 180)) * 205.0

controlGroup { checkbox("top sheet", initialValue = true) { top = it } }

var grab = vec(0, 0)
fun drag(e: LinesDragEvent) {
    touched = true
    val at = vec(e.x, e.y)
    if (e.handle == "turn") {
        val d = at - place
        turn = atan2(d.y, d.x) * 180 / PI
    } else {
        if (e.phase == LinesDragEvent.Phase.START) grab = place - at
        place = at + grab
    }
}

val began = AnimationClock.nowSeconds()
loop {
    // Until you take hold of it, the sheet turns slowly to and fro by itself.
    if (!touched) turn = 5.5 - 4.0 * cos((AnimationClock.nowSeconds() - began) * 0.5)

    val page = fline {
        rect(10, 10, 540, 460)
    }
        .apply {
            filled = true
            color = paper
        }
    val dot = fline {
        circle(knob().x, knob().y, 11)
    }
        .apply {
            filled = true
            color = vec(0.98, 0.50, 0.20, 1.0)
        }
    val over: List<FLine> = if (top) [sheet(place, turn, 380.0, 340.0), dot] else []
    lines(
        [page, sheet(vec(280, 240), 0.0, 520.0, 440.0)] + over,
        channel = "sheets",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 0.0, 560.0, 480.0),
        sizePanel = true,
        handles = if (top) [LinesHandle.xy("turn", knob().x.d, knob().y.d, radius = 18.0)] else [],
        onDrag = ::drag,
    )
    val wide = 1 / (2 * abs(sin(turn * PI / 360)))
    markdown(
        "bands",
        if (!top) "One sheet, and nothing but lines."
        else if (wide > 100) "The two sheets are in line."
        else "Turned by ${turn.f1}°. The bands are **${wide.f1} times** as far apart as the lines.",
    )
    delay(16)
}
```

Drag the top sheet anywhere, or turn it by its orange knob. The bands run *across* the lines, and the less you turn the
sheet, the wider they are. Clear **top sheet** to see the bottom one on its own: there is nothing on it but lines.

The bands are called **moiré**, after a watered silk with a pattern like this. Here is one of them close up:

<figure class="field-margin-figure" markdown>
![The slide “Look closer”: its prose on the left, and on the right a magnifying glass over two striped sheets, with blue lines and orange lines crossing under it.](assets/explainer_moire/slides/lens.png)
</figure>

```diffstatic_runner {data-lang=kotlin video="assets/explainer_moire/lens.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="13" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-moire-lens" alt="A round magnifying glass moves up and down over two striped sheets. Under it the lines of one sheet are blue and the other's orange. In a pale band the two lie on top of each other with paper between them; in a dark band the orange lines fill the gaps between the blue ones."}
// A magnifying glass over two sheets of lines. Drag it from a pale band to a dark one.
val pitch = 9.0
var turn = 4.0
val zoom = 5.0
val radius = 125.0
var glass = vec(280, 240)
var touched = false

val paper = vec(0.97, 0.95, 0.90, 1.0)
val blue = vec(0.10, 0.36, 0.75, 1.0)
val orange = vec(0.93, 0.42, 0.10, 1.0)
val ink = vec(0.09, 0.10, 0.16, 1.0)

fun across(degrees: Double) = vec(cos(degrees * PI / 180), sin(degrees * PI / 180))

// The lines of a sheet inside a circle, each cut where it leaves the circle. The circle shows the page `scale` times
// larger.
fun seen(degrees: Double, scale: Double, r: Double, tint: Vec4) = fline {
    val u = across(degrees)
    val along = vec(-u.y, u.x)
    val from = (glass - vec(280, 240)).dot(u).d
    val reach = r / scale + pitch
    for (k in ceil((from - reach) / pitch).toInt()..floor((from + reach) / pitch).toInt()) {
        val off = (k * pitch - from) * scale
        if (abs(off) >= r) continue
        val half = sqrt(r * r - off * off)
        moveTo(glass + u * off - along * half)
        lineTo(glass + u * off + along * half)
    }
}
    .apply {
        color = tint
        thickness = pitch / 2 * scale
    }

// The whole sheet, cut to the page.
fun whole(degrees: Double) = fline {
    val u = across(degrees)
    val along = vec(-u.y, u.x)
    for (k in -34..34) {
        val at = vec(280, 240) + u * (k * pitch)
        val up = at + along * ((10 - at.y) / along.y)
        val down = at + along * ((470 - at.y) / along.y)
        if (min(up.x, down.x) > 14 && max(up.x, down.x) < 546) {
            moveTo(up)
            lineTo(down)
        }
    }
}
    .apply {
        color = ink
        thickness = pitch / 2
    }

fun disc(r: Double, tint: Vec4, width: Double? = null) = fline {
    circle(glass.x, glass.y, r)
}
    .apply {
        color = tint
        if (width == null) filled = true else thickness = width
    }

controlGroup { slider("turn", 1.0, 12.0, step = 0.1, initialValue = turn) { turn = it } }

fun drag(e: LinesDragEvent) {
    touched = true
    if (e.handle == "glass") glass = vec(e.x.coerceIn(80.0, 480.0), e.y.coerceIn(80.0, 400.0))
}

val began = AnimationClock.nowSeconds()
loop {
    // Until you take hold of it, the glass wanders up and down across the bands.
    if (!touched) glass = vec(280, 240 - 105 * sin((AnimationClock.nowSeconds() - began) * 0.5))
    val page = fline {
        rect(10, 10, 540, 460)
    }
        .apply {
            filled = true
            color = paper
        }

    // How far the nearest line of the turned sheet is from a line of the straight one, at the middle of the glass.
    val at = glass - vec(280, 240)
    val apart = abs((at.dot(across(turn)) - at.x).d / pitch).let { abs(it - it.roundToInt()) }
    lines(
        [
            page,
            whole(0.0),
            whole(turn),
            disc(radius, paper),
            seen(0.0, zoom, radius, vec(blue.x, blue.y, blue.z, 0.85)),
            seen(turn, zoom, radius, vec(orange.x, orange.y, orange.z, 0.85)),
            disc(radius + 4, vec(0.80, 0.82, 0.86, 1.0), 9.0),
        ],
        channel = "glass",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 0.0, 560.0, 480.0),
        sizePanel = true,
        handles = [LinesHandle.xy("glass", glass.x.d, glass.y.d, radius = 120.0)],
        onDrag = ::drag,
    )
    markdown(
        "paper",
        "In the middle of the glass, **${(100 * (0.5 - apart)).f0}%** of the paper shows. " +
            if (apart < 0.13) "The lines hide behind each other."
            else if (apart > 0.37) "Each line fills a gap." else "",
    )
    delay(16)
}
```

In a pale band the lines of one sheet lie on the lines of the other, and half of the paper shows between them. In a dark
band each line of one sheet has slipped into a gap of the other, and no paper shows at all. From further away you do not
see the lines any more, only how much paper is showing.

That also says how wide a band is. Follow one line of the turned sheet down the page. It moves sideways past the
straight lines, and every time it has moved by one line spacing it is back in the same place among them, one band further on. A sheet
turned by an angle *a* takes 1 / (2 sin(*a*/2)) spacings to get there: about eleven at 5°, and fifty-seven at 1°.

## A small push

<figure class="field-margin-figure" markdown>
![The slide “A small push”: its prose on the left, and on the right two striped sheets of slightly different spacing, with pink pointers over the pale bands.](assets/explainer_moire/slides/push.png)
</figure>

Now nothing is turned. The top sheet has 21 lines where the bottom one has 20, so somewhere they agree, half way along
they disagree, and then they agree again. The top sheet creeps to the right, and the bands run:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_moire/push.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="14" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-moire-push" alt="Upright stripes that go from pale to dark and back twice across the page. An orange pointer below creeps to the right by two line spacings while pink pointers above race across the page with the pale bands."}
// Two sheets whose lines are almost equally close: 21 on the top one in the space of 20 below. Drag the top sheet
// sideways.
val below = 10.5
val above = 10.0
val gain = below / (below - above)
var pushed = 0.0
var touched = false

val paper = vec(0.97, 0.95, 0.90, 1.0)
val ink = vec(0.09, 0.10, 0.16, 1.0)
val orange = vec(0.98, 0.50, 0.20, 1.0)
val pink = vec(1.0, 0.30, 0.45, 1.0)

fun block(x: Double, y: Double, w: Double, h: Double, tint: Vec4) = fline {
    rect(x, y, w, h)
}
    .apply {
        filled = true
        color = tint
    }

// A small triangle pointing down at (x, y).
fun pointer(x: Double, y: Double, tint: Vec4) = polylineFrom([vec(x, y), vec(x - 11, y - 20), vec(x + 11, y - 20)], closed = true).apply {
    filled = true
    color = tint
}

fun words(text: String, x: Double, y: Double, tint: Vec4) =
    LineCaption(text, x, y, size = 18.0, anchor = "middle", color = tint)

controlGroup {
    slider("push", 0.0, 20.0, step = 0.1, initialValue = 0.0) {
        touched = true
        pushed = it
    }
}

var from = 0.0
fun drag(e: LinesDragEvent) {
    touched = true
    if (e.phase == LinesDragEvent.Phase.START) from = pushed - e.x
    pushed = (from + e.x).coerceIn(-20.0, 20.0)
}

val began = AnimationClock.nowSeconds()
loop {
    // Until you push it, the sheet creeps two lines to the right and back.
    if (!touched) pushed = above * (1 - cos((AnimationClock.nowSeconds() - began) * 0.45))
    val frame = Rect(30.0, 70.0, 500.0, 340.0)
    val still = stripes(frame, below, below / 2).apply { color = ink }
    // The sheet itself: its lines, cut to the page, and its two edges.
    val moving = stripes(Rect(30.0, 70.0, 500.0, 340.0), above, above / 2, shift = pushed).apply { color = ink }
    val band = 30 + 2.6 + ((pushed * gain) % (above * gain) + above * gain) % (above * gain)
    lines(
        [
            block(frame.x, frame.y, frame.w, frame.h, paper),
            still,
            moving,
            pointer(280 + pushed, 442.0, orange).byScaling2D(1f, -1f, vec(280, 432)).apply {
                caption = words("the sheet", 280 + pushed, 448.0, orange)
            },
            fline {
                moveTo(280, 412)
                lineTo(280, 446)
            }
                .apply {
                    color = vec(1, 1, 1, 0.5)
                    thickness = 1.5
                },
        ] +
            (0..2).map { band + it * above * gain }.filter { it < 528 }.map { pointer(it, 66.0, pink) } +
            pointer(280.0, -200.0, pink).apply { caption = words("a pale band", 280.0, 18.0, pink) },
        channel = "push",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 0.0, 560.0, 480.0),
        sizePanel = true,
        onDrag = ::drag,
    )
    markdown(
        "moved",
        "The sheet has moved **${pushed.f1}**. The bands have moved **${(pushed * gain).f0}**, ${gain.f0} times as far.",
    )
    delay(16)
}
```

Push the top sheet by one line and every line is where its neighbour was, so the picture is the same as before. On the way, the
pale band has moved all the way along to where the next one was. The band goes 21 times as far as the sheet. A movement
too small to see has become one that nobody could miss.

If one sheet has *m* lines in a centimetre and the other *n*, there are *m* − *n* bands in a centimetre. Two notes that are
almost in tune do the same thing in time: [close tones beat](explainer_sound.md#close-tones-beat), as many times a second as
their frequencies differ.

### Reading a tenth of a millimetre

<figure class="field-margin-figure" markdown>
![The slide “A tenth of a millimetre”: its prose on the left, and on the right a calliper holding a blue ball, with one pair of marks picked out in pink.](assets/explainer_moire/slides/vernier.png)
</figure>

Pierre Vernier put this on a ruler in 1631. The steel rule has a mark every millimetre and the brass slide one every nine
tenths:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_moire/vernier.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="14" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-moire-vernier" alt="A calliper closes and opens on a blue ball that shrinks and swells. A pink line jumps from one pair of marks to the next, always the pair that is in line, and the text under it gives the size to a tenth of a millimetre."}
// A calliper. The slide's marks are 0.9 mm apart and the rule's are 1 mm apart. Drag the slide.
val mm = 21.0
val left = 50.0
val rule = 210.0 // where the slide meets the rule
var size = 7.4
var touched = false

val steel = vec(0.80, 0.83, 0.87, 1.0)
val brass = vec(0.93, 0.80, 0.50, 1.0)
val ink = vec(0.09, 0.10, 0.16, 1.0)
val pink = vec(1.0, 0.25, 0.42, 1.0)

fun plate(tint: Vec4, vararg corners: Vec2) = polylineFrom(corners.toList(), closed = true).apply {
    filled = true
    color = tint
}

fun mark(x: Double, y0: Double, y1: Double, tint: Vec4, width: Double) = fline {
    moveTo(x, y0)
    lineTo(x, y1)
}
    .apply {
        color = tint
        thickness = width
    }

fun number(n: Int, x: Double, y: Double, tint: Vec4 = ink) = mark(x, y, y, vec(0, 0, 0, 0), 1.0).apply {
    caption = LineCaption("$n", x, y, size = 18.0, anchor = "middle", color = tint)
}

var grab = 0.0
fun drag(e: LinesDragEvent) {
    touched = true
    if (e.phase == LinesDragEvent.Phase.START) grab = size - e.x / mm
    size = (e.x / mm + grab).coerceIn(1.0, 13.0)
}

val began = AnimationClock.nowSeconds()
loop {
    // Until you take hold of it, the ball between the jaws swells and shrinks.
    if (!touched) size = 7.0 - 3.5 * cos((AnimationClock.nowSeconds() - began) * 0.3)
    val zero = left + size * mm
    val tenth = (size * 10).roundToInt()
    val agrees = tenth % 10

    val fixedJaw = plate(
        steel,
        vec(10, 120),
        vec(550, 120),
        vec(550, rule),
        vec(left, rule),
        vec(left, 440),
        vec(26, 400),
        vec(10, 330),
    )
    val slide = plate(
        brass,
        vec(zero, rule),
        vec(zero + 10.6 * mm, rule),
        vec(zero + 10.6 * mm, 290),
        vec(zero + 44, 290),
        vec(zero + 40, 330),
        vec(zero + 24, 400),
        vec(zero, 440),
    )
    val ball = fline {
        circle(left + size * mm / 2, 360, size * mm / 2)
    }
        .apply {
            filled = true
            color = vec(0.45, 0.72, 0.95, 1.0)
        }
    val rules = (0..23).map { mark(left + it * mm, rule, if (it % 5 == 0) 158.0 else 175.0, ink, 2.2) }
    val slides = (0..10).map { mark(zero + it * 0.9 * mm, rule, if (it % 5 == 0) 258.0 else 243.0, ink, 2.2) }
    val meets = zero + agrees * 0.9 * mm
    lines(
        [fixedJaw, slide, ball] +
            rules +
            slides +
            [0, 5, 10, 15, 20].map { number(it, left + it * mm, 133.0) } +
            [0, 5, 10].map { number(it, zero + it * 0.9 * mm + if (it == 0) 8.0 else 0.0, 262.0) } +
            mark(meets, 158.0, 258.0, pink, 5.0),
        channel = "calliper",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 52.0, 560.0, 480.0),
        sizePanel = true,
        onDrag = ::drag,
    )
    markdown(
        "reading",
        "The slide's 0 is past **${tenth / 10}** on the rule, and its mark number **$agrees** is the one in line: **${tenth / 10}.$agrees mm**.",
    )
    delay(16)
}
```

Drag the slide. One pair of marks is in line, or closer to it than any other, and when the slide moves by a tenth of a millimetre it is the next pair's turn.
Read whole millimetres where the slide's 0 is, and tenths from the mark that agrees. That mark is the middle of a pale band.

## Rings, spirals and rays

<figure class="field-margin-figure" markdown>
![The slide “Rings, spirals, rays”: its prose on the left, and on the right two sets of rays with circles running through both of their middles.](assets/explainer_moire/slides/patterns.png)
</figure>

The lines do not have to be straight:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_moire/patterns.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="28" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-moire-patterns" alt="Two copies of a round pattern drift apart and together again, four times. Rings make curves that spread from between the two centres. Spirals make leaning arcs. Rays make round arcs through both centres. Rings that crowd together outwards make straight bands."}
import afield.graphics.nile.fillRule

// Two copies of one pattern, on round sheets. Drag the top one.
val names = ["rings", "spirals", "rays", "closing rings"]
var kind = 0
var offset = vec(60, 0)
var touched = false
val r = 200.0
val centre = vec(280, 240)

val paper = vec(0.97, 0.95, 0.90, 1.0)
val ink = vec(0.09, 0.10, 0.16, 1.0)

fun rings() = fline { for (k in 1..19) circle(0, 0, 10.0 * k) }.apply { thickness = 5.0 }

// Five arms, each moving out by five rings in one turn.
fun spirals() = fline {
    for (arm in 0 until 5) for (i in 0..220) {
        val d = 10.0 + 185.0 * i / 220
        val a = 2 * PI * (d / 50 + arm / 5.0)
        val p = vec(d * cos(a), d * sin(a))
        if (i == 0) moveTo(p) else lineTo(p)
    }
}.apply { thickness = 5.0 }

// Seventy-two wedges with equal gaps between them.
fun rays() = fline {
    for (k in 0 until 72) {
        val a = 2 * PI * k / 72
        val b = a + PI / 72
        moveTo(48 * cos(a), 48 * sin(a))
        lineTo(195 * cos(a), 195 * sin(a))
        lineTo(195 * cos(b), 195 * sin(b))
        lineTo(48 * cos(b), 48 * sin(b))
        close()
    }
}.apply { filled = true }

// Rings of equal area: the k-th is at the square root of k.
fun closing() = fline {
    for (k in 0..12) for (at in [sqrt(k + 0.5), sqrt(k + 1.0)]) circle(0, 0, 54.0 * at)
}
    .apply {
        filled = true
        fillRule = FLineFillRule.EVEN_ODD
    }

val made = [rings(), spirals(), rays(), closing()]
val says = [
    "Each band keeps the same **difference** of distances to the two middles: a hyperbola.",
    "Two spirals make rings that lean outwards, and a pair of eyes.",
    "Rays from two points make **circles** that pass through both.",
    "These rings crowd together outwards, and the bands come out **straight**.",
]

controlGroup("pattern") {
    keys("rings", "spirals", "rays", "closing rings") { key, down -> if (down) kind = key }
}

var grab = vec(0, 0)
fun drag(e: LinesDragEvent) {
    touched = true
    if (e.phase == LinesDragEvent.Phase.START) grab = offset - vec(e.x, e.y)
    offset = vec(e.x, e.y) + grab
}

// The paper, and the clear round sheet over it.
val page = fline {
    rect(10, 10, 540, 460)
}
    .apply {
        filled = true
        color = paper
    }

fun clear(at: Vec2) = fline {
    circle(at.x, at.y, r)
}
    .apply {
        filled = true
        color = vec(0.45, 0.65, 0.95, 0.13)
    }

val began = AnimationClock.nowSeconds()
loop {
    val t = AnimationClock.nowSeconds() - began
    // Until you touch it, the top sheet drifts, and the pattern changes every seven seconds.
    if (!touched) {
        val far = 12 + 45 * (0.5 - 0.5 * cos(2 * PI * t / 7))
        offset = vec(cos(t * 0.35), sin(t * 0.35)) * far
        kind = (t / 7).toInt() % names.size
    }
    val pattern = made[kind].apply { color = ink }
    lines(
        [page, pattern + centre, clear(centre + offset), pattern + (centre + offset)],
        channel = "patterns",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 0.0, 560.0, 480.0),
        sizePanel = true,
        onDrag = ::drag,
    )
    markdown("shape", "**${names[kind]}**: ${says[kind]}")
    delay(16)
}
```

Number the lines on each sheet. Where line 1 crosses line 4, line 2 crosses line 5 and line 3 crosses line 6, the eye joins the crossings into
a band, and all along it the two numbers differ by the same amount. So the bands are the curves where that difference stays put:

- With evenly spaced **rings** a line's number is its distance from the middle. The bands are the points whose distances to the two middles
  differ by a fixed amount, and those are hyperbolas. Close to the line between the middles you may see ellipses as well, where the *sum* stays put.
- With **rays** a line's number is an angle. The points that see the two middles a fixed angle apart are on a circle
  through both.
- The **closing rings** are numbered by the square of the distance. The squares of the distances to two points differ by a fixed
  amount along a straight line, so two sheets of circles make straight bands.

## A map of a hill

<figure class="field-margin-figure" markdown>
![The slide “A map of a hill”: its prose on the left, and on the right a sheet of level lines pushed up by two hills, under a straight sheet, with rings round each hill.](assets/explainer_moire/slides/hill.png)
</figure>

If the difference is what shows, bend one of the sheets and lay it on a straight one. The bands are then a picture of
the bend alone. Here two hills push the lines of one sheet up the page, by one line for every step of height:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_moire/hill.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="10" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-moire-hill" alt="Level dark lines on cream paper bulge upwards over two hills marked by orange dots. Rings of pale and dark surround each dot like the contours on a map, and climb slowly towards the tops."}
// A sheet of straight lines over a sheet whose lines are lifted by two hills. Drag a hill.
val pitch = 9.0
val places = ["first" to vec(200, 200), "second" to vec(380, 300)].toMap().toMutableMap()
var height = 5.0
var straight = true

val paper = vec(0.97, 0.95, 0.90, 1.0)
val ink = vec(0.09, 0.10, 0.16, 1.0)
val orange = vec(0.98, 0.50, 0.20, 1.0)

// How high the ground is, counted in lines. A line is moved up the page by as many lines as the ground is high.
fun ground(x: Double, y: Double) =
    height * exp(-(vec(x, y) - places["first"]!!).lengthSquared() / 7000.0) +
        0.7 * height * exp(-(vec(x, y) - places["second"]!!).lengthSquared() / 4200.0)

fun bent() = fline {
    for (k in 0..62) {
        var drawing = false
        for (i in 0..104) {
            val x = 20 + 5.0 * i
            val y = 24 + pitch * k
            val up = y - pitch * ground(x, y)
            val inside = up in 24.0..456.0
            if (inside) if (drawing) lineTo(x, up) else moveTo(x, up)
            drawing = inside
        }
    }
}
    .apply {
        color = ink
        thickness = pitch / 2
    }

fun level(slid: Double) = fline {
    for (k in 0..48) {
        val y = 24 + pitch * (k + slid)
        if (y > 456) continue
        moveTo(20, y)
        lineTo(540, y)
    }
}
    .apply {
        color = ink
        thickness = pitch / 2
    }

var lifted = bent()
controlGroup {
    slider("height", 0.0, 8.0, step = 0.1, initialValue = height) {
        height = it
        lifted = bent()
    }
    checkbox("straight sheet", initialValue = true) { straight = it }
}

fun drag(e: LinesDragEvent) {
    val hill = e.handle ?: return
    places[hill] = vec(e.x.coerceIn(60.0, 500.0), e.y.coerceIn(60.0, 420.0))
    lifted = bent()
}

val began = AnimationClock.nowSeconds()
loop {
    val page = fline {
        rect(10, 10, 540, 460)
    }
        .apply {
            filled = true
            color = paper
        }
    // The straight sheet slides by one line every four seconds, so each contour climbs to the next.
    val slid = (AnimationClock.nowSeconds() - began) / 4 % 1.0
    val tops =
        places.values.map { p ->
            fline { circle(p.x, p.y, 9) }
                .apply {
                    filled = true
                    color = orange
                }
        }
    val over: List<FLine> = if (straight) [level(slid)] else []
    lines(
        [page, lifted] + over + tops,
        channel = "hills",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 0.0, 560.0, 480.0),
        sizePanel = true,
        handles = places.map { (name, p) -> LinesHandle.xy(name, p.x.d, p.y.d, radius = 20.0) },
        onDrag = ::drag,
    )
    markdown(
        "count",
        if (straight) "The big hill is **${height.f1} lines** high. Count the rings from its foot to its top."
        else "The bent sheet alone. Where are the tops, and how high are they?",
    )
    delay(16)
}
```

Each ring is a line's width higher than the one outside it: a contour map. Drag an orange dot to move a hill, and clear **straight
sheet** to see how little the bent sheet shows without it. The straight sheet slides slowly, which makes every contour climb to the next one.

Hitoshi Takasaki showed in [1970](https://pubmed.ncbi.nlm.nih.gov/20076401/) how to do this to a solid object. Shine a lamp
through a grating so that its shadow falls on the object, look through the same grating, and the contours are drawn on it. It was
soon used on [people's backs](https://pmc.ncbi.nlm.nih.gov/articles/PMC8639098/), to look for a curved spine without an X-ray.

## One enormous fish

<figure class="field-margin-figure" markdown>
![The slide “One enormous fish”: its prose on the left, and on the right a small square with a yellow fish in it, beside a page of lenses that show large yellow fish.](assets/explainer_moire/slides/giant.png)
</figure>

Cover a page with copies of one tiny drawing, and lay a sheet of pinholes or tiny lenses over it, spaced a little wider than
the drawings. Each one shows a slightly later part of its own drawing, and together they show the drawing thirty times as
large:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_moire/giant.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="18" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-moire-giant" alt="On the left a yellow fish in a small square. On the right a page of round lenses, some lit yellow and some dark, showing five or more large copies of the fish, which grow and swing round through a right angle as the sheet of lenses turns by a few degrees."}
// A page covered in copies of one tiny drawing, under a sheet of tiny lenses or of pinholes. Draw your own in the
// square.
val cell = 9.0 // from one tiny drawing to the next
val ratio = 0.97 // that, as a share of the distance from one lens to the next
val view = Rect(190.0, 10.0, 440.0, 420.0)
val stamp = Rect(10.0, 10.0, 160.0, 160.0)
val middle = vec(view.cx, view.cy)

val dark = vec(0.02, 0.03, 0.07, 1.0)
val glow = vec(1.0, 0.88, 0.45, 1.0)
val faint = vec(1.0, 1.0, 1.0, 0.35)

// The drawing: strokes in a square one unit across, with 0, 0 in the middle.
fun stroke(vararg p: Double) = p.toList().chunked(2).map { (x, y) -> vec(x, y) }
val fish = [
    stroke(
        -0.46,
        0.0,
        -0.25,
        -0.26,
        0.02,
        -0.28,
        0.20,
        -0.07,
        0.44,
        -0.30,
        0.44,
        0.30,
        0.20,
        0.07,
        0.02,
        0.28,
        -0.25,
        0.26,
        -0.46,
        0.0,
    ),
    stroke(-0.27, -0.14, -0.27, 0.0, -0.13, 0.0, -0.13, -0.14, -0.27, -0.14),
]
var strokes: List<List<Vec2>> = fish

var turn = 0.0
var pushed = vec(0, 0)
var covered = true
var lenses = true
var touched = false

fun drawn(at: Vec2, size: Double, into: FLine, what: List<List<Vec2>> = strokes) {
    for (s in what) s.forEachIndexed { i, p ->
        val to = at + p * size
        if (i == 0) into.moveTo(to) else into.lineTo(to)
    }
}

fun loops() = strokes.filter { it.size > 2 && it.first().distance(it.last()) < 0.12 }

// Every copy, all in one line. A stroke that comes back to where it began is filled, and the others are lines.
fun copies(of: List<List<Vec2>>) = fline {
    val across = (view.w / cell / 2).toInt()
    val down = (view.h / cell / 2).toInt()
    for (j in -down..down) for (i in -across..across) drawn(middle + vec(i * cell, j * cell), cell * 0.9, this, of)
}.apply { color = glow }
fun printed() = [copies(loops()).apply { filled = true }, copies(strokes - loops()).apply { thickness = 1.5 }]

// Where the sheet has a lens or a pinhole: a square grid, a little wider than the drawings' own.
fun places() = buildList {
    val step = cell / ratio
    val u = vec(cos(turn * PI / 180), sin(turn * PI / 180)) * step
    val v = vec(-u.y, u.x)
    for (j in -36..36) for (i in -36..36) {
        val at = middle + pushed + u * i + v * j
        if (at.x > view.x + 5 && at.x < view.right - 5 && at.y > view.y + 5 && at.y < view.bottom - 5) add(at)
    }
}

// How much ink there is at each of 45 × 45 places in the drawing.
fun inked(): FloatArray {
    val solid = fline { drawn(vec(0, 0), 45.0, this, loops()) }
    val lines = (strokes - loops()).flatMap { it.zipWithNext() }
    val hard =
        FloatArray(45 * 45) { k ->
            val p = vec(k % 45 - 22, k / 45 - 22)
            val near = lines.any { (a, b) ->
                pointSegmentDistance2D(p.x.d / 45, p.y.d / 45, a.x.d, a.y.d, b.x.d, b.y.d) < 0.09
            }
            if (near || solid.contains2D(p)) 1f else 0f
        }
    // A lens gathers light from a small spot, not a point.
    return FloatArray(45 * 45) { k ->
        var sum = 0f
        for (dy in -2..2) for (dx in -2..2) sum +=
            hard[(k / 45 + dy).coerceIn(0, 44) * 45 + (k % 45 + dx).coerceIn(0, 44)]
        sum / 25
    }
}

// Each lens shows, all over, the one spot of the page that is under its middle.
fun lensed(): List<FLine> {
    val shades = 5 { FLine() }
    for (at in places()) {
        val x = (at.x - middle.x) / cell
        val y = (at.y - middle.y) / cell
        val i = ((x - x.roundToInt()) / 0.9 * 45 + 22).roundToInt()
        val j = ((y - y.roundToInt()) / 0.9 * 45 + 22).roundToInt()
        val light = if (i in 0..44 && j in 0..44) ink[j * 45 + i] else 0f
        shades[(light * 4).roundToInt()].circle(at.x, at.y, 4.3, segments = 8)
    }
    return shades.mapIndexed { k, s ->
        s.apply {
            filled = true
            color = vec(0.09, 0.11, 0.17, 1.0) * (1 - k / 4.0) + glow * (k / 4.0)
        }
    }
}

// The dark sheet: a rectangle with a square hole for every pinhole. The holes go round the other way, so they stay
// empty.
fun sheet() = fline {
    rect(view.x - 1, view.y - 1, view.w + 2, view.h + 2)
    val h = 1.4
    for (at in places()) {
        moveTo(at.x - h, at.y - h)
        lineTo(at.x - h, at.y + h)
        lineTo(at.x + h, at.y + h)
        lineTo(at.x + h, at.y - h)
        close()
    }
}
    .apply {
        filled = true
        color = dark
    }

var page = printed()
var ink = inked()
controlGroup {
    slider("turn", -8.0, 8.0, step = 0.05, initialValue = 0.0) {
        touched = true
        turn = it
    }
    checkbox("sheet", initialValue = true) { covered = it }
    checkbox("lenses", initialValue = true) { lenses = it }
    button("fish") { down ->
        if (down) {
            strokes = fish
            page = printed()
            ink = inked()
        }
    }
}

// In the square you draw. Over the page you push the sheet, by a twentieth of what your hand does.
var inSquare = false
var pen: MutableList<Vec2> = []
var last = vec(0, 0)
fun drag(e: LinesDragEvent) {
    val at = vec(e.x, e.y)
    if (e.phase == LinesDragEvent.Phase.START) {
        inSquare = e.x < 180
        last = at
        // Your first stroke replaces the fish. Later ones are added to yours.
        if (inSquare && strokes === fish) strokes = []
        if (inSquare) pen = []
    }
    if (inSquare) {
        val p = vec((e.x - stamp.cx) / stamp.w, (e.y - stamp.cy) / stamp.h)
        val inside = abs(p.x) < 0.48 && abs(p.y) < 0.48
        if (inside && (pen.isEmpty() || pen.last().distance(p) > 0.05)) pen += p
        if (e.phase == LinesDragEvent.Phase.END) {
            strokes = strokes.plusElement(pen.toList())
            pen = []
            page = printed()
            ink = inked()
        }
    } else {
        touched = true
        pushed = pushed - (at - last) * 0.05
        last = at
    }
}

val began = AnimationClock.nowSeconds()
loop {
    // Until you touch it, the sheet turns a few degrees each way.
    if (!touched) turn = 2.6 * sin((AnimationClock.nowSeconds() - began) * 0.35)
    val back = fline {
        rect(view)
    }
        .apply {
            filled = true
            color = dark
        }
    val square = fline {
        rect(stamp)
    }
        .apply {
            color = faint
            thickness = 2.0
            caption = LineCaption(
                "draw here",
                stamp.cx,
                stamp.bottom + 8.0,
                size = 18.0,
                anchor = "middle",
                color = vec(1, 1, 1, 1),
            )
        }
    fun large(what: List<List<Vec2>>) = fline {
        drawn(vec(stamp.cx, stamp.cy), stamp.w, this, what)
    }.apply { color = glow }
    val original = [
        large(loops()).apply { filled = true },
        large((strokes - loops()).plusElement(pen.toList())).apply { thickness = 1.5 / cell * stamp.w },
    ]
    val seen: List<FLine> = if (!covered) page else if (lenses) lensed() else page + sheet()
    val figure: List<FLine> = [square] + original
    lines(
        [back] + seen + figure,
        channel = "giant",
        w = 640.0,
        h = 440.0,
        framing = LinesFraming.fixed(0.0, 0.0, 640.0, 440.0),
        sizePanel = true,
        onDrag = ::drag,
    )
    val a = turn * PI / 180
    val times = 1 / hypot(1 - ratio * cos(a), ratio * sin(a))
    markdown(
        "size",
        if (covered) "Turned by ${turn.f1}°: each tiny drawing, **${times.f0} times** as large."
        else "About 2300 tiny drawings.",
    )
    delay(30)
}
```

**Draw your own** in the square: your first stroke replaces the fish, and a loop that comes back to its start is filled. Turn the sheet by one degree
and the giant turns by nearly thirty. Drag the big picture and it follows your hand, while the sheet moves by only a small part of
that, and not even in the same direction.

Clear **lenses** to use pinholes, which do the same with nearly all of the light thrown away. A lens as wide as its cell fills it
with the one spot under its middle. Clear **sheet** too, and there are the two thousand tiny drawings. Some
[banknotes](https://www.nature.com/articles/lsa201342) carry a strip of these lenses, with drawings too small to copy.

## A picture that walks

<figure class="field-margin-figure" markdown>
![The slide “Slide the stripes”: its prose on the left, and on the right a person walking, made of bright upright strips on black.](assets/explainer_moire/slides/walk.png)
</figure>

Last, a picture made to be looked at through stripes. Five drawings of somebody walking are cut into strips, and each drawing gives every fifth strip to
one page. A striped sheet that hides four strips out of five shows one drawing at a time, and as it slides they take turns:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_moire/walk.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="10" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-moire-walk" alt="Bright upright strips on black form a person seen from the side, who walks on the spot as a striped sheet slides over the page."}
import afield.geometry.kinematics.*

// Five drawings cut into strips and printed as one, and a striped sheet to slide over them. One unit is a millimetre.
val count = 5
val strip = 0.6
val page = Rect(0.0, 0.0, 112.0, 92.0)
val floor0 = 84.0

val ink = vec(0.03, 0.04, 0.08, 1.0)
val pale = vec(1.0, 0.86, 0.52, 1.0)

:::fold the drawings
fun limb(a: Vec2, b: Vec2, width: Double) = bar(a, b, width, pale)
fun swung(from: Vec2, degrees: Double, length: Double) = from + vec(sin(degrees * PI / 180), cos(degrees * PI / 180)) * length

// Somebody walking, `t` of the way through one step. Both legs are in one ink, so one step is enough for a loop.
fun person(t: Double): List<FLine> {
    fun leg(phase: Double, hip: Vec2): List<Vec2> {
        val thigh = 27 * sin(phase) + 4
        val bend = 8 + 58 * max(0.0, cos(phase + 0.5)).pow(1.6)
        val knee = swung(hip, thigh, 18.6)
        val ankle = swung(knee, thigh - bend, 17.7)
        val toe = swung(ankle, thigh - bend + 86 - 22 * max(0.0, -sin(phase)), 7.0)
        return [hip, knee, ankle, toe]
    }
    fun arm(phase: Double, shoulder: Vec2): List<Vec2> {
        val upper = -24 * sin(phase)
        val elbow = swung(shoulder, upper, 12.0)
        return [shoulder, elbow, swung(elbow, upper + 26, 12.0)]
    }
    val hip = vec(56, 0)
    val phase = PI * t
    val legs = [leg(phase, hip), leg(phase + PI, hip)]
    // The lower foot stands on the ground.
    val drop = vec(0, floor0 - 2.5 - legs.flatten().maxOf { it.y })
    val neck = hip + vec(2.5, -25)
    val arms = [arm(phase, neck + vec(0, 3)), arm(phase + PI, neck + vec(0, 3))]
    val bones =
        legs.flatMap { [limb(it[0], it[1], 7.5), limb(it[1], it[2], 6.0), limb(it[2], it[3], 4.5)] } +
            arms.flatMap { [limb(it[0], it[1], 4.5), limb(it[1], it[2], 4.0)] } +
            limb(hip, neck + vec(0, 3), 10.0) +
            fline { circle(neck.x + 1.5, neck.y - 7.5, 6.0) }.apply { filled = true }
    return bones + drop
}

// Theo Jansen's leg, from "Machines that draw", and a machine with six of them on one crank.
val jansen = linkage {
    ground("O", 0, 0)
    ground("Y", -38, 7.8)
    crank("Z", about = "O", length = 15)
    joint("X", "Z" to 50, "Y" to 41.5, side = Side.RIGHT)
    joint("W", "Z" to 61.9, "Y" to 39.3)
    joint("V", "Y" to 40.1, "X" to 55.8)
    joint("U", "V" to 39.4, "W" to 36.7, side = Side.RIGHT)
    joint("foot", "U" to 65.7, "W" to 49, side = Side.RIGHT)
}
val bars = [
    "O" to "Z", "Z" to "X", "Z" to "W", "Y" to "X", "Y" to "V", "Y" to "W", "X" to "V", "V" to "U", "U" to "W", "U" to "foot", "W" to "foot",
]
fun machine(t: Double): List<FLine> {
    val zoom = 0.62
    val pairs = 2
    val legs = (0 until 2 * pairs).map { i ->
        val a = 2 * PI * (t + i / 2) / pairs
        val side = if (i % 2 == 0) 1.0 else -1.0
        val pose = jansen.at(if (i % 2 == 0) a else PI - a)
        bars.map { (p, q) -> vec(side * pose.x(p), pose.y(p)) * zoom to vec(side * pose.x(q), pose.y(q)) * zoom }
    }
    val drop = vec(56, floor0 - 1.5 - legs.flatten().maxOf { max(it.first.y, it.second.y) })
    return legs.flatten().map { (a, b) -> limb(a, b, 2.4) } + drop
}

// Anything you draw hops, leaning one way and then the other.
val strokes: MutableList<MutableList<Vec2>> = []
fun hopping(t: Double): List<FLine> {
    val all = strokes.flatten()
    val foot = vec((all.minOf { it.x } + all.maxOf { it.x }) / 2, all.maxOf { it.y })
    val up = 12 * abs(sin(2 * PI * t))
    val lean = 0.20 * sin(2 * PI * t)
    val tall = 0.88 + 0.16 * abs(sin(2 * PI * t))
    return strokes.filter { it.size > 1 }.map { s ->
        polylineFrom(s.map { p ->
            val d = vec((p.x - foot.x) * (2 - tall), (p.y - foot.y) * tall)
            foot + vec(d.x * cos(lean) - d.y * sin(lean), d.x * sin(lean) + d.y * cos(lean) - up)
        }).apply { thickness = 4.0 }
    }
}
:::endfold

fun printed(drawing: (Double) -> List<FLine>) = barrierGrid(count { k -> drawing(k.toDouble() / count) }, strip, page, pale)

var grid = printed(::person)
var at = 0.0
var speed = 5.0
var striped = true
var drawing = false
var held = false

controlGroup("picture") {
    keys("person", "machine", "draw your own") { key, down ->
        if (down) {
            drawing = key == 2
            if (key == 0) grid = printed(::person)
            if (key == 1) grid = printed(::machine)
            if (key == 2) strokes.clear()
        }
    }
}
controlGroup {
    slider("strips a second", 0.0, 12.0, step = 0.5, initialValue = speed) { speed = it }
    checkbox("striped sheet", initialValue = true) { striped = it }
    button("save both sheets to print") { down -> if (down) save() }
}

// Dragging slides the sheet, or draws once you have asked to.
var from = 0.0
fun drag(e: LinesDragEvent) {
    val p = vec(e.x, e.y)
    if (e.phase == LinesDragEvent.Phase.START) {
        held = true
        from = at - e.x / strip
        if (drawing) strokes.add([])
    }
    if (!drawing) at = from + e.x / strip
    else if (strokes.last().let { it.isEmpty() || it.last().distance(p) > 1.5 }) strokes.last().add(p)
    if (e.phase == LinesDragEvent.Phase.END) {
        held = false
        if (drawing && strokes.any { it.size > 1 }) grid = printed(::hopping)
    }
}

// Two pages in millimetres, for paper and for clear film.
fun save() {
    val margin = vec(14, 14)
    val folder = FileManager.current().path("%document")
    val wide = Rect(-10.0, -8.0, page.w + 20.0, page.h + 16.0)
    folder.resolve("picture.svg").toFile().writeText(drawToSVGPage([fline { rect(page) }.apply { filled = true; color = ink } + margin, grid.picture + margin], 140.0, 120.0))
    folder.resolve("stripes.svg").toFile().writeText(drawToSVGPage([grid.bars(over = wide).apply { color = ink } + margin], 140.0, 120.0))
    markdown("saved", "**picture.svg** and **stripes.svg** are in ${"$folder".md}. Print both at 100%, the stripes on clear film.")
}

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    if (!held) at += speed * (now - last)
    last = now
    val sheet = fline { rect(page) }
        .apply {
            filled = true
            color = ink
        }
    val yours: List<FLine> = strokes.filter { it.size > 1 }.map { polylineFrom(it).apply { thickness = 4.0; color = pale } }
    val sketching = drawing && (held || yours.isEmpty())
    val over: List<FLine> = if (striped) [grid.bars(at).apply { color = ink }] else []
    val shown: List<FLine> = if (sketching) yours else [grid.picture] + over
    lines(
        [sheet] + shown,
        channel = "walk",
        w = 560.0,
        h = 460.0,
        fitToSize = true,
        framing = LinesFraming.fixed(0.0, 0.0, page.w, page.h),
        sizePanel = true,
        onDrag = ::drag,
    )
    markdown("sheet", if (sketching) "Draw something on the page and let go." else "Drawing **${at.mod(count.toDouble()).toInt() + 1}** of $count is under the slits.")
    delay(16)
}
```

Drag across the figure to slide the sheet by hand. Clear **striped sheet** to see the page as it is printed, all five drawings
at once. **Machine** puts the walker from [Machines that draw](explainer_machines.md#a-walker) on the page. After **draw your own**, draw
something and let go, and it hops.

**Save both sheets to print** writes two SVG pages beside the document, with one unit to the millimetre. Print them at 100%, not fitted to the
paper: `picture.svg` on paper and `stripes.svg` on clear film. Lay the film on the paper with the slits upright, and slide it
sideways. The strips are 0.6 mm wide. If your film prints less sharply than that, use wider ones.

### Your own frames

[`barrierGrid`](reference/graphics.md#barriergrid-kt--barriergrid) does the cutting. Give it one list of lines for each drawing. Here a star turns by a fifth of
the angle between its points from each drawing to the next, so that the last leads back to the first:

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_moire/print.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" wait="2" timeout="300" w="640" padding="12" embed=true name="explainer-moire-print" alt="Four panels. A star, then the same star scrambled into strips, then a sheet of black stripes, and then the stripes laid over the strips, showing the star."}
// A star on a page 60 mm square, turning by a fifth of the angle between its points for each of five drawings.
val page = Rect(0.0, 0.0, 60.0, 60.0)
fun star(turn: Double) = polylineFrom(
    10 { i ->
        val a = PI * i / 5 + turn
        vec(30 + sin(a) * if (i % 2 == 0) 26 else 11, 30 - cos(a) * if (i % 2 == 0) 26 else 11)
    },
    closed = true,
).apply { filled = true }

val grid = barrierGrid(5 { k -> [star(2 * PI / 5 * k / 5)] }, strip = 0.8, area = page)

val white = fline {
    rect(page)
}
    .apply {
        filled = true
        color = vec(1, 1, 1, 1)
    }
val panels = [[star(0.0)], [grid.picture], [grid.bars(at = 0.0)], [grid.picture, grid.bars(at = 0.0)]]
lines(
    panels.flatMapIndexed { i, drawing ->
        val to = vec(66 * (i % 2), 66 * (i / 2))
        [white + to] + drawing.map { it + to }
    },
    channel = "sheets",
    w = 640.0,
    h = 640.0,
    fitToSize = true,
    sizePanel = true,
)

// Two pages to print at 100%.
val pages = ["star.svg" to grid.picture, "stripes.svg" to grid.bars(over = Rect(-4.0, 0.0, 68.0, 60.0))]
for ((name, sheet) in pages) FileManager.current()
    .path("%document/$name")
    .toFile()
    .writeText(drawToSVGPage([sheet + vec(10, 10)], 80.0, 80.0))
```

`picture` is the page to print, and `bars(at)` the striped sheet placed over drawing number `at`. Between whole numbers it shows some of each of
two. A `slit` narrower than the strip hides the second one, at the price of a darker picture. [`stripes`](reference/graphics.md#barriergrid-kt--stripes) is the plain ruled sheet, and
[`drawToSVGPage`](reference/visualization.md#someskiko-kt--drawtosvgpage) writes any drawing as a page in millimetres.

Books like this are older than cinema's sound: the *Motograph Moving Picture Book* of 1898 came with a sheet of stripes to slide over its
pictures. [Barrier-grid animation](https://en.wikipedia.org/wiki/Barrier-grid_animation_and_stereography) has the history.

## Where it bites

<figure class="field-margin-figure" markdown>
![The slide “A photograph of a screen”: its prose on the left, and on the right a sunset over hills, crossed by curved rainbow bands.](assets/explainer_moire/slides/camera.png)
</figure>

You have met moiré in photographs of screens. A screen is made of red, green and blue stripes, and a camera's sensor is a
grid of its own. Here the camera takes a new picture for every small movement of the hand:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_moire/camera.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="14" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-moire-camera" alt="A photograph of a sunset behind hills. Bands of pink, green and blue curve across the sky and the sun, swinging and changing width as the camera moves."}
import afield.media.image.util.PngEncoder

// A photograph of a screen. The screen is made of red, green and blue stripes, and the camera of square light sensors.
val w = 280
val h = 240
var distance = 1.04 // how many of the screen's pixels fall on one of the camera's
var tilt = 1.0
var soft = 0.0
var touched = false

:::fold the picture on the screen
// The colour of the scene at (x, y), both from -1 to 1: the sun going down behind hills.
val c = FloatArray(3)
fun scene(x: Double, y: Double) {
    fun set(r: Double, g: Double, b: Double) {
        c[0] = r.toFloat()
        c[1] = g.toFloat()
        c[2] = b.toFloat()
    }
    val hill = 0.42 + 0.13 * sin(2.4 * x + 0.6) + 0.05 * sin(5.3 * x)
    val near = 0.70 + 0.10 * sin(1.7 * x + 2.6)
    val high = (y + 1) / 1.5
    set(0.52 + 0.46 * high, 0.60 + 0.16 * high, 0.86 - 0.32 * high)
    // Each of these covers what is behind it, with an edge about one pixel wide.
    fun over(depth: Double, r: Double, g: Double, b: Double) {
        val a = (0.5 + depth * 100).coerceIn(0.0, 1.0)
        set(c[0] + a * (r - c[0]), c[1] + a * (g - c[1]), c[2] + a * (b - c[2]))
    }
    over(0.26 - hypot(x - 0.25, y - 0.02), 1.0, 0.93, 0.66)
    over(y - hill, 0.36, 0.46, 0.50)
    over(y - near, 0.16, 0.30, 0.22)
}
:::endfold

// How much of the stretch from a to b is lit, when each unit is lit from 0 to `on`.
fun lit(a: Double, b: Double, on: Double): Double {
    fun upTo(t: Double) = floor(t) * on + min(t - floor(t), on)
    return (upTo(b) - upTo(a)) / (b - a)
}

val pixels = IntArray(w * h)
fun photograph() {
    val cosine = cos(tilt * PI / 180) * distance
    val sine = sin(tilt * PI / 180) * distance
    // The light one sensor gathers comes from a patch this wide, in screen pixels.
    val patch = distance * (1 + soft)
    for (j in 0 until h) for (i in 0 until w) {
        val x = i - w / 2 + 0.5
        val y = j - h / 2 + 0.5
        // A lens bends straight lines a little, more towards the corners.
        val bulge = 1 + 0.015 * (x * x + y * y) / (w * w / 4)
        val u = (x * cosine - y * sine) * bulge
        val v = (x * sine + y * cosine) * bulge
        scene(u / 140, v / 120)
        val row = lit(v - patch / 2, v + patch / 2, 0.8) / 0.8
        var argb = 0xff
        for (k in 0..2) {
            // Red fills the first third of each screen pixel, green the second and blue the last.
            val stripe = lit(u - k / 3.0 - patch / 2, u - k / 3.0 + patch / 2, 0.33) / 0.33
            argb = (argb shl 8) or (255 * (c[k] * row * stripe / 1.25).coerceIn(0.0, 1.0)).toInt()
        }
        pixels[j * w + i] = argb
    }
    // Each sensor is shown as a block of 2 × 2, so the browser adds no pattern of its own.
    val large = IntArray(4 * w * h) { pixels[it / (2 * w) / 2 * w + it % (2 * w) / 2] }
    display("photo", PngEncoder.encode(large, 2 * w, 2 * h))
}

controlGroup {
    slider("distance", 0.5, 2.2, step = 0.005, initialValue = distance) {
        touched = true
        distance = it
    }
    slider("tilt", -10.0, 10.0, step = 0.1, initialValue = tilt) {
        touched = true
        tilt = it
    }
    slider("soft focus", 0.0, 2.0, step = 0.02, initialValue = 0.0) {
        touched = true
        soft = it
    }
}

var shown = [0.0]
val began = AnimationClock.nowSeconds()
loop {
    // Until you touch a slider, the camera moves in and out and tips from side to side, as in a hand.
    val t = AnimationClock.nowSeconds() - began
    if (!touched) {
        distance = 1.0 + 0.045 * sin(t * 0.4)
        tilt = 2.0 * sin(t * 0.31)
    }
    val now = [distance, tilt, soft]
    if (now != shown) photograph()
    shown = now
    markdown("sensor", "One of the camera's sensors sees **${distance.f2}** of the screen's pixels" + if (soft > 0) ", blurred over ${(1 + soft).f1} times its width." else ".")
    delay(40)
}
```

Each colour's stripes are in a different place, so each has bands of its own, and a grey sky turns into a rainbow. Move the camera
a little with **distance** and the bands race. **Soft focus** spreads the light over several of the screen's pixels before
it reaches the sensor; at 1.00 every sensor sees two whole pixels and the bands have nearly gone, while the hills are hardly softer. Many cameras have a filter over
the sensor that does this on purpose. It is the same reason to [blur a picture before making it smaller](imaging_examples.md#multiscale).

### Four colours of ink

<figure class="field-margin-figure" markdown>
![The slide “Four colours of ink”: its prose on the left, and on the right an orange on a blue cloth printed in coarse coloured dots that form small rings.](assets/explainer_moire/slides/halftone.png)
</figure>

A colour print is four sheets of dots, in cyan, magenta, yellow and black. They are bound to make moiré, and all a printer can choose is the
angle:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_moire/halftone.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="14" fps="20" real-time=true timeout="300" w="640" embed=true name="explainer-moire-halftone" alt="An orange on a blue cloth printed in four grids of coloured dots. As the grids turn towards each other large blotches spread over the picture; as they turn apart the blotches shrink into small rings of dots."}
import afield.media.image.util.PngEncoder

// One picture in four inks. Each ink is a grid of dots, and the grids are turned apart by the angle on the slider.
val w = 560
val h = 480
val spacing = 8.0
var apart = 30.0
var touched = false

:::fold the picture: an orange on a blue cloth
fun ramp(a: Double, b: Double, x: Double) = ((x - a) / (b - a)).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

// Red, green and blue at a pixel.
fun scene(x: Int, y: Int): Vec3 {
    val dx = (x - 280) / 165.0
    val dy = (y - 230) / 165.0
    val d = hypot(dx, dy)
    val shade = 0.55 * ramp(1.35, 0.3, hypot((x - 325) / 215.0, (y - 385) / 62.0))
    val cloth = vec(0.55, 0.70, 0.84) * (1.0 - shade)
    if (d > 1) return cloth
    val z = sqrt(1 - d * d)
    val light = (-0.5 * dx - 0.6 * dy + 0.62 * z).coerceIn(0.0, 1.0)
    val shine = ramp(0.93, 1.0, light) * 0.6
    val fruit = vec(0.98, 0.60, 0.16) * (0.38 + 0.68 * light)
    return fruit * (1 - shine) + vec(1.0, 0.95, 0.85) * shine
}
:::endfold

// How much of each ink the picture wants: cyan, magenta, yellow, and black for what they share.
val wanted = 4 { FloatArray(w * h) }
for (y in 0 until h) for (x in 0 until w) {
    val c = scene(x, y)
    val need = [1 - c.x, 1 - c.y, 1 - c.z].map { it.coerceIn(0f, 1f) }
    val black = 0.6f * need.min()
    for (k in 0..2) wanted[k][y * w + x] = (need[k] - black) / (1 - black)
    wanted[3][y * w + x] = black
}

// What each ink lets through of red, green and blue.
val inks = [vec(0.0, 0.66, 0.92), vec(0.90, 0.10, 0.52), vec(1.0, 0.90, 0.05), vec(0.10, 0.10, 0.12)]

fun press() {
    // A printer's four angles when `apart` is 30: 15°, 75°, 0° and 45°. All the same when it is 0.
    val angles = [45 - apart, 45 + apart, 45 - 1.5 * apart, 45.0].map { it * PI / 180 }
    val pixels = IntArray(w * h)
    (0 until h).toList().parallelStream().forEach { y ->
        for (x in 0 until w) {
            var r = 0.99
            var g = 0.97
            var b = 0.93
            for (k in 0..3) {
                val c = cos(angles[k])
                val s = sin(angles[k])
                // High in the middle of a dot, low between dots. The more ink is wanted, the lower the level that prints.
                val u = 2 * PI * (x * c + y * s) / spacing
                val v = 2 * PI * (y * c - x * s) / spacing
                val high = 0.5 + 0.25 * (cos(u) + cos(v))
                val dot = ((high - 1 + wanted[k][y * w + x]) * 5 + 0.5).coerceIn(0.0, 1.0)
                r *= 1 - dot * (1 - inks[k].x)
                g *= 1 - dot * (1 - inks[k].y)
                b *= 1 - dot * (1 - inks[k].z)
            }
            pixels[y * w + x] = (0xff shl 24) or ((255 * r).toInt() shl 16) or ((255 * g).toInt() shl 8) or (255 * b).toInt()
        }
    }
    display("dots", PngEncoder.encode(pixels, w, h))
}

controlGroup {
    slider("apart", 0.0, 30.0, step = 0.1, initialValue = apart) {
        touched = true
        apart = it
    }
}

var shown = -1.0
val began = AnimationClock.nowSeconds()
loop {
    // Until you touch the slider, the grids close up to a few degrees and open again.
    if (!touched) apart = 17 + 14.0 * cos((AnimationClock.nowSeconds() - began) * 0.45).coerceIn(-1.0, 0.93)
    if (apart != shown) press()
    shown = apart
    val blot = 1 / (2 * sin(max(apart, 0.01) * PI / 360))
    markdown("grids", "${apart.f1}° apart: blotches **${if (blot > 99) "over 99" else blot.f1} dots** wide.")
    delay(40)
}
```

A few degrees apart, there are blotches all over the orange. At 30° they have shrunk to rings two dots wide, which is
the pattern you see in a magazine through a magnifying glass. A square grid looks the same after a quarter turn, so there is room for only
three grids 30° apart. The fourth goes half way between two of them, and printers give that place to yellow, the ink that is hardest to see. [Halftone
dithering](holder_dither.md) makes printable dots like these from a photograph.

??? aside "How the figures are kept honest"
    A screen's own pixels are one more grid, and a figure drawn too finely would show bands that are not in the
    drawing. The line figures keep every line and every gap several pixels wide. In the picture Field draws, one sheet
    alone is even from edge to edge once it is averaged over a line's spacing. With the second sheet turned by 5° and by 8°, the measured bands are 114.8 and
    71.8 units apart, where the formula gives 114.6 and 71.7; and a push of half a line moves the bands of the second figure by half a band.
    `BarrierGridTest` checks that a slit over one drawing shows nothing of the other four.
    [`dev_docs/MOIRE_FIGURES.md`](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/MOIRE_FIGURES.md) has the measurements and
    what a projector does to them.

## Where to go next

- [Open the boxes on this page](agent_transcripts.md#explainer_moire) as one document.
- [Close tones beat](explainer_sound.md#close-tones-beat) is the same sum, to listen to.
- [Machines that draw](explainer_machines.md) has more walkers to cut into strips: any `Pose.drawing()` will do as a frame.
- [Halftone dithering](holder_dither.md) has more patterns made by crossing lines.
- [Drawing with FLines](fline_examples.md) covers the lines themselves, and `line.through { }`, which bends a sheet by any function you like.
- Things to try: lay a sheet of rings over a sheet of straight lines; give the hill's sheet the outline of a letter instead of a hill, half a line high, and hide a
  message in it; print the fish and a page of dots on clear film; cut six drawings instead of five, and find out how many you can fit before it gets
  too dark.
