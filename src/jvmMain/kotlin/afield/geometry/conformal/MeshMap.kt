@file:afield.runtime.completion.CompletionCategory("Math")

/**
 * A triangle mesh whose corners have moved, as a [PlaneMap] ([MeshMap]), and a way to move them by a few pins ([PinnedMesh]).
 *
 * ```kotlin
 * val mesh = PlanarMesh.grid(40)
 * // two pins stay where they are, and one moves
 * val pins = mesh.pin(vec(0.1, 0.1)) + mesh.pin(vec(0.9, 0.1)) + mesh.pin(vec(0.5, 0.8), vec(0.7, 0.75))
 * val sheet = PinnedMesh(mesh, pins.keys).rigid(pins, rounds = 40)
 * line.through(sheet)
 * ```
 *
 * Each point moves with the triangle it is in. A shader can run the same map: see `mapHere`.
 *
 * [PinnedMesh.rigid] is the local and global iteration of Sorkine and Alexa, "As-rigid-as-possible surface modeling" (2007), with one
 * rotation for each triangle, as in Liu, Zhang, Xu, Gotsman and Gortler, "A local/global approach to mesh parameterization" (2008).
 *
 * Tests: `MeshMapTest`, `BeltramiTest`, `ShaderMapTest`.
 */

package afield.geometry.conformal

import afield.geometry.mesh.MeshSolver
import afield.geometry.mesh.cotangentLaplacianMatrix
import afield.geometry.mesh.cotangentWeights
import afield.geometry.mesh.topology
import afield.geometry.path.Bending
import afield.geometry.path.MapPoint
import afield.geometry.path.PlaneMap

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The map that takes each vertex `i` of [mesh] to `(u[i], v[i])`, and everything between them along with its triangle.
 *
 * It runs both ways, so lines and pictures go `through` it, and a shader can run it too. There is nothing outside the mesh. Where
 * triangles have been turned over ([flipped]), several places land on the same one, and going back finds one of them.
 *
 * The arrays are kept and not copied. To move the mesh again, make another map: what depends on [mesh] alone is worked out once.
 *
 * @param u where each vertex goes, across.
 * @param v where each vertex goes, down.
 */
open class MeshMap(val mesh: PlanarMesh, val u: DoubleArray, val v: DoubleArray) : PlaneMap {
    init {
        require(u.size == mesh.vertexCount && v.size == mesh.vertexCount) { "the mesh has ${mesh.vertexCount} vertices, and there are ${u.size} and ${v.size} places for them to go" }
    }

    internal val here get() = mesh.finder
    internal val there by lazy { TriangleFinder(u, v, mesh.triangles) }
    private val kinks by lazy { kinks(here, there) }
    private val kinksBack by lazy { kinks(there, here) }

    /** The number of triangles that have been turned over or squashed flat. Zero means that no two places land on the same one inside the mesh. */
    val flipped: Int by lazy { (0 until mesh.triangleCount).count { !(here.area(it) * there.area(it) > 0) } }

    /** For each triangle, how far the map strays from its own affine one a triangle away. */
    private fun kinks(from: TriangleFinder, to: TriangleFinder): DoubleArray {
        val across = MapPoint()
        val down = MapPoint()
        val slopes = DoubleArray(4 * mesh.triangleCount)
        for (t in 0 until mesh.triangleCount) {
            across.dx = 1.0
            across.dy = 0.0
            down.dx = 0.0
            down.dy = 1.0
            from.carry(t, across, to)
            from.carry(t, down, to)
            slopes[4 * t] = across.dx
            slopes[4 * t + 1] = across.dy
            slopes[4 * t + 2] = down.dx
            slopes[4 * t + 3] = down.dy
        }
        val most = DoubleArray(mesh.triangleCount)
        val pairs = mesh.beside
        for (k in pairs.indices step 2) {
            val a = pairs[k]
            val b = pairs[k + 1]
            var turn = 0.0
            for (i in 0..3) turn += (slopes[4 * a + i] - slopes[4 * b + i]).let { it * it }
            turn = sqrt(turn)
            most[a] = max(most[a], turn * from.size[a])
            most[b] = max(most[b], turn * from.size[b])
        }
        return most
    }

    override val bending get() = Bending.HINTED

    override fun push(p: MapPoint) = move(p, here, there, kinks)

    override fun pull(p: MapPoint): Boolean {
        val t = there.find(p.x, p.y)
        if (t < 0) return false
        there.carry(t, p, here)
        return true
    }

    override fun reversed(): PlaneMap = Back(this)

    private fun move(p: MapPoint, from: TriangleFinder, to: TriangleFinder, kinks: DoubleArray) {
        val t = from.find(p.x, p.y)
        if (t < 0) {
            p.x = Double.NaN
            p.y = Double.NaN
            return
        }
        val size = from.size[t]
        p.detail(kinks[t], size / 2)
        p.detail(Double.MAX_VALUE, 8 * size)
        from.carry(t, p, to)
    }

    /** [map] the other way round, with the slope of the triangle rather than one from differences, which would reach into the next. */
    internal class Back(val map: MeshMap) : PlaneMap {
        override val bending get() = Bending.HINTED
        override fun push(p: MapPoint) = map.move(p, map.there, map.here, map.kinksBack)
        override fun pull(p: MapPoint): Boolean {
            map.push(p)
            return p.x.isFinite() && p.y.isFinite()
        }
        override fun reversed(): PlaneMap = map
    }
}

/** Says which of the [triangles] a point is in, by way of a grid of squares that each list the triangles touching them. */
internal class TriangleFinder(val x: DoubleArray, val y: DoubleArray, val triangles: IntArray) {
    private val count = triangles.size / 3

    /** The longest side of each triangle's box. */
    val size = DoubleArray(count) { max(high(x, it) - low(x, it), high(y, it) - low(y, it)) }
    val x0 = x.min()
    val y0 = y.min()
    val wide = max(x.max() - x0, 1e-300)
    val tall = max(y.max() - y0, 1e-300)
    val columns = sqrt(count * wide / tall).toInt().coerceIn(1, 2000)
    val rows = (count / columns).coerceIn(1, 2000)

    /** The largest coordinate. A 32-bit float this big is out by up to 2^-24 of it. */
    val reach = max(max(abs(x0), abs(x0 + wide)), max(abs(y0), abs(y0 + tall)))

    /** Where each square's triangles start in [listed]. */
    private val starts = IntArray(columns * rows + 1)
    private val listed: IntArray

    init {
        eachSquare { square, _ -> starts[square + 1]++ }
        for (k in 1..columns * rows) starts[k] += starts[k - 1]
        val next = starts.copyOf()
        listed = IntArray(starts.last())
        eachSquare { square, t -> listed[next[square]++] = t }
    }

    /** What a shader needs: each corner's place, two floats, then [starts], then [listed]. */
    val numbers: FloatArray by lazy {
        FloatArray(2 * x.size + starts.size + listed.size).also { out ->
            for (i in x.indices) {
                out[2 * i] = x[i].toFloat()
                out[2 * i + 1] = y[i].toFloat()
            }
            for (i in starts.indices) out[2 * x.size + i] = starts[i].toFloat()
            for (i in listed.indices) out[2 * x.size + starts.size + i] = listed[i].toFloat()
        }
    }

    private fun low(at: DoubleArray, t: Int) = min(at[triangles[3 * t]], min(at[triangles[3 * t + 1]], at[triangles[3 * t + 2]]))
    private fun high(at: DoubleArray, t: Int) = max(at[triangles[3 * t]], max(at[triangles[3 * t + 1]], at[triangles[3 * t + 2]]))
    private fun column(px: Double) = ((px - x0) / wide * columns).toInt().coerceIn(0, columns - 1)
    private fun row(py: Double) = ((py - y0) / tall * rows).toInt().coerceIn(0, rows - 1)

    private inline fun eachSquare(each: (square: Int, triangle: Int) -> Unit) {
        for (t in 0 until count) {
            // a shader works out the square in 32-bit floats, and may be one off beside an edge
            val slack = max(SLACK * size[t], reach / (1 shl 21))
            for (j in row(low(y, t) - slack)..row(high(y, t) + slack)) for (i in column(low(x, t) - slack)..column(high(x, t) + slack)) each(j * columns + i, t)
        }
    }

    /** Twice triangle [t]'s area, negative if it is clockwise. */
    fun area(t: Int): Double {
        val a = triangles[3 * t]
        val b = triangles[3 * t + 1]
        val c = triangles[3 * t + 2]
        return (x[b] - x[a]) * (y[c] - y[a]) - (x[c] - x[a]) * (y[b] - y[a])
    }

    /** The first triangle with ([px], [py]) in it, or -1. */
    fun find(px: Double, py: Double): Int {
        if (!(px.isFinite() && py.isFinite())) return -1
        val square = row(py) * columns + column(px)
        var best = -1
        var most = -SLACK
        for (k in starts[square] until starts[square + 1]) {
            val t = listed[k]
            val a = triangles[3 * t]
            val b = triangles[3 * t + 1]
            val c = triangles[3 * t + 2]
            val area = area(t)
            if (area == 0.0) continue
            val wb = ((px - x[a]) * (y[c] - y[a]) - (x[c] - x[a]) * (py - y[a])) / area
            val wc = ((x[b] - x[a]) * (py - y[a]) - (px - x[a]) * (y[b] - y[a])) / area
            val inside = min(min(wb, wc), 1 - wb - wc)
            if (inside >= 0) return t
            if (inside > most) {
                most = inside
                best = t
            }
        }
        return best
    }

    /** Move [p] and its derivative by the affine map that takes triangle [t]'s corners to where [to] has them. */
    fun carry(t: Int, p: MapPoint, to: TriangleFinder) {
        val u = to.x
        val v = to.y
        val a = triangles[3 * t]
        val b = triangles[3 * t + 1]
        val c = triangles[3 * t + 2]
        val bx = x[b] - x[a]
        val by = y[b] - y[a]
        val cx = x[c] - x[a]
        val cy = y[c] - y[a]
        val area = bx * cy - cx * by
        val wb = ((p.x - x[a]) * cy - cx * (p.y - y[a])) / area
        val wc = (bx * (p.y - y[a]) - (p.x - x[a]) * by) / area
        val sb = (p.dx * cy - cx * p.dy) / area
        val sc = (bx * p.dy - p.dx * by) / area
        p.x = u[a] + wb * (u[b] - u[a]) + wc * (u[c] - u[a])
        p.y = v[a] + wb * (v[b] - v[a]) + wc * (v[c] - v[a])
        p.dx = sb * (u[b] - u[a]) + sc * (u[c] - u[a])
        p.dy = sb * (v[b] - v[a]) + sc * (v[c] - v[a])
    }

    companion object {
        /** How far outside a triangle counts as on its edge, as a fraction of it: lines hold their points as floats. */
        const val SLACK = 1e-5
    }
}

/**
 * A mesh held by a few of its vertices, the [pins]. Say where the pins go, and the rest of the mesh follows.
 *
 * The equations depend on the mesh and on which vertices are pinned, and not on where the pins are. They are factored once, here, and
 * each [rigid] or [harmonic] after that only substitutes into them, which is quick enough to do in every frame.
 *
 * @param pins the vertices that are held, which are the keys of what [PlanarMesh.pin] gives. Each separate piece of the mesh needs one.
 */
class PinnedMesh(val mesh: PlanarMesh, pins: Collection<Int>) {
    /** The vertices that are held. */
    val pins: Set<Int> = pins.toSet().also { all ->
        require(all.all { it in 0 until mesh.vertexCount }) { "a pin has to be one of the mesh's ${mesh.vertexCount} vertices" }
    }

    private val topology = mesh.toTriMesh().topology()
    private val weights = topology.cotangentWeights(DoubleArray(3 * mesh.vertexCount) { if (it % 3 == 0) mesh.x[it / 3] else if (it % 3 == 1) mesh.y[it / 3] else 0.0 })
    private val solver = MeshSolver(topology)
    private val pinned = BooleanArray(mesh.vertexCount).also { b -> this.pins.forEach { b[it] = true } }

    /** The edges with a pin at one end only. */
    private val holds = topology.edges.indices.filter { e -> topology.edges[e].let { (a, b) -> pinned[a] != pinned[b] } }.toIntArray()

    /** The slopes of each triangle's three hat functions. */
    private val slopes = DoubleArray(6 * mesh.triangleCount).also { all ->
        val g = DoubleArray(6)
        for (t in 0 until mesh.triangleCount) {
            gradients(mesh, t, g)
            g.copyInto(all, 6 * t)
        }
    }
    private var last: MeshMap? = null

    init {
        require(everythingIsHeld()) { "each separate piece of the mesh needs a pin" }
        require(solver.factor(topology.cotangentLaplacianMatrix(weights, fixed = this.pins))) { "the mesh has triangles with no area" }
    }

    private fun everythingIsHeld(): Boolean {
        val seen = pinned.copyOf()
        val queue = ArrayDeque(pins)
        while (queue.isNotEmpty()) for (n in topology.neighbors(queue.removeFirst())) if (!seen[n]) {
            seen[n] = true
            queue += n
        }
        return seen.all { it }
    }

    /**
     * The harmonic map: each coordinate is as even as it can be on its own. It takes one solve and does not depend on what came before.
     * Pin the whole outline: where it is free it draws in towards the pins like stretched rubber, and [rigid] is what you want.
     *
     * @param to where each pin goes.
     */
    fun harmonic(to: Map<Int, DoubleArray>): MeshMap = solve(DoubleArray(2 * mesh.vertexCount), to)

    /**
     * The mesh turned and bent with each triangle kept as near its own shape and size as the pins allow, like a sheet of card.
     *
     * Each round finds how far each triangle has turned, and then the places that suit all those turns best. It starts from the
     * last answer, so that a few [rounds] a frame keep up with pins that move a little at a time. [reset] forgets that answer.
     *
     * @param to where each pin goes.
     * @param from start from this map of the same mesh instead: what another [PinnedMesh] last said, when a pin has been added.
     */
    fun rigid(to: Map<Int, DoubleArray>, rounds: Int = 4, from: MeshMap? = null): MeshMap {
        require(rounds > 0) { "it takes a round to move anything" }
        require(from == null || from.mesh === mesh) { "`from` is a map of another mesh" }
        var at = from ?: last ?: MeshMap(mesh, mesh.x, mesh.y)
        repeat(rounds) { at = solve(turned(at), to) }
        last = at
        return at
    }

    /** Make the next [rigid] start afresh. */
    fun reset() {
        last = null
    }

    /** What the vertices are pulled by when each triangle of the mesh has turned as far as it has in [map]. */
    private fun turned(map: MeshMap): DoubleArray {
        val right = DoubleArray(2 * mesh.vertexCount)
        for (t in 0 until mesh.triangleCount) {
            var ux = 0.0
            var uy = 0.0
            var vx = 0.0
            var vy = 0.0
            for (k in 0..2) {
                val i = mesh.triangles[3 * t + k]
                val gx = slopes[6 * t + 2 * k]
                val gy = slopes[6 * t + 2 * k + 1]
                ux += map.u[i] * gx
                uy += map.u[i] * gy
                vx += map.v[i] * gx
                vy += map.v[i] * gy
            }
            // the rotation nearest to this triangle's own slope
            var c = ux + vy
            var s = vx - uy
            val length = hypot(c, s)
            if (length > 0) {
                c /= length
                s /= length
            } else c = 1.0
            for (k in 0..2) {
                val i = mesh.triangles[3 * t + k]
                val gx = slopes[6 * t + 2 * k] * mesh.areas[t]
                val gy = slopes[6 * t + 2 * k + 1] * mesh.areas[t]
                right[2 * i] += c * gx - s * gy
                right[2 * i + 1] += s * gx + c * gy
            }
        }
        return right
    }

    private fun solve(right: DoubleArray, to: Map<Int, DoubleArray>): MeshMap {
        require(to.keys == pins) { "say where each pin goes, and nothing else: the pins are $pins, and these are ${to.keys}" }
        for (e in holds) {
            val (a, b) = topology.edges[e]
            val free = if (pinned[a]) b else a
            val p = to.getValue(if (pinned[a]) a else b)
            right[2 * free] += weights[e] * p[0]
            right[2 * free + 1] += weights[e] * p[1]
        }
        for ((pin, p) in to) {
            right[2 * pin] = p[0]
            right[2 * pin + 1] = p[1]
        }
        val at = solver.solve(right, 2)
        return MeshMap(mesh, DoubleArray(mesh.vertexCount) { at[2 * it] }, DoubleArray(mesh.vertexCount) { at[2 * it + 1] })
    }
}
