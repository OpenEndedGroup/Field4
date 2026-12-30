# Field Document: explainer_mars

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 13 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. ptolemy

<!-- field-box id="mars_ptolemy" index="0" -->

```edn [field-box id="mars_ptolemy" role="properties"]
{"id" "mars_ptolemy" "index" 0 "name" "ptolemy" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "ptolemy" "_tombstone" false "frame" #afield/rect [2480.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mars_ptolemy_code_.kt" "lines" 82 "characters" 2828 "sha256" "c9a0a706c3646a2ec33082786b0191686651357e849e30f3db9faf27f5e8c33a"}]}
```

```kotlin [field-property box="mars_ptolemy" name="code" path="mars_ptolemy_code_.kt"]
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

## 2. almanac

<!-- field-box id="mars_almanac" index="1" -->

```edn [field-box id="mars_almanac" role="properties"]
{"id" "mars_almanac" "index" 1 "name" "almanac" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "almanac" "_tombstone" false "frame" #afield/rect [80.0 80.0 440.0 100.0] "box_kind" "shared-kotlin"} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mars_almanac_code_.kt" "lines" 237 "characters" 9905 "sha256" "d8c2e06905a1f8f2b7eb2a1f0ff31f5000a220a85453d6ab0a3623ca3829453c"}]}
```

```kotlin [field-property box="mars_almanac" name="code" path="mars_almanac_code_.kt"]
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

## 3. triangles

<!-- field-box id="mars_triangles" index="2" -->

```edn [field-box id="mars_triangles" role="properties"]
{"id" "mars_triangles" "index" 2 "name" "triangles" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "triangles" "_tombstone" false "frame" #afield/rect [3680.0 1040.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mars_triangles_code_.kt" "lines" 161 "characters" 7171 "sha256" "8788bf90f54914836538e59920806973043cbff3f682dc0298ac6c9660804259"}]}
```

```kotlin [field-property box="mars_triangles" name="code" path="mars_triangles_code_.kt"]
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

## 4. loops

<!-- field-box id="mars_loops" index="3" -->

```edn [field-box id="mars_loops" role="properties"]
{"id" "mars_loops" "index" 3 "name" "loops" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "loops" "_tombstone" false "frame" #afield/rect [1280.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mars_loops_code_.kt" "lines" 90 "characters" 3511 "sha256" "79cc08a4b9a2a3882b4ff1df391d2f86543bb257dfcf07eea7616ceeca6b2ea8"}]}
```

```kotlin [field-property box="mars_loops" name="code" path="mars_loops_code_.kt"]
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

## 5. deck

<!-- field-box id="mars_deck" index="4" -->

```edn [field-box id="mars_deck" role="properties"]
{"id" "mars_deck" "index" 4 "name" "deck" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "deck" "_tombstone" false "frame" #afield/rect [80.0 2960.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mars_deck_code_.kt" "lines" 322 "characters" 14769 "sha256" "bbd8cb366c34d0b836572cbb5f2693f0d07cd852a63237fcaa3ac7bb0830ce1a"}]}
```

```kotlin [field-property box="mars_deck" name="code" path="mars_deck_code_.kt"]
import kotlinx.html.*

// The slides start and stop their figures themselves, so quiet any that are already playing.
val figures = ["loops", "ptolemy", "swap", "fifteen", "copernicus", "triangles", "orbit", "kepler", "moons", "tonight"]
thisBox.inside.boxes.values.filter { it.name in figures }.forEach { Server.stop(it) }

// The talk. Every figure is a box beside this one, named as in figureBeside(...).
presentation(title = "Where is Mars?") {
    step("Where is Mars?", id = "opening") {
        audience {
            +"""
                # Where is Mars?

                It is a red dot. Any clear night will show you where it is.

                Where will it be **next year**? People worked on that for two thousand years. This talk
                follows them through one question and five answers, and each answer is a machine you can
                turn.

                To judge them we have what they never had: the real position of Mars, on any night since
                the Romans.""".md
            p(classes = "muted") {
                +"After “Mars cannot be observed” by Erwin Flaming, erwinflaming.ca/mars. Words and figures made in Field."
            }
        }
        markdownNote("Ask first: has anyone seen Mars? How did you know it was Mars? [[next]]")
    }

    section("The problem") {
        step("It turns back", id = "loops") {
            audience {
                figureBeside("loops") {
                    +"""
                        ## It turns back

                        Night after night Mars drifts east through the stars. Then it slows, stops, and goes
                        back. Weeks later it stops again and carries on.

                        It does this about every 26 months. Here are five times, side by side.

                        No two loops are alike. The one of 2018 went back 11°, the one of 2025 went back 19°.

                        Any answer has to get the loops right, **and** their sizes.""".md
                }
            }
            markdownNote(
                "Bottom right is the view from above. Ask what the narrow loops have in common: the lines are short, so Mars was close. Leave it open. [[back]] [[next]]",
            )
        }
    }

    section("Ptolemy") {
        step("A wheel on a wheel", id = "two-wheels") {
            audience {
                figureBeside("ptolemy") {
                    +"""
                        ## A wheel on a wheel

                        The Earth stands still. A big wheel turns round it, and a small wheel rides on the big
                        one's rim, carrying Mars.

                        When the small wheel swings Mars backwards faster than the big one carries it on, Mars
                        turns back. That makes loops.

                        But every loop is the same size. In the sky, orange is the real Mars and green is the
                        machine's. They are often far apart.""".md
                }
            }
            control("ptolemy", "even about a second point", false)
            control("ptolemy", "off centre", 0.0)
            markdownNote(
                "The grey disc is the Moon, to scale. The strip shows fifteen years of misses; drag along it to pick a night. [[back]] [[next]]",
            )
        }
        step("Move the Earth off centre", id = "ptolemy") {
            audience {
                figureBeside("ptolemy") {
                    +"""
                        ## Move the Earth off centre

                        Around AD 150, in Alexandria, Ptolemy made two repairs.

                        He put the Earth **off the centre** of the big wheel, by 6 parts in 60. Now one side of
                        the sky is nearer than the other, and loops come in different sizes.

                        Then he let the wheel turn evenly about **a second point**, as far off on the other side.

                        It now misses by about half the width of the Moon.""".md
                }
            }
            control("ptolemy", "even about a second point", false)
            control("ptolemy", "off centre", 0.0)
            cue("Off centre") { control("ptolemy", "off centre", 6.0) }
            cue("A second point") { control("ptolemy", "even about a second point", true) }
            markdownNote(
                "Next moves the Earth, then turns on the second point. Watch the strip fall each time. [[back]] [[next]]",
            )
        }
        step("Swap the wheels", id = "swap") {
            audience {
                figureBeside("swap") {
                    +"""
                        ## Swap the wheels

                        One arm, then the other. Does the order matter?

                        No. Go along the short arm first and the long one after, and you arrive at the same
                        Mars.

                        But now something new goes round the Earth, once a year, at the end of the short arm.
                        Hold **that** still, and the small wheel is the path of the Earth.

                        So Ptolemy's two numbers, 60 and 39½, say how far away Mars is: **1.52** times as far
                        from the Sun as we are.""".md
                }
            }
            control("swap", "play", false)
            control("swap", "swap", 0.0)
            cue("Swap") { control("swap", "swap", 1.0, glideMs = 2000) }
            cue("Hold the Sun still") { control("swap", "swap", 2.0, glideMs = 2500) }
            markdownNote(
                "Let them answer before the swap. Mars never leaves its trail until the Sun is held still. [[back]] [[next]]",
            )
        }
    }

    section("Copernicus") {
        step("Fifteen years", id = "fifteen") {
            audience {
                figureBeside("fifteen") {
                    +"""
                        ## Fifteen years

                        This is the real Mars from 1580 to 1595, drawn with the Earth nailed to the page. Seven
                        loops, none of them the same.

                        In 1543 Copernicus said: let the Earth move.

                        The loops are gone. Nothing in the sky has changed, because the line from us to Mars is
                        the same line. The loops were ours.""".md
                }
            }
            control("fifteen", "play", false)
            control("fifteen", "hold the Sun", 0.0)
            cue("Let the Earth move") { control("fifteen", "hold the Sun", 1.0, glideMs = 3000) }
            markdownNote(
                "Next lets go of the Earth over three seconds. Look at the narrow window on the right while it happens: the sky does not move. [[back]] [[next]]",
            )
        }
        step("Is it better?", id = "copernicus") {
            audience {
                figureBeside("copernicus") {
                    +"""
                        ## Is it better?

                        Here is Copernicus's own machine. The Sun is near the middle, the Earth goes round, and
                        Mars has a big circle with a very small wheel on it.

                        It misses by about as much as Ptolemy's.

                        It has to. It is nearly the same machine, seen from somewhere else. What Copernicus
                        gained was a **reason**: one moving Earth explains the loops of every planet at once.""".md
                }
            }
            markdownNote(
                "This surprises people. The small wheel does the job of Ptolemy's second point; set it to nothing and see. [[back]] [[next]]",
            )
        }
        step("By their own numbers", id = "own") {
            audience {
                figureBeside("own") {
                    +"""
                        ## By their own numbers

                        So far we set each machine's wheels for it. Here nothing is adjusted: these are the
                        numbers in the two books, tried on the years their authors knew.

                        Both miss by more than the Moon's width. For Ptolemy, nearly all of it is one constant:
                        he had the starting point of the sky about a degree out.

                        Take each one's constant away, and Ptolemy is the closer of the two.""".md
                }
            }
            control("own", "recentre", 0.0)
            cue("Take the constant out") { control("own", "recentre", 1.0, glideMs = 1800) }
            markdownNote(
                "Being right about the Sun did not make the tables right. That took better nights. [[back]] [[next]]",
            )
        }
    }

    section("Kepler") {
        step("Where are we?", id = "triangles") {
            audience {
                figureBeside("triangles") {
                    +"""
                        ## Where are we?

                        Tycho Brahe measured Mars for twenty years, by eye, to a few minutes of arc. After he
                        died the readings went to Johannes Kepler.

                        Kepler wanted the shape of the **Earth's** path. How do you survey your own ship?

                        Mars is back in the same place every 687 days. So choose nights 687 days apart. Mars has
                        not moved, but we have, and each night gives a triangle.

                        These are four of Tycho's readings of Mars. The Sun is off the centre.""".md
                }
            }
            control("triangles", "seventeen returns, calculated", false)
            cue("More nights") { control("triangles", "seventeen returns, calculated", true) }
            markdownNote(
                "The lines from the Earth to Mars are Tycho's readings, moved by Kepler to the moment of each return. The Sun's direction is Tycho's calculation, and Mars from the Sun is Kepler's. Next uses seventeen returns with calculated directions. [[back]] [[next]]",
            )
        }
        step("Eight minutes", id = "orbit") {
            audience {
                figureBeside("orbit") {
                    +"""
                        ## Eight minutes

                        Now turn it round. We know where the Earth is, so two nights 687 days apart fix a place
                        on the path of **Mars**.

                        The best circle, seen from the Sun, is wrong by up to 9 minutes of arc. Kepler found 8.
                        That is a quarter of the Moon's width, and Ptolemy would have been delighted.

                        But Tycho's readings were better than that. Kepler threw the circle away.

                        Mars runs **inside** it, at the sides, by less than half a percent.""".md
                }
            }
            control("orbit", "play", false)
            control("orbit", "stretch", 25.0)
            cue("Its true shape") { control("orbit", "stretch", 1.0, glideMs = 2500) }
            markdownNote(
                "It starts stretched 25 times. Next shows the true shape: nobody can see that it is not a circle. [[back]] [[next]]",
            )
        }
        step("An ellipse", id = "kepler") {
            audience {
                figureBeside("kepler") {
                    +"""
                        ## An ellipse

                        The Earth and Mars each go round an ellipse, with the Sun at one focus.

                        Mars is quick when it is near the Sun and slow when it is far. The pale slices are swept
                        in equal times, and they have **equal areas**.

                        No wheels on wheels, and no second point. It misses by less than one minute of arc.""".md
                }
            }
            control("kepler", "ellipses, equal areas", false)
            cue("Ellipses") { control("kepler", "ellipses, equal areas", true) }
            markdownNote(
                "It opens on circles, set as well as they can be. Next turns them into ellipses: read the strip before and after. [[back]] [[next]]",
            )
        }
    }

    section("The answers together") {
        step("How far off?", id = "moons") {
            audience {
                figureBeside("moons", "moons", "controls") {
                    +"""
                        ## How far off?

                        Mars is in the middle. Each circle is as far out as one machine points, on average.

                        Two plain wheels miss by twelve Moons. Ptolemy points just inside the edge of the
                        Moon, and Copernicus just outside.
                        Kepler's circles come closer again.

                        For the ellipse we have to go in until the Moon fills the room.""".md
                }
            }
            control("moons", "play", false)
            control("moons", "zoom", 0.0)
            cue("Closer") { control("moons", "zoom", 0.55, glideMs = 4000) }
            cue("Closer still") { control("moons", "zoom", 1.0, glideMs = 4000) }
            markdownNote(
                "Two presses of Next. What is left inside Kepler's circle is mostly Jupiter, pulling. [[back]] [[next]]",
            )
        }
        step("Tonight", id = "tonight") {
            audience {
                figureBeside("tonight") {
                    +"""
                        ## Tonight

                        Here it is now, from Tycho's island. Move the sliders to where you are.

                        Below are the months ahead: where it will stop, turn back, and stop again.

                        You know why it turns. **We** are the ones going past.

                        Go out and look.""".md
                }
            }
            markdownNote("Set the latitude and longitude of the room before you start. [[back]] [[next]]")
        }
    }

    step("Further reading", id = "further-reading") {
        audience {
            +"""
                ## Further reading

                - Erwin Flaming, **Mars cannot be observed**: the same story in the astronomers' own words. erwinflaming.ca/mars
                - Johannes Kepler, *New Astronomy*, translated by William H. Donahue, 1992. Chapters 19, 24 and 26.
                - *Ptolemy's Almagest*, translated by G. J. Toomer, 1984. Mars is in Books IX to XI.
                - Field's documentation has a page with the code of every figure: **Where is Mars?**

                Try it: Ptolemy's machine works for Jupiter too. Which numbers have to change?""".md
            p(classes = "muted") {
                +"After “Mars cannot be observed” by Erwin Flaming, erwinflaming.ca/mars. Words and figures made in Field."
            }
        }
        markdownNote("The end. [[back]] [[finish]]")
    }
}.present()
```

## 6. copernicus

<!-- field-box id="mars_copernicus" index="5" -->

```edn [field-box id="mars_copernicus" role="properties"]
{"id" "mars_copernicus" "index" 5 "name" "copernicus" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "copernicus" "_tombstone" false "frame" #afield/rect [1280.0 1040.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mars_copernicus_code_.kt" "lines" 78 "characters" 2853 "sha256" "c138faa337a937f2f31b4a576ebb374483f325a4bd8dc8e396b4f0def6a9e4c6"}]}
```

```kotlin [field-property box="mars_copernicus" name="code" path="mars_copernicus_code_.kt"]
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

## 7. orbit

<!-- field-box id="mars_orbit" index="6" -->

```edn [field-box id="mars_orbit" role="properties"]
{"id" "mars_orbit" "index" 6 "name" "orbit" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "orbit" "_tombstone" false "frame" #afield/rect [80.0 2000.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mars_orbit_code_.kt" "lines" 158 "characters" 6608 "sha256" "b69f4619d84b9a755004862c2752205fd3f3d1bee45c60c71fe5849a0b346d52"}]}
```

```kotlin [field-property box="mars_orbit" name="code" path="mars_orbit_code_.kt"]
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

## 8. kepler

<!-- field-box id="mars_kepler" index="7" -->

```edn [field-box id="mars_kepler" role="properties"]
{"id" "mars_kepler" "index" 7 "name" "kepler" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "kepler" "_tombstone" false "frame" #afield/rect [1280.0 2000.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mars_kepler_code_.kt" "lines" 93 "characters" 3503 "sha256" "ea49df1fd23cebfa827a841a8aad1f6ec732b4dbd4b2785fa9e8fc5d1ada9422"}]}
```

```kotlin [field-property box="mars_kepler" name="code" path="mars_kepler_code_.kt"]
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

## 9. swap

<!-- field-box id="mars_swap" index="8" -->

```edn [field-box id="mars_swap" role="properties"]
{"id" "mars_swap" "index" 8 "name" "swap" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "swap" "_tombstone" false "frame" #afield/rect [3680.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mars_swap_code_.kt" "lines" 113 "characters" 4622 "sha256" "23ab8d284d31c9ea9ae3c034e41dcf0d8f5ada5e56ad22fd056fb01113267536"}]}
```

```kotlin [field-property box="mars_swap" name="code" path="mars_swap_code_.kt"]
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

## 10. fifteen

<!-- field-box id="mars_fifteen" index="9" -->

```edn [field-box id="mars_fifteen" role="properties"]
{"id" "mars_fifteen" "index" 9 "name" "fifteen" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "fifteen" "_tombstone" false "frame" #afield/rect [80.0 1040.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mars_fifteen_code_.kt" "lines" 90 "characters" 4073 "sha256" "e4aace83526e8bd5377445cb50ca40466e3fe07a582ef10e49e3e328cc9e6c11"}]}
```

```kotlin [field-property box="mars_fifteen" name="code" path="mars_fifteen_code_.kt"]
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

## 11. own

<!-- field-box id="mars_own" index="10" -->

```edn [field-box id="mars_own" role="properties"]
{"id" "mars_own" "index" 10 "name" "own" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "own" "_tombstone" false "frame" #afield/rect [2480.0 1040.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mars_own_code_.kt" "lines" 87 "characters" 4080 "sha256" "2df8e25c72b715ff1b53f4a546df5e372d0cf5dac272c5467a231dcaf086ad33"}]}
```

```kotlin [field-property box="mars_own" name="code" path="mars_own_code_.kt"]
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

## 12. tonight

<!-- field-box id="mars_tonight" index="11" -->

```edn [field-box id="mars_tonight" role="properties"]
{"id" "mars_tonight" "index" 11 "name" "tonight" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "tonight" "_tombstone" false "frame" #afield/rect [3680.0 2000.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mars_tonight_code_.kt" "lines" 169 "characters" 6592 "sha256" "b7946febc49e61004d46e55c7cd0f62dd5a6ef2e4290943ec6afb9e466ea8502"}]}
```

```kotlin [field-property box="mars_tonight" name="code" path="mars_tonight_code_.kt"]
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

## 13. moons

<!-- field-box id="mars_moons" index="12" -->

```edn [field-box id="mars_moons" role="properties"]
{"id" "mars_moons" "index" 12 "name" "moons" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "moons" "_tombstone" false "frame" #afield/rect [2480.0 2000.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mars_moons_code_.kt" "lines" 124 "characters" 5848 "sha256" "cb581af036119a1ddd535c9b0e830f7e6e5fc2b9fc8a9a5dbef360eb63c9e749"}]}
```

```kotlin [field-property box="mars_moons" name="code" path="mars_moons_code_.kt"]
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

