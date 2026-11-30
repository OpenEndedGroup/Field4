@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.geometry.kinematics

import afield.math.linalg.Matrix4d
import afield.math.linalg.Matrix4dc
import afield.math.linalg.Vector3d
import afield.math.linalg.Vector3dc
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Rigid cells joined along edges by ideal hinges, folded in stages: the model behind hinged-cube toys such as the
 * magic photo cube.
 *
 * ```kotlin
 * val cube = MagicPhotoCube.cells()
 * val route = MagicPhotoCube.redGreenBlue(cube)
 * val halfWay = route.at(1.5)                       // red done, green half folded
 * val other = MagicPhotoCube.blueRedGreen(cube).end
 * val match = route.end.rigidMatch(other)           // one proper rigid motion maps one end onto the other
 * ```
 *
 * A [HingedCells] is the fixed part: cubical [Cell]s, each with a name and a rest position, and [Hinge]s, each a
 * segment of an edge that two cells share at rest. A [Configuration] is the moving part: one rigid pose per cell,
 * rest coordinates to world. A [Fold] turns a group of cells about one hinge, by an angle, as a
 * [RigidMotion.rotation] about the hinge line **as it lies now**: the line is carried by the pose of the hinge's
 * cell outside the group, so a hinge moved by an earlier fold is folded about where it has moved to. A
 * [FoldStage] is one or more folds made together, and a [FoldSequence] plays stages one after another, so a
 * slider from 0 to the number of stages scrubs the whole sequence.
 *
 * Nothing stops a fold from tearing a hinge or pushing one cube through another; [FoldSequence.problems] samples a
 * sequence and reports both. [Configuration.rigidMatch] answers whether two configurations are the same labelled
 * assembly, placed differently: one rotation and one translation, no mirror, that take every cell's pose onto the
 * other's.
 *
 * This is the representation of E. Akleman, *Representing and Animating Piano-Hinged Solids as Non-Manifold Cell
 * Complexes: The Magic Photo Cube*, arXiv:2611.33505 (CC BY 4.0): cells keep their identity and local frame, hinges
 * are identified edges rather than separate parts, and hinge axes are transported by the rigid transforms.
 *
 * [afield.simulation.physics.HingedPlates] is the elastic counterpart: its hinges twist and stretch under load
 * and are relaxed to equilibrium. Here hinges are ideal and folds are prescribed.
 */
class HingedCells {
    /**
     * One rigid cubical cell: its [index] in [cells], a [name], its [centre] at rest and its edge length [size].
     *
     * The cell's local frame is the world frame at rest, so a pose maps rest coordinates to world coordinates.
     */
    class Cell internal constructor(
        /** Position in [HingedCells.cells]. */
        val index: Int,
        /** The cell's label, unique within its [HingedCells]. */
        val name: String,
        /** The cube's centre at rest. */
        val centre: Vector3dc,
        /** The cube's edge length. */
        val size: Double,
    ) {
        /** The name and rest centre, for `println`. */
        override fun toString(): String = "Cell($name at $centre)"
    }

    /**
     * An ideal hinge between cells [a] and [b] along the segment [from]..[to], in rest coordinates.
     *
     * Positive fold angles turn the folded group by the right-hand rule about the direction [from] → [to].
     */
    class Hinge internal constructor(
        /** Position in [HingedCells.hinges]. */
        val index: Int,
        /** One cell the hinge joins. */
        val a: Int,
        /** The other cell. */
        val b: Int,
        /** One end of the hinge segment, at rest. */
        val from: Vector3dc,
        /** The other end, at rest. */
        val to: Vector3dc,
        /** A family label, such as a colour: folds of one stage often use the hinges of one family. */
        val family: String,
    ) {
        /** The cell on the other side of this hinge from [cell]. */
        fun other(cell: Int): Int = if (cell == a) b else a

        /** The two cells and the family, for `println`. */
        override fun toString(): String = "Hinge($a–$b, $family)"
    }

    private val cellList = ArrayList<Cell>()
    private val hingeList = ArrayList<Hinge>()

    /** Every cell, in the order they were added. */
    val cells: List<Cell> get() = cellList

    /** Every hinge, in the order they were added. */
    val hinges: List<Hinge> get() = hingeList

    /** Add a cube of edge [size] centred at [centre] at rest, called [name]. */
    fun cube(name: String, centre: Vector3dc, size: Double = 1.0): Cell {
        require(cellList.none { it.name == name }) { "a cell called '$name' already exists" }
        require(size > 0.0 && size.isFinite()) { "cell size must be positive, got $size" }
        return Cell(cellList.size, name, Vector3d(centre), size).also { cellList += it }
    }

    /**
     * Hinge cells [a] and [b] along the segment [from]..[to] (rest coordinates).
     *
     * **Throws** `IllegalArgumentException` when the segment does not lie on the surface of both cubes.
     */
    fun hinge(a: String, b: String, from: Vector3dc, to: Vector3dc, family: String = ""): Hinge {
        val ca = cell(a); val cb = cell(b)
        require(ca != cb) { "a hinge joins two different cells" }
        for (c in listOf(ca, cb)) for (p in listOf(from, to)) {
            require(onSurface(c, p)) { "hinge end $p is not on the surface of cell '${c.name}'" }
        }
        require(dist(from, to) > 1e-12) { "a hinge needs two distinct ends" }
        return Hinge(hingeList.size, ca.index, cb.index, Vector3d(from), Vector3d(to), family).also { hingeList += it }
    }

    /** The cell called [name]. **Throws** `NoSuchElementException` when there is none. */
    fun cell(name: String): Cell = cellList.firstOrNull { it.name == name } ?: throw NoSuchElementException("no cell called '$name'")

    /** The indices of the cells called [names], as a fold group. */
    fun group(vararg names: String): Set<Int> = names.map { cell(it).index }.toSet()

    /** The hinges of [family]. */
    fun family(family: String): List<Hinge> = hingeList.filter { it.family == family }

    /**
     * The groups of cells that stay rigidly joined when the hinges of [family] are free: the connected components of
     * the hinge graph without those hinges. A stage that folds only [family] hinges moves each of these as one body.
     */
    fun components(family: String): List<Set<Int>> {
        val parent = IntArray(cellList.size) { it }
        fun root(i: Int): Int { var r = i; while (parent[r] != r) r = parent[r]; return r }
        for (h in hingeList) if (h.family != family) parent[root(h.a)] = root(h.b)
        return cellList.indices.groupBy { root(it) }.values.map { it.toSet() }
    }

    /** Every cell at its rest pose. */
    fun rest(): Configuration = Configuration(this, List(cellList.size) { Matrix4d() })

    /** The cell names of a group, sorted, for messages. */
    fun names(group: Collection<Int>): List<String> = group.map { cellList[it].name }.sorted()

    private fun onSurface(c: Cell, p: Vector3dc): Boolean {
        val h = c.size / 2; val eps = 1e-9 * max(1.0, c.size)
        val dx = abs(p.x() - c.centre.x()); val dy = abs(p.y() - c.centre.y()); val dz = abs(p.z() - c.centre.z())
        return max(dx, max(dy, dz)) <= h + eps && (abs(dx - h) < eps || abs(dy - h) < eps || abs(dz - h) < eps)
    }
}

/**
 * The six faces of a cubical cell, by their outward normal in the cell's own (rest) frame: `PX` faces `+x` at rest,
 * `NX` faces `−x`, and likewise for `y` and `z`.
 */
enum class CubeFace(
    /** The outward normal's x in the rest frame. */
    val x: Int,
    /** The outward normal's y in the rest frame. */
    val y: Int,
    /** The outward normal's z in the rest frame. */
    val z: Int,
) {
    PX(1, 0, 0),
    NX(-1, 0, 0),
    PY(0, 1, 0),
    NY(0, -1, 0),
    PZ(0, 0, 1),
    NZ(0, 0, -1),
}

/** One face of one cell: [cell] names the cell, [face] which of its faces. A photo cube's picture tiles are these. */
data class CellFace(
    /** The cell's name. */
    val cell: String,
    /** The face, in the cell's own frame. */
    val face: CubeFace,
)

/**
 * Turn the cells of [group] about hinge [hinge] by [degrees].
 *
 * The hinge must join one cell inside the group to one outside it; the outside cell carries the axis.
 */
class Fold(
    /** The cells that move, by index. */
    val group: Set<Int>,
    /** The hinge they turn about, by index. */
    val hinge: Int,
    /** The fold angle, right-handed about the hinge's `from → to` direction. */
    val degrees: Double,
) {
    /** The group size, hinge and angle, for `println`. */
    override fun toString(): String = "Fold(${group.size} cells about hinge $hinge by $degrees°)"
}

/**
 * Folds made together, as one stage of a sequence: at a fraction `f` of the stage, each fold has turned by
 * `f · degrees`. They are applied in order, each about its hinge as the earlier ones have left it, so a stage can
 * hold independent wings or a chain in which one fold rides on another.
 */
class FoldStage(
    /** A label for the stage, such as the hinge family it folds. */
    val name: String,
    /** The folds, applied in this order. */
    val folds: List<Fold>,
) {
    /** The name and fold count, for `println`. */
    override fun toString(): String = "FoldStage($name, ${folds.size} folds)"
}

/**
 * One pose per cell of [cells]: where every cell is. Immutable; folding returns a new configuration.
 */
class Configuration(
    /** The cells and hinges these poses belong to. */
    val cells: HingedCells,
    poses: List<Matrix4dc>,
) {
    private val poseList: List<Matrix4d> = poses.map { Matrix4d(it) }

    init {
        require(poses.size == cells.cells.size) { "need ${cells.cells.size} poses, got ${poses.size}" }
    }

    /** The pose of cell [i]: rest coordinates to world, column-major. */
    fun pose(i: Int): Matrix4dc = poseList[i]

    /** Where the rest-coordinate point [p] of cell [i] is now. */
    fun point(i: Int, p: Vector3dc): Vector3d = poseList[i].transformPoint(p)

    /** The world centre of cell [i]. */
    fun centre(i: Int): Vector3d = point(i, cells.cells[i].centre)

    /** The world centre of the cell called [name]. */
    fun centre(name: String): Vector3d = centre(cells.cell(name).index)

    /** The world direction of rest direction [d] for cell [i]. */
    fun direction(i: Int, d: Vector3dc): Vector3d {
        val m = poseList[i]
        return Vector3d(
            m.m00() * d.x() + m.m10() * d.y() + m.m20() * d.z(),
            m.m01() * d.x() + m.m11() * d.y() + m.m21() * d.z(),
            m.m02() * d.x() + m.m12() * d.y() + m.m22() * d.z(),
        )
    }

    /** The world outward normal of [face] of cell [i]. */
    fun normal(i: Int, face: CubeFace): Vector3d = direction(i, Vector3d(face.x.toDouble(), face.y.toDouble(), face.z.toDouble()))

    /**
     * The four world corners of [face] of cell [i], counter-clockwise seen from outside, so `(b − a) × (c − a)`
     * points outward.
     */
    fun faceCorners(i: Int, face: CubeFace): List<Vector3d> {
        val c = cells.cells[i]; val h = c.size / 2
        val n = doubleArrayOf(face.x.toDouble(), face.y.toDouble(), face.z.toDouble())
        // u, v span the face with u × v = n.
        val u = when { face.x != 0 -> doubleArrayOf(0.0, 1.0, 0.0); face.y != 0 -> doubleArrayOf(0.0, 0.0, 1.0); else -> doubleArrayOf(1.0, 0.0, 0.0) }
        val v = doubleArrayOf(n[1] * u[2] - n[2] * u[1], n[2] * u[0] - n[0] * u[2], n[0] * u[1] - n[1] * u[0])
        return listOf(-1 to -1, 1 to -1, 1 to 1, -1 to 1).map { (su, sv) ->
            point(i, Vector3d(
                c.centre.x() + h * (n[0] + su * u[0] + sv * v[0]),
                c.centre.y() + h * (n[1] + su * u[1] + sv * v[1]),
                c.centre.z() + h * (n[2] + su * u[2] + sv * v[2]),
            ))
        }
    }

    /**
     * Cell [i]'s pose composed with its rest offset, as 16 column-major floats: the transform that places a cube
     * mesh of the cell's size, centred on the origin, where the cell is. `three { mesh(boxMesh(), transform = …) }`
     * takes it directly.
     */
    fun cellTransform(i: Int): FloatArray {
        val c = cells.cells[i].centre
        val m = Matrix4d(poseList[i]).mul(Matrix4d().translation(c.x(), c.y(), c.z()))
        return FloatArray(16) { m[it].toFloat() }
    }

    /** The two world ends of hinge [h], carried by the pose of its cell [by] (either of the two it joins). */
    fun hingeLine(h: Int, by: Int = cells.hinges[h].a): Pair<Vector3d, Vector3d> {
        val hinge = cells.hinges[h]
        require(by == hinge.a || by == hinge.b) { "cell $by is not on hinge $h" }
        return point(by, hinge.from) to point(by, hinge.to)
    }

    /**
     * How far apart the two sides of hinge [h] have come: the larger distance between where cell `a` and cell `b`
     * carry each end. Zero (to rounding) for a hinge that holds.
     */
    fun hingeGap(h: Int): Double {
        val hinge = cells.hinges[h]
        val (a0, a1) = hingeLine(h, hinge.a); val (b0, b1) = hingeLine(h, hinge.b)
        return max(dist(a0, b0), dist(a1, b1))
    }

    /** The largest [hingeGap] over every hinge. */
    fun maxHingeGap(): Double = cells.hinges.indices.maxOfOrNull { hingeGap(it) } ?: 0.0

    /**
     * Pairs of cells whose solids interpenetrate by more than [tolerance] (a fraction of the smaller cell's size).
     * Cubes that touch along a face or an edge, as hinged neighbours do, do not count.
     */
    fun overlaps(tolerance: Double = 1e-3): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        for (i in cells.cells.indices) for (j in i + 1 until cells.cells.size) {
            val tol = tolerance * min(cells.cells[i].size, cells.cells[j].size)
            if (penetration(i, j) > tol) out += i to j
        }
        return out
    }

    /**
     * True when the cells pack their bounding box with no gaps or overlaps: measured in the frame of cell 0, the
     * box around every cell's corners has the volume of the cells together. A folded photo cube is compact; a
     * half-open one is not.
     */
    fun isCompact(tolerance: Double = 1e-6): Boolean {
        val volume = cells.cells.sumOf { it.size * it.size * it.size }
        val e = extentsInCell0()
        return abs(e[0] * e[1] * e[2] - volume) <= tolerance * max(1.0, volume) && overlaps().isEmpty()
    }

    /**
     * True when the configuration is [isCompact] and its bounding box, in the frame of cell 0, is a cube: the photo
     * cube folded shut, rather than the 4 × 2 × 1 slab or 4 × 1 × 2 tower it passes through, which are compact too.
     */
    fun isCube(tolerance: Double = 1e-6): Boolean {
        if (!isCompact(tolerance)) return false
        val e = extentsInCell0()
        return abs(e[0] - e[1]) <= tolerance * max(1.0, e[0]) && abs(e[1] - e[2]) <= tolerance * max(1.0, e[1])
    }

    private fun extentsInCell0(): DoubleArray {
        val r = poseList[0]
        val lo = doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE)
        val hi = doubleArrayOf(-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE)
        for (i in cells.cells.indices) for (f in CubeFace.entries) for (p in faceCorners(i, f)) {
            val q = doubleArrayOf(
                r.m00() * p.x() + r.m01() * p.y() + r.m02() * p.z(),
                r.m10() * p.x() + r.m11() * p.y() + r.m12() * p.z(),
                r.m20() * p.x() + r.m21() * p.y() + r.m22() * p.z(),
            )
            for (k in 0..2) { lo[k] = min(lo[k], q[k]); hi[k] = max(hi[k], q[k]) }
        }
        return DoubleArray(3) { hi[it] - lo[it] }
    }

    /**
     * The faces on the outside of the assembly: every cell face whose centre does not touch another cell. On a
     * compact photo cube these are the visible picture tiles.
     */
    fun exteriorFaces(): Set<CellFace> {
        val out = LinkedHashSet<CellFace>()
        for (i in cells.cells.indices) for (f in CubeFace.entries) {
            val n = normal(i, f); val c = centre(i); val s = cells.cells[i].size
            // A point just outside the face centre: inside a neighbour when the face is hidden.
            val probe = Vector3d(c.x() + n.x() * s * 0.55, c.y() + n.y() * s * 0.55, c.z() + n.z() * s * 0.55)
            if (cells.cells.indices.none { it != i && contains(it, probe) }) out += CellFace(cells.cells[i].name, f)
        }
        return out
    }

    /**
     * Exterior faces grouped by the world direction they face, rounded to the nearest axis: the six sides of a
     * compact cube and the tiles that make each one's picture.
     */
    fun sides(): Map<String, Set<CellFace>> {
        val out = sortedMapOf<String, MutableSet<CellFace>>()
        for (cf in exteriorFaces()) {
            val i = cells.cell(cf.cell).index
            out.getOrPut(axisName(normal(i, cf.face))) { sortedSetOf(compareBy({ it.cell }, { it.face })) } += cf
        }
        return out
    }

    /** This configuration with [fold] made [fraction] of the way (0 none, 1 all of [Fold.degrees]). */
    fun fold(fold: Fold, fraction: Double = 1.0): Configuration {
        val hinge = cells.hinges[fold.hinge]
        val aIn = hinge.a in fold.group; val bIn = hinge.b in fold.group
        require(aIn != bIn) {
            "hinge ${fold.hinge} must join a cell inside the group to one outside it (group ${cells.names(fold.group)})"
        }
        val anchor = if (aIn) hinge.b else hinge.a
        val (p, q) = hingeLine(fold.hinge, anchor)
        val axis = Vector3d(q.x() - p.x(), q.y() - p.y(), q.z() - p.z())
        val turn = RigidMotion.rotation(p, axis, 0.0, fold.degrees * fraction).pose(1.0)
        return Configuration(cells, poseList.mapIndexed { i, m -> if (i in fold.group) Matrix4d(turn).mul(m) else m })
    }

    /** This configuration with every fold of [stage] made [fraction] of the way, in order. */
    fun fold(stage: FoldStage, fraction: Double = 1.0): Configuration =
        stage.folds.fold(this) { c, f -> c.fold(f, fraction) }

    /**
     * The proper rigid motion that takes this configuration onto [other], cell by cell with the labels held fixed,
     * or null when there is none within [tolerance].
     *
     * The motion is fixed by cell 0 (`R = Q₀ᴮ Q₀ᴬᵀ`, `t = c₀ᴮ − R c₀ᴬ`) and then checked against every cell's frame
     * and centre, so a mirror image, or the same shape with two labels swapped, is rejected.
     */
    fun rigidMatch(other: Configuration, tolerance: Double = 1e-9): RigidMatch? {
        require(other.cells === cells) { "configurations of different cell sets cannot be compared" }
        val r = Matrix4d(other.poseList[0]).mul(Matrix4d(poseList[0]).invert())
        var frameError = 0.0; var centreError = 0.0
        for (i in cells.cells.indices) {
            val mapped = Matrix4d(r).mul(poseList[i])
            for (k in 0 until 16) {
                val e = abs(mapped[k] - other.poseList[i][k])
                if (k in TRANSLATION) centreError = max(centreError, e) else frameError = max(frameError, e)
            }
        }
        // Centres follow from the poses; check them as points too.
        for (i in cells.cells.indices) centreError = max(centreError, dist(r.transformPoint(centre(i)), other.centre(i)))
        return if (frameError <= tolerance && centreError <= tolerance * max(1.0, extent())) RigidMatch(r, frameError, centreError) else null
    }

    private fun extent(): Double = cells.cells.indices.maxOf { i -> centre(i).let { sqrt(it.x() * it.x() + it.y() * it.y() + it.z() * it.z()) } }

    private fun contains(i: Int, p: Vector3dc): Boolean {
        val c = centre(i); val h = cells.cells[i].size / 2 * (1 - 1e-6)
        val d = Vector3d(p.x() - c.x(), p.y() - c.y(), p.z() - c.z())
        return CubeFace.entries.filter { it.x + it.y + it.z > 0 }.all { f -> abs(normal(i, f).dot(d)) < h }
    }

    /** Separating-axis overlap depth of two cubes: the smallest projection overlap over the 15 candidate axes. */
    private fun penetration(i: Int, j: Int): Double {
        val ai = axes(i); val aj = axes(j)
        val hi = cells.cells[i].size / 2; val hj = cells.cells[j].size / 2
        val ci = centre(i); val cj = centre(j)
        val d = Vector3d(cj.x() - ci.x(), cj.y() - ci.y(), cj.z() - ci.z())
        val candidates = ArrayList<Vector3d>(15)
        candidates += ai; candidates += aj
        for (u in ai) for (v in aj) {
            val c = Vector3d(u.y() * v.z() - u.z() * v.y(), u.z() * v.x() - u.x() * v.z(), u.x() * v.y() - u.y() * v.x())
            val n = c.length()
            if (n > 1e-9) candidates += Vector3d(c.x() / n, c.y() / n, c.z() / n)
        }
        var depth = Double.MAX_VALUE
        for (n in candidates) {
            val ri = hi * ai.sumOf { abs(it.dot(n)) }
            val rj = hj * aj.sumOf { abs(it.dot(n)) }
            depth = min(depth, ri + rj - abs(d.dot(n)))
            if (depth <= 0.0) return depth
        }
        return depth
    }

    private fun axes(i: Int): List<Vector3d> =
        listOf(normal(i, CubeFace.PX), normal(i, CubeFace.PY), normal(i, CubeFace.PZ))

    private companion object {
        val TRANSLATION = setOf(12, 13, 14)
    }
}

/**
 * The result of [Configuration.rigidMatch]: the proper [motion] taking one configuration onto the other, and the
 * largest leftover differences in the cell frames ([frameError]) and centres ([centreError]).
 */
class RigidMatch(
    /** Rotation and translation, column-major, determinant 1. */
    val motion: Matrix4dc,
    /** Largest entry difference between a mapped cell frame and the other's. */
    val frameError: Double,
    /** Largest distance between a mapped cell centre and the other's. */
    val centreError: Double,
) {
    /** The rotation's 3 × 3 part, row by row, rounded to [decimals] places. */
    fun rotationRows(decimals: Int = 6): List<List<Double>> {
        val s = Math.pow(10.0, decimals.toDouble())
        val m = Matrix4d(motion)
        return (0..2).map { row -> (0..2).map { col -> Math.round(m[col, row] * s) / s + 0.0 } }
    }

    /** The rotation angle in degrees, 0 to 180. */
    val angleDegrees: Double
        get() = Math.toDegrees(kotlin.math.acos(((motion.m00() + motion.m11() + motion.m22() - 1) / 2).coerceIn(-1.0, 1.0)))

    /** The rotation rows and residuals, for `println`. */
    override fun toString(): String = "RigidMatch(rotation ${rotationRows()}, %.0f°, frame error %.1e, centre error %.1e)".format(angleDegrees, frameError, centreError)
}

/**
 * Stages of folds played one after another from [start].
 *
 * Progress runs from 0 (the start) to [stages]`.size` (every stage made); `at(1.5)` is the first stage made and the
 * second half made. [at] with one fraction per stage gives a slider per stage instead.
 */
class FoldSequence(
    /** The configuration before the first stage. */
    val start: Configuration,
    /** The stages, in order. */
    val stages: List<FoldStage>,
) {
    private val ends: List<Configuration> = stages.runningFold(start) { c, s -> c.fold(s) }

    /** The configuration after every stage. */
    val end: Configuration get() = ends.last()

    /** The configuration after the first [count] stages. */
    fun after(count: Int): Configuration = ends[count.coerceIn(0, stages.size)]

    /** The configuration at [progress], from 0 to `stages.size`. */
    fun at(progress: Double): Configuration {
        val p = progress.coerceIn(0.0, stages.size.toDouble())
        val whole = min(floor(p).toInt(), stages.size)
        if (whole == stages.size) return end
        return ends[whole].fold(stages[whole], p - whole)
    }

    /**
     * The configuration with stage `k` made `fractions[k]` of the way. Stages are applied in order, so a later
     * stage folds about its hinges wherever the earlier, partly made, stages have put them.
     */
    fun at(fractions: DoubleArray): Configuration {
        require(fractions.size == stages.size) { "need ${stages.size} fractions, got ${fractions.size}" }
        return stages.indices.fold(start) { c, k -> c.fold(stages[k], fractions[k].coerceIn(0.0, 1.0)) }
    }

    /**
     * Sample every stage [samples] times and report what goes wrong: a hinge that opens (by more than [gap]) or two
     * cells that pass through each other. An empty list means the sequence can be made with real cubes, as far as
     * the samples see.
     */
    fun problems(samples: Int = 24, gap: Double = 1e-6): List<String> {
        val out = ArrayList<String>()
        for (k in stages.indices) for (s in 1..samples) {
            val f = s.toDouble() / samples
            val c = ends[k].fold(stages[k], f)
            val g = c.maxHingeGap()
            if (g > gap) out += "stage ${stages[k].name} at %.2f: a hinge opens by %.2e".format(f, g)
            for ((i, j) in c.overlaps()) out += "stage ${stages[k].name} at %.2f: ${start.cells.cells[i].name} passes through ${start.cells.cells[j].name}".format(f)
        }
        return out
    }
}

/**
 * The magic photo cube: eight unit cubes in a 2 × 2 × 2 block, joined in a ring by eight edge hinges, two red, two
 * green and four blue, which unfold and refold into a cube showing other faces.
 *
 * Coordinates, labels, hinges and both routes are those of Akleman (arXiv:2611.33505), with `y` up as in its
 * figures. Cells are named by the bit string `xyz` of their position: cell `011` is at `(−½, ½, ½)`. The red hinges
 * run along the top, between the front (`z = 1`) and back layers; the green ones run down the front and back,
 * between the left and right halves; the blue ones run along both sides, between the bottom and top layers. The
 * paper lists no hinge coordinates; these are read from its figure of the starting cube.
 *
 * Every angle is the paper's: the angle each group turns about its own hinge, right-handed about the hinge's
 * direction. Where a stage moves two groups by a quarter turn each in opposite senses, like the two leaves of a book
 * closing, the two groups end half a turn apart.
 */
object MagicPhotoCube {
    /** The eight cells and eight hinges, the block centred on the origin. */
    fun cells(): HingedCells {
        val cube = HingedCells()
        for (x in 0..1) for (y in 0..1) for (z in 0..1) cube.cube("$x$y$z", Vector3d(x - 0.5, y - 0.5, z - 0.5))
        fun v(x: Int, y: Int, z: Int) = Vector3d(x.toDouble(), y.toDouble(), z.toDouble())
        cube.hinge("000", "010", v(-1, 0, 0), v(-1, 0, -1), "blue")
        cube.hinge("010", "011", v(-1, 1, 0), v(0, 1, 0), "red")
        cube.hinge("011", "001", v(-1, 0, 0), v(-1, 0, 1), "blue")
        cube.hinge("001", "101", v(0, 0, 1), v(0, -1, 1), "green")
        cube.hinge("101", "111", v(1, 0, 0), v(1, 0, 1), "blue")
        cube.hinge("111", "110", v(0, 1, 0), v(1, 1, 0), "red")
        cube.hinge("110", "100", v(1, 0, 0), v(1, 0, -1), "blue")
        cube.hinge("100", "000", v(0, 0, -1), v(0, -1, -1), "green")
        return cube
    }

    /**
     * Route A, `R(−90°) G(−180°) B(−180°)`: the front and back layers open like a book on the red hinges into a flat
     * slab, the right half `X1 = {101, 111, 100, 110}` turns over on a green hinge, and two wings, `{100, 000}` and
     * `{101, 001}`, fold over on blue hinges onto the stationary base `{110, 111, 010, 011}`. It closes above where
     * it started.
     */
    fun redGreenBlue(cube: HingedCells = cells()): FoldSequence = FoldSequence(
        cube.rest(),
        listOf(
            FoldStage("red", listOf(
                Fold(cube.group("011", "001", "101", "111"), 5, -90.0),
                Fold(cube.group("110", "100", "000", "010"), 5, 90.0),
            )),
            FoldStage("green", listOf(Fold(cube.group("101", "111", "100", "110"), 7, -180.0))),
            FoldStage("blue", listOf(
                Fold(cube.group("100", "000"), 6, -180.0),
                Fold(cube.group("101", "001"), 2, -180.0),
            )),
        ),
    )

    /**
     * Route B, `B(−180°) R(−90°) G(+90°)`: the top layer's two pairs fold down on the blue hinges either side into a
     * flat slab below the start, the original `z` layers `Z1 = {011, 001, 101, 111}` and `Z0 = {110, 100, 000, 010}`
     * turn a quarter turn each on the red hinges, and the halves `X1 = {101, 111, 100, 110}` (+90°) and
     * `X0 = {011, 001, 010, 000}` (−90°) close like the leaves of a book on the green hinges. It closes below where
     * it started.
     */
    fun blueRedGreen(cube: HingedCells = cells()): FoldSequence = FoldSequence(
        cube.rest(),
        listOf(
            FoldStage("blue", listOf(
                Fold(cube.group("010", "011"), 0, -180.0),
                Fold(cube.group("110", "111"), 4, -180.0),
            )),
            FoldStage("red", listOf(
                Fold(cube.group("011", "001", "101", "111"), 5, -90.0),
                Fold(cube.group("110", "100", "000", "010"), 5, 90.0),
            )),
            FoldStage("green", listOf(
                Fold(cube.group("101", "111", "100", "110"), 3, 90.0),
                Fold(cube.group("011", "001", "010", "000"), 3, -90.0),
            )),
        ),
    )
}

private fun dist(a: Vector3dc, b: Vector3dc): Double {
    val dx = a.x() - b.x(); val dy = a.y() - b.y(); val dz = a.z() - b.z()
    return sqrt(dx * dx + dy * dy + dz * dz)
}

private fun axisName(n: Vector3dc): String {
    val ax = abs(n.x()); val ay = abs(n.y()); val az = abs(n.z())
    return when {
        ax >= ay && ax >= az -> if (n.x() > 0) "+x" else "-x"
        ay >= az -> if (n.y() > 0) "+y" else "-y"
        else -> if (n.z() > 0) "+z" else "-z"
    }
}
