package afield.lang.logo

import afield.geometry.path.FLine
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.stroked
import afield.graphics.render.thickness
import afield.graphics.text.Typefaces
import afield.graphics.text.layoutText
import afield.graphics.text.toFLines
import afield.math.linalg.Vector4f
import afield.math.linalg.vec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/**
 * Turtles and the drawing they leave.
 *
 * Logo's sheet has its origin in the middle and y going up, with heading 0 up the page and headings
 * growing clockwise. The [FLine]s it turns into have y going down, as all of Field's 2D output does, so
 * they read the right way up in a box's panel or beside anything else a Kotlin box draws.
 */

/** Sine of an angle in degrees, exact at every quarter turn so a square closes on the point it started from. */
internal fun sinDegrees(a: Double): Double = when (val d = a.mod(360.0)) {
    0.0, 180.0 -> 0.0
    90.0 -> 1.0
    270.0 -> -1.0
    else -> sin(d * PI / 180.0)
}

internal fun cosDegrees(a: Double): Double = sinDegrees(a + 90.0)

/** One unbroken run of the pen, in Logo's coordinates. */
internal class LogoStroke(val turtle: LogoTurtle, val color: Vector4f, val size: Double, val fill: Vector4f? = null, private val made: FLine? = null) {
    private var xy = DoubleArray(8)
    var points = 0
        private set
    private var cached: FLine? = null

    fun add(x: Double, y: Double) {
        if (points * 2 + 2 > xy.size) xy = xy.copyOf(xy.size * 2)
        xy[points * 2] = x
        xy[points * 2 + 1] = y
        points++
        cached = null
    }

    /** This stroke as it is now, drawn by [by]. */
    fun copy(by: LogoTurtle) = LogoStroke(by, color, size, fill, made).also { it.xy = xy.copyOf(max(8, points * 2)); it.points = points }

    fun endsAt(x: Double, y: Double) = points > 0 && xy[points * 2 - 2] == x && xy[points * 2 - 1] == y

    /** The stroke as an FLine, its last point moved to [tipX], [tipY] when the turtle is still on its way there. */
    fun line(tipX: Double = Double.NaN, tipY: Double = Double.NaN): FLine {
        made?.let { return it }
        val partial = !tipX.isNaN()
        if (!partial) cached?.let { return it }
        val f = FLine()
        for (k in 0 until points) {
            val last = partial && k == points - 1
            val x = if (last) tipX else xy[2 * k]
            val y = if (last) tipY else xy[2 * k + 1]
            if (k == 0) f.moveTo(x, -y) else f.lineTo(x, -y)
        }
        if (fill != null) { f.close(); f.filled = true; f.stroked = false; f.color = fill } else { f.color = color; f.thickness = size }
        if (!partial) cached = f
        return f
    }
}

/** What happens at the edge of the screen. */
internal enum class LogoEdge { WINDOW, WRAP, FENCE }

/** One turtle. Positions are Logo's: the middle of the sheet is 0 0 and y goes up. */
class LogoTurtle internal constructor(val number: Int) {
    var x = 0.0
        internal set
    var y = 0.0
        internal set
    /** Degrees clockwise from straight up, 0 to 360. */
    var heading = 0.0
        internal set
    var penDown = true
        internal set
    var visible = true
        internal set
    var penSize = 1.0
        internal set
    var color: Vector4f = LogoColors.palette[7].second
        internal set
    /** Units a second when it is watched. */
    var speed = DEFAULT_SPEED
        internal set

    internal var colorWritten: Any = 7.0
    internal var said: Any = ""
    internal var stroke: LogoStroke? = null
    internal var outline: MutableList<Pair<Double, Double>>? = null

    // Where it was and when, for drawing it on its way.
    internal var x0 = 0.0
    internal var y0 = 0.0
    internal var h0 = 0.0
    internal var t0 = 0.0
    internal var t1 = 0.0
    internal var drawing = false

    internal fun progress(now: Double) = if (now >= t1 || t1 <= t0) 1.0 else ((now - t0) / (t1 - t0)).coerceIn(0.0, 1.0)

    /** This turtle as it is now, without the stroke it is drawing. */
    internal fun copy() = LogoTurtle(number).also {
        it.x = x; it.y = y; it.heading = heading
        it.penDown = penDown; it.visible = visible; it.penSize = penSize; it.color = color; it.speed = speed
        it.colorWritten = colorWritten; it.said = said
        it.x0 = x0; it.y0 = y0; it.h0 = h0; it.t0 = t0; it.t1 = t1; it.drawing = drawing
    }

    companion object { const val DEFAULT_SPEED = 300.0 }
}

/** Every turtle, what they drew, and the sheet they are on. */
class LogoWorld {
    private val all = ArrayList<LogoTurtle>()
    internal val strokes = ArrayList<LogoStroke>()
    internal var background: Vector4f? = null
    internal var backgroundWritten: Any = 0.0
    internal var edge = LogoEdge.WINDOW
    internal var labelHeight = 14.0
    internal var mouseX = 0.0
    internal var mouseY = 0.0
    internal var mouseDown = false

    /** The sheet, [width] by [height] around the middle. A drawing that leaves it makes the view larger. */
    var width = 400.0
        private set
    var height = 300.0
        private set
    internal var fixed = false
        private set

    // What has been reached, so the view can hold it without walking every stroke.
    private var left = 0.0
    private var right = 0.0
    private var bottom = 0.0
    private var top = 0.0
    private var view: DoubleArray? = null
    internal var drawn = 0
        private set

    /** While set, a drawing that has grown too large stops growing and sets [overfull], where it would have been an error. */
    internal var quiet = false
    internal var overfull = false
        private set

    /** A line of words in the corner of the picture, which is not part of the drawing. */
    internal var note: String? = null

    /** Whether anything has been done to a turtle, so there is something to show. */
    internal val touched: Boolean get() = all.size > 1 || all[0].t1 > 0.0 || background != null || fixed || all[0].x != 0.0 || all[0].y != 0.0 || all[0].heading != 0.0

    /** The turtles, in order of number. */
    val turtles: List<LogoTurtle> get() = all.toList()

    init { reset() }

    internal fun reset() {
        all.clear()
        all += LogoTurtle(0)
        strokes.clear()
        background = null; backgroundWritten = 0.0
        edge = LogoEdge.WINDOW
        labelHeight = 14.0
        width = 400.0; height = 300.0; fixed = false
        clearBounds()
        drawn = 0; quiet = false; overfull = false; note = null
    }

    /** The sheet, its turtles and their drawing as they are now, sharing nothing that will change. */
    internal fun copy(): LogoWorld {
        val o = LogoWorld()
        o.all.clear()
        all.mapTo(o.all) { it.copy() }
        strokes.mapTo(o.strokes) { s -> s.copy(o.all[s.turtle.number]).also { if (s.turtle.stroke === s) o.all[s.turtle.number].stroke = it } }
        o.background = background; o.backgroundWritten = backgroundWritten
        o.edge = edge; o.labelHeight = labelHeight
        o.width = width; o.height = height; o.fixed = fixed
        o.left = left; o.right = right; o.bottom = bottom; o.top = top
        o.drawn = drawn
        return o
    }

    private fun clearBounds() { left = 0.0; right = 0.0; bottom = 0.0; top = 0.0; view = null }

    internal fun clean() {
        strokes.clear()
        all.forEach { it.stroke = null }
        drawn = 0; overfull = false
    }

    internal fun setScreen(w: Double, h: Double) { width = w; height = h; fixed = true; view = null }

    /** Turtle [n], hatched at home if there was none; every number up to it exists too. */
    internal fun turtle(n: Int): LogoTurtle {
        while (all.size <= n) all += LogoTurtle(all.size)
        return all[n]
    }

    private fun reach(x: Double, y: Double) {
        if (x < left) left = x
        if (x > right) right = x
        if (y < bottom) bottom = y
        if (y > top) top = y
    }

    /** Whether there is room for [points] more. */
    private fun count(points: Int = 1): Boolean {
        if (!overfull) drawn += points
        if (drawn <= MAX_POINTS) return true
        if (!quiet) throw tooLarge()
        overfull = true
        return false
    }

    internal fun tooLarge() = LogoError("the drawing has more than ${"%,d".format(MAX_POINTS)} points, so it was stopped (clean starts a fresh one)")

    /** Take [t] in a straight line to [x], [y], drawing if its pen is down, arriving at time [t1]. */
    internal fun move(t: LogoTurtle, x: Double, y: Double, t0: Double, t1: Double) {
        t.x0 = t.x; t.y0 = t.y; t.h0 = t.heading; t.t0 = t0; t.t1 = t1
        t.drawing = t.penDown
        if (t.penDown && count()) {
            val s = t.stroke
            val on = if (s != null && s.endsAt(t.x, t.y) && s.color === t.color && s.size == t.penSize) s
                else LogoStroke(t, t.color, t.penSize).also { it.add(t.x, t.y); strokes += it; t.stroke = it }
            on.add(x, y)
        }
        t.outline?.let { if (count()) it += x to y }
        t.x = x; t.y = y
        reach(x, y)
    }

    /** `fd`: [distance] along the heading, minding the edge. */
    internal fun forward(t: LogoTurtle, distance: Double, t0: Double, t1: Double) {
        val dx = sinDegrees(t.heading)
        val dy = cosDegrees(t.heading)
        if (edge == LogoEdge.WINDOW) return move(t, t.x + dx * distance, t.y + dy * distance, t0, t1)
        val w = width / 2
        val h = height / 2
        if (edge == LogoEdge.FENCE) {
            val x = t.x + dx * distance
            val y = t.y + dy * distance
            if (abs(x) > w + 1e-9 || abs(y) > h + 1e-9) throw LogoError("Turtle out of bounds")
            return move(t, x, y, t0, t1)
        }
        var remaining = abs(distance)
        val ux = if (distance < 0) -dx else dx
        val uy = if (distance < 0) -dy else dy
        if (remaining / min(width, height) > 10_000) throw LogoError("that is more than 10,000 times round the screen")
        while (remaining > 0) {
            val toX = if (ux > 0) (w - t.x) / ux else if (ux < 0) (-w - t.x) / ux else Double.POSITIVE_INFINITY
            val toY = if (uy > 0) (h - t.y) / uy else if (uy < 0) (-h - t.y) / uy else Double.POSITIVE_INFINITY
            val run = max(0.0, min(toX, toY))
            if (run >= remaining) { move(t, t.x + ux * remaining, t.y + uy * remaining, t0, t1); return }
            move(t, t.x + ux * run, t.y + uy * run, t0, t1)
            remaining -= run
            // Off one edge and on at the other, without drawing the way across.
            if (toX <= toY) t.x = if (ux > 0) -w else w
            if (toY <= toX) t.y = if (uy > 0) -h else h
            t.x0 = t.x; t.y0 = t.y
            t.stroke = null
        }
    }

    internal fun turn(t: LogoTurtle, heading: Double, t0: Double, t1: Double) {
        t.x0 = t.x; t.y0 = t.y; t.t0 = t0; t.t1 = t1
        t.drawing = false
        // Turned the way it was told, so rt 350 goes the long way round.
        t.h0 = t.heading
        t.heading = heading.mod(360.0)
        t.h0 = t.heading - (heading - t.h0)
    }

    /** `arc`: [angle] degrees of a circle of [radius] around the turtle, clockwise from its heading. */
    internal fun arc(t: LogoTurtle, angle: Double, radius: Double) {
        if (!t.penDown) return
        val sweep = angle.coerceIn(-360.0, 360.0)
        val pieces = max(1, ceil(abs(sweep) / 45.0).toInt())
        if (!count(pieces)) return
        val step = sweep / pieces
        val k = 4.0 / 3.0 * tan(step * PI / 180.0 / 4.0) * radius
        val f = FLine()
        fun px(a: Double) = t.x + radius * sinDegrees(a)
        fun py(a: Double) = -(t.y + radius * cosDegrees(a))
        f.moveTo(px(t.heading), py(t.heading))
        for (i in 0 until pieces) {
            val a = t.heading + step * i
            val b = a + step
            f.cubicTo(px(a) + k * cosDegrees(a), py(a) + k * sinDegrees(a), px(b) - k * cosDegrees(b), py(b) - k * sinDegrees(b), px(b), py(b))
        }
        f.color = t.color; f.thickness = t.penSize
        strokes += LogoStroke(t, t.color, t.penSize, made = f)
        for (a in 0..8) reach(t.x + radius * sinDegrees(t.heading + sweep * a / 8), t.y + radius * cosDegrees(t.heading + sweep * a / 8))
    }

    /** `label`: [text] with its left end at the turtle. */
    internal fun label(t: LogoTurtle, text: String) {
        val lines = text(text, t.x, -t.y + labelHeight * 0.33, labelHeight, t.color)
        if (!count(20 * lines.size)) return
        lines.forEach { strokes += LogoStroke(t, t.color, 1.0, made = it) }
        reach(t.x + text.length * labelHeight * 0.55, t.y)
    }

    /** Fill what [t] walked round since its outline began, under everything drawn since [at]. */
    internal fun fill(t: LogoTurtle, points: List<Pair<Double, Double>>, color: Vector4f, at: Int) {
        if (points.size < 3) return
        val s = LogoStroke(t, color, 0.0, fill = color)
        points.forEach { s.add(it.first, it.second) }
        strokes.add(at.coerceAtMost(strokes.size), s)
    }

    // ---- as FLines ----

    /** Everything drawn so far, y down, in the order it was drawn. The lines are the box's own to change. */
    fun lines(): List<FLine> = strokes.map { it.line().copy() }

    /** What turtle [number] alone has drawn. */
    fun lines(number: Int): List<FLine> = strokes.filter { it.turtle.number == number }.map { it.line().copy() }

    /** How many pixels across the picture is: one for each unit of the sheet, with its longer side kept between 200 and 600. */
    internal val panelWidth: Double get() = width * (max(width, height).coerceIn(200.0, 600.0) / max(width, height))

    /** The view: `left, top, width, height` with y down, at least the sheet and as much more as has been reached. */
    internal fun view(room: Double): DoubleArray {
        val aspect = width / height
        val v = view ?: doubleArrayOf(-width / 2, -height / 2, width, height).also { view = it }
        if (fixed) return v
        val l = v[0]; val r = v[0] + v[2]; val t = v[1]; val b = v[1] + v[3]
        if (left < l || right > r || -top < t || -bottom > b) {
            val nl = if (left < l) left - (r - left) * room else l
            val nr = if (right > r) right + (right - l) * room else r
            val nt = if (-top < t) -top - (b + top) * room else t
            val nb = if (-bottom > b) -bottom + (-bottom - t) * room else b
            val w = max(nr - nl, (nb - nt) * aspect)
            val h = w / aspect
            v[0] = (nl + nr) / 2 - w / 2; v[1] = (nt + nb) / 2 - h / 2; v[2] = w; v[3] = h
        }
        return v
    }

    /** The picture at time [now]: the drawing, with each moving turtle part of the way along, and the turtles themselves. */
    internal fun picture(now: Double, v: DoubleArray): List<FLine> {
        val out = ArrayList<FLine>(strokes.size + all.size * 2 + 1)
        background?.let { c -> out += FLine().moveTo(v[0], v[1]).lineTo(v[0] + v[2], v[1]).lineTo(v[0] + v[2], v[1] + v[3]).lineTo(v[0], v[1] + v[3]).close().also { it.filled = true; it.stroked = false; it.color = c } }
        // A sheet of a chosen size has edges worth seeing.
        if (fixed && background == null) out += FLine().moveTo(v[0], v[1]).lineTo(v[0] + v[2], v[1]).lineTo(v[0] + v[2], v[1] + v[3]).lineTo(v[0], v[1] + v[3]).close().also { it.color = vec(0.3, 0.3, 0.35, 1.0); it.thickness = 1.0 }
        val scale = v[2] / panelWidth
        for (s in strokes) {
            val t = s.turtle
            val f = if (t.drawing && t.stroke === s) t.progress(now) else 1.0
            out += if (f < 1.0) s.line(t.x0 + (t.x - t.x0) * f, t.y0 + (t.y - t.y0) * f) else s.line()
        }
        for (t in all) {
            val f = t.progress(now)
            val x = t.x0 + (t.x - t.x0) * f
            val y = t.y0 + (t.y - t.y0) * f
            val placedX = if (f >= 1.0) t.x else x
            val placedY = if (f >= 1.0) t.y else y
            if (t.visible) out += glyph(placedX, placedY, if (f >= 1.0) t.heading else t.h0 + (t.heading - t.h0) * f, scale, t.color)
            val words = logoPrint(t.said)
            if (words.isNotEmpty()) out += bubble(words, placedX, -placedY, scale, t.color)
        }
        note?.let { out += text(it, v[0] + 8 * scale, v[1] + v[3] - 8 * scale, 12.0 * scale, vec(0.6, 0.63, 0.67, 1.0)) }
        return out
    }

    private fun glyph(x: Double, y: Double, heading: Double, scale: Double, c: Vector4f): List<FLine> {
        val s = sinDegrees(heading) * scale
        val k = cosDegrees(heading) * scale
        fun at(across: Double, along: Double) = vec(x + across * k + along * s, -(y - across * s + along * k))
        fun shape() = FLine().moveTo(at(0.0, 9.0)).lineTo(at(5.0, -5.0)).lineTo(at(0.0, -2.5)).lineTo(at(-5.0, -5.0)).close()
        return filledAndOutlined(::shape, vec(c.x, c.y, c.z, 0.35), c, 1.2)
    }

    private fun filledAndOutlined(shape: () -> FLine, inside: Vector4f, edge: Vector4f, size: Double) = listOf(
        shape().also { it.filled = true; it.stroked = false; it.color = inside },
        shape().also { it.color = edge; it.thickness = size },
    )

    private fun bubble(words: String, x: Double, y: Double, scale: Double, c: Vector4f): List<FLine> {
        val size = 11.0 * scale
        val left = x + 12 * scale
        val base = y - 12 * scale
        val wide = words.length * size * 0.5 + 10 * scale
        val high = size * 1.5
        fun box() = FLine().moveTo(left, base).lineTo(left, base - high).lineTo(left + wide, base - high).lineTo(left + wide, base)
            .lineTo(left + 8 * scale, base).lineTo(x + 6 * scale, y - 6 * scale).lineTo(left, base).close()
        return filledAndOutlined(::box, vec(0.05, 0.05, 0.07, 0.9), c, 1.0) + text(words, left + 5 * scale, base - size * 0.45, size, c)
    }

    private fun text(words: String, x: Double, y: Double, size: Double, c: Vector4f): List<FLine> = runCatching {
        layoutText(words, Typefaces.field(size)).toFLines(color = c, thickness = 0.0, filled = true, stroked = false)
            .map { line -> line.transform { p -> vec(p.x + x, p.y + y, p.z) } }
    }.getOrElse { emptyList() }

    private companion object { const val MAX_POINTS = 400_000 }
}

/** Logo's sixteen numbered pens, and what `setpc` and `setbg` accept. */
internal object LogoColors {
    val palette: List<Pair<String, Vector4f>> = listOf(
        "black" to vec(0.0, 0.0, 0.0, 1.0), "blue" to vec(0.25, 0.45, 1.0, 1.0), "green" to vec(0.2, 0.9, 0.3, 1.0), "cyan" to vec(0.2, 0.9, 0.95, 1.0),
        "red" to vec(1.0, 0.25, 0.2, 1.0), "magenta" to vec(1.0, 0.35, 0.95, 1.0), "yellow" to vec(1.0, 0.92, 0.25, 1.0), "white" to vec(0.95, 0.95, 0.95, 1.0),
        "brown" to vec(0.61, 0.38, 0.23, 1.0), "tan" to vec(0.77, 0.53, 0.32, 1.0), "forest" to vec(0.39, 0.64, 0.25, 1.0), "aqua" to vec(0.47, 0.73, 0.73, 1.0),
        "salmon" to vec(1.0, 0.58, 0.47, 1.0), "purple" to vec(0.63, 0.38, 0.86, 1.0), "orange" to vec(1.0, 0.64, 0.1, 1.0), "grey" to vec(0.6, 0.6, 0.6, 1.0),
    )

    /** A pen number, a color's name, or `[red green blue]` out of 100. */
    fun of(v: Any): Vector4f {
        if (v is LogoList) {
            if (v.size < 3) throw BadInput(v, "a color is [red green blue], each out of 100")
            fun c(i: Int) = ((v[i] as? Double) ?: logoParseNumber(v[i].toString()) ?: throw BadInput(v)).coerceIn(0.0, 100.0) / 100.0
            return vec(c(0), c(1), c(2), 1.0)
        }
        val n = v as? Double ?: logoParseNumber(v.toString())
        if (n != null) return palette[Math.floorMod(n.toInt(), palette.size)].second
        val name = v.toString().lowercase().let { if (it == "gray") "grey" else it }
        return palette.firstOrNull { it.first == name }?.second ?: throw BadInput(v, "the colors with names are ${palette.joinToString(" ") { it.first }}")
    }

    /** The full-strength color at [degrees] round the color wheel, as a Logo list. */
    fun hue(degrees: Double): LogoList {
        val h = degrees.mod(360.0) / 60.0
        // Triangles a third of a turn apart, clipped: red peaks at 0, green at 120, blue at 240.
        fun peak(at: Double): Double { val d = abs(((h - at) + 3.0).mod(6.0) - 3.0); return (100.0 * (2.0 - d)).coerceIn(0.0, 100.0) }
        return LogoList(listOf(peak(0.0), peak(2.0), peak(4.0)))
    }
}

internal fun distance(x: Double, y: Double) = hypot(x, y)
