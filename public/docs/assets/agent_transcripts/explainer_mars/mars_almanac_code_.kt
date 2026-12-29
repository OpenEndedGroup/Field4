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
