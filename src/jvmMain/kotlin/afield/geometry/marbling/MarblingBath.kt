/**
 * A marbling bath: drops, combs and swirls kept in order, drawn as layers of filled [FLine]s.
 *
 * ```kotlin
 * val bath = marbling(400, 300, paper = hexColor("#f4ead5")) {
 *     sprinkle(60, radius = 18.0, colors = [hexColor("#1d3557"), hexColor("#c1121f")])
 *     comb(vec(0, 40), spacing = 20.0)
 * }
 * showPlane(bath.lines(), window = bath.sheet, width = 800, height = 600, padding = 0.0)
 * ```
 *
 * The steps are a plain list. Change one, remove one or put one in the middle and ask for [MarblingBath.lines] again.
 *
 * Two facts make this work. Later ink pushes earlier ink aside, so painting the drops in the order they
 * fell shows the bath as it is. And a map that is continuous both ways never makes two outlines cross, so
 * for a plotter [MarblingBath.outlines] only has to remove what a shape laid on with [MarblingBath.ink] covers.
 *
 * Tests: `MarblingTest`.
 */

package afield.geometry.marbling

import afield.app.protocol.Rect
import afield.geometry.path.FLine
import afield.geometry.path.MapPoint
import afield.geometry.path.PlaneCurve
import afield.geometry.path.java2d.FLinesAndJavaShapes
import afield.geometry.path.tracedLoop
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.rect
import afield.graphics.render.stroked
import afield.graphics.render.thickness
import afield.math.linalg.Vec2
import afield.math.linalg.Vec3
import afield.math.linalg.Vec4
import afield.math.linalg.vec
import afield.media.image.Img
import afield.media.image.averagedPixels
import afield.media.image.sampleBilinear
import java.awt.geom.Area
import java.awt.geom.Rectangle2D
import java.util.stream.IntStream
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.random.asJavaRandom

/**
 * Any filled line laid on the bath as ink: lettering, a drawn stroke, a leaf.
 *
 * It covers what is under it and pushes nothing aside, as a very thin film would.
 *
 * @property line the shape, in the sheet's coordinates.
 * @property color its colour.
 */
data class InkShape(val line: FLine, override val color: Vec4) : MarblingMap, Ink {
    override fun push(p: MapPoint) {}
    override fun pull(p: MapPoint): Boolean = true
}

/** Start a [MarblingBath] of [width] by [height] and run [block] on it. */
fun marbling(width: Number, height: Number, paper: Vec4 = vec(0.96, 0.93, 0.86, 1.0), block: MarblingBath.() -> Unit = {}): MarblingBath =
    MarblingBath(width.toDouble(), height.toDouble(), paper).apply(block)

/**
 * The bath: a sheet of [width] by [height], and what has been done to the ink on it. Y runs down, as on screen.
 *
 * @property width the sheet's width.
 * @property height the sheet's height.
 * @property paper the colour of the bare sheet.
 */
class MarblingBath(val width: Double, val height: Double, var paper: Vec4) {
    /** Everything done so far, in order. Edit it freely. */
    val steps = ArrayList<MarblingMap>()

    /** The sheet's rectangle, for `showPlane(window = ...)`. */
    val sheet: Rect get() = Rect(0.0, 0.0, width, height)

    /** Add any map. */
    fun add(step: MarblingMap): MarblingBath {
        steps += step
        return this
    }

    /** One drop of ink; see [Drop]. */
    fun drop(x: Number, y: Number, radius: Number, color: Vec4): MarblingBath = add(Drop(vec(x, y), radius.toDouble(), color))

    /**
     * Drop after drop in the same place, taking the [colors] in turn: the rings of suminagashi.
     *
     * Every ring gets the same width by letting each drop be a little larger than the last.
     *
     * @param x the centre.
     * @param y the centre.
     * @param count how many drops.
     * @param radius the outermost ring's radius when all have fallen.
     * @param colors one colour per drop, repeated as needed.
     */
    fun rings(x: Number, y: Number, count: Int, radius: Number, colors: List<Vec4>): MarblingBath {
        val step = radius.toDouble() / count
        // after k drops of radius r_i the first is sqrt(sum r_i²) out, so equal rings need r_k² = step² (2k + 1).
        // The last to fall ends up in the middle, so the widest rings of area go down first.
        for (k in count - 1 downTo 0) add(Drop(vec(x, y), step * sqrt(2.0 * k + 1.0), colors[(count - 1 - k) % colors.size]))
        return this
    }

    /**
     * Flick [count] drops from a brush, at random places on and around the sheet.
     *
     * @param count how many drops.
     * @param radius their typical radius.
     * @param colors chosen from at random.
     * @param variety how much the sizes differ; 0 makes them all the same.
     * @param seed the same seed gives the same drops.
     * @param margin how far beyond the sheet drops may land, so combing has ink to bring in.
     */
    fun sprinkle(
        count: Int, radius: Number, colors: List<Vec4>, variety: Number = 0.45, seed: Int = steps.size,
        margin: Number = 0.15 * maxOf(width, height),
    ): MarblingBath {
        val random = Random(seed)
        val normal = random.asJavaRandom()
        val beyond = margin.toDouble()
        repeat(count) {
            val x = -beyond + random.nextDouble() * (width + 2 * beyond)
            val y = -beyond + random.nextDouble() * (height + 2 * beyond)
            drop(x, y, radius.toDouble() * exp(variety.toDouble() * normal.nextGaussian().coerceIn(-2.5, 2.5)), colors[random.nextInt(colors.size)])
        }
        return this
    }

    /** One tine drawn right across the bath through ([x], [y]), dragging the ink under it by [shift]; see [Comb]. */
    fun tine(x: Number, y: Number, shift: Vec2, width: Number = 9.0): MarblingBath =
        add(Comb(shift, null, width.toDouble(), vec(x, y)))

    /**
     * A comb drawn across the bath, dragging the ink under each tine by [shift]; see [Comb].
     *
     * @param shift the direction of the stroke and how far it drags the ink.
     * @param spacing the distance between tines.
     * @param width how far from a tine its pull has halved.
     * @param offset moves the tines sideways, as a fraction of [spacing]. `0.5` puts each where the gaps were.
     * @param sway how far the tines weave to either side as the comb travels; see [wavyComb].
     * @param swayLength the distance from one crest of that weave to the next.
     * @param swayPhase where the weave starts, in turns.
     */
    fun comb(
        shift: Vec2, spacing: Number, width: Number = spacing.toDouble() / 5.0, offset: Number = 0.0,
        sway: Number = 0.0, swayLength: Number = 100.0, swayPhase: Number = 0.0,
    ): MarblingBath {
        val length = shift.length().toDouble().coerceAtLeast(1e-12)
        val aside = offset.toDouble() * spacing.toDouble() / length
        val comb = Comb(shift, spacing.toDouble(), width.toDouble(), vec(-shift.y * aside, shift.x * aside))
        return add(if (sway.toDouble() == 0.0) comb else wavyComb(comb, sway.toDouble(), swayLength.toDouble(), swayPhase.toDouble()))
    }

    /** A comb drawn one way and then back with its tines in the gaps: the zigzag marblers call gel-git, "come and go". */
    fun thereAndBack(shift: Vec2, spacing: Number, width: Number = spacing.toDouble() / 5.0): MarblingBath {
        comb(shift, spacing, width)
        return comb(vec(-shift.x, -shift.y), spacing, width, offset = 0.5)
    }

    /** Turn the ink about ([x], [y]) by [angle] radians; see [Swirl]. */
    fun swirl(x: Number, y: Number, angle: Number, radius: Number): MarblingBath =
        add(Swirl(vec(x, y), angle.toDouble(), radius.toDouble()))

    /** Draw a stick through the ink along [path]; see [Stylus]. */
    fun stylus(path: List<Vec2>, radius: Number = 14.0, drag: Number = 0.6): MarblingBath =
        add(Stylus(path, radius.toDouble(), drag.toDouble()))

    /** Lay a filled line on the bath as ink; see [InkShape]. */
    fun ink(line: FLine, color: Vec4 = line.color): MarblingBath = add(InkShape(line, color))

    /** The first [count] steps as a bath of their own, for stepping through how a sheet was made. */
    fun upTo(count: Int): MarblingBath = MarblingBath(width, height, paper).also { it.steps += steps.take(count) }

    private fun layer(index: Int, all: List<MarblingMap>, tolerance: Double, maxPieces: Int, within: Rect): FLine {
        val step = all[index]
        val line = if (step is Drop) {
            val r = step.radius
            val cx = step.center.x.toDouble()
            val cy = step.center.y.toDouble()
            val circle = PlaneCurve { t, p ->
                val a = 2 * PI * t
                p.x = cx + r * cos(a)
                p.y = cy + r * sin(a)
                p.dx = -2 * PI * r * sin(a)
                p.dy = 2 * PI * r * cos(a)
            }
            tracedLoop(circle, MarblingSequence(all.subList(index + 1, all.size)), tolerance, maxPieces, 6, within)
        } else (step as InkShape).line.marbled(all.subList(index + 1, all.size), tolerance, maxPieces)
        line.color = (step as Ink).color
        return line
    }

    private fun layers(tolerance: Double, maxPieces: Int, within: Rect = sheet): List<FLine> {
        val all = steps.toList()
        val inks = all.indices.filter { all[it] is Ink }
        return IntStream.range(0, inks.size).parallel().mapToObj { layer(inks[it], all, tolerance, maxPieces, within) }.toList().filter {
            val b = it.fast2DBounds()
            b.x < within.x + within.w && b.y < within.y + within.h && b.x + b.w > within.x && b.y + b.h > within.y
        }
    }

    /**
     * The sheet as filled lines, the paper first and the latest ink last, cut off at its edges.
     *
     * @param tolerance how far an outline may stray from the true curve. Smaller is smoother close up and
     *   makes more points; there is no resolution to run out of.
     * @param maxPieces the most cubics a drop's outline may take.
     * @param within the part of the sheet to draw, for looking closely at a corner with a small [tolerance]
     *   without working out the rest as finely.
     */
    fun lines(tolerance: Double = 0.08, maxPieces: Int = 6000, within: Rect = sheet): List<FLine> {
        val background = FLine().rect(within).also { it.color = paper }
        return (listOf(background) + layers(tolerance, maxPieces, within).map { trimmed(it, within, tolerance) }.filter { it.nodes.size > 2 }).onEach {
            it.filled = true
            it.stroked = false
        }
    }

    /**
     * A piece of the sheet as filled lines, to lay beside other pieces without a line showing where they meet: the
     * glyphs of a font, or the tiles of a wall. Draw the pieces from left to right and from the top down.
     *
     * The edge of a shape is blurred over a pixel, and pieces cut with [lines] show it twice over. Whatever is behind
     * them comes through where two meet, so this piece runs on by [lap] past its right and bottom edges, and the next one
     * covers that. And where one ink lies on another, both are blurred at the cut and the lower one comes through, so
     * for half of [lap] inside the left and top edges an ink is left out where a later one covers it.
     *
     * @param piece the part of the sheet to cut.
     * @param lap how far to run on, in the sheet's units: two pixels at the smallest size it will be drawn.
     * @param tolerance how far an outline may stray from the true curve.
     */
    fun tile(piece: Rect, lap: Double, tolerance: Double = 0.08): List<FLine> {
        require(lap > 0.0) { "a tile needs a lap above 0, got $lap" }
        val whole = Rect(piece.x, piece.y, piece.w + lap, piece.h + lap)
        val edge = Area(Rectangle2D.Double(whole.x, whole.y, whole.w, lap / 2))
        edge.add(Area(Rectangle2D.Double(whole.x, whole.y, lap / 2, whole.h)))
        val covered = Area()
        return lines(tolerance, within = whole).asReversed().mapNotNull { line ->
            val ink = Area(FLinesAndJavaShapes.flineToJavaShape_notThickened(line))
            val seen = Area(ink).also { it.subtract(covered) }
            ink.intersect(edge)
            covered.add(ink)
            if (seen.isEmpty) null else FLinesAndJavaShapes.javaShapeToFLine(seen).also { it.properties.putAll(line.properties) }
        }.asReversed()
    }

    /**
     * Every outline as a pen stroke in its ink's colour, cut off at the edge of the sheet. No two cross: drops push
     * each other aside, and what a shape laid on with [ink] covers is left out.
     *
     * @param thickness the pen's width.
     * @param tolerance how far an outline may stray from the true curve.
     */
    fun outlines(thickness: Double = 0.7, tolerance: Double = 0.08): List<FLine> {
        val all = steps.toList()
        val inks = all.indices.filter { all[it] is Ink }
        val drawn = IntStream.range(0, inks.size).parallel().mapToObj { layer(inks[it], all, tolerance, 6000, sheet) }.toList()
        // a shape hides what went down before it; a drop hides nothing, having pushed it aside
        val covers = inks.indices.filter { all[inks[it]] is InkShape }.map { it to Inside(drawn[it]) }
        return drawn.indices.flatMap { i ->
            var strokes = drawn[i].pieces()
            for ((k, cover) in covers) if (k > i) strokes = strokes.flatMap { cover.uncovered(it) }
            strokes.flatMap { clipToSheet(it) }.onEach { it.properties.putAll(drawn[i].properties) }
        }.onEach {
            it.filled = false
            it.stroked = true
            it.thickness = thickness
        }
    }

    /**
     * A filled line cut to the sheet. What lies outside is flattened onto the nearest edge, which leaves the
     * fill inside as it was; pieces wholly inside stay cubics, and one that crosses the edge becomes straight pieces
     * within [tolerance] of it.
     */
    private fun trimmed(line: FLine, within: Rect, tolerance: Double): FLine {
        val x0 = within.x
        val y0 = within.y
        val x1 = x0 + within.w
        val y1 = y0 + within.h
        fun inside(p: Vec3) = p.x >= x0 && p.y >= y0 && p.x <= x1 && p.y <= y1
        val b = line.fast2DBounds()
        if (b.x >= x0 && b.y >= y0 && b.x + b.w <= x1 && b.y + b.h <= y1) return line
        val out = FLine()
        fun go(x: Double, y: Double, start: Boolean = false) {
            val q = vec(x.coerceIn(x0, x1), y.coerceIn(y0, y1), 0.0)
            if (start) {
                out.moveTo(q)
                return
            }
            val last = out.nodes.last()
            val p = out.endPointOf(out.nodes.size - 1)
            if (last is FLine.LineTo) {
                // wandering up and down one edge encloses nothing, so only where it ends matters
                val o = out.endPointOf(out.nodes.size - 2)
                if ((q.x == p.x && p.x == o.x && (q.x == x0.toFloat() || q.x == x1.toFloat())) ||
                    (q.y == p.y && p.y == o.y && (q.y == y0.toFloat() || q.y == y1.toFloat()))) {
                    last.to = q
                    return
                }
            }
            if (last is FLine.Close || p.distance(q) > 1e-6f) out.lineTo(q)
        }
        fun straight(ax: Double, ay: Double, bx: Double, by: Double) {
            // between the lines through the sheet's edges, moving to the nearest edge keeps a straight line straight
            val cuts = doubleArrayOf((x0 - ax) / (bx - ax), (x1 - ax) / (bx - ax), (y0 - ay) / (by - ay), (y1 - ay) / (by - ay))
            cuts.sort()
            for (t in cuts) if (t > 0.0 && t < 1.0) go(ax + (bx - ax) * t, ay + (by - ay) * t)
            go(bx, by)
        }
        for (i in line.nodes.indices) {
            val node = line.nodes[i]
            if (node is FLine.MoveTo) {
                go(node.to.x.toDouble(), node.to.y.toDouble(), start = true)
                continue
            }
            val a = line.endPointOf(i - 1)
            val c = line.endPointOf(i)
            if (node is FLine.CubicTo) {
                if (inside(a) && inside(c) && inside(node.c1) && inside(node.c2)) {
                    out.cubicTo(node.c1, node.c2, c)
                    continue
                }
                var x = a.x.toDouble()
                var y = a.y.toDouble()
                fun bend(p: Vec3, q: Vec3, r: Vec3) = hypot(p.x - 2.0 * q.x + r.x, p.y - 2.0 * q.y + r.y)
                val bent = 6 * max(bend(a, node.c1, node.c2), bend(node.c1, node.c2, c))
                val pieces = ceil(sqrt(bent / (8 * tolerance))).coerceIn(8.0, 400.0).toInt()
                for (k in 1..pieces) {
                    val t = k / pieces.toDouble()
                    val u = 1 - t
                    val nx = u * u * u * a.x + 3 * u * u * t * node.c1.x + 3 * u * t * t * node.c2.x + t * t * t * c.x
                    val ny = u * u * u * a.y + 3 * u * u * t * node.c1.y + 3 * u * t * t * node.c2.y + t * t * t * c.y
                    straight(x, y, nx, ny)
                    x = nx
                    y = ny
                }
            } else straight(a.x.toDouble(), a.y.toDouble(), c.x.toDouble(), c.y.toDouble())
            if (node is FLine.Close) out.close()
        }
        out.properties.putAll(line.properties)
        return out
    }

    /** The stretches of a closed line inside the sheet, as open strokes where the edge cuts them. */
    private fun clipToSheet(line: FLine): List<FLine> {
        val b = line.fast2DBounds()
        if (b.x >= 0.0 && b.y >= 0.0 && b.x + b.w <= width && b.y + b.h <= height) return listOf(line)
        if (b.x > width || b.y > height || b.x + b.w < 0.0 || b.y + b.h < 0.0) return emptyList()
        val out = ArrayList<FLine>()
        var pen: FLine? = null
        var at = vec(0.0, 0.0)
        fun inside(x: Double, y: Double) = x in 0.0..width && y in 0.0..height
        fun cut(from: Vec2, to: Vec2): Vec2 {
            // from is inside and to is not
            var t = 1.0
            val dx = (to.x - from.x).toDouble()
            val dy = (to.y - from.y).toDouble()
            if (to.x < 0) t = minOf(t, -from.x / dx)
            if (to.x > width) t = minOf(t, (width - from.x) / dx)
            if (to.y < 0) t = minOf(t, -from.y / dy)
            if (to.y > height) t = minOf(t, (height - from.y) / dy)
            return vec(from.x + dx * t, from.y + dy * t)
        }
        line.uniform_linearize(8) { p, instr ->
            val next = vec(p.x, p.y)
            if (instr < 0) pen = null else {
                val a = inside(at.x.toDouble(), at.y.toDouble())
                val c = inside(next.x.toDouble(), next.y.toDouble())
                if (a && pen == null) pen = FLine().moveTo(at).also { out += it }
                if (a && c) pen!!.lineTo(next)
                if (a && !c) { pen!!.lineTo(cut(at, next)); pen = null }
                if (!a && c) pen = FLine().moveTo(cut(next, at)).lineTo(next).also { out += it }
            }
            at = next
        }
        return out
    }

    /**
     * The sheet as pixels, found by carrying each pixel back through the steps to the ink it came from.
     *
     * Give it a [photo] and that takes the place of the bare paper, stretched over the sheet: comb it, swirl
     * it, drop ink into it.
     *
     * @param pixelWidth how many pixels across; the height follows the sheet's shape.
     * @param photo what the bath starts as, or null for [paper].
     * @param samples each pixel averages `samples * samples` points, which smooths the edges.
     */
    fun raster(pixelWidth: Int, photo: Img? = null, samples: Int = 2): Img {
        val pixelHeight = (pixelWidth * height / width).toInt().coerceAtLeast(1)
        val all = steps.toTypedArray()
        val shapes = all.map { (it as? InkShape)?.let { s -> Inside(s.line) } }
        val scale = width / pixelWidth
        return averagedPixels(pixelWidth, pixelHeight, 3, samples) { px, py, p, sum ->
            p.x = px * scale
            p.y = py * scale
            var ink: Vec4? = null
            for (k in all.indices.reversed()) {
                val step = all[k]
                if (shapes[k]?.contains(p.x, p.y) == true || !step.pull(p)) {
                    ink = (step as? Ink)?.color ?: paper
                    break
                }
            }
            if (ink == null && photo != null) {
                val x = p.x / width * photo.width - 0.5
                val y = p.y / height * photo.height - 0.5
                for (c in 0..2) sum[c] += photo.sampleBilinear(x, y, c)
            } else {
                val c = ink ?: paper
                sum[0] += c.x
                sum[1] += c.y
                sum[2] += c.z
            }
        }
    }
}

/** Even-odd containment in a line's filled shape, holes and all. */
internal class Inside(line: FLine) {
    internal val edges = ArrayList<DoubleArray>()
    internal val bounds = line.fast2DBounds()

    init {
        var sx = 0.0
        var sy = 0.0
        var px = 0.0
        var py = 0.0
        fun edge(ax: Double, ay: Double, bx: Double, by: Double) {
            if (ay != by) edges += doubleArrayOf(ax, ay, bx, by)
        }
        line.uniform_linearize(12) { p, instr ->
            val x = p.x.toDouble()
            val y = p.y.toDouble()
            if (instr < 0) {
                edge(px, py, sx, sy)
                sx = x
                sy = y
            } else edge(px, py, x, y)
            px = x
            py = y
        }
        edge(px, py, sx, sy)
    }

    /** The edges that reach into each of a stack of horizontal strips, so a question only looks at those beside it. */
    private val strips = Array((edges.size / 8).coerceIn(1, 2000)) { ArrayList<DoubleArray>() }.also { strips ->
        for (e in edges) for (k in strip(minOf(e[1], e[3]), strips.size)..strip(maxOf(e[1], e[3]), strips.size)) strips[k] += e
    }

    private fun strip(y: Double, count: Int) = ((y - bounds.y) / bounds.h * count).toInt().coerceIn(0, count - 1)

    fun contains(x: Double, y: Double): Boolean {
        if (x < bounds.x || y < bounds.y || x > bounds.x + bounds.w || y > bounds.y + bounds.h) return false
        var inside = false
        for (e in strips[strip(y, strips.size)]) if ((e[1] > y) != (e[3] > y) && x < e[0] + (y - e[1]) / (e[3] - e[1]) * (e[2] - e[0])) inside = !inside
        return inside
    }

    /** Where the straight piece from ([ax], [ay]) to ([bx], [by]) crosses the outline, as fractions of it. */
    private fun crossings(ax: Double, ay: Double, bx: Double, by: Double, found: (Double) -> Unit) {
        if (maxOf(ax, bx) < bounds.x || maxOf(ay, by) < bounds.y || minOf(ax, bx) > bounds.x + bounds.w || minOf(ay, by) > bounds.y + bounds.h) return
        for (k in strip(minOf(ay, by), strips.size)..strip(maxOf(ay, by), strips.size)) for (e in strips[k]) {
            val ex = e[2] - e[0]
            val ey = e[3] - e[1]
            val across = (bx - ax) * ey - (by - ay) * ex
            if (across == 0.0) continue
            val t = ((e[0] - ax) * ey - (e[1] - ay) * ex) / across
            val u = ((e[0] - ax) * (by - ay) - (e[1] - ay) * (bx - ax)) / across
            if (t in 0.0..1.0 && u in 0.0..1.0) found(t)
        }
    }

    /** The stretches of [line] outside this shape, their cubics cut where the outline crosses them. */
    fun uncovered(line: FLine): List<FLine> {
        val b = line.fast2DBounds()
        if (b.x > bounds.x + bounds.w || b.y > bounds.y + bounds.h || b.x + b.w < bounds.x || b.y + b.h < bounds.y) return listOf(line)
        val out = ArrayList<FLine>()
        var pen: FLine? = null
        var whole = true
        for (i in line.nodes.indices) {
            val node = line.nodes[i]
            if (node is FLine.MoveTo) continue
            val a = line.endPointOf(i - 1)
            val d = line.endPointOf(i)
            if (node is FLine.Close && a.x == d.x && a.y == d.y) continue
            val cubic = node as? FLine.CubicTo
            fun part(t: Double) = vec(a.x + (d.x - a.x) * t, a.y + (d.y - a.y) * t, 0.0)
            val p = if (cubic != null) arrayOf(a, cubic.c1, cubic.c2, d) else arrayOf(a, part(1 / 3.0), part(2 / 3.0), d)
            fun at(t: Double, axis: (Vec3) -> Float): Double {
                val s = 1 - t
                return s * s * s * axis(p[0]) + 3 * s * s * t * axis(p[1]) + 3 * s * t * t * axis(p[2]) + t * t * t * axis(p[3])
            }
            val cuts = arrayListOf(0.0, 1.0)
            val steps = if (cubic != null) 16 else 1
            for (k in 0 until steps) {
                val t0 = k / steps.toDouble()
                val t1 = (k + 1) / steps.toDouble()
                crossings(at(t0) { it.x }, at(t0) { it.y }, at(t1) { it.x }, at(t1) { it.y }) { cuts += t0 + (t1 - t0) * it }
            }
            cuts.sort()
            for (k in 1 until cuts.size) {
                val t0 = cuts[k - 1]
                val t1 = cuts[k]
                if (t1 - t0 < 1e-9) continue
                val mid = (t0 + t1) / 2
                if (contains(at(mid) { it.x }, at(mid) { it.y })) {
                    pen = null
                    whole = false
                    continue
                }
                if (pen == null) pen = FLine().moveTo(at(t0) { it.x }, at(t0) { it.y }).also { out += it }
                // the piece from t0 to t1 of a cubic, by blossoming
                fun blossom(u: Double, v: Double, w: Double, axis: (Vec3) -> Float): Double {
                    fun mix(a: Double, b: Double, t: Double) = a + (b - a) * t
                    val q = DoubleArray(4) { axis(p[it]).toDouble() }
                    val x = mix(q[0], q[1], u)
                    val y = mix(q[1], q[2], u)
                    val z = mix(q[2], q[3], u)
                    return mix(mix(x, y, v), mix(y, z, v), w)
                }
                if (cubic == null) pen.lineTo(at(t1) { it.x }, at(t1) { it.y }) else pen.cubicTo(
                    blossom(t0, t0, t1) { it.x }, blossom(t0, t0, t1) { it.y }, 0.0,
                    blossom(t0, t1, t1) { it.x }, blossom(t0, t1, t1) { it.y }, 0.0, at(t1) { it.x }, at(t1) { it.y }, 0.0,
                )
            }
        }
        if (whole) return listOf(line)
        // a closed line cut somewhere else runs on through its own start
        val first = out.firstOrNull()
        val start = line.endPointOf(0)
        if (out.size > 1 && pen != null && line.nodes.last() is FLine.Close && first!!.endPointOf(0).let { it.x == start.x && it.y == start.y }) {
            pen.nodes += first.nodes.drop(1)
            out.removeAt(0)
        }
        return out
    }
}
