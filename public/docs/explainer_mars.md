# Where is Mars?

<div data-field-transcript-gallery hidden></div>

Every two years or so Mars stops, turns round, goes back the way it came for about ten weeks, and turns again. Why it does that, and
where it will be next year, took two thousand years to settle. This talk goes through the answers in order. Each one is a machine you
can turn, change and break, with the real sky beside it to show how far out it is.

[Open →](offline.html?file=assets/agent_transcripts/explainer_mars/metadata.edn)

Follow the talk figure by figure on this page. Each figure is a box in the document: you'll see what it draws and its code, with the
slide that uses it in the margin. **Open →** shows the whole document beside the page; **Open in Field·4** imports an editable copy. To
give the talk, run its `deck` box in Field's desktop app.

The story, and the idea of telling it with one question and a list of misses, come from
[Mars cannot be observed](https://erwinflaming.ca/mars), Erwin Flaming's essay in the astronomers' own words. Read that one too.

## It turns back

<figure class="field-margin-figure" markdown>
![The slide “It turns back”: its prose on the left, and on the right five patches of sky with a loop in each.](assets/explainer_mars/slides/loops.png)
</figure>

Here are five of those turns on the real stars. Each patch follows Mars for 160 days, and the white rings are
the nights when it stands still. The sixth patch looks down on the same five nights from above the Sun:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_mars/loops.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="10" fps="20" real-time=true timeout="300" embed=true name="explainer-mars-loops" macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mars_still.yaml" run-box="mars_loops" capture-box="mars_loops" alt="Six dark panels. In five of them an orange dot draws a zigzag or a loop through the stars, marked with its year and how far back it went, from 10.6 degrees in 2018 to 19.5 in 2027. The sixth shows the five places of the Earth and Mars from above."}
import afield.simulation.orbits.*

// Five times that Mars turned back, each on its own patch of sky. All five run together, 80 days before opposition to
// 80 after.
val loops = Planet.MARS.retrogrades(Frames.julianDate(2018, 1, 1), Frames.julianDate(2027, 6, 1))
val middles = Planet.MARS.oppositions(Frames.julianDate(2018, 1, 1), Frames.julianDate(2027, 6, 1))

val W = 860.0
val H = 470.0
val wide = 280.0
val tall = 226.0
fun patch(i: Int) = Rect((i % 3) * (wide + 10), (i / 3) * (tall + 18), wide, tall)

val still =
    loops.indices.map { i ->
        val r = patch(i)
        val ends = [loops[i].start, loops[i].end].map { Planet.MARS.fromEarth(it) }
        val sky =
            SkyWindow(r, Planet.MARS.fromEarth(middles[i]).longitudeDeg, ends.map { it.latitudeDeg }.average(), 27.0)
        val whole = 161 { sky.at(Planet.MARS.fromEarth(middles[i] - 80 + it)) }
        // The two nights it stands still, and the width between them.
        val stops = ends.map { Pen.ring(sky.at(it), 5.0, Pen.white, 1.4) }
        val year = Frames.calendarDate(middles[i]).year
        Triple(
            sky,
            whole,
            Pen.together(
                [Pen.panel(r)],
                sky.stars(middles[i]),
                sky.runs(whole).map { Pen.path(it, Pen.faded(Pen.mars, 0.3), 1.5) },
                stops,
                [
                    Pen.words("$year", r.x + 12, r.y + 24, 18.0),
                    Pen.words("${loops[i].widthDeg.f1}° back", r.x + r.w - 12, r.y + 24, 16.0, Pen.mars, "end"),
                ],
            ),
        )
    }

// The sixth patch is the view from above: the Sun, the Earth's path, and Mars's, with a line for each of the five
// nights.
val above = patch(5)
fun fromAbove(v: Xyz) = vec(above.x + above.w / 2 + 62 * v.x, above.y + above.h / 2 - 62 * v.y)
fun round(planet: Planet, days: Double) = 121 { fromAbove(planet.position(middles[0] + days * it / 120)) }
val orbits = Pen.together(
    [
        Pen.panel(above),
        Pen.path(round(Planet.EARTH, 365.26), Pen.faded(Pen.earth, 0.6), 1.5),
        Pen.path(round(Planet.MARS, 686.98), Pen.faded(Pen.mars, 0.6), 1.5),
    ],
    Pen.lamp(fromAbove(Xyz(0.0, 0.0, 0.0)), 4.0, Pen.sun),
    middles.flatMap { t ->
        val e = fromAbove(Planet.EARTH.position(t))
        val m = fromAbove(Planet.MARS.position(t))
        val out = (m - fromAbove(Xyz(0.0, 0.0, 0.0))).normalize() * 13.0
        listOf(
            Pen.path([e, m], Pen.faded(Pen.white, 0.7), 1.3),
            Pen.dot(e, 2.6, Pen.earth),
            Pen.dot(m, 3.2, Pen.mars),
            Pen.words(
                "${Frames.calendarDate(t).year}".takeLast(2),
                m.x + out.x.d,
                m.y + out.y.d + 5,
                14.0,
                Pen.white,
                "middle",
            ),
        )
    },
)

val began = AnimationClock.nowSeconds()
loop {
    // Eight seconds across, and two more to look at it.
    val day = min(160.0, 20 * (AnimationClock.nowSeconds() - began).mod(10.0))
    val moving = still.flatMap { (sky, whole, _) ->
        val done = whole.take(day.toInt() + 1)
        sky.runs(done).flatMap { Pen.trail(it, Pen.mars, 3.0) } +
            (if (sky.holds(done.last())) Pen.lamp(done.last(), 5.5, Pen.mars) else emptyList())
    }
    lines(
        still.flatMap { it.third } + orbits + moving,
        channel = "loops",
        w = W,
        h = H,
        framing = LinesFraming.fixed(0.0, 0.0, W, H),
        sizePanel = true,
    )
    delay(16)
}
```

No two are alike. In 2018 Mars went back 10.6°, and in 2025 nearly twice as far. The short lines in the last patch
belong to the narrow loops. When Mars is on the near side of its path it is also moving fastest, so more of our
overtaking is cancelled, and it slips back less.

`Planet.MARS.fromEarth(julian)` is where the planet is seen, and `retrogrades` and `oppositions` find the turns between two dates.
`Planet.JUPITER` has a loop too, every thirteen months.

## A wheel on a wheel

<figure class="field-margin-figure" markdown>
![The slide “Move the Earth off centre”: its prose on the left, and on the right two wheels, the sky with two dots, and a strip of misses below.](assets/explainer_mars/slides/ptolemy.png)
</figure>

Around AD 150 Claudius Ptolemy, in Alexandria, gave numbers for a machine that turns back by itself. A big wheel turns round the Earth.
A small wheel rides on its rim and carries Mars, and once each turn it swings Mars backwards.

On the left is the machine. On the right is the sky: Mars is orange, the machine's Mars is a green ring, and the grey disc is the
full Moon at the same scale. Below are fifteen years of misses in minutes of arc, sixty to a degree. The pale band is as tall as the Moon is wide:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_mars/ptolemy.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="12" fps="20" real-time=true timeout="300" embed=true name="explainer-mars-ptolemy" macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mars_still.yaml" run-box="mars_ptolemy" capture-box="mars_ptolemy" alt="A wheel turning on the rim of a bigger wheel, beside the stars, where a green ring follows an orange dot. A strip below shows the misses over fifteen years: 15 minutes of arc on average, 52 at worst."}
import afield.simulation.orbits.*

// Ptolemy's machine for Mars. The lengths are his, from the Almagest: the big wheel's radius is 60.
var small = 39.5
var off = 6.0
var second = true

// The angles p are where each wheel stood on 1 January 1580, how far it turns in a day, and which way the centre is
// off.
class Pose(p: DoubleArray, day: Double) {
    val centre = Truth.toward(p[4], off)
    // The big wheel turns evenly as seen from here, not from its own centre.
    val even = if (second) centre * 2.0 else centre
    val arm = Truth.meets(even, p[0] + p[1] * day, centre, 60.0)
    val mars = arm + Truth.toward(p[2] + p[3] * day, small)
}

var angles: DoubleArray = [252.6, 0.524, 295.7, 0.9855, 150.5]
var misses = listOf<Double>()

// After every change, set the wheels as well as they can be set.
fun build() {
    angles = Truth.fit(angles) { p, day -> Pose(p, day).mars }
    misses = Truth.misses { Pose(angles, it).mars }
}

controlGroup {
    slider("off centre", 0.0, 12.0, step = 0.1, initialValue = off) {
        off = it
        build()
    }
    slider("small wheel", 25.0, 50.0, step = 0.1, initialValue = small) {
        small = it
        build()
    }
    checkbox("even about a second point", second) {
        second = it
        build()
    }
}
displayOpen("controls")
build()

val size = 1.72
fun page(v: Vec2) = vec(213.0 + size * v.x, 200.0 - size * v.y)

loop {
    val day = Clock.day
    val now = Pose(angles, day)
    val seen = 150 { Pose(angles, day - 600 + 4 * it).mars }.map { page(it) }
    val space = Pen.together(
        [
            Pen.panel(Desk.space),
            Pen.ring(page(now.centre), 60 * size, Pen.faded(Pen.white, 0.35)),
            Pen.ring(page(now.arm), small * size, Pen.faded(Pen.white, 0.35)),
        ],
        Pen.trail(seen, Pen.model, 2.0),
        [
            Pen.path([page(now.even), page(now.arm), page(now.mars)], Pen.faded(Pen.white, 0.55), 1.5),
            Pen.path([page(vec(0, 0)), page(now.mars)], Pen.faded(Pen.model, 0.8), 1.2),
            Pen.dot(page(now.centre), 2.5, Pen.white),
            Pen.ring(page(now.even), 4.0, Pen.white, 1.2),
            Pen.dot(page(now.arm), 3.0, Pen.white),
        ],
        Pen.lamp(page(vec(0, 0)), 6.0, Pen.earth),
        Pen.lamp(page(now.mars), 5.0, Pen.model),
        [
            Pen.words("Earth", page(vec(0, 0)).x - 10.0, page(vec(0, 0)).y + 22.0, 15.0, Pen.earth, "end"),
            Pen.words("Ptolemy's wheels", 14.0, 386.0, 16.0, Pen.faded(Pen.white, 0.7)),
        ],
    )
    lines(
        space + Desk.sky(day) { Pose(angles, it).mars } + Desk.strip(misses, day),
        channel = "machine",
        w = Desk.W,
        h = Desk.H,
        framing = LinesFraming.fixed(0.0, 0.0, Desk.W, Desk.H),
        sizePanel = true,
        onDrag = Desk::drag,
    )
    delay(16)
}
```

Drag along the strip to choose a night, and take **off centre** down to 0. Now all the loops are the same size and the machine misses by
six degrees on average. Put it back to 6 with **even about a second point** unticked, and about half of that goes. The second point does the rest: the big wheel turns evenly as
seen from a place as far beyond its centre as the Earth is short of it. Mars then runs fast on the Earth's side and slow on the
other.

After every change the box sets the wheels again as well as they can be set, so what you read is the
best this shape of machine can do. The lengths 60, 39½ and 6 are the ones in the *Almagest*. Try to beat them: over these years, fourteen centuries
after he wrote them down, there is very little to gain.

## Swap the wheels

<figure class="field-margin-figure" markdown>
![The slide “Swap the wheels”: its prose on the left, and on the right the Sun with the Earth on a small circle and Mars on a big one.](assets/explainer_mars/slides/swap.png)
</figure>

A big arm and then a small one takes you from the Earth to Mars. So does the small one first and the big one after:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_mars/swap.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="24" fps="20" real-time=true timeout="300" embed=true name="explainer-mars-swap" macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mars_still.yaml" run-box="mars_swap" capture-box="mars_swap" alt="Two arms from the Earth to Mars change places while Mars moves on undisturbed. Then the Sun appears at the joint and is held still, and both planets go round it in circles."}
import afield.simulation.orbits.*

// The same two arms, end to end, in either order. `step` goes from 0, Ptolemy's order, to 1, the other order, to 2,
// with the Sun held still.
var step = 0.0
// It moves its own slider until you take hold of it, or untick play.
var playing = true
var moving = false
var ready = false

controlGroup {
    slider("swap", 0.0, 2.0, initialValue = 0.0) {
        step = it
        if (ready && !moving) setControl("play", false)
    }
    checkbox("play", playing) { playing = it }
}
displayOpen("controls")
// Setting up a slider calls it once. Only what you do from here on counts.
ready = true

// Ptolemy's lengths, and the angles that suit them best (see the machine's own box).
fun long(day: Double) =
    Truth.toward(150.5, 6.0).let { centre ->
        Truth.meets(centre * 2.0, 252.6 + 0.52407 * day, centre, 60.0)
    }
fun short(day: Double) = Truth.toward(295.7 + 0.98552 * day, 39.5)

val W = 860.0
val H = 560.0
val size = 2.35
val shrink = 60 / 39.5
// From 0 to 1 between two times, starting and stopping gently.
fun eased(t: Double, from: Double, to: Double) =
    ((t - from) / (to - from)).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

val began = AnimationClock.nowSeconds()

loop {
    val t = AnimationClock.nowSeconds() - began
    // Until you take the slider it goes there and back by itself, waiting at each stop.
    if (playing) {
        moving = true
        val s = t.mod(24.0)
        setControl("swap", eased(s, 5.0, 7.0) + eased(s, 11.0, 13.5) - 2 * eased(s, 21.5, 24.0))
        moving = false
    }
    val swapped = step.coerceIn(0.0, 1.0)
    val held = (step - 1).coerceIn(0.0, 1.0)
    val day = t * 45

    // Holding the Sun still slides the whole page along with it.
    fun page(v: Vec2, on: Double) = (v - short(on) * held).let { vec(430 + size * it.x, 290 - size * it.y) }
    val earth = vec(0.0, 0.0)
    val a = long(day)
    val b = short(day)
    val seen = 170 { day - 680 + 4 * it }

    val first = [
        Pen.ring(page(Truth.toward(150.5, 6.0), day), 60 * size, Pen.faded(Pen.white, 0.3 * (1 - swapped))),
        Pen.ring(page(a, day), 39.5 * size, Pen.faded(Pen.white, 0.3 * (1 - swapped))),
        Pen.path([page(earth, day), page(a, day)], Pen.faded(Pen.white, 0.9 * (1 - swapped)), 3.0),
        Pen.path([page(a, day), page(a + b, day)], Pen.faded(Pen.sun, 0.9 * (1 - swapped)), 3.0),
        Pen.dot(page(a, day), 4.0, Pen.faded(Pen.white, 1 - swapped)),
    ]
    val other = [
        Pen.ring(
            page(if (held < 0.5) earth else b, day),
            39.5 * size,
            Pen.faded(Pen.white, 0.3 * swapped * abs(1 - 2 * held)),
        ),
        Pen.ring(page(b + Truth.toward(150.5, 6.0), day), 60 * size, Pen.faded(Pen.white, 0.3 * swapped)),
        Pen.path([page(earth, day), page(b, day)], Pen.faded(Pen.sun, 0.9 * swapped), 3.0),
        Pen.path([page(b, day), page(a + b, day)], Pen.faded(Pen.white, 0.9 * swapped), 3.0),
    ]
    val said = when {
        step < 0.5 -> "Big wheel first, then the small one."
        step < 1.5 ->
            "Small wheel first, then the big one. Mars has not moved. Something else now goes round the Earth."
        else -> "Hold that still, and the small wheel is the Earth's own path. It is the Sun."
    }
    lines(
        Pen.together(
            [Pen.panel(Rect(0.0, 0.0, W, H))],
            first,
            other,
            Pen.trail(seen.map { page(long(it) + short(it), it) }, Pen.mars, 2.5, 24),
            if (held > 0) Pen.trail(seen.takeLast(90).map { page(earth, it) }, Pen.faded(Pen.earth, held), 2.0) else [],
            Pen.lamp(page(b, day), 9.0, Pen.faded(Pen.sun, swapped)),
            Pen.lamp(page(earth, day), 7.0, Pen.earth),
            Pen.lamp(page(a + b, day), 6.0, Pen.mars),
            [
                Pen.words("Earth", page(earth, day).x + 14.0, page(earth, day).y + 24.0, 17.0, Pen.earth),
                Pen.words("Mars", page(a + b, day).x + 14.0, page(a + b, day).y + 6.0, 17.0, Pen.mars),
                Pen.words(
                    "the Sun",
                    page(b, day).x + 18.0,
                    page(b, day).y + 6.0,
                    17.0,
                    Pen.faded(Pen.sun, (2 * step - 2).coerceIn(0.0, 1.0)),
                ),
                Pen.words(said, 16.0, 30.0, 18.0),
                Pen.words("60 ÷ 39½ = ${shrink.f2}", W - 16, H - 16, 18.0, Pen.faded(Pen.white, swapped), "end"),
            ],
        ),
        channel = "wheels",
        w = W,
        h = H,
        framing = LinesFraming.fixed(0.0, 0.0, W, H),
        sizePanel = true,
    )
    delay(16)
}
```

The slider moves by itself until you take hold of it, or untick **play**. Mars does not notice the swap. But in the new order something goes round the Earth at the end of the small arm, once a year. Hold that
still instead of the Earth, and the small wheel becomes the path of the Earth round it. It is the Sun.

The two arms were 60 and 39½. If the small one is the Earth's distance from the Sun, then Mars is 60 ÷ 39½ = 1.52 times as far.
Ptolemy's book had the distance to Mars in it all along, for anyone who measured it in Suns.

## Hold the Earth still, or the Sun

<figure class="field-margin-figure" markdown>
![The slide “Fifteen years”: its prose on the left, and on the right two plain circles round the Sun.](assets/explainer_mars/slides/fifteen.png)
</figure>

This is no machine but the real Mars, over fifteen years. First the Earth is nailed to the page. Then the Sun is:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_mars/fifteen.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="24" fps="20" real-time=true timeout="300" embed=true name="explainer-mars-fifteen" macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mars_still.yaml" run-box="mars_fifteen" capture-box="mars_fifteen" alt="The path of Mars round a still Earth draws itself with seven loops. Then the Earth is let go, and the loops unwind into two circles round the Sun. The sky beside them does not change."}
import afield.simulation.orbits.*

// Fifteen years of the real Mars, 1580 to 1595. `held` is 0 with the Earth nailed to the page, 1 with the Sun.
var held = 0.0
// It moves its own slider until you take hold of it, or untick play.
var playing = true
var moving = false
var ready = false

controlGroup {
    slider("hold the Sun", 0.0, 1.0, initialValue = 0.0) {
        held = it
        if (ready && !moving) setControl("play", false)
    }
    checkbox("play", playing) { playing = it }
}
displayOpen("controls")
// Setting up a slider calls it once. Only what you do from here on counts.
ready = true

val W = 860.0
val H = 560.0
val nights = 1370 { it * 4.0 }
fun flat(v: Xyz) = vec(v.x, v.y)
val mars = nights.map { flat(Planet.MARS.position(Clock.first + it)) }
val earth = nights.map { flat(Planet.EARTH.position(Clock.first + it)) }
val loops = Planet.MARS.retrogrades(Clock.first, Clock.first + Clock.DAYS)
val back = nights.map { n -> loops.any { Clock.first + n in it.start..it.end } }

val began = AnimationClock.nowSeconds()
loop {
    val t = AnimationClock.nowSeconds() - began
    // Draw for fourteen seconds, then let go of the Earth and take hold of the Sun, and back.
    val turn = t.mod(24.0)
    if (playing) {
        moving = true
        setControl(
            "hold the Sun",
            (0.5 - 0.5 * cos(PI * ((turn - 15) / 3).coerceIn(0.0, 1.0))) * (1 - ((turn - 23) / 1).coerceIn(0.0, 1.0)),
        )
        moving = false
    }
    val far = min(nights.size, 2 + ((if (playing) turn else t) / 14 * nights.size).toInt())
    val now = far - 1

    // The page is drawn around the Earth, around the Sun, or around a point between them.
    val scale = 98 + 44 * held
    fun page(v: Vec2, i: Int) = (v - earth[i] * (1 - held)).let { vec(300 + scale * it.x, 280 - scale * it.y) }

    val drawn = MutableList(0) { fline {} }
    drawn += Pen.panel(Rect(0.0, 0.0, 600.0, H))
    if (held > 0.02)
        drawn += Pen.path((0 until min(far, 93)).map { page(earth[it], it) }, Pen.faded(Pen.earth, held), 1.8)
    if (held < 0.98)
        drawn += Pen.path((0 until min(far, 93)).map { page(vec(0, 0), it) }, Pen.faded(Pen.sun, 0.6 * (1 - held)), 1.8)
    // Mars, in runs: brighter where it goes backwards in the sky.
    var from = 0
    for (i in 1 until far) if (i == now || back[i] != back[from]) {
        drawn +=
            Pen.path(
                (from..i).map { page(mars[it], it) },
                if (back[from]) Pen.mars else Pen.faded(Pen.mars, 0.5),
                if (back[from]) 3.2 else 1.5,
            )
        from = i
    }
    drawn += Pen.path([page(earth[now], now), page(mars[now], now)], Pen.faded(Pen.white, 0.7), 1.2)
    drawn +=
        Pen.lamp(page(vec(0, 0), now), 8.0, Pen.sun) +
            Pen.lamp(page(earth[now], now), 5.5, Pen.earth) +
            Pen.lamp(page(mars[now], now), 5.0, Pen.mars)
    drawn += Pen.words(Clock.name(nights[now]), 14.0, 28.0, 17.0)
    drawn +=
        Pen.words(if (held < 0.5) "from the Earth" else "from the Sun", 14.0, H - 16, 17.0, Pen.faded(Pen.white, 0.7))

    // What the sky shows: the direction of the line from the Earth to Mars, whichever of them you hold still.
    val sky =
        SkyWindow(Rect(610.0, 0.0, 250.0, H), Planet.MARS.fromEarth(Clock.first + nights[now]).longitudeDeg, 0.0, 26.0)
    drawn += Pen.panel(sky.r)
    drawn += sky.stars(Clock.first + nights[now], names = false)
    val seen = (max(0, now - 40)..now).map { sky.at(Planet.MARS.fromEarth(Clock.first + nights[it])) }
    for (run in sky.runs(seen)) drawn += Pen.trail(run, Pen.mars, 3.0)
    drawn += Pen.lamp(sky.at(Planet.MARS.fromEarth(Clock.first + nights[now])), 6.0, Pen.mars)
    drawn += Pen.words("the sky", W - 14, H - 16, 17.0, Pen.faded(Pen.white, 0.7), "end")
    val turns = loops.count { it.start < Clock.first + nights[now] }
    drawn += Pen.words(if (turns == 1) "1 loop" else "$turns loops", W - 14, 28.0, 17.0, Pen.mars, "end")

    lines(drawn, channel = "years", w = W, h = H, framing = LinesFraming.fixed(0.0, 0.0, W, H), sizePanel = true)
    delay(16)
}
```

With the Earth still there are seven loops, bright where Mars runs backwards in the sky. Let go of the Earth and they unwind into two
rounds that never turn back. The narrow window on the right shows the sky the whole time, and it does not
change, because it only knows the direction from the Earth to Mars. The loops are the Earth's own motion, seen from on board.

## Copernicus

<figure class="field-margin-figure" markdown>
![The slide “Is it better?”: its prose on the left, and on the right circles round the Sun beside the same sky.](assets/explainer_mars/slides/copernicus.png)
</figure>

That is what Nicolaus Copernicus proposed in 1543. His own machine has the Earth on a circle round the middle, and Mars on a larger circle that is off
centre, with a very small wheel on it:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_mars/copernicus.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="12" fps="20" real-time=true timeout="300" embed=true name="explainer-mars-copernicus" macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mars_still.yaml" run-box="mars_copernicus" capture-box="mars_copernicus" alt="The Earth on a circle and Mars on a larger one with a very small wheel, beside the same stars. The strip below reads 17 minutes of arc on average, 94 at worst."}
import afield.simulation.orbits.*

// Copernicus's Mars. The lengths are his: 10,000 for its big circle, 1,460 off centre, a wheel of 500, and 6,580 for
// the Earth's path.
var off = 1460.0
var wheel = 500.0
var earthSize = 6580.0

class Pose(p: DoubleArray, day: Double) {
    val along = p[0] + p[1] * day
    val centre = Truth.toward(p[4], off)
    val arm = centre + Truth.toward(along, 10000.0)
    // The wheel turns twice for each turn of the big circle. It does the work of Ptolemy's second point.
    val mars = arm - Truth.toward(p[4] + 2 * (along - p[4]), wheel)
    val earth = Truth.toward(p[2] + p[3] * day, earthSize)
}

var angles: DoubleArray = [252.7, 0.524, 115.4, 0.9856, 149.8]
var misses = listOf<Double>()
fun build() {
    angles = Truth.fit(angles) { p, day -> Pose(p, day).let { it.mars - it.earth } }
    misses = Truth.misses { day -> Pose(angles, day).let { it.mars - it.earth } }
}

controlGroup {
    slider("off centre", 0.0, 2500.0, step = 10.0, initialValue = off) {
        off = it
        build()
    }
    slider("little wheel", 0.0, 1000.0, step = 10.0, initialValue = wheel) {
        wheel = it
        build()
    }
    slider("Earth's circle", 5000.0, 8000.0, step = 10.0, initialValue = earthSize) {
        earthSize = it
        build()
    }
}
displayOpen("controls")
build()

val size = 0.0162
fun page(v: Vec2) = vec(213.0 + size * v.x, 200.0 - size * v.y)

loop {
    val day = Clock.day
    val now = Pose(angles, day)
    val before = 100 { Pose(angles, day - 396 + 4 * it) }
    val space = Pen.together(
        [
            Pen.panel(Desk.space),
            Pen.ring(page(now.centre), 10000 * size, Pen.faded(Pen.white, 0.25)),
            Pen.ring(page(vec(0, 0)), earthSize * size, Pen.faded(Pen.white, 0.25)),
            Pen.ring(page(now.arm), max(1.0, wheel * size), Pen.white, 1.2),
            Pen.path([page(now.centre), page(now.arm), page(now.mars)], Pen.faded(Pen.white, 0.5), 1.3),
            Pen.path([page(now.earth), page(now.mars)], Pen.faded(Pen.model, 0.8), 1.2),
        ],
        Pen.trail(before.map { page(it.mars) }, Pen.model, 2.0),
        Pen.trail(before.takeLast(50).map { page(it.earth) }, Pen.earth, 2.0),
        Pen.lamp(page(vec(0, 0)), 8.0, Pen.sun),
        Pen.lamp(page(now.earth), 5.5, Pen.earth),
        Pen.lamp(page(now.mars), 5.0, Pen.model),
        [
            Pen.dot(page(now.centre), 2.5, Pen.white),
            Pen.words("Copernicus's circles", 14.0, 386.0, 16.0, Pen.faded(Pen.white, 0.7)),
        ],
    )
    lines(
        space + Desk.sky(day) { d -> Pose(angles, d).let { it.mars - it.earth } } + Desk.strip(misses, day),
        channel = "machine",
        w = Desk.W,
        h = Desk.H,
        framing = LinesFraming.fixed(0.0, 0.0, Desk.W, Desk.H),
        sizePanel = true,
        onDrag = Desk::drag,
    )
    delay(16)
}
```

It misses by about as much as Ptolemy's. It has to: this is nearly the same machine with the wheels swapped,
and the very small wheel does the work of Ptolemy's second point. Take **little wheel** to 0 to see what it was for.

It is in fact a little worse, 16.9′ against 14.5′, and most of that is one number. In Copernicus's units Ptolemy's lengths come to 1,500 off centre and 500 for the little
wheel, and he starts from those. Then he watched Mars himself on three more nights, and changed the 1,500 to 1,460. Slide **off centre** back to 1,500 and the
miss falls to 15.4′.

What Copernicus gained was a reason. Ptolemy needed a wheel that turned once a year in every planet's machine, and could not say why. Copernicus
needed only one yearly motion, ours.

### By their own numbers

In the boxes above the wheels are set for them, by fitting. Here nothing is fitted. These are the numbers in the two books, tried on twelve years that
each man knew:

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_mars/own.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" timeout="300" padding="12" embed=true name="explainer-mars-own" macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mars_still.yaml" run-box="mars_own" capture-box="mars_own" alt="Two curves of misses, each with a band as tall as the Moon is wide. Ptolemy’s curve lies below the band all the way and averages 65 minutes of arc. Copernicus’s swings across it and averages 48."}
import afield.simulation.orbits.*

// The machines as their makers left them: every number below is out of the books, and nothing is fitted.
// Numbers in base sixty, as both of them wrote.
fun sixty(vararg n: Int) = n.foldRight(0.0) { a, rest -> a + rest / 60 }

// Almagest IX to XI. Days are counted from the first year of Nabonassar, noon in Alexandria.
fun ptolemy(julian: Double): Double {
    val days = julian - (Frames.oldStyle(-746, 2, 26) + 0.5 - 2.0 / 24)
    val along = sixty(3, 32) + days * sixty(0, 31, 26, 36, 53, 51, 33)
    val round = sixty(327, 13) + days * sixty(0, 27, 41, 40, 19, 20, 58)
    val centre = Truth.toward(sixty(106, 40) + days / 36500, 6.0)
    return Truth.angle(Truth.meets(centre * 2.0, along, centre, 60.0) + Truth.toward(along + round, 39.5))
}

// De revolutionibus V, 15 to 19, from the opposition he saw on 22 February 1523. He counted from a star, the first of
// Aries.
fun copernicus(julian: Double): Double {
    val years = (julian - (Frames.oldStyle(1523, 2, 22) + 3.67 / 24)) / 365
    val behind = sixty(177, 4) + years * sixty(168, 28, 30, 36)
    val along = sixty(136, 16) + sixty(177, 4) + years * sixty(359, 44, 49, 7, 4) - behind
    val far = sixty(119, 40)
    val mars = Truth.toward(far, 1460.0) + Truth.toward(along, 10000.0) - Truth.toward(2 * along - far, 500.0)
    return Truth.angle(mars + Truth.toward(along + behind, 6580.0))
}
val firstOfAries = Star.bright.single { it.hip == 8832 }

// The real Mars, counted from where each of them counted: the equinox of the day, and the first star of Aries.
fun fromEquinox(julian: Double) = Ecliptic.ofDate(Planet.MARS.fromEarth(julian), julian).longitudeDeg
fun fromAries(julian: Double) = Planet.MARS.fromEarth(julian).longitudeDeg - firstOfAries.direction(julian).longitudeDeg

class Maker(val name: String, val c: Vec4, val year: Int, says: (Double) -> Double, really: (Double) -> Double) {
    // Twelve years, a night in five. Their clock is the turning Earth; the planets keep another, 2.6 hours on in
    // Ptolemy's day.
    val misses = 876 {
        Frames.oldStyle(year, 1, 1) + 5.0 * it
    }.map { 60 * Truth.apart(says(it), really(it + Frames.deltaT(it) / 86400)) }
    val shift = misses.average()
}

val both = [
    Maker("Ptolemy", vec(0.98, 0.78, 0.35, 1.0), 128, ::ptolemy, ::fromEquinox),
    Maker("Copernicus", vec(0.36, 0.68, 1.0, 1.0), 1518, ::copernicus, ::fromAries),
]

var taken = 0.0
controlGroup {
    slider("recentre", 0.0, 1.0, initialValue = 0.0) {
        taken = it
        draw()
    }
}
displayOpen("controls")

fun draw() {
    val W = 860.0
    val H = 470.0
    val scale = 0.55
    val drawn =
        both
            .mapIndexed { k, who ->
                val r = Rect(0.0, k * 238.0, W, 228.0)
                val zero = r.y + 110
                val misses = who.misses.map { it - taken * who.shift }
                val curve = misses.mapIndexed { i, m -> vec(14 + (W - 28) * i / misses.size, zero - m * scale) }
                [
                    Pen.panel(r),
                    Pen.panel(Rect(0.0, zero - 15.5 * scale, W, 31 * scale), vec(0.9, 0.9, 0.86, 0.17)),
                    Pen.path(curve, who.c, 2.2),
                    Pen.words("${who.name}, by his own numbers", 14.0, r.y + 24, 18.0, who.c),
                    Pen.words(
                        "misses by ${misses.map { abs(it) }.average().f0}′ on average",
                        W - 14,
                        r.y + 24,
                        18.0,
                        Pen.white,
                        "end",
                    ),
                    Pen.words("${who.year}", 14.0, r.y + r.h - 6, 14.0, Pen.faded(Pen.white, 0.6)),
                    Pen.words("${who.year + 12}", W - 14, r.y + r.h - 6, 14.0, Pen.faded(Pen.white, 0.6), "end"),
                    Pen.words("the Moon's width", W - 14, zero + 5, 14.0, Pen.faded(Pen.white, 0.6), "end"),
                ]
            }
            .flatten()
    lines(drawn, channel = "own", w = W, h = H, framing = LinesFraming.fixed(0.0, 0.0, W, H), sizePanel = true)
}
draw()
```

Ptolemy is out by 65′ on average and Copernicus by 48′, both more than the width of the Moon. But look at where Ptolemy's curve lies. All of it is on
one side: he had the zero of his sky about a degree out, and that error is in every position he gives. Slide **recentre** to 1. Now
it is 18′ against 34′, and the older machine points closer.

## Where are we?

<figure class="field-margin-figure" markdown>
![The slide “Where are we?”: its prose on the left, and on the right triangles between Mars, the Sun and the Earth on four nights.](assets/explainer_mars/slides/triangles.png)
</figure>

To do better, someone had to stop guessing at circles and survey the paths. Johannes Kepler began with the
Earth's, which is hard to see from on board.

Mars comes back to the same place every 687 days. In that time the Earth goes round nearly twice, and stops short. So take nights 687 days apart: Mars has
not moved, and the Earth has. On each night you know three directions: from the Earth to Mars, from the Earth to the Sun, and from the Sun to Mars. That is a whole triangle:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_mars/triangles.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="19" fps="20" real-time=true timeout="300" embed=true name="explainer-mars-triangles" macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mars_still.yaml" run-box="mars_triangles" capture-box="mars_triangles" alt="Mars goes once round the Sun while the Earth goes nearly twice, and the date runs on 687 days. Each time Mars is back, lines from Mars and from the Sun meet at the Earth. After four nights, from 1590 to 1595, a circle goes through the four places, with its centre 2.3 percent of its radius from the Sun."}
import afield.simulation.orbits.*

/*
Four nights on which Mars was back at the same place in its orbit, from Kepler's Astronomia nova, chapter 26. Each has
three directions, in degrees. Mars from the Earth is Tycho's reading, which Kepler moved to the moment of the return.
The Sun from the Earth is Tycho's calculation, and Mars from the Sun is Kepler's, from his earlier theory of Mars.
*/
class Night(val julian: Double, val mars: Double, val sun: Double, val fromSun: Double)

fun degrees(sign: Int, degree: Number, minutes: Number) = 30 * sign + degree.toDouble() + minutes.toDouble() / 60
fun evening(year: Int, month: Int, day: Int, hour: Number) =
    Frames.oldStyle(year, month, day) + (12 + hour.toDouble()) / 24

val tycho = [
    Night(evening(1590, 3, 4, 7.17), degrees(0, 24, 20), degrees(11, 24, 0.4), degrees(1, 14, 15.1)),
    Night(evening(1592, 1, 20, 6.75), degrees(0, 9, 24), degrees(10, 10, 17.1), degrees(1, 14, 16.7)),
    Night(evening(1593, 12, 7, 6.25), degrees(0, 3, 4.5), degrees(8, 25, 53.4), degrees(1, 14, 18.3)),
    Night(evening(1595, 10, 25, 5.75), degrees(1, 19, 42), degrees(7, 11, 41.6), degrees(1, 14, 19.9)),
]

// The same thing with calculated directions, for seventeen returns of Mars.
val epoch = tycho[0].julian
fun ofDay(v: Xyz) = Ecliptic.ofDate(v, epoch)
val calculated = 17 { k ->
    val t = epoch + k * 686.98
    Night(
        t,
        ofDay(Planet.MARS.fromEarth(t)).longitudeDeg,
        ofDay(Ecliptic.sunFromEarth(t)).longitudeDeg,
        ofDay(Planet.MARS.position(epoch)).longitudeDeg,
    )
}

// A triangle with all its angles known. Call the side from the Sun to Mars 1, and the law of sines gives the Earth's.
fun Night.earth(): Vec2 {
    val atMars = Math.toRadians(fromSun - mars)
    val atEarth = Math.toRadians(mars - sun)
    return Truth.toward(sun + 180, abs(sin(atMars) / sin(atEarth)))
}

// The circle that passes as near as it can to all the points: its centre and its radius.
fun circle(points: List<Vec2>): Pair<Vec2, Double> {
    val best =
        leastSquares([0.0, 0.0, 0.67]) { p -> points.map { (it - vec(p[0], p[1])).length().d - p[2] }.toDoubleArray() }
            .x
    return vec(best[0], best[1]) to best[2]
}

var nights = tycho
// The equinox slides 1.6 minutes of arc between returns, and Kepler's directions slide with it. This takes that back
// out.
fun Night.settled() =
    if (nights === tycho) (fromSun - tycho[0].fromSun).let { Night(julian, mars - it, sun - it, fromSun - it) }
    else this
var began = AnimationClock.nowSeconds()

controlGroup {
    checkbox("seventeen returns, calculated", false) {
        nights = if (it) calculated else tycho
        began = AnimationClock.nowSeconds()
    }
}
displayOpen("controls")

val W = 860.0
val H = 560.0
val size = 225.0
fun page(v: Vec2) = vec(300 + size * v.x, 272 - size * v.y)
val origin = vec(0.0, 0.0)

// Where a planet really is, on the same page: Mars's distance on the first night is 1.
val unit = 1 / Planet.MARS.position(epoch).length
fun really(planet: Planet, julian: Double) = (ofDay(planet.position(julian)) * unit).let { vec(it.x, it.y) }
val earthPath = 121 { really(Planet.EARTH, epoch + 3.05 * it) }
val marsPath = 121 { really(Planet.MARS, epoch + 5.73 * it) }

loop {
    val t = AnimationClock.nowSeconds() - began
    val list = nights.map { it.settled() }
    // For each night the planets go round until Mars is back, and then the lines are drawn. With many nights, only the
    // lines.
    val many = list.size > 4
    val each = if (many) 0.6 else 3.6
    val trip = if (many) 0.0 else 0.65
    val turn = t / each + trip
    val shown = turn.toInt().coerceAtMost(list.size)
    val points = list.map { it.earth() }
    val mars = Truth.toward(list[0].fromSun)
    val drawn: MutableList<FLine> = [
        Pen.panel(Rect(0.0, 0.0, W, H)),
        Pen.path(marsPath.map { page(it) }, Pen.faded(Pen.mars, 0.3), 1.2),
        Pen.path([origin, mars].map { page(it) }, Pen.faded(Pen.white, 0.6), 1.5),
    ]

    for (k in 0 until min(shown + 1, list.size)) {
        val grown = ((turn - k - trip) / (1 - trip) * 1.3).coerceIn(0.0, 1.0)
        val e = points[k]
        val strength = if (k == shown) 1.0 else 0.35
        // Both lines of sight, drawn until they meet.
        if (grown > 0) {
            drawn += Pen.path([page(mars), page(mars + (e - mars) * grown)], Pen.faded(Pen.mars, strength), 1.6)
            drawn += Pen.path([page(origin), page(e * grown)], Pen.faded(Pen.sun, strength), 1.6)
        }
        if (grown >= 1) {
            drawn += Pen.lamp(page(e), 5.0, Pen.earth)
            if (!many) {
                val out = page(e + e * (26 / size / e.length()))
                val day = Frames.calendarDate(list[k].julian, oldStyle = true)
                drawn +=
                    Pen.words(
                        "$day",
                        out.x.d + (if (e.x < 0) -4 else 4),
                        out.y.d + 5,
                        16.0,
                        Pen.white,
                        if (e.x < -0.2) "end" else if (e.x > 0.2) "start" else "middle",
                    )
            }
        }
    }
    if (!many) {
        // The planets on their way, 687 days for each night, and on again after the last.
        val whole = turn.toInt()
        val now = epoch + 686.98 * max(0.0, whole - 1 + min(1.0, (turn - whole) / trip))
        drawn += Pen.trail(24 { page(really(Planet.MARS, now - 92 + 4 * it)) }, Pen.mars, 2.0)
        drawn += Pen.trail(24 { page(really(Planet.EARTH, now - 92 + 4 * it)) }, Pen.earth, 2.0)
        drawn += Pen.dot(page(really(Planet.EARTH, now)), 4.0, Pen.earth)
        drawn += Pen.dot(page(really(Planet.MARS, now)), 4.0, Pen.mars)
        drawn += Pen.words("${Frames.calendarDate(now, oldStyle = true)}", W - 16, 30.0, 17.0, Pen.white, "end")
    }
    if (shown == list.size) {
        val (centre, radius) = circle(points)
        val far = points.zip(list) { p, n -> (p - really(Planet.EARTH, n.julian)).length().d / radius }
        drawn += Pen.ring(page(centre), radius * size, Pen.earth, 2.0)
        drawn += Pen.path(earthPath.map { page(it) }, Pen.faded(Pen.white, 0.55), 1.0)
        drawn += Pen.dot(page(centre), 3.0, Pen.earth)
        val offBy = centre.length().d / radius
        drawn +=
            Pen.words(
                "centre of the blue circle: ${(100 * offBy).f1}% of its radius from the Sun",
                W - 16,
                H - 42,
                17.0,
                Pen.earth,
                "end",
            )
        drawn +=
            Pen.words(
                "really 1.7%; the points are within ${(100 * far.max()).f1}% of the Earth's true places",
                W - 16,
                H - 18,
                17.0,
                Pen.faded(Pen.white, 0.75),
                "end",
            )
    }
    drawn += Pen.lamp(page(origin), 8.0, Pen.sun) + Pen.lamp(page(mars), 6.0, Pen.mars)
    drawn += Pen.words("Mars, every 687 days", page(mars).x + 16.0, page(mars).y + 6.0, 17.0, Pen.mars)
    lines(drawn, channel = "triangles", w = W, h = H, framing = LinesFraming.fixed(0.0, 0.0, W, H), sizePanel = true)
    delay(16)
}
```

Only one of the three was observed: the direction from the Earth to Mars. Tycho Brahe measured it by eye, before there were telescopes. The
direction of the Sun is calculated, from Tycho's theory of the Sun. The direction from the Sun to Mars is calculated too, from a theory of Mars that Kepler had
already fitted to other nights of Tycho's, when Mars stood opposite the Sun. Kepler sets out all three in chapter 26 of the *Astronomia nova* (1609).

The first reading, on 4 March 1590, sets the moment, and nobody was watching at exactly the right time after that. The others are from
23 January 1592, 7 December 1593 and 25 October 1595. Kepler worked out when Mars would be back, and moved these three to those moments by the rate at which Mars was moving:
by three days for 1592, and by about two hours for the others. The dates in the picture are his, in the old calendar.

The four places of the Earth that come out are within 0.3% of the true ones, and the circle through them does not have the Sun at its
centre. It is off by 2.3% of the radius. The true figure is 1.7%. Tycho had made it 3.6% from his observations of the Sun, as Kepler says in the same
chapter. Kepler saw what the smaller number meant: the
Earth speeds up and slows down like every other planet. Tick **seventeen returns** to do it with more nights and
calculated directions. The offset comes out at 1.6%.

## Eight minutes

<figure class="field-margin-figure" markdown>
![The slide “Eight minutes”: its prose on the left, and on the right a circle with a flattened curve inside it.](assets/explainer_mars/slides/orbit.png)
</figure>

Now that the Earth's place is known, the same trick gives the path of Mars. Two nights 687 days apart are two lines of sight, and Mars
is where they cross. Each small orange dot is one pair. These sight lines are calculated for the years of Tycho's readings, not read from his books:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_mars/orbit.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="14" fps="20" real-time=true timeout="300" embed=true name="explainer-mars-orbit" macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mars_still.yaml" run-box="mars_orbit" capture-box="mars_orbit" alt="Mars runs round a green oval inside a pale circle, past small orange dots. The gap between oval and circle shrinks until they cannot be told apart, while the label goes from 25 times to 1. Below, the circle is wrong by up to 9 minutes of arc and the ellipse by 2."}
import afield.simulation.orbits.*

// The other way round: the Earth's path is known now, so two nights 687 days apart fix a place on Mars's.
fun flat(v: Xyz) = vec(v.x, v.y)
const val YEAR = 686.98

// Where two lines cross. They leave a and b in the directions u and v.
fun cross(a: Vec2, u: Vec2, b: Vec2, v: Vec2): Vec2 {
    val turn = u.x.d * v.y - u.y.d * v.x
    return a + u * (((b.x - a.x).d * v.y - (b.y - a.y).d * v.x) / turn)
}

val places =
    Truth.nights
        .map { it + Clock.first }
        .filter { it < Clock.first + Clock.DAYS - YEAR }
        .chunked(3)
        .map { it[0] }
        .mapNotNull { t ->
            val sights = [t, t + YEAR].map {
                flat(Planet.EARTH.position(it)) to Truth.toward(Planet.MARS.fromEarth(it).longitudeDeg)
            }
            val (one, two) = sights
            // Lines that are nearly parallel cross too vaguely to use.
            if (abs(one.second.x * two.second.y - one.second.y * two.second.x) < 0.35) null
            else cross(one.first, one.second, two.first, two.second)
        }

// Kepler's circle has its centre between the Sun and the point Mars turns evenly about. The ellipse is that circle,
// squeezed.
val aphelion = 154.23
val e = 0.0930
val a = 1.5237
val centre = Truth.toward(aphelion, a * e)
fun inward(p: Vec2) = a - (p - centre).length().d
fun ellipse(turn: Double) =
    Truth.toward(aphelion, a * cos(turn)) + Truth.toward(aphelion + 90, a * sqrt(1 - e * e) * sin(turn)) + centre

// Mars's direction from the Sun for each path, set going as well as it can be, against the real direction.
val truly = Truth.nights.map { Planet.MARS.position(Clock.first + it).longitudeDeg }
fun onCircle(p: DoubleArray, day: Double) =
    Truth.toward(p[2], p[3]).let { Truth.meets(it * 2.0, p[0] + p[1] * day, it, 1.0) }
fun onEllipse(p: DoubleArray, day: Double): Vec2 {
    // Equal areas in equal times, by way of Kepler's equation: m = x - e sin x.
    val m = Math.toRadians(p[0] + p[1] * day - p[2] - 180)
    var x = m
    repeat(6) { x -= (x - p[3] * sin(x) - m) / (1 - p[3] * cos(x)) }
    return Truth.toward(p[2] + 180, cos(x) - p[3]) + Truth.toward(p[2] + 270, sqrt(1 - p[3] * p[3]) * sin(x))
}
fun best(path: (DoubleArray, Double) -> Vec2): List<Double> {
    fun misses(p: DoubleArray) =
        Truth.nights.indices.map { 60 * Truth.apart(Truth.angle(path(p, Truth.nights[it])), truly[it]) }
    return misses(
        leastSquares([252.7, 0.524, 154.0, 0.093], LeastSquaresOptions(finiteDifferenceStep = 1e-6)) {
            misses(it).toDoubleArray()
        }.x,
    )
}
val circleMisses = best(::onCircle)
val ellipseMisses = best(::onEllipse)

var times = 25.0
// It moves its own slider until you take hold of it, or untick play.
var playing = true
var moving = false
var ready = false
controlGroup {
    slider("stretch", 1.0, 25.0, step = 1.0, initialValue = 25.0) {
        times = it
        if (ready && !moving) setControl("play", false)
    }
    checkbox("play", playing) { playing = it }
}
displayOpen("controls")
// Setting up a slider calls it once. Only what you do from here on counts.
ready = true

val W = 860.0
val H = 560.0
val size = 125.0
fun spot(v: Vec2) = vec(290 + size * v.x, 210 - size * v.y)
// How far a point lies inside the circle is drawn `times` larger than it is.
fun page(p: Vec2, by: Double) = spot(centre + (p - centre).normalize() * (a - by * inward(p)))
val chart = Rect(0.0, 416.0, W, H - 416.0)
fun curve(misses: List<Double>, c: Vec4, thick: Double) =
    Pen.path(misses.mapIndexed { i, m -> vec(14 + (W - 28) * i / misses.size, 494 - 5.6 * m) }, c, thick)

val began = AnimationClock.nowSeconds()
loop {
    val t = AnimationClock.nowSeconds() - began
    if (playing) {
        moving = true
        setControl("stretch", 13 - 12 * cos(2 * PI * t / 12).let { (1.5 * it).coerceIn(-1.0, 1.0) })
        moving = false
    }
    val path = 181 { ellipse(2 * PI * it / 180) }
    // Mars runs along it, fifteen years in a minute, and a mark keeps up with it in the strip below.
    val at = (t / 60).mod(1.0) * Truth.nights.size
    val mars = Planet.MARS.position(Clock.first + at * 5).let { flat(it) }
    val x = 14 + (W - 28) * at / Truth.nights.size
    lines(
        Pen.together(
            [
                Pen.panel(Rect(0.0, 0.0, W, 408.0)),
                Pen.panel(chart),
                Pen.ring(spot(centre), a * size, Pen.faded(Pen.white, 0.6), 1.5),
            ],
            [Pen.path(path.map { page(it, times) }, Pen.model, 2.0)],
            places.map { Pen.dot(page(it, times), 2.6, Pen.mars) },
            Pen.lamp(spot(vec(0, 0)), 8.0, Pen.sun),
            Pen.trail(
                30 { page(flat(Planet.MARS.position(Clock.first + at * 5 - 145 + 5 * it)), times) },
                Pen.mars,
                2.5,
            ),
            Pen.lamp(page(mars, times), 6.0, Pen.mars),
            [
                Pen.words("a circle", 560.0, 60.0, 18.0, Pen.white),
                Pen.words("an ellipse", 560.0, 90.0, 18.0, Pen.model),
                Pen.words("Mars, from pairs of nights", 560.0, 120.0, 18.0, Pen.mars),
                Pen.words("difference drawn ×${times.f0}", 560.0, 170.0, 18.0),
                Pen.words(
                    "at its widest, ${(100 * (1 - sqrt(1 - e * e))).f2}% of the radius",
                    560.0,
                    200.0,
                    18.0,
                    Pen.faded(Pen.white, 0.7),
                ),
                Pen.path([vec(x, 446), vec(x, H - 18)], Pen.faded(Pen.white, 0.5), 1.2),
                Pen.path([vec(14, 494), vec(W - 14, 494)], Pen.faded(Pen.white, 0.3), 1.0),
                curve(circleMisses, Pen.white, 1.6),
                curve(ellipseMisses, Pen.model, 2.0),
                Pen.words(
                    "direction from the Sun: the circle is out by up to ${circleMisses.maxOf { abs(it) }.f0}′",
                    14.0,
                    436.0,
                    16.0,
                ),
                Pen.words(
                    "the ellipse by up to ${ellipseMisses.maxOf { abs(it) }.f0}′",
                    W - 14,
                    436.0,
                    16.0,
                    Pen.model,
                    "end",
                ),
                Pen.words("1580", 14.0, H - 6, 14.0, Pen.faded(Pen.white, 0.6)),
                Pen.words("1595", W - 14, H - 6, 14.0, Pen.faded(Pen.white, 0.6), "end"),
            ],
        ),
        channel = "orbit",
        w = W,
        h = H,
        framing = LinesFraming.fixed(0.0, 0.0, W, H),
        sizePanel = true,
    )
    delay(16)
}
```

The dots lie inside the circle at the sides, by less than half a percent. The drawing stretches the difference 25 times and then lets it go. At its
true size nobody could see it.

The strip below is the direction of Mars from the Sun, with a mark that keeps up with the planet above. The best circle that turns evenly about a second point gets it wrong by up to 9′. Kepler, with Tycho's nights, found 8′. A quarter
of the Moon's width had never mattered to anyone. But Kepler had put the uncertainty in Tycho's readings of Mars at "at least two minutes" (chapter 18), and
eight was too many to blame on them. "These eight minutes alone", he wrote, would lead the way to reforming all of astronomy.

## An ellipse

<figure class="field-margin-figure" markdown>
![The slide “An ellipse”: its prose on the left, and on the right two ellipses round the Sun with pale slices, beside the sky.](assets/explainer_mars/slides/kepler.png)
</figure>

So here is Kepler's machine. The Earth and Mars each go round an ellipse with the Sun at one focus. The pale slices of Mars's path are swept in equal times, and they have equal areas:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_mars/kepler.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="12" fps="20" real-time=true timeout="300" embed=true name="explainer-mars-kepler" macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mars_still.yaml" run-box="mars_kepler" capture-box="mars_kepler" alt="Mars and the Earth on two ellipses round the Sun, with pale slices of equal area. In the sky the green ring stays on the orange dot. The strip reads 0.7 minutes of arc on average, 3 at worst."}
import afield.simulation.orbits.*

// Kepler's machine: two ellipses with the Sun at a focus of each, and equal areas swept in equal times.
var e = 0.093
var ellipse = true
val size = 1.5237 // Mars's path against the Earth's

// A place on a path. `mean` is an angle that grows evenly; `far` is the direction of the end farthest from the Sun.
fun place(radius: Double, e: Double, far: Double, mean: Double): Vec2 {
    if (!ellipse) return Truth.toward(far, e * radius).let { Truth.meets(it * 2.0, mean, it, radius) }
    // Kepler's equation: find the angle x for which x - e sin x is the share of the area swept so far.
    val swept = Math.toRadians(mean - far - 180)
    var x = swept
    repeat(8) { x -= (x - e * sin(x) - swept) / (1 - e * cos(x)) }
    return Truth.toward(far + 180, radius * (cos(x) - e)) + Truth.toward(far + 270, radius * sqrt(1 - e * e) * sin(x))
}

class Pose(p: DoubleArray, day: Double) {
    val mars = place(size, e, p[4], p[0] + p[1] * day)
    val earth = place(1.0, 0.0169, p[5], p[2] + p[3] * day)
}

var angles: DoubleArray = [252.7, 0.524, 115.4, 0.9856, 154.2, 281.6]
var misses = listOf<Double>()
fun build() {
    angles = Truth.fit(angles) { p, day -> Pose(p, day).let { it.mars - it.earth } }
    misses = Truth.misses { day -> Pose(angles, day).let { it.mars - it.earth } }
}

controlGroup {
    slider("off centre", 0.0, 0.2, step = 0.001, initialValue = e) {
        e = it
        build()
    }
    checkbox("ellipses, equal areas", ellipse) {
        ellipse = it
        build()
    }
}
displayOpen("controls")
build()

val scale = 106.0
fun page(v: Vec2) = vec(213.0 + scale * v.x, 200.0 - scale * v.y)
val origin = vec(0.0, 0.0)

loop {
    val day = Clock.day
    val now = Pose(angles, day)
    // Twelve slices of Mars's path, each swept in the same time. They all have the same area.
    val slices =
        (0 until 12 step 2).map { k ->
            val rim = 21 { place(size, e, angles[4], angles[4] + 30 * k + 1.5 * it) }
            Pen.path((rim + origin + rim.first()).map { page(it) }, vec(1.0, 1.0, 1.0, 0.07)).apply {
                filled = true
                stroked = false
            }
        }
    val before = 100 { Pose(angles, day - 396 + 4 * it) }
    val space = Pen.together(
        [Pen.panel(Desk.space)],
        slices,
        [
            Pen.path(121 { page(place(size, e, angles[4], 3.0 * it)) }, Pen.faded(Pen.white, 0.35), 1.4),
            Pen.path(121 { page(place(1.0, 0.0169, angles[5], 3.0 * it)) }, Pen.faded(Pen.white, 0.35), 1.4),
            Pen.path([page(now.earth), page(now.mars)], Pen.faded(Pen.model, 0.8), 1.2),
        ],
        Pen.trail(before.map { page(it.mars) }, Pen.model, 2.0),
        Pen.trail(before.takeLast(50).map { page(it.earth) }, Pen.earth, 2.0),
        Pen.lamp(page(origin), 8.0, Pen.sun),
        Pen.lamp(page(now.earth), 5.5, Pen.earth),
        Pen.lamp(page(now.mars), 5.0, Pen.model),
        [
            Pen.words(
                if (ellipse) "Kepler's ellipses" else "circles instead",
                14.0,
                386.0,
                16.0,
                Pen.faded(Pen.white, 0.7),
            ),
        ],
    )
    lines(
        space + Desk.sky(day) { d -> Pose(angles, d).let { it.mars - it.earth } } + Desk.strip(misses, day),
        channel = "machine",
        w = Desk.W,
        h = Desk.H,
        framing = LinesFraming.fixed(0.0, 0.0, Desk.W, Desk.H),
        sizePanel = true,
        onDrag = Desk::drag,
    )
    delay(16)
}
```

The ring sits on the dot all the way round. Untick **ellipses, equal areas** for a pair of circles with the same
off-centre numbers, and watch the ring drift off when Mars is close.

`place` is the whole of it. The one line that isn't geometry solves Kepler's equation, *m = x − e* sin *x*, which finds how
far round the ellipse the planet is when it has swept a given share of the area.

## How far off?

<figure class="field-margin-figure" markdown>
![The slide “How far off?”: its prose on the left, and on the right coloured circles round Mars, over the pale disc of the Moon.](assets/explainer_mars/slides/moons.png)
</figure>

Mars is in the middle. Each circle is as far from it as one machine points, on average, over the same fifteen years:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_mars/moons.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="26" fps="20" real-time=true timeout="300" embed=true name="explainer-mars-moons" macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mars_still.yaml" run-box="mars_moons" capture-box="mars_moons" alt="Coloured circles round Mars, one for each machine, as the view zooms in: two wheels at 376 minutes of arc, then Copernicus and Ptolemy at the edge of the Moon, and at last Kepler’s at 0.7, with the Moon filling the picture."}
import afield.simulation.orbits.*

/*
Every machine again, in a line or two each, all set as well as they can be to the same fifteen years. The numbers p
are the starting angles, how far they turn in a day, and which way each path is off centre.
*/
fun Truth.kepler(size: Double, e: Double, far: Double, mean: Double): Vec2 {
    val swept = Math.toRadians(mean - far - 180)
    var x = swept
    repeat(8) { x -= (x - e * sin(x) - swept) / (1 - e * cos(x)) }
    return toward(far + 180, size * (cos(x) - e)) + toward(far + 270, size * sqrt(1 - e * e) * sin(x))
}
fun Truth.circle(size: Double, off: Double, far: Double, mean: Double) =
    toward(far, off).let { meets(it * 2.0, mean, it, size) }

class Machine(val name: String, val c: Vec4, val place: (DoubleArray, Double) -> Vec2) {
    val misses =
        Truth.fit([252.6, 0.524, 295.4, 0.9856, 154.0, 281.6]) { p, day -> place(p, day) }
            .let { p -> Truth.misses { place(p, it) } }
    val average = misses.map { abs(it) }.average()
}

fun small(p: DoubleArray, day: Double) = Truth.toward(p[2] + p[3] * day, 39.5)
val machines = with(Truth) {
    [
        Machine("two wheels", vec(0.62, 0.55, 1.0, 1.0)) { p, day ->
            toward(p[0] + p[1] * day, 60.0) + small(p, day)
        },
        Machine("off centre", vec(0.86, 0.50, 0.95, 1.0)) { p, day ->
            toward(p[4], 12.0) + toward(p[0] + p[1] * day, 60.0) + small(p, day)
        },
        Machine("Copernicus", vec(0.36, 0.68, 1.0, 1.0)) { p, day ->
            val along = p[0] + p[1] * day
            toward(p[4], 1460.0) + toward(along, 10000.0) - toward(2 * along - p[4], 500.0) +
                small(p, day) * (6580 / 39.5)
        },
        Machine("Ptolemy", vec(0.98, 0.78, 0.35, 1.0)) { p, day ->
            circle(60.0, 6.0, p[4], p[0] + p[1] * day) + small(p, day)
        },
        Machine("the best circles", vec(1.0, 0.55, 0.45, 1.0)) { p, day ->
            circle(1.52, 0.141, p[4], p[0] + p[1] * day) - circle(1.0, 0.0174, p[5], p[2] + 180 + p[3] * day)
        },
        Machine("Kepler", vec(0.36, 0.95, 0.80, 1.0)) { p, day ->
            kepler(1.5237, 0.093, p[4], p[0] + p[1] * day) - kepler(1.0, 0.0169, p[5], p[2] + 180 + p[3] * day)
        },
    ]
}

var zoom = 0.0
// It moves its own slider until you take hold of it, or untick play.
var playing = true
var moving = false
var ready = false
controlGroup {
    slider("zoom", 0.0, 1.0, initialValue = 0.0) {
        zoom = it
        if (ready && !moving) setControl("play", false)
    }
    checkbox("play", playing) { playing = it }
}
displayOpen("controls")
// Setting up a slider calls it once. Only what you do from here on counts.
ready = true

val W = 860.0
val H = 560.0
val middle = vec(430.0, 280.0)
val moon = 31.0
val began = AnimationClock.nowSeconds()
loop {
    val t = (AnimationClock.nowSeconds() - began).mod(26.0)
    if (playing) {
        moving = true
        setControl(
            "zoom",
            ((t - 2) / 16).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) } * (1 - ((t - 24) / 2).coerceIn(0.0, 1.0)),
        )
        moving = false
    }
    // Minutes of arc from the middle to the top of the picture: 480 to begin with, 2 at the end.
    val reach = 480 * (2.0 / 480).pow(zoom)
    val scale = 270 / reach
    val drawn: MutableList<FLine> = [Pen.panel(Rect(0.0, 0.0, W, H))]
    // The full Moon, centred on Mars, at the scale of everything else.
    drawn += Pen.dot(middle, moon / 2 * scale, vec(0.9, 0.9, 0.86, 0.13))
    drawn += Pen.ring(middle, moon / 2 * scale, vec(0.9, 0.9, 0.86, 0.6), 1.2)
    // Names sit beside their circles, or under the small ones, and leave with them.
    machines.forEachIndexed { k, m ->
        val r = m.average * scale
        if (r > 900) return@forEachIndexed
        drawn += Pen.ring(middle, r, m.c, 2.6)
        val name = "${m.name}  ${m.average.let { if (it < 9.95) it.f1 else it.f0 }}′"
        // Ptolemy's circle is just inside Copernicus's, so his name goes outside both.
        val beside =
            middle +
                Truth.toward(-24.0 + 12 * k, max(r, if (m.name == "Ptolemy") machines[k - 1].average * scale else 0.0))
        if (k >= 4 && r > 34 && r < 220) drawn += Pen.words(name, 430.0, 280 + r + 24, 18.0, m.c, "middle")
        if (k < 4 && r > 60 && beside.x < W - 160 && beside.y > 60)
            drawn += Pen.words(name, beside.x + 10.0, beside.y + 5.0, 18.0, m.c)
    }
    if (scale in 8.0..22.0)
        drawn += Pen.words("the full Moon", 430.0, 280 - 10 * scale, 18.0, vec(0.9, 0.9, 0.86, 0.9), "middle")
    drawn += Pen.lamp(middle, 4.0, Pen.mars)
    drawn += Pen.panel(Rect(0.0, 0.0, W, 42.0))
    drawn += Pen.words("Mars, and how far from it each machine points on average", 16.0, 30.0, 18.0)
    // Every machine's average miss, and its worst.
    drawn += Pen.panel(Rect(W - 270, H - 162, 270.0, 162.0), vec(0.028, 0.032, 0.075, 0.96))
    drawn += Pen.words("average", W - 76, H - 142, 14.0, Pen.faded(Pen.white, 0.6), "end")
    drawn += Pen.words("worst", W - 16, H - 142, 14.0, Pen.faded(Pen.white, 0.6), "end")
    drawn += machines.flatMapIndexed { k, m ->
        val y = H - 120 + 21 * k
        listOf(
            Pen.words(m.name, W - 260, y, 15.0, m.c),
            Pen.words("${m.average.f1}′", W - 76, y, 15.0, Pen.white, "end"),
            Pen.words("${m.misses.maxOf { abs(it) }.f0}′", W - 16, y, 15.0, Pen.white, "end"),
        )
    }
    // A ruler for the corner.
    val ruler = [600.0, 300.0, 60.0, 30.0, 10.0, 5.0, 1.0].first { it * scale < 260 }
    drawn += Pen.path([vec(16, H - 20), vec(16 + ruler * scale, H - 20)], Pen.white, 2.0)
    drawn += Pen.words(if (ruler >= 60) "${(ruler / 60).f0}°" else "${ruler.f0}′", 16.0, H - 30, 17.0)
    lines(drawn, channel = "moons", w = W, h = H, framing = LinesFraming.fixed(0.0, 0.0, W, H), sizePanel = true)
    delay(16)
}
```

The two improvements that changed the numbers were Ptolemy's and Kepler's. Between them comes Copernicus, who made the machine
simpler and left the miss where it was.

What is left inside Kepler's circle is no fault of the ellipse. Jupiter pulls Mars off it a little, and Newton had to come first
to say so.

## Tonight

<figure class="field-margin-figure" markdown>
![The slide “Tonight”: its prose on the left, and on the right Mars above a horizon, with its next loop below.](assets/explainer_mars/slides/tonight.png)
</figure>

This box asks the computer's clock. Above is the sky where you are, when Mars stands highest in the dark. Below is
what it does next:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_mars/tonight.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="20" fps="20" real-time=true timeout="300" embed=true name="explainer-mars-tonight" macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mars_still.yaml" run-box="mars_tonight" capture-box="mars_tonight" alt="Mars crossing the southern sky among named stars, with the time and its height. Below, a light runs along the loop it will make beside Regulus, stopping on 10 January and going on from 1 April."}
import afield.simulation.orbits.*
import java.time.*
import java.time.format.*

// Where Mars is now. The place is Tycho's island, Hven, until you move it.
var north = 55.9
var east = 12.7
var hours = 0.0
// It moves its own slider until you take hold of it, or untick play.
var playing = true
var moving = false
var ready = false

val now = Frames.julianOf(Instant.now())
fun look(v: Xyz, t: Double) = Observer(north, east).look(Frames.temeToEcef(Ecliptic.toEquator(v, t) * Sun.AU_KM, t))
fun sunHeight(t: Double) = look(Ecliptic.sunFromEarth(t), t).elevationDeg

// In the next day, the moment Mars stands highest in a dark sky. In a summer without darkness, the highest of all.
fun best() = 289 {
    now + it / 288.0
}
    .let { all -> all.filter { sunHeight(it) < -8 }.ifEmpty { all } }
    .maxBy { look(Planet.MARS.fromEarth(it), it).elevationDeg }
var highest = best()

controlGroup {
    slider("latitude", -65.0, 65.0, initialValue = north) {
        north = it
        highest = best()
    }
    slider("longitude", -180.0, 180.0, initialValue = east) {
        east = it
        highest = best()
    }
    slider("hours", -8.0, 8.0, initialValue = 0.0) {
        hours = it
        if (ready && !moving) setControl("play", false)
    }
    checkbox("play", playing) { playing = it }
}
displayOpen("controls")
// Setting up a slider calls it once. Only what you do from here on counts.
ready = true

val W = 860.0
val H = 560.0
val dome = Rect(0.0, 0.0, W, 320.0)
val ahead = Rect(0.0, 330.0, W, 230.0)
val clock = DateTimeFormatter.ofPattern("d MMMM, HH:mm")

// The next time it stops and turns back, and the loop it makes there.
val loop = Planet.MARS.retrogrades(now - 90, now + 900).first { it.end > now }
val opposite = Planet.MARS.oppositions(loop.start - 5, loop.end + 5).first()
fun day(t: Double) = Frames.calendarDate(t).let { "${it.day} ${it.monthName}" }

val map = SkyWindow(
    ahead,
    Planet.MARS.fromEarth(opposite).longitudeDeg,
    Planet.MARS.fromEarth(opposite).latitudeDeg - 1.0,
    62.0,
)
val track = 131 { min(now, loop.start - 40) + 2 * it }
val months = track.map { it to map.at(Planet.MARS.fromEarth(it)) }
val dated =
    [loop.start to "stops", opposite to "opposite the Sun", loop.end to "goes on"].map { (t, what) ->
        Triple(map.at(Planet.MARS.fromEarth(t)), "${day(t)}: $what", t)
    }

val began = AnimationClock.nowSeconds()
loop {
    val s = AnimationClock.nowSeconds() - began
    if (playing) {
        moving = true
        setControl("hours", 3.5 * sin(2 * PI * s / 30) - 1)
        moving = false
    }
    val t = highest + hours / 24
    val mars = look(Planet.MARS.fromEarth(t), t)
    val facing = look(Planet.MARS.fromEarth(highest), highest).azimuthDeg
    val degree = 4.8
    // Height is drawn evenly, and the ground is at the bottom.
    fun at(l: LookAngles) = vec(
        W / 2 + Truth.apart(l.azimuthDeg, facing) * degree * cos(Math.toRadians(min(l.elevationDeg, 60.0) * 0.6)),
        282 - l.elevationDeg * 4.0,
    )
    fun up(p: Vec2) = p.x > 4 && p.x < W - 4 && p.y > 4 && p.y < 280
    val dark = ((-4 - sunHeight(t)) / 10).coerceIn(0.0, 1.0)
    val drawn: MutableList<FLine> =
        [Pen.panel(dome, vec(0.03 + 0.25 * (1 - dark), 0.035 + 0.38 * (1 - dark), 0.085 + 0.55 * (1 - dark), 1.0))]
    for (star in Star.bright) {
        if (star.magnitude > 4.0) break
        val l = look(star.direction(t), t)
        val p = at(l)
        if (l.elevationDeg < 0 || !up(p)) continue
        drawn += Pen.dot(p, 0.7 + 0.6 * (4.4 - star.magnitude).coerceIn(0.0, 5.0), Pen.faded(Pen.white, 0.85 * dark))
        if (star.name != "" && p.x < W - 100 && p.y > 40)
            drawn += Pen.words(star.name, p.x + 8.0, p.y + 5.0, 14.0, Pen.faded(Pen.white, 0.5 * dark))
    }
    if (mars.elevationDeg > 0 && up(at(mars))) {
        val p = at(mars)
        val right = p.x < W - 80
        drawn += Pen.lamp(p, 6.5, Pen.mars)
        drawn +=
            Pen.words(
                "Mars",
                p.x + (if (right) 14.0 else -14.0),
                p.y + 6.0,
                17.0,
                Pen.mars,
                if (right) "start" else "end",
            )
    }
    drawn += Pen.panel(Rect(0.0, 282.0, W, 38.0), vec(0.02, 0.03, 0.035, 1.0))
    val points = [
        "north" to 0,
        "north-east" to 45,
        "east" to 90,
        "south-east" to 135,
        "south" to 180,
        "south-west" to 225,
        "west" to 270,
        "north-west" to 315,
    ]
    for ((name, azimuth) in points) {
        val x = W / 2 + Truth.apart(azimuth.toDouble(), facing) * degree
        if (x > 60 && x < W - 60) drawn += Pen.words(name, x, 306.0, 16.0, Pen.faded(Pen.white, 0.75), "middle")
    }
    // The time by the Sun at that place, which is within an hour or so of the clock on the wall.
    val local = Frames.instantOf(t + east / 360).atZone(ZoneOffset.UTC).format(clock)
    drawn += Pen.words("$local, by the Sun", 14.0, 26.0, 17.0)
    drawn +=
        Pen.words(
            if (mars.elevationDeg > 0) "${mars.elevationDeg.f0}° up" else "Mars has set, or not risen",
            W - 14,
            26.0,
            17.0,
            Pen.mars,
            "end",
        )

    drawn += Pen.panel(ahead)
    drawn += map.stars(now)
    for (run in map.runs(months.map { it.second })) drawn += Pen.path(run, Pen.faded(Pen.mars, 0.45), 1.8)
    for ((p, words, _) in dated) {
        drawn += Pen.ring(p, 4.5, Pen.white, 1.4)
        val beside = if (words.contains("goes")) 24 else if (words.contains("Sun")) -28 else -14
        drawn += Pen.words(words, p.x.d, p.y.d + beside, 15.0, Pen.white, "middle")
    }
    // A light runs along the path, a month in two seconds.
    val runner = now + (s * 15).mod(loop.end + 30 - now)
    val here = map.at(Planet.MARS.fromEarth(runner))
    if (map.holds(here)) drawn += Pen.lamp(here, 5.0, Pen.mars)
    val today = map.at(Planet.MARS.fromEarth(now))
    drawn += Pen.ring(today, 9.0, Pen.mars, 1.6)
    drawn += Pen.words("now", today.x.d, today.y.d + 28, 15.0, Pen.mars, "middle")
    drawn += Pen.words("the months ahead: ${Frames.calendarDate(runner)}", 14.0, ahead.y + 24, 17.0)
    val distance = Planet.MARS.fromEarth(now).length
    drawn +=
        Pen.words(
            "tonight it is ${(distance * Sun.AU_KM / 1e6).f0} million km away",
            W - 14,
            ahead.y + ahead.h - 12,
            16.0,
            Pen.faded(Pen.white, 0.75),
            "end",
        )
    lines(drawn, channel = "tonight", w = W, h = H, framing = LinesFraming.fixed(0.0, 0.0, W, H), sizePanel = true)
    delay(16)
}
```

It opens on Hven, the island where Tycho worked. Move **latitude** and **longitude** to your own place. The film was made on 29 December 2026,
twelve days before Mars stops in Leo and turns back. Go out and look.

## What the figures share

One box holds what the others use: the date, the real sky from 1580 to 1595, the fitting, and a pen. Every machine asks
the same `Clock` for the night, so if you run two of them side by side they show the same one. The box is a
[shared declarations box](tour_connecting_boxes.md#share-a-type-between-boxes), so its objects are there for every other box in the document:

```diffstatic {data-lang=kotlin}
import afield.simulation.orbits.*

// What every figure shares: one date, the real sky of fifteen years, and a pen.

// The date. Every machine asks for it, so they all show the same night. It runs from 1580 to 1595 and starts again.
object Clock {
    val first = Frames.oldStyle(1580, 1, 1)
    const val DAYS = 5479.0
    private var from = 0.0
    private var at = AnimationClock.nowSeconds()

    // Days that pass in a second.
    var pace = 60.0
        set(value) {
            go(day)
            field = value
        }

    // Days since the first of January 1580.
    val day
        get() = (from + (AnimationClock.nowSeconds() - at) * pace).mod(DAYS)

    fun go(to: Double) {
        from = to
        at = AnimationClock.nowSeconds()
    }

    fun name(day: Double) = "${Frames.calendarDate(first + day, oldStyle = true)}"
}

// Where Mars really was, seen from the Earth, every fifth night. Longitudes are in degrees, minutes of arc are
// sixtieths.
object Truth {
    val nights = 1096 { it * 5.0 }

    fun mars(day: Double) = Planet.MARS.fromEarth(Clock.first + day)

    val longitudes = nights.map { mars(it).longitudeDeg }

    // The short way round from b to a.
    fun apart(a: Double, b: Double) = (a - b + 180).mod(360.0) - 180

    // How far a machine misses on each of those nights, in minutes of arc.
    fun misses(machine: (Double) -> Vec2) =
        nights.indices.map { 60 * apart(angle(machine(nights[it])), longitudes[it]) }

    // Turns a machine's starting angles until it misses by as little as it can over the fifteen years.
    fun fit(start: DoubleArray, machine: (DoubleArray, Double) -> Vec2): DoubleArray =
        leastSquares(start, LeastSquaresOptions(finiteDifferenceStep = 1e-6)) { p ->
            misses { machine(p, it) }.toDoubleArray()
        }.x

    // Angles are counted as astronomers count them: from the spring equinox, against the clock.
    fun toward(degrees: Double, length: Double = 1.0) =
        vec(cos(Math.toRadians(degrees)), sin(Math.toRadians(degrees))) * length

    fun angle(v: Vec2) = Math.toDegrees(atan2(v.y.d, v.x.d)).mod(360.0)

    // Where a line from `eye`, in the direction `degrees`, meets a circle that has the eye inside it.
    fun meets(eye: Vec2, degrees: Double, centre: Vec2, radius: Double): Vec2 {
        val d = toward(degrees)
        val along = (centre - eye).dot(d)
        return eye + d * (along + sqrt(radius * radius - (centre - eye - d * along).lengthSquared()))
    }
}

object Pen {
    val mars = vec(1.0, 0.45, 0.27, 1.0)
    val earth = vec(0.36, 0.68, 1.0, 1.0)
    val sun = vec(1.0, 0.84, 0.42, 1.0)
    val model = vec(0.36, 0.95, 0.80, 1.0)
    val white = vec(0.93, 0.94, 0.98, 1.0)

    fun faded(c: Vec4, a: Double) = vec(c.x, c.y, c.z, c.w * a)

    fun together(vararg parts: List<FLine>) = parts.flatMap { it }

    fun panel(r: Rect, c: Vec4 = vec(0.028, 0.032, 0.075, 1.0)) = fline {
        rect(r.x, r.y, r.w, r.h)
        filled = true
        stroked = false
        color = c
    }

    fun dot(at: Vec2, radius: Double, c: Vec4) = fline {
        circle(at.x, at.y, radius)
        filled = true
        stroked = false
        color = c
    }

    // A planet: a dot in a soft light of its own.
    fun lamp(at: Vec2, radius: Double, c: Vec4) =
        [dot(at, radius * 2.6, faded(c, 0.12)), dot(at, radius * 1.7, faded(c, 0.22)), dot(at, radius, c)]

    fun ring(at: Vec2, radius: Double, c: Vec4, thick: Double = 1.5) = fline {
        circle(at.x, at.y, radius)
        thickness = thick
        color = c
    }

    fun path(points: List<Vec2>, c: Vec4, thick: Double = 2.0) = fline {
        points.forEachIndexed { i, p -> if (i == 0) moveTo(p) else lineTo(p) }
        thickness = thick
        color = c
    }

    // A path that is brightest at its end.
    fun trail(points: List<Vec2>, c: Vec4, thick: Double = 2.5, pieces: Int = 12): List<FLine> {
        if (points.size < 2) return []
        val step = max(1, points.size / pieces)
        return (0 until points.size - 1 step step).map { i ->
            path(points.subList(i, min(points.size, i + step + 1)), faded(c, 0.08 + 0.92 * i / points.size), thick)
        }
    }

    fun words(s: String, x: Double, y: Double, size: Double = 17.0, c: Vec4 = white, anchor: String = "start") = fline {
        moveTo(x, y)
        lineTo(x + 0.1, y)
        color = faded(c, 0.0)
        caption = LineCaption(s, x, y, size = size, color = c, anchor = anchor, baseline = "alphabetic")
    }
}

// A window on the sky, `wide` degrees across, with the real stars in it. East is on the left, as it is when you face
// south.
class SkyWindow(val r: Rect, val longitude: Double, val latitude: Double, wide: Double) {
    val degree = r.w / wide

    fun at(longitude: Double, latitude: Double) = vec(
        r.x + r.w / 2 - Truth.apart(longitude, this.longitude) * degree,
        r.y + r.h / 2 - (latitude - this.latitude) * degree,
    )

    fun at(v: Xyz) = at(v.longitudeDeg, v.latitudeDeg)

    fun holds(p: Vec2, margin: Double = 4.0) =
        p.x > r.x + margin && p.x < r.x + r.w - margin && p.y > r.y + margin && p.y < r.y + r.h - margin

    // The points inside the window, as separate runs.
    fun runs(points: List<Vec2>): List<List<Vec2>> {
        val out: MutableList<MutableList<Vec2>> = [[]]
        for (p in points) if (holds(p)) out.last() += p else if (out.last().isNotEmpty()) out += mutableListOf<Vec2>()
        return out.filter { it.size > 1 }
    }

    fun stars(julian: Double, names: Boolean = true) =
        Star.bright.flatMap { star ->
            val v = star.direction(julian)
            val p = at(v)
            if (abs(v.latitudeDeg) > 30 || !holds(p)) return@flatMap listOf<FLine>()
            val warm = (star.colorIndex / 1.6).coerceIn(0.0, 1.0)
            val c = vec(0.75 + 0.25 * warm, 0.85, 1.0 - 0.35 * warm, 0.85)
            val named = names && star.name != "" && p.x < r.x + r.w - 90
            listOfNotNull(
                Pen.dot(p, 0.7 + 0.62 * (4.8 - star.magnitude).coerceIn(0.0, 5.0), c),
                if (named) Pen.words(star.name, p.x + 8.0, p.y + 5.0, 14.0, Pen.faded(Pen.white, 0.5)) else null,
            )
        }
}

// The right and lower parts of a machine's picture: the sky with the real Mars and the machine's, and its misses.
object Desk {
    const val W = 860.0
    const val H = 560.0
    val space = Rect(0.0, 0.0, 426.0, 400.0)
    val sky = Rect(434.0, 0.0, 426.0, 400.0)
    val strip = Rect(0.0, 408.0, 860.0, 152.0)
    private val moon = 31.0 // the full Moon is about 31 minutes of arc across

    fun sky(day: Double, machine: (Double) -> Vec2): List<FLine> {
        val now = Truth.mars(day)
        val view = SkyWindow(sky, now.longitudeDeg, 0.0, 34.0)
        val before = 90 { day - 178 + 2 * it }
        // The machines are flat, so the height above the ecliptic is the real one.
        fun guess(t: Double) = view.at(Truth.angle(machine(t)), Truth.mars(t).latitudeDeg)
        val moonAt = vec(sky.x + 34, sky.y + 34)
        return Pen.together(
            [Pen.panel(sky)],
            view.stars(Clock.first + day),
            view.runs(before.map { view.at(Truth.mars(it)) }).flatMap { Pen.trail(it, Pen.mars) },
            view.runs(before.map { guess(it) }).flatMap { Pen.trail(it, Pen.model, 1.6) },
            Pen.lamp(view.at(now), 6.0, Pen.mars),
            listOfNotNull(
                if (view.holds(guess(day), 9.0)) Pen.ring(guess(day), 9.0, Pen.model, 2.0) else null,
                Pen.dot(moonAt, moon / 60 / 2 * view.degree, vec(0.9, 0.9, 0.86, 1.0)),
                Pen.words("the Moon, to scale", moonAt.x + 14.0, moonAt.y + 5.0, 14.0, Pen.faded(Pen.white, 0.7)),
                Pen.words("the sky", sky.x + sky.w - 14, sky.y + sky.h - 14, 16.0, Pen.faded(Pen.white, 0.7), "end"),
            ),
        )
    }

    // Fifteen years of misses. The pale band is as tall as the full Moon.
    fun strip(misses: List<Double>, day: Double): List<FLine> {
        val tall = max(1.25 * moon, 1.1 * misses.maxOf { abs(it) })
        val middle = strip.y + 86
        val scale = 47 / tall
        fun x(d: Double) = strip.x + 14 + (strip.w - 28) * d / Clock.DAYS
        val years =
            (0..15 step 5).map { y ->
                Pen.words(
                    "${1580 + y}",
                    x(y * 365.25),
                    strip.y + strip.h - 1,
                    14.0,
                    Pen.faded(Pen.white, 0.6),
                    if (y == 0) "start" else if (y == 15) "end" else "middle",
                )
            }
        val here = misses[(day / 5).toInt().coerceIn(misses.indices)]
        return years +
            listOf(
                Pen.panel(Rect(strip.x, strip.y, strip.w, strip.h - 16)),
                Pen.panel(Rect(strip.x, middle - moon / 2 * scale, strip.w, moon * scale), vec(0.9, 0.9, 0.86, 0.16)),
                Pen.path(misses.mapIndexed { i, m -> vec(x(i * 5.0), middle - m * scale) }, Pen.model, 1.8),
                Pen.path(
                    [vec(x(day), strip.y + 26), vec(x(day), strip.y + strip.h - 16)],
                    Pen.faded(Pen.white, 0.5),
                    1.2,
                ),
                Pen.dot(vec(x(day), middle - here * scale), 4.5, Pen.white),
                Pen.words(
                    "misses by ${misses.map { abs(it) }.average().let { if (it < 9.95) it.f1 else it.f0 }}′ on average, ${misses.maxOf { abs(it) }.f0}′ at worst",
                    14.0,
                    strip.y + 20,
                    16.0,
                    Pen.model,
                ),
                Pen.words(Clock.name(day), strip.w - 14, strip.y + 20, 16.0, Pen.white, "end"),
            )
    }

    // Drag along the strip to choose the night.
    fun drag(e: LinesDragEvent) {
        if (e.y > strip.y) Clock.go(((e.x - 14) / (strip.w - 28)).coerceIn(0.0, 0.999) * Clock.DAYS)
    }
}
```

To build your own machine, write a function from a day to a direction, and give it to `Truth.fit` and `Truth.misses`.

## Where the numbers come from

The real positions are Field's own: [`Planet`](reference/simulation.md) adds up the largest 1,688 terms of
[VSOP87](https://ui.adsabs.harvard.edu/abs/1988A%26A...202..309B), Bretagnon and Francou's theory of the planets. Against JPL's
[Horizons](https://ssd.jpl.nasa.gov/horizons/) service, which uses a different one, it is good to 2 seconds of arc since
1500 and 7 seconds in Ptolemy's day. That is a hundred times finer than the best machine here is, except Kepler's. The stars are
the Hipparcos catalogue's (ESA, 1997).

| what | from |
| --- | --- |
| Ptolemy's lengths, daily motions and starting angles | *Ptolemy's Almagest*, translated by G. J. Toomer, 1984, Books IX to XI |
| Copernicus's lengths and motions, and his 1523 opposition | *De revolutionibus* V, chapters 1 and 15 to 19, in a machine translation (Source Library, 2026) that no human translator has reviewed. We checked the numbers we use against the arithmetic of his own worked examples |
| Tycho's four readings of Mars, the two calculated directions that go with them, his 3.6%, and the 8′ | Johannes Kepler, *New Astronomy*, translated by W. H. Donahue, 1992, chapters 18, 19 and 26 |

Three things are ours and not theirs. In `ptolemy`, `copernicus` and `kepler` the starting angles and daily motions are fitted to the
real sky of 1580 to 1595; the lengths are the astronomers' own, except that Kepler's box has today's values. The machines
are flat, so the green ring borrows its height above the ecliptic from the real Mars. And the best circles are our version
of the step before the ellipse, not a page of Kepler's.

??? aside "How the numbers are checked"
    `PlanetsTest` compares every planet with positions saved from Horizons for fourteen dates between AD 130 and 2026, and the
    opposition of 2025 with its published date. The planets in Horizons come from DE441, a numerical integration that owes nothing to VSOP87. More is in
    [`dev_docs/MARS_EXPLAINER.md`](https://github.com/OpenEndedGroup/Field4/blob/main/dev_docs/MARS_EXPLAINER.md).

## Where to go next

- [Open the boxes on this page](agent_transcripts.md#explainer_mars) as one document.
- [Satellites overhead](satellites.md) uses the same package for things nearer home, and Kepler's equation in a shader.
- [Epicycles that fit any curve](spectral_geometry.md#fit-an-epicycle-to-an-fline): with enough wheels on wheels you can draw anything, which is why a machine that fits is not yet
  a reason.
- [Machines that draw](explainer_machines.md) is another talk of this kind, about bars and pivots.
- [Live figures beside prose](presentation_studio.md#live-figures-beside-prose) shows how to build a deck like this one.
- Things to try: put Jupiter in Ptolemy's machine and find its two lengths; start `Clock` in 2020, with the angles fitted there; or give the
  big wheel in `ptolemy` a second small wheel, and see how far you can get without an ellipse.
