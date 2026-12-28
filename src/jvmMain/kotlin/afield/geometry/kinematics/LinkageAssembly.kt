@file:afield.runtime.completion.CompletionCategory("Graphics")

/**
 * # A linkage you can build
 *
 * [Linkage.assemble] turns a machine drawn with lines into flat plates, pins and washers, stacked so that nothing hits anything as the
 * crank turns:
 *
 * ```kotlin
 * val built = machine.assemble(width = 12, thickness = 3)
 * println(built)                       // the plates from the back, and the pins with their lengths
 * lines(built.cutSheet(kerf = 0.2))    // every plate and spacer, laid out to cut
 * loop {
 *     val pose = machine.at(machine.angleAt(AnimationClock.nowSeconds() / 4))
 *     three { for (p in built.pieces) mesh(p.mesh, id = p.name, wireframe = false, style = ThreePartStyle.of(p.color), transform = p.at(pose)) }
 * }
 * ```
 *
 * Bars that make a rigid triangle become one plate, and so does a bar with a pen. Each plate lies in one layer, and a
 * pin goes straight up through the plates it joins, with a washer between neighbours and a spacer in any layer it only passes through.
 * It has a thin cap at each end. The fixed pivots are posts on a board behind the machine, or on one of two boards with [LinkageFrame.BOTH].
 *
 * The number of layers is the fewest there can be when [LinkageAssembly.isFewest] says so. A machine that cannot be stacked this way
 * is refused with [LinkageUnbuildable], which says which parts are in the way of which, and at what angle.
 *
 * On the page `y` goes down. In three dimensions it goes up, and layers come towards you, so the solid machine seen from the front looks
 * like the drawing.
 */
package afield.geometry.kinematics

import afield.ai.learning.pen.HersheyFont
import afield.geometry.mesh.TriMesh
import afield.geometry.mesh.saveStl
import afield.geometry.path.FLine
import afield.geometry.solid.manifold.Section
import afield.geometry.solid.manifold.Solid
import afield.graphics.render.circle
import afield.graphics.render.color
import afield.graphics.render.thickness
import afield.math.linalg.Matrix4d
import afield.math.linalg.Vec4
import java.io.File
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** One plate of a [LinkageAssembly]: a bar, or a wider piece with three or more pivots or a pen. */
class LinkagePlate internal constructor(
    /** The pivots it joins, as in `A–B`. */
    val name: String,
    /** Which layer it lies in, 1 at the back. */
    val layer: Int,
    /** The names of the pivots and pens on it. */
    val pivots: List<String>,
    /** The colour [Pose.drawing] gives the same bar. */
    val color: Vec4,
    internal val part: RigidPart,
) {
    /** The name and the layer. */
    override fun toString() = "$name in layer $layer"
}

/** One pin of a [LinkageAssembly], or a post when it stands on a board, or a pen when it reaches down to the back board. */
class LinkagePin internal constructor(
    /** The pivot it is at. */
    val pivot: String,
    /** The first and last layers it goes through; 0 is the back board and one more than the last layer is the front one. */
    val from: Int, val to: Int,
    /** True for a fixed pivot. */
    val isPost: Boolean,
    /** True for a pen that reaches the back board. */
    val isPen: Boolean,
    /** How long to cut the rod, through its caps and any board it stands in. */
    val length: Double,
    /** The thin washers on it, one in each gap between layers. */
    val washers: Int,
    /** The spacers on it, one in each layer it passes through without a plate. */
    val spacers: Int,
) {
    /** `pin A`, `post O` or `pen P`. */
    val name: String get() = (if (isPost) "post " else if (isPen) "pen " else "pin ") + pivot
}

/** One solid of a [LinkageAssembly], with where it goes at each pose. */
class LinkagePiece internal constructor(
    /** `A–B` for a plate, `pin A`, `post O`, `pen P`, `board` or `front board`. */
    val name: String,
    colour: Vec4,
    /** The layer of a plate, and 0 for everything else. */
    val layer: Int,
    internal val follows: IntArray, internal val pinned: Set<String>, start: Pose, make: () -> Solid,
) {
    private val rest = start.xy

    /** The colour to draw it in, as the linear light that `ThreePartStyle.of` takes: the same colour as the bar in [Pose.drawing]. */
    val color: Vec4 = Vec4(colour.x.pow(2.2f), colour.y.pow(2.2f), colour.z.pow(2.2f), colour.w)

    /** The piece as a solid, where it is at the machine's start. */
    val solid: Solid by lazy(make)

    /** [solid] as triangles. */
    val mesh: TriMesh by lazy { solid.toTriMesh() }

    /** What carries the piece from the machine's start to [pose], as the `transform` of a `three` mesh. */
    fun at(pose: Pose): FloatArray = matrix(pose).get(DoubleArray(16)).let { m -> FloatArray(16) { m[it].toFloat() } }

    /** [at] in double precision. */
    fun matrix(pose: Pose): Matrix4d {
        if (follows.isEmpty()) return Matrix4d()
        val a = follows[0]
        val b = follows.last()
        val x = pose.xy
        val turn = if (a == b) 0.0 else atan2(-(x[2 * b + 1] - x[2 * a + 1]), x[2 * b] - x[2 * a]) - atan2(-(rest[2 * b + 1] - rest[2 * a + 1]), rest[2 * b] - rest[2 * a])
        val c = cos(turn)
        val s = sin(turn)
        val rx = rest[2 * a]
        val ry = -rest[2 * a + 1]
        // Column by column: turned about z, and then from pivot a's place at the start to its place now.
        return Matrix4d(c, s, 0.0, 0.0, -s, c, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, x[2 * a] - c * rx + s * ry, -x[2 * a + 1] - s * rx - c * ry, 0.0, 1.0)
    }
}

/** How near the two closest pieces that are not pinned together are: see [LinkageAssembly.gapAt]. */
class LinkageGap internal constructor(val a: String, val b: String, val gap: Double) {
    /** Both names and the gap. */
    override fun toString() = "%s and %s are %.3f apart".format(Locale.ROOT, a, b, gap)
}

/** A [machine] as plates, pins and boards; make one with [Linkage.assemble]. */
class LinkageAssembly internal constructor(
    val machine: Linkage,
    /** How wide a bar is. */
    val width: Double,
    /** How thick each plate is. */
    val thickness: Double,
    /** The space between layers, which a washer fills. */
    val gap: Double,
    /** The diameter of a pin. */
    val pin: Double,
    /** The diameter of a washer, a spacer and a cap. */
    val washer: Double,
    /** How much wider than its pin a hole is. */
    val play: Double,
    /** The crank angles it was checked over. */
    val range: ClosedFloatingPointRange<Double>,
    private val rigid: List<RigidPart>, private val layerPins: List<LayerPin>, private val clashes: List<Clash>,
    private val order: Layering, private val frame: LinkageFrame,
    /** No order has fewer layers than this. */
    val atLeast: Int,
) {
    /** How many layers there are, not counting the boards. */
    val layers: Int get() = order.layers

    /** True when it is certain that no order has fewer layers. */
    val isFewest: Boolean get() = layers == atLeast && problems.isEmpty()

    private fun name(i: Int) = machine.parts[i].name

    /** The plates, from the back layer to the front. */
    val plates: List<LinkagePlate> = rigid.mapIndexed { i, p ->
        LinkagePlate(p.name, order.level[i], p.pivots.map(::name), if (p.crank) CRANK else BARS[p.colour % BARS.size], p)
    }.sortedBy { it.layer }

    /** The pins and posts, in the order their pivots were added. */
    val pins: List<LinkagePin> = layerPins.mapIndexed { k, p ->
        val low = order.low(p, k)
        val high = order.high(p, k)
        val inside = max(1, low)..min(layers, high)
        LinkagePin(name(p.pivot), low, high, p.post, p.pen, top(k) - bottom(k), high - low,
            inside.count { l -> p.parts.none { order.level[it] == l } })
    }

    /** What this order of the layers runs into, in words. Empty for anything [Linkage.assemble] returns; see [withLayers]. */
    val problems: List<String> = order.runsInto(layerPins, clashes).map { explain(machine, rigid, layerPins, frame, it) }

    /** The plate that joins these pivots, as in `plate("A–B")`. A plain hyphen will do. */
    fun plate(name: String): LinkagePlate {
        val wanted = name.split('–', '-').map { it.trim() }.toSet()
        return plates.firstOrNull { it.name.split('–').toSet() == wanted }
            ?: throw IllegalArgumentException("There is no plate '$name'. There is: ${plates.joinToString { it.name }}")
    }

    /**
     * The same plates with some of them moved to other layers. Nothing stops you choosing an order that does not work: look at
     * [problems] for what it runs into, or at [gapAt] for the solid pieces crossing.
     */
    fun withLayers(layers: Map<String, Int>): LinkageAssembly {
        val level = order.level.copyOf()
        for ((name, l) in layers) {
            require(l >= 1) { "Layers count from 1, and '$name' was given $l" }
            level[rigid.indexOf(plate(name).part)] = l
        }
        return LinkageAssembly(machine, width, thickness, gap, pin, washer, play, range, rigid, layerPins, clashes,
            Layering(level, order.front, level.max()), frame, atLeast)
    }

    // ---- Heights ----

    private val pitch get() = thickness + gap
    private val cap get() = gap * 0.6
    private val boardThickness get() = thickness
    private fun under(layer: Int) = gap + (layer - 1) * pitch
    private fun over(layer: Int) = layer * pitch

    /** From the back of the back board to the front of whatever is furthest forward. */
    val height: Double get() = boardThickness + (if (frame == LinkageFrame.BOTH) over(layers) + pitch else over(layers) + cap)

    // The ends of pin k's rod.
    private fun bottom(k: Int): Double {
        val low = order.low(layerPins[k], k)
        return if (low > 0) under(low) - cap else if (layerPins[k].pen) gap * 0.2 else -boardThickness
    }
    private fun top(k: Int): Double = order.high(layerPins[k], k).let { if (it > layers) over(layers) + pitch else over(it) + cap }

    // ---- Solids ----

    /** Every solid in the machine: plates, pins with their washers and spacers, and boards. */
    val pieces: List<LinkagePiece> by lazy {
        val start = machine.at(machine.start)
        val xy = start.xy
        val rod = Vec4(0.80f, 0.82f, 0.86f, 1f)
        val out = ArrayList<LinkagePiece>()
        for (p in plates) out += LinkagePiece(p.name, p.color, p.layer, farthest(p.part.corners, xy), emptySet(), start) {
            slab(outline(p.part.corners.map { xy[2 * it] to -xy[2 * it + 1] }, width / 2), holesOf(p.part).map { xy[2 * it] to -xy[2 * it + 1] }, pin + play, under(p.layer), thickness)
        }
        for ((k, p) in layerPins.withIndex()) {
            val x = xy[2 * p.pivot]
            val y = -xy[2 * p.pivot + 1]
            val on = p.parts.map { rigid[it].name } + if (p.post) listOf(if (order.high(p, k) > layers) "front board" else "board") else emptyList()
            out += LinkagePiece(pins[k].name, if (p.pen) Vec4(1f, 0.35f, 0.45f, 1f) else rod, 0, intArrayOf(p.pivot), on.toSet(), start) { rod(k).translated(x, y, 0.0) }
        }
        for (front in listOf(false, true)) if (!front || frame == LinkageFrame.BOTH)
            out += LinkagePiece(if (front) "front board" else "board", Vec4(0.55f, 0.52f, 0.46f, 1f), 0, IntArray(0), if (front) setOf("board") else emptySet(), start) { board(front) }
        out
    }

    private fun holesOf(p: RigidPart) = p.pivots.toList()

    // A pin about the origin, with its caps, washers and spacers.
    private fun rod(k: Int): Solid {
        val p = layerPins[k]
        val low = order.low(p, k)
        val high = order.high(p, k)
        val all = ArrayList<Solid>()
        fun disc(d: Double, z: Double, h: Double) = Solid.cylinder(h, d / 2, segments = 40).translated(0.0, 0.0, z)
        fun ring(z: Double, h: Double) { all += disc(washer, z, h) - disc(pin + play, z - h, 3 * h) }
        val tip = if (p.pen) min(gap, pin) else 0.0
        all += disc(pin, bottom(k) + tip, top(k) - bottom(k) - tip)
        if (p.pen) all += Solid.cylinder(tip, pin * 0.12, pin / 2, segments = 40).translated(0.0, 0.0, bottom(k))
        if (low > 0) all += disc(washer, under(low) - cap, cap)
        if (high <= layers) all += disc(washer, over(high), cap)
        for (l in max(low, if (p.pen) 1 else 0) until high) ring(over(l), gap)
        for (l in max(1, low)..min(layers, high)) if (p.parts.none { order.level[it] == l }) ring(under(l), thickness)
        return Solid.union(all)
    }

    // Where a board goes: under its posts, and with a front board out past everything that moves.
    private val boardBox: DoubleArray by lazy {
        val b = doubleArrayOf(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY)
        fun take(x: Double, y: Double, r: Double) { b[0] = min(b[0], x - r); b[1] = min(b[1], y - r); b[2] = max(b[2], x + r); b[3] = max(b[3], y + r) }
        val xy = DoubleArray(2 * machine.parts.size)
        val moved = DoubleArray(machine.parts.size)
        val n = 720
        for (i in 0..n) {
            machine.place(range.start + (range.endInclusive - range.start) * i / n, xy)
            machine.travel(xy, (range.endInclusive - range.start) / n / 2, moved)
            for (p in layerPins) {
                if (p.post && i == 0) take(xy[2 * p.pivot], xy[2 * p.pivot + 1], width * 1.1)
                if (p.pen || frame == LinkageFrame.BOTH) take(xy[2 * p.pivot], xy[2 * p.pivot + 1], width / 2 + moved[p.pivot])
            }
            if (frame == LinkageFrame.BOTH) for (p in rigid) for (c in p.corners) take(xy[2 * c], xy[2 * c + 1], width / 2 + moved[c])
        }
        // Room for a pillar at each corner, outside everything.
        val edge = if (frame == LinkageFrame.BOTH) width * 1.1 else 0.0
        doubleArrayOf(b[0] - edge, b[1] - edge, b[2] + edge, b[3] + edge)
    }

    private fun boardCorners(inset: Double): List<Pair<Double, Double>> {
        val (x0, y0, x1, y1) = boardBox
        return listOf(x0 + inset to y0 + inset, x1 - inset to y0 + inset, x1 - inset to y1 - inset, x0 + inset to y1 - inset)
    }
    private fun postsOn(front: Boolean) = layerPins.filterIndexed { k, p -> p.post && (order.high(p, k) > layers) == front }.map { it.pivot }

    private fun board(front: Boolean): Solid {
        val xy = machine.at(machine.start).xy
        val r = width * 0.4
        val pillars = if (frame == LinkageFrame.BOTH) boardCorners(width / 2) else emptyList()
        val outline = outline(boardCorners(r).map { (x, y) -> x to -y }.reversed(), r)
        val z = if (front) under(layers + 1) else -boardThickness
        val slab = slab(outline, postsOn(front).map { xy[2 * it] to -xy[2 * it + 1] }, pin, z, boardThickness)
        // The pillars are drawn with the back board, up to the front one.
        return if (front || pillars.isEmpty()) slab
        else Solid.union(listOf(slab) + pillars.map { (x, y) -> Solid.cylinder(over(layers) + gap, pin / 2, segments = 32).translated(x, -y, 0.0) })
    }

    /**
     * The gap between the two nearest solids at crank [angle], leaving out pairs that are pinned together. It is measured between the finished
     * [pieces], by [ClearanceBody], and shares nothing with the search that chose the layers. 0 means two of them have run into each other.
     */
    @Synchronized
    fun gapAt(angle: Double): LinkageGap {
        val pose = machine.at(angle)
        for ((i, p) in pieces.withIndex()) bodies[i].place(p.matrix(pose))
        var best = LinkageGap("", "", Double.POSITIVE_INFINITY)
        // Nearest boxes first, so that most pairs are settled by their boxes alone.
        for ((i, j, near) in apart.map { (i, j) -> Triple(i, j, sqrt(boxDistance2(bodies[i].boxes, 0, bodies[j].boxes, 0))) }.sortedBy { it.third }) {
            if (near >= best.gap) break
            val c = bodyDistance(bodies[i], bodies[j], best.gap, 0) ?: continue
            if (c.gap < best.gap) best = LinkageGap(pieces[i].name, pieces[j].name, c.gap)
        }
        return best
    }

    // The pairs that are not pinned together.
    private val apart by lazy {
        pieces.indices.flatMap { i -> (i + 1 until pieces.size).map { i to it } }.filter { (i, j) -> pieces[i].name !in pieces[j].pinned && pieces[j].name !in pieces[i].pinned }
    }

    private val bodies by lazy { pieces.map { PosedBody(ClearanceBody.of(it.solid, it.name)) } }

    /** Write each piece to its own `.stl` file in [folder], lying as it is in the machine at its start. Returns the files. */
    fun saveStl(folder: File): List<File> {
        folder.mkdirs()
        return pieces.map { p -> File(folder, p.name.replace('–', '-').replace(' ', '-') + ".stl").also { p.mesh.saveStl(it) } }
    }

    // ---- The sheet ----

    /**
     * Every plate and spacer laid flat, ready to cut: closed outlines and round holes, each plate engraved with its layer and
     * its name.
     *
     * [kerf] is the width the cutter burns away. Outlines grow by half of it and holes shrink by half, so the pieces come out
     * the right size. [across] is how wide the sheet may be, about square when left out, and [spacing] the space between pieces. [boards] adds the
     * boards. Outlines and holes are drawn in [cut] and lettering in [engrave].
     */
    fun cutSheet(
        kerf: Number = 0, across: Number? = null, spacing: Number = width * 0.4, labels: Boolean = true, boards: Boolean = false,
        cut: Vec4 = Vec4(0.95f, 0.96f, 1f, 1f), engrave: Vec4 = Vec4(0.98f, 0.62f, 0.30f, 1f),
    ): List<FLine> {
        val k = kerf.toDouble() / 2
        require(k >= 0 && 2 * k < pin) { "The kerf has to be less than a pin is wide ($pin), not $kerf" }
        class Item(val points: List<Pair<Double, Double>>, val r: Double, val holes: List<Pair<Double, Double>>, val hole: Double, val label: String?) {
            val x0 = points.minOf { it.first } - r - k
            val y0 = points.minOf { it.second } - r - k
            val w = points.maxOf { it.first } + r + k - x0
            val h = points.maxOf { it.second } + r + k - y0
        }
        // Turned to be as low as it can be.
        fun lying(points: List<Pair<Double, Double>>, holes: List<Pair<Double, Double>>, label: String): Item {
            val ways = points.indices.map { i ->
                val (ax, ay) = points[i]
                val (bx, by) = points[(i + 1) % points.size]
                val d = hypot(bx - ax, by - ay)
                val c = (bx - ax) / d
                val s = -(by - ay) / d
                fun turned(p: Pair<Double, Double>) = p.first * c - p.second * s to p.first * s + p.second * c
                Item(points.map(::turned), width / 2, holes.map(::turned), pin + play, label)
            }
            return ways.minBy { it.h }
        }
        val xy = machine.at(machine.start).xy
        val items = ArrayList<Item>()
        for (p in plates) items += lying(p.part.corners.map { xy[2 * it] to xy[2 * it + 1] }, holesOf(p.part).map { xy[2 * it] to xy[2 * it + 1] }, "${p.layer} ${p.name.replace('–', '-')}")
        if (boards) for (front in if (frame == LinkageFrame.BOTH) listOf(false, true) else listOf(false)) {
            val pillars = if (frame == LinkageFrame.BOTH) boardCorners(width / 2) else emptyList()
            items += Item(boardCorners(width * 0.4), width * 0.4, postsOn(front).map { xy[2 * it] to xy[2 * it + 1] } + pillars, pin, if (front) "front board" else "board")
        }
        repeat(pins.sumOf { it.spacers }) { items += Item(listOf(0.0 to 0.0), washer / 2, listOf(0.0 to 0.0), pin + play, null) }

        val space = spacing.toDouble()
        val limit = across?.toDouble() ?: max(items.maxOf { it.w }, sqrt(items.sumOf { (it.w + space) * (it.h + space) } * 1.15))
        require(items.all { it.w <= limit + 1e-9 }) { "The longest piece is ${num(items.maxOf { it.w })} long, and the sheet is only ${num(limit)} across" }
        val out = ArrayList<FLine>()
        val font = HersheyFont.load("futural")
        // Tallest first in rows, each piece in the first row with room.
        class Row(val y: Double, val h: Double) { var x = 0.0 }
        val rows = ArrayList<Row>()
        for (item in items.sortedWith(compareByDescending<Item> { Math.round(it.h * 1000 / width) }.thenByDescending { it.w })) {
            val row = rows.firstOrNull { it.x + item.w <= limit + 1e-9 && item.h <= it.h + 1e-9 }
                ?: Row(rows.lastOrNull()?.let { it.y + it.h + space } ?: 0.0, item.h).also { rows += it }
            val dx = row.x - item.x0
            val dy = row.y - item.y0
            row.x += item.w + space
            fun ink(l: FLine, c: Vec4, thick: Double) { l.color = Vec4(c); l.thickness = thick; out += l }
            fun placed(p: Pair<Double, Double>) = p.first + dx to p.second + dy
            ink(roundedLine(item.points.map(::placed), item.r + k), cut, 1.5)
            for (h in item.holes.map(::placed)) ink(FLine().circle(h.first, h.second, item.hole / 2 - k), cut, 1.5)
            if (labels && item.label != null) label(font, item.label, item.points.map(::placed), item.holes.map(::placed), item.r, item.hole / 2)?.let { ink(it, engrave, 1.0) }
        }
        return out
    }

    // Lettering where there is most room for it between the holes, or null where there is none.
    private fun label(font: HersheyFont, text: String, points: List<Pair<Double, Double>>, holes: List<Pair<Double, Double>>, r: Double, hole: Double): FLine? {
        val unit = text.sumOf { font.advance(it, 1.0) }
        val x0 = points.minOf { it.first }
        val x1 = points.maxOf { it.first }
        val y0 = points.minOf { it.second }
        val y1 = points.maxOf { it.second }
        var size = 0.0
        var at = 0.0 to 0.0
        // How far a point is inside the outline's own corners, before rounding: less than zero outside.
        fun deep(x: Double, y: Double): Double = if (points.size == 2) -abs(y - y0) else points.indices.minOf { i ->
            val (ax, ay) = points[i]
            val (bx, by) = points[(i + 1) % points.size]
            ((bx - ax) * (y - ay) - (by - ay) * (x - ax)) / hypot(bx - ax, by - ay)
        }
        for (i in 0..60) for (j in 0..if (points.size == 2) 0 else 30) {
            val x = x0 + (x1 - x0) * i / 60
            val y = y0 + (y1 - y0) * j / 30
            var s = width * if (points.size == 2) 0.42 else 0.8
            repeat(12) {
                val w = unit * s / 2 + width * 0.12
                val h = s / 2 + width * 0.12
                val clear = listOf(-w to -h, w to -h, w to h, -w to h).all { (dx, dy) -> deep(x + dx, y + dy) >= -r * 0.8 } &&
                    holes.all { (hx, hy) -> hypot(max(0.0, abs(hx - x) - w), max(0.0, abs(hy - y) - h)) > hole }
                // Ties go to the middle.
                if (clear && s > size * 1.001) { size = s; at = x to y }
                else if (clear && s >= size * 0.999 && hypot(x - (x0 + x1) / 2, y - (y0 + y1) / 2) < hypot(at.first - (x0 + x1) / 2, at.second - (y0 + y1) / 2)) at = x to y
                s *= 0.9
            }
        }
        if (size == 0.0) return null
        // A capital sits from 12 above to 9 below the font's own line, out of 21.
        return font.text(text, size, afield.math.linalg.Vec3((at.first - unit * size / 2).toFloat(), (at.second + size * 1.5 / 21).toFloat(), 0f))
    }

    /** The plates by layer and the pins with their lengths, a line each. */
    override fun toString(): String = buildString {
        append("$layers layers").append(if (isFewest) ", the fewest there can be" else if (problems.isEmpty()) ", and no order has fewer than $atLeast" else ", which run into each other").append('\n')
        for (l in 1..layers) append("  layer $l: ").append(plates.filter { it.layer == l }.joinToString { it.name }.ifEmpty { "nothing" }).append('\n')
        for (p in pins) append("  ${p.name}: ${num(p.length)} long, ${p.washers} washers, ${p.spacers} spacers\n")
        for (p in problems) append("  $p\n")
    }.trimEnd()
}

private fun num(a: Double) = "%.1f".format(Locale.ROOT, a)

/** The two of [corners] furthest apart, which say best which way a piece points. */
private fun farthest(corners: IntArray, xy: DoubleArray): IntArray {
    var best = intArrayOf(corners[0], corners[1])
    var d = 0.0
    for (a in corners) for (b in corners) hypot(xy[2 * a] - xy[2 * b], xy[2 * a + 1] - xy[2 * b + 1]).let { if (it > d) { d = it; best = intArrayOf(a, b) } }
    return best
}

/** Which way each corner of a convex outline is rounded: the corner, and the angles its arc starts and ends at. */
private inline fun corners(points: List<Pair<Double, Double>>, arc: (x: Double, y: Double, from: Double, to: Double) -> Unit) {
    val n = points.size
    for (i in 0 until n) {
        val (x, y) = points[i]
        if (n == 1) { arc(x, y, 0.0, 2 * PI); return }
        val (px, py) = points[(i + n - 1) % n]
        val (qx, qy) = points[(i + 1) % n]
        // The outward normals of the edges in and out, for an outline that runs anticlockwise with y up.
        val from = atan2(-(x - px), y - py)
        var to = atan2(-(qx - x), qy - y)
        while (to < from - 1e-9) to += 2 * PI
        arc(x, y, from, to)
    }
}

/** A convex outline pushed out by [r] with round corners, as points for a [Section]. */
private fun outline(points: List<Pair<Double, Double>>, r: Double): List<Pair<Double, Double>> {
    val turned = if (area(points) < 0) points.reversed() else points
    val out = ArrayList<Pair<Double, Double>>()
    corners(turned) { x, y, from, to ->
        val steps = max(1, ceil((to - from) / (2 * PI / 64)).toInt())
        for (s in 0..steps) { val a = from + (to - from) * s / steps; out += x + r * cos(a) to y + r * sin(a) }
    }
    return out
}

private fun area(points: List<Pair<Double, Double>>) = points.indices.sumOf { i ->
    val (ax, ay) = points[i]
    val (bx, by) = points[(i + 1) % points.size]
    ax * by - bx * ay
}

/** [outline] as a line, with an arc at each corner. */
private fun roundedLine(points: List<Pair<Double, Double>>, r: Double): FLine {
    val turned = if (area(points) < 0) points.reversed() else points
    val line = FLine()
    var first = true
    corners(turned) { x, y, from, to ->
        val steps = max(1, ceil((to - from) / (PI / 2) - 1e-9).toInt())
        val h = (to - from) / steps
        val c = 4.0 / 3 * tan(h / 4) * r
        for (s in 0 until steps) {
            val a = from + h * s
            val b = a + h
            if (first) line.moveTo(x + r * cos(a), y + r * sin(a)) else if (s == 0) line.lineTo(x + r * cos(a), y + r * sin(a))
            first = false
            line.cubicTo(x + r * cos(a) - c * sin(a), y + r * sin(a) + c * cos(a), x + r * cos(b) + c * sin(b), y + r * sin(b) - c * cos(b), x + r * cos(b), y + r * sin(b))
        }
    }
    return line.close()
}

/** A plate [thick] with its underside at [z] and round holes. */
private fun slab(outline: List<Pair<Double, Double>>, holes: List<Pair<Double, Double>>, hole: Double, z: Double, thick: Double): Solid {
    val round = holes.map { (x, y) -> List(48) { val a = -2 * PI * it / 48; x + hole / 2 * cos(a) to y + hole / 2 * sin(a) } }
    val section = Section.ofDoublePolygons(listOf(outline))
    return (if (round.isEmpty()) section else section - Section.ofDoublePolygons(round.map { it.reversed() })).extruded(thick).translated(0.0, 0.0, z)
}

private fun degrees(a: Double) = "%.0f°".format(Locale.ROOT, a * 180 / PI + 0.0)

private fun and(names: List<String>) = if (names.size < 2) names.joinToString() else names.dropLast(1).joinToString() + " and " + names.last()

/** What is wrong with putting these two in one layer. */
private fun explain(m: Linkage, parts: List<RigidPart>, pins: List<LayerPin>, frame: LinkageFrame, c: Clash): String {
    fun pivot(k: Int) = m.parts[pins[k].pivot].name
    fun kind(k: Int) = (if (pins[k].post) "the post at " else if (pins[k].pen) "the pen " else "the pin at ") + pivot(k)
    val at = "with the crank at ${degrees(c.angle)}"
    val near = "${num(c.closest)} apart and need ${num(c.need)}"
    return when (c.kind) {
        ClashKind.PARTS -> {
            val a = parts[c.a].name
            val b = parts[c.b].name
            val together = parts[c.a].pivots.firstOrNull { it in parts[c.b].pivots }
            if (together != null) "$a and $b are pinned together at ${m.parts[together].name}, so they need two layers."
            else if (c.closest < 0.05) "$a and $b cross $at, so they need two layers."
            else "$a and $b come too close $at, where their middles are $near, so they need two layers."
        }
        ClashKind.PIN_PART -> {
            val held = and(pins[c.a].parts.map { parts[it].name })
            val over = if (c.closest < 0.05) "passes over" else "comes too close to"
            val why = if (c.closest < 0.05) at else "$at, where they are $near"
            "${parts[c.b].name} $over ${kind(c.a)} $why, so " + when {
                !pins[c.a].post -> "it has to lie in front of $held or behind."
                frame == LinkageFrame.BACK -> "it has to lie in front of $held."
                else -> "that post, which holds $held, has to stop short of it."
            }
        }
        ClashKind.PINS -> "${kind(c.a).replaceFirstChar { it.uppercase() }} and ${kind(c.b)} come too close $at, where they are $near, so they cannot reach into the same layer."
    }
}

/** The most of [range] about the machine's start that can be stacked, to a hundredth of it, or null when hardly any can. */
private fun Linkage.easierSwing(pieces: List<RigidPart>, pins: List<LayerPin>, sizes: Clearances, range: ClosedFloatingPointRange<Double>, frame: LinkageFrame): ClosedFloatingPointRange<Double>? {
    val middle = start.coerceIn(range)
    fun part(f: Double) = middle + (range.start - middle) * f..middle + (range.endInclusive - middle) * f
    fun works(f: Double) = LayerSearch(pieces.size, pins, clashes(this, pieces, pins, sizes, part(f))).possible(frame) == true
    var good = 0.05
    var bad = 1.0
    if (!works(good)) return null
    while (bad - good > 0.01) { val f = (good + bad) / 2; if (works(f)) good = f else bad = f }
    return part(good)
}

/**
 * This machine as flat plates and pins that can be cut, stacked and turned: bars [width] across and [thickness] thick, in the
 * fewest layers that keep everything apart at every crank angle.
 *
 * All sizes are in the machine's own units. A [gap] is left between layers for a washer. [pin] and [washer] are diameters, and [play] is how much
 * wider than its pin a hole is. Things in the same layer are kept [clearance] apart.
 *
 * With [pens] each pen is a rod that reaches down through the layers behind it to draw on the back board. [swing] checks and allows only part of
 * the machine's [Linkage.range]: a crank that need not go all the way round may need fewer layers.
 *
 * Throws [LinkageUnbuildable] when no order works. A second board ([LinkageFrame.BOTH]) often helps, and the message says when it would.
 */
fun Linkage.assemble(
    width: Number = 12, thickness: Number = 3, gap: Number = thickness.toDouble() / 4, pin: Number = width.toDouble() * 0.4,
    washer: Number = pin.toDouble() * 1.7, clearance: Number = width.toDouble() / 20, play: Number = pin.toDouble() / 20,
    frame: LinkageFrame = LinkageFrame.BACK, pens: Boolean = false, swing: ClosedFloatingPointRange<Double>? = null,
): LinkageAssembly {
    val w = width.toDouble()
    val d = pin.toDouble()
    val ring = washer.toDouble()
    for ((what, v) in listOf("width" to width, "thickness" to thickness, "gap" to gap, "pin" to pin, "play" to play, "clearance" to clearance))
        require(v.toDouble().isFinite() && v.toDouble() > 0) { "The $what has to be more than 0, not $v" }
    require(d + play.toDouble() < w) { "A pin $pin wide leaves nothing of a bar $width wide" }
    require(ring > d + play.toDouble()) { "A washer has to be wider than its hole (${num(d + play.toDouble())}), not $washer" }
    val whole = range
    val over = swing ?: whole
    require(over.start < over.endInclusive) { "The crank has to swing from a smaller angle to a larger one, not $over" }
    if (!turnsFully) require(over.start >= whole.start - 1e-9 && over.endInclusive <= whole.endInclusive + 1e-9) {
        "This machine's crank only goes from ${whole.start} to ${whole.endInclusive}, and $over is outside that. ${lock ?: ""}"
    }
    val pieces = rigidParts(this)
    require(pieces.size <= 60) { "This machine has ${pieces.size} rigid pieces, and 60 is the most that can be stacked" }
    val joints = layerPins(this, pieces, pens)
    require(joints.size <= 60) { "This machine has ${joints.size} pins, and 60 is the most that can be stacked" }
    val sizes = Clearances(w, ring, clearance.toDouble())
    val hits = clashes(this, pieces, joints, sizes, over)
    val answer = LayerSearch(pieces.size, joints, hits).fewest(frame)
    val best = answer.best
    if (best == null) {
        if (!answer.impossible) throw LinkageUnbuildable("No order for the layers was found before the search gave up. It would take at least ${answer.atLeast}.", emptyList(), null)
        val why = reasons(pieces.size, joints, hits, frame)
        val boards = if (frame == LinkageFrame.BACK) "on one board" else "between two boards"
        val second = when {
            frame == LinkageFrame.BACK && LayerSearch(pieces.size, joints, hits).possible(LinkageFrame.BOTH) == true ->
                " With a second board in front it can be built: frame = LinkageFrame.BOTH."
            turnsFully && swing == null -> ""
            else -> easierSwing(pieces, joints, sizes, over, frame)?.let {
                " It can be built if the crank only goes from ${degrees(it.start)} to ${degrees(it.endInclusive)}: swing = %.2f..%.2f.".format(Locale.ROOT, it.start, it.endInclusive)
            } ?: ""
        }
        throw LinkageUnbuildable("No order of the layers works $boards. " + why.joinToString(" ") { explain(this, pieces, joints, frame, it) } + second,
            why.flatMap { c -> if (c.kind == ClashKind.PARTS) listOf(pieces[c.a].name, pieces[c.b].name) else if (c.kind == ClashKind.PIN_PART) listOf(pieces[c.b].name) else emptyList() }.distinct(),
            why.firstOrNull()?.angle)
    }
    return LinkageAssembly(this, w, thickness.toDouble(), gap.toDouble(), d, ring, play.toDouble(), over, pieces, joints, hits, best, frame, answer.atLeast)
}
