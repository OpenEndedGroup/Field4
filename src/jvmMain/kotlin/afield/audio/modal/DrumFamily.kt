/**
 * Drums that change shape while every mode keeps its identity. As an outline bends, its modes change
 * pitch at different rates and cross. Sorted by pitch, mode 5 before a crossing and mode 5 after it
 * are different vibrations. What does vary smoothly is the space the lowest modes span together.
 *
 * [DrumFamily] solves a grid of sample shapes, all on one deformed mesh so nodes correspond, and turns
 * neighbouring bases to agree with a mass-weighted orthogonal Procrustes fit. The aligned bases, a
 * *frame*, can be interpolated. [DrumFamily.at] assembles stiffness and mass for a shape between the
 * samples, projects them into the interpolated frame and solves a matrix of a couple of dozen rows. [DrumFamily.follow] also matches
 * the result to a previous [DrumPose] by overlap, and [ModalDrum] uses the same overlap to carry
 * ringing modes from one pose to the next.
 *
 * The idea of interpolating the subspace instead of the modes is from Nittoor, Benchekroun, Chang,
 * Trusty and Grinspun, "Spectral Frame Fields over Shape Spaces" (arXiv:2612.26610, 2026), who train
 * a neural network to evaluate the frame. Here a table of solves does it; no code is taken.
 */
package afield.audio.modal

import afield.geometry.path.FLine
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The drums [shape]`(u, v)` for u in [uRange] and v in [vRange], solved at [uSamples] × [vSamples]
 * shapes when constructed and quick to evaluate anywhere between. Use `vSamples = 1` for a family with
 * one parameter; v then stays at the start of its range.
 *
 * @param count how many of the lowest modes you want to rely on.
 * @param guard extra modes carried above them. The frame is least accurate where a mode enters or
 *   leaves the top of the set, and the guards keep that away from the modes you asked for.
 * @param h mesh spacing on the unit disk that every shape is stretched from. Deeply lobed outlines need a
 *   finer one: 0.07 for lobes of 0.4.
 */
class DrumFamily @JvmOverloads constructor(
    val uRange: ClosedFloatingPointRange<Double>,
    val vRange: ClosedFloatingPointRange<Double> = 0.0..0.0,
    val uSamples: Int = 9,
    val vSamples: Int = 1,
    val count: Int = 12,
    val guard: Int = 8,
    h: Double = 0.1,
    /** The outline at (u, v). It should change smoothly with both. */
    val shape: (Double, Double) -> PolarShape,
) {
    /** The unit-disk mesh every shape is stretched from. */
    val base: DrumMesh = polarDrumMesh(h) { 1.0 }

    /** Modes in the frame: [count] plus [guard]. */
    val size: Int = count + guard

    /** Sample frames, `frames[iu * vSamples + iv][node * size + column]`. */
    private val frames: Array<DoubleArray>

    /**
     * How well neighbouring samples agree about the first [count] modes: the smallest share (0 to 1,
     * as a cosine) of any combination of them that the neighbour's whole frame can represent, over
     * every pair of neighbours. Well below 1, use more samples or more guard modes.
     */
    val alignment: Double

    /** λ of the lowest mode in the middle of the family; [DrumPose.ratios] are relative to it. */
    val referenceLambda: Double

    init {
        require(uSamples >= 2 && vSamples >= 1) { "need at least 2 samples in u and 1 in v, got $uSamples × $vSamples" }
        require(count >= 1 && guard >= 0) { "need count ≥ 1 and guard ≥ 0, got $count and $guard" }
        val meshes = Array(uSamples * vSamples) { meshAt(sampleU(it / vSamples), sampleV(it % vSamples)) }
        val solved = arrayOfNulls<DrumModes>(meshes.size)
        IntStream.range(0, meshes.size).parallel().forEach { solved[it] = meshes[it].modes(size, tolerance = 1e-8) }
        val raw = Array(meshes.size) { s ->
            DoubleArray(base.nodeCount * size) { i -> solved[s]!!.shapes[i % size][i / size] }
        }
        val mass = Array(meshes.size) { meshes[it].nodeMass() }

        // Overlaps between neighbours on the grid, in both directions.
        val neighbours = Array(meshes.size) { ArrayList<Pair<Int, Array<DoubleArray>>>() }
        for (s in meshes.indices) for (t in listOf(if (s % vSamples > 0) s - 1 else -1, s - vSamples)) {
            if (t < 0) continue
            val c = overlap(raw[s], mass[s], raw[t], mass[t], size)
            neighbours[s] += t to c
            neighbours[t] += s to transposed(c)
        }
        alignment = min(1.0, neighbours.minOf { edges -> edges.minOf { (_, c) -> covered(c, count) } })

        // Turn each basis onto the one before it, then settle: each onto the sum of all its neighbours,
        // so no direction of travel across the grid is favoured. A line of samples needs no settling.
        val turns = arrayOfNulls<Array<DoubleArray>>(meshes.size)
        turns[0] = Array(size) { i -> DoubleArray(size) { if (i == it) 1.0 else 0.0 } }
        for (s in 1 until meshes.size) {
            val (t, c) = neighbours[s].first { (t, _) -> t < s }
            turns[s] = polarFactor(multiply(c, turns[t]!!))
        }
        if (vSamples > 1) repeat(SETTLE) {
            for (s in meshes.indices) {
                val sum = Array(size) { DoubleArray(size) }
                for ((t, c) in neighbours[s]) {
                    val m = multiply(c, turns[t]!!)
                    for (i in 0 until size) for (k in 0 until size) sum[i][k] += m[i][k]
                }
                turns[s] = polarFactor(sum)
            }
        }
        frames = Array(meshes.size) { turned(raw[it], turns[it]!!, size) }
        referenceLambda = at(0.5 * (uRange.start + uRange.endInclusive), 0.5 * (vRange.start + vRange.endInclusive)).modes.lambda[0]
    }

    private fun sampleU(i: Int) = uRange.start + (uRange.endInclusive - uRange.start) * i / (uSamples - 1)

    private fun sampleV(i: Int) = if (vSamples == 1) vRange.start else vRange.start + (vRange.endInclusive - vRange.start) * i / (vSamples - 1)

    /** The mesh of the drum at (u, v): [base], stretched. */
    fun meshAt(u: Double, v: Double = vRange.start): DrumMesh {
        val outline = shape(u, v)
        require(outline.minRadius(120) > 0.05) { "the outline at ($u, $v) folds through its centre" }
        val mesh = base.polarMorphed(outline, CENTRE)
        require((0 until mesh.triangleCount).all { mesh.triArea(it) > 0 }) {
            "the outline at ($u, $v) is too deeply lobed for this mesh; use a smaller h or a gentler shape"
        }
        return mesh
    }

    /** The drum at (u, v) by a full eigensolve on the same mesh, to check [at] against. */
    fun exact(u: Double, v: Double = vRange.start): DrumModes = meshAt(u, v).modes(count)

    /**
     * The drum at (u, v), modes ordered by pitch, from the interpolated frame. Values outside the
     * family's ranges are clamped to them.
     */
    fun at(u: Double, v: Double = vRange.start): DrumPose = solve(u, v, null)

    /**
     * The drum at (u, v) with its modes in the same order as [previous]: mode k here is the vibration
     * that overlaps mode k there the most, wherever it now lies in pitch. Modes that share a pitch
     * may be mixed freely, so those are turned to match [previous].
     *
     * Two modes of the same symmetry do not cross: they approach, exchange shapes and part. No
     * labelling is right for both pitch and shape there. A long step past such a place keeps the shape
     * and a series of short ones keeps the pitch curve. A step so long that some mode here is not
     * clearly any one of the old ones is taken in halves, so a slow frame rate does not swap modes.
     */
    fun follow(previous: DrumPose, u: Double, v: Double = vRange.start): DrumPose {
        require(previous.family === this) { "the previous pose belongs to another family" }
        return follow(previous, u.coerceIn(uRange), v.coerceIn(vRange), HALVINGS)
    }

    private fun follow(previous: DrumPose, u: Double, v: Double, halvings: Int): DrumPose {
        val pose = solve(u, v, previous)
        if (halvings == 0 || (0 until count).all { abs(pose.overlap(it, previous, it)) > SURE }) return pose
        val half = follow(previous, (previous.u + u) / 2, (previous.v + v) / 2, halvings - 1)
        return follow(half, u, v, halvings - 1)
    }

    /** [steps] poses evenly along the line from (u0, v0) to (u1, v1), each following the one before. */
    @JvmOverloads
    fun path(u0: Double, u1: Double, v0: Double = vRange.start, v1: Double = v0, steps: Int = 33): List<DrumPose> {
        require(steps >= 2) { "a path needs at least 2 steps, got $steps" }
        val out = ArrayList<DrumPose>(steps)
        for (i in 0 until steps) {
            val t = i.toDouble() / (steps - 1)
            val u = u0 + (u1 - u0) * t; val v = v0 + (v1 - v0) * t
            out += if (i == 0) at(u, v) else follow(out.last(), u, v)
        }
        return out
    }

    /**
     * Where in the (u, v) plane two of the [modes] lowest modes share a pitch, for a family whose shapes
     * are all mirror-symmetric about the x axis (cosine terms only). Each mode is then even or odd in y,
     * an even and an odd one may cross, and the crossings of one pair form a curve. [resolution] is the
     * number of cells across the narrower range.
     */
    @JvmOverloads
    fun crossings(modes: Int = 8, resolution: Int = 60): List<DrumCrossing> {
        require(vSamples > 1) { "crossings are curves in a plane; this family has one parameter" }
        require(modes in 2..size) { "asked for $modes modes of the frame's $size" }
        val u0 = uRange.start; val u1 = uRange.endInclusive; val v0 = vRange.start; val v1 = vRange.endInclusive
        val plane = drumMesh(doubleArrayOf(u0, v0, u1, v0, u1, v1, u0, v1), min(u1 - u0, v1 - v0) / resolution)
        // The node nearest each node's mirror image: enough to tell an even mode from an odd one.
        val mirror = IntArray(base.nodeCount) { n ->
            (0 until base.nodeCount).minBy { m -> (base.x[m] - base.x[n]).let { it * it } + (base.y[m] + base.y[n]).let { it * it } }
        }
        val levels = arrayOfNulls<Pair<DoubleArray, DoubleArray>>(plane.nodeCount)
        IntStream.range(0, plane.nodeCount).parallel().forEach { n ->
            require(shape(plane.x[n], plane.y[n]).sine.all { abs(it) < 1e-9 }) { "crossings needs shapes that are symmetric about the x axis" }
            val drum = at(plane.x[n], plane.y[n]).modes
            val (even, odd) = drum.lambda.indices.partition { k ->
                val s = drum.shapes[k]
                mirror.indices.sumOf { s[it] * s[mirror[it]] } > 0
            }
            levels[n] = DoubleArray(even.size) { drum.lambda[even[it]] } to DoubleArray(odd.size) { drum.lambda[odd[it]] }
        }
        val out = ArrayList<DrumCrossing>()
        // Where even mode i meets odd mode j, i + j modes lie below the two of them.
        for (i in 0 until modes) for (j in 0 until modes) {
            if (i + j + 2 > modes || levels.any { it!!.first.size <= i || it.second.size <= j }) continue
            val line = plane.zeroLines(DoubleArray(plane.nodeCount) { levels[it]!!.first[i] - levels[it]!!.second[j] })
            if (line.nodes.isNotEmpty()) out += DrumCrossing(i + j, line)
        }
        return out
    }

    /** Cubic Lagrange weights of the (up to four) samples around [x], and the first one's index. */
    private fun stencil(x: Double, range: ClosedFloatingPointRange<Double>, samples: Int): Pair<Int, DoubleArray> {
        if (samples == 1) return 0 to doubleArrayOf(1.0)
        val t = (x - range.start) / (range.endInclusive - range.start) * (samples - 1)
        val points = min(4, samples)
        val first = (t.toInt() - (points - 1) / 2).coerceIn(0, samples - points)
        return first to DoubleArray(points) { i ->
            var w = 1.0
            for (j in 0 until points) if (j != i) w *= (t - first - j) / (i - j)
            w
        }
    }

    private fun solve(u0: Double, v0: Double, previous: DrumPose?): DrumPose {
        val u = u0.coerceIn(uRange); val v = v0.coerceIn(vRange)
        val p = size; val nodes = base.nodeCount
        val (iu, wu) = stencil(u, uRange, uSamples)
        val (iv, wv) = stencil(v, vRange, vSamples)
        val frame = DoubleArray(nodes * p)
        for (a in wu.indices) for (b in wv.indices) {
            val w = wu[a] * wv[b]
            if (w == 0.0) continue
            val f = frames[(iu + a) * vSamples + iv + b]
            for (i in frame.indices) frame[i] += w * f[i]
        }

        // K and M of this shape, applied to the frame and projected into it.
        val mesh = meshAt(u, v)
        val kf = DoubleArray(nodes * p); val mf = DoubleArray(nodes * p)
        mesh.forEachElementEntry(0.5) { i, j, k, m ->
            if (!mesh.boundary[i] && !mesh.boundary[j]) for (c in 0 until p) {
                kf[i * p + c] += k * frame[j * p + c]
                mf[i * p + c] += m * frame[j * p + c]
            }
        }
        val kr = gram(frame, kf, nodes, p)
        val mr = gram(frame, mf, nodes, p)

        // Orthonormalise the frame symmetrically, which moves it least and so keeps it smooth.
        val s = inverseSqrt(mr)
        val reduced = multiply(multiply(s, kr), s)
        for (i in 0 until p) for (j in 0 until i) { val m = 0.5 * (reduced[i][j] + reduced[j][i]); reduced[i][j] = m; reduced[j][i] = m }
        val vectors = Array(p) { DoubleArray(p) }
        val values = jacobiEigen(reduced, vectors)
        val order = values.indices.sortedBy { values[it] }
        var lambda = DoubleArray(p) { values[order[it]] }
        var turn = Array(p) { k -> DoubleArray(p) { vectors[it][order[k]] } } // turn[mode][frame column]
        if (previous == null) {
            for (row in turn) if (row[largest(row)] < 0) for (i in row.indices) row[i] = -row[i]
        } else {
            val matched = matchModes(lambda, turn, previous.turn)
            lambda = matched.first; turn = matched.second
        }

        val columns = multiply(turn, s) // mode ← interpolated frame, s being symmetric
        val shapes = Array(p) { k ->
            val c = columns[k]
            DoubleArray(nodes) { n -> var sum = 0.0; for (q in 0 until p) sum += c[q] * frame[n * p + q]; sum }
        }
        return DrumPose(this, u, v, DrumModes(mesh, lambda, shapes, 0), turn)
    }
}

/** A curve of shapes at which two modes share a pitch, from [DrumFamily.crossings]. */
class DrumCrossing(
    /** How many modes lie below the pair: the pair's lower index in pitch order. */
    val rank: Int,
    /** The curve, in (u, v) coordinates, as separate short segments. */
    val line: FLine,
)

/**
 * One drum of a [DrumFamily]. Its [modes] are in pitch order when it came from [DrumFamily.at], and
 * in the order of the pose before it when it came from [DrumFamily.follow]; the lowest is always
 * first, since a drum's fundamental never crosses another mode. Pass poses to [ModalDrum.retune].
 */
class DrumPose internal constructor(
    /** The family this drum belongs to. */
    val family: DrumFamily,
    /** First shape parameter. */
    val u: Double,
    /** Second shape parameter. */
    val v: Double,
    /** Every mode in the frame, the family's guard modes included, as an ordinary set of drum modes. */
    val modes: DrumModes,
    /** Orthogonal: `turn[k]` is mode k in the frame's coordinates. */
    internal val turn: Array<DoubleArray>,
) : ModeSet {
    override val lambda: DoubleArray get() = modes.lambda

    /** Each mode's frequency relative to the lowest one in the middle of the family, so a drum that grows goes flat. */
    override fun ratios(): DoubleArray = DoubleArray(lambda.size) { sqrt(lambda[it] / family.referenceLambda) }

    override fun strikeShape(px: Double, py: Double, radius: Double): DoubleArray = modes.strikeShape(px, py, radius)

    /** Mode indices from the lowest pitch to the highest. */
    fun byPitch(): List<Int> = lambda.indices.sortedBy { lambda[it] }

    /** How much of mode [mode] here is mode [other] of [pose]: ±1 for the same vibration, 0 for unrelated ones. */
    fun overlap(mode: Int, pose: DrumPose, other: Int): Double = dotOf(turn[mode], pose.turn[other])

    /**
     * What a pickup resting on the skin hears of each mode. The point ([x], [y]) is on the unit disk
     * the shapes are stretched from, so it moves with the skin.
     */
    fun pickup(x: Double, y: Double): DoubleArray {
        val r = family.shape(u, v).stretch(x, y, CENTRE)
        return DoubleArray(modes.count) { modes.valueAt(it, x * r, y * r) }
    }

    override fun toString(): String = "drum at (%.3f, %.3f): %d modes + %d guards".format(u, v, family.count, family.guard)
}

/** The radius inside which the meshes are stretched gently; see [polarMorphed]. */
private const val CENTRE = 0.15

/** Passes over the grid when settling the frames; the error stops improving much past this. */
private const val SETTLE = 40

/** Two modes closer in λ than this (relative) are treated as sharing a pitch. */
private const val SAME_PITCH = 1e-3

/** A mode is matched for sure when it overlaps its old self by more than this. */
private const val SURE = 0.8

/** How often [DrumFamily.follow] may halve a step to be sure. */
private const val HALVINGS = 5

/**
 * Reorder and sign the modes ([lambda] ascending, rows of [turn]) to match the rows of [previous].
 * Modes sharing a pitch are first turned within their own plane onto the previous modes that lie
 * closest to it.
 */
private fun matchModes(lambda: DoubleArray, turn: Array<DoubleArray>, previous: Array<DoubleArray>): Pair<DoubleArray, Array<DoubleArray>> {
    val p = lambda.size
    var start = 0
    while (start < p) {
        var end = start + 1
        while (end < p && lambda[end] - lambda[end - 1] < SAME_PITCH * lambda[end]) end++
        val m = end - start
        if (m > 1) {
            val wanted = previous.indices.sortedByDescending { q -> (start until end).sumOf { k -> dotOf(turn[k], previous[q]).let { it * it } } }.take(m)
            val c = Array(m) { a -> DoubleArray(m) { b -> dotOf(turn[start + a], previous[wanted[b]]) } }
            val q = polarFactor(c)
            val rows = Array(m) { b -> DoubleArray(p) { i -> var s = 0.0; for (a in 0 until m) s += q[a][b] * turn[start + a][i]; s } }
            // The pitch of a mix is the energy-weighted mean of the pitches mixed.
            val mixed = DoubleArray(m) { b -> var s = 0.0; for (a in 0 until m) s += q[a][b] * q[a][b] * lambda[start + a]; s }
            for (b in 0 until m) { turn[start + b] = rows[b]; lambda[start + b] = mixed[b] }
        }
        start = end
    }
    val overlap = Array(p) { k -> DoubleArray(p) { dotOf(turn[k], previous[it]) } }
    val pairs = ArrayList<IntArray>(p * p)
    for (k in 0 until p) for (q in 0 until p) pairs += intArrayOf(k, q)
    pairs.sortByDescending { abs(overlap[it[0]][it[1]]) }
    val from = IntArray(p) { -1 }; val used = BooleanArray(p)
    for ((k, q) in pairs) if (!used[k] && from[q] < 0) { from[q] = k; used[k] = true }
    return DoubleArray(p) { lambda[from[it]] } to Array(p) { q ->
        val row = turn[from[q]]
        if (overlap[from[q]][q] < 0) DoubleArray(p) { -row[it] } else row
    }
}

/** Lumped mass per node, 0 on the clamped rim. */
private fun DrumMesh.nodeMass(): DoubleArray {
    val m = DoubleArray(nodeCount)
    for (t in 0 until triangleCount) {
        val a = triArea(t) * (density?.get(t) ?: 1.0) / 3
        for (i in 0..2) m[tris[3 * t + i]] += a
    }
    for (i in m.indices) if (boundary[i]) m[i] = 0.0
    return m
}

/** Mass-weighted overlaps of the columns of [a] with those of [b], on two shapes whose nodes correspond. */
private fun overlap(a: DoubleArray, massA: DoubleArray, b: DoubleArray, massB: DoubleArray, p: Int): Array<DoubleArray> {
    val c = Array(p) { DoubleArray(p) }
    for (n in massA.indices) {
        val w = sqrt(massA[n] * massB[n])
        if (w == 0.0) continue
        for (i in 0 until p) { val x = w * a[n * p + i]; for (j in 0 until p) c[i][j] += x * b[n * p + j] }
    }
    return c
}

/** The smallest singular value of the first [wanted] rows of [c]. */
private fun covered(c: Array<DoubleArray>, wanted: Int): Double {
    val g = Array(wanted) { i -> DoubleArray(wanted) { j -> dotOf(c[i], c[j]) } }
    return sqrt(max(0.0, jacobiEigen(g, Array(wanted) { DoubleArray(wanted) }).min()))
}

/** [frame]·[q], node by node. */
private fun turned(frame: DoubleArray, q: Array<DoubleArray>, p: Int): DoubleArray {
    val out = DoubleArray(frame.size)
    for (n in 0 until frame.size / p) for (a in 0 until p) {
        val x = frame[n * p + a]
        if (x != 0.0) for (b in 0 until p) out[n * p + b] += x * q[a][b]
    }
    return out
}

private fun transposed(a: Array<DoubleArray>) = Array(a[0].size) { i -> DoubleArray(a.size) { a[it][i] } }

/** The orthogonal matrix nearest [c]. */
private fun polarFactor(c: Array<DoubleArray>): Array<DoubleArray> {
    val p = c.size
    return multiply(c, inverseSqrt(Array(p) { i -> DoubleArray(p) { j -> var s = 0.0; for (k in 0 until p) s += c[k][i] * c[k][j]; s } }))
}

/** S^(−1/2) of a symmetric positive matrix. */
private fun inverseSqrt(a: Array<DoubleArray>): Array<DoubleArray> {
    val p = a.size
    val vectors = Array(p) { DoubleArray(p) }
    val values = jacobiEigen(a, vectors)
    val scale = DoubleArray(p) { 1 / sqrt(max(values[it], 1e-14)) }
    return Array(p) { i -> DoubleArray(p) { j -> var s = 0.0; for (k in 0 until p) s += vectors[i][k] * scale[k] * vectors[j][k]; s } }
}

/** AᵀB for two node × [p] matrices stored by row, taken as symmetric. */
private fun gram(a: DoubleArray, b: DoubleArray, nodes: Int, p: Int): Array<DoubleArray> {
    val out = Array(p) { DoubleArray(p) }
    for (n in 0 until nodes) for (i in 0 until p) {
        val x = a[n * p + i]
        if (x != 0.0) for (j in 0..i) out[i][j] += x * b[n * p + j]
    }
    for (i in 0 until p) for (j in 0 until i) out[j][i] = out[i][j]
    return out
}

private fun multiply(a: Array<DoubleArray>, b: Array<DoubleArray>): Array<DoubleArray> = Array(a.size) { i ->
    val row = DoubleArray(b[0].size)
    for (k in b.indices) { val x = a[i][k]; if (x != 0.0) for (j in row.indices) row[j] += x * b[k][j] }
    row
}

private fun largest(a: DoubleArray): Int { var best = 0; for (i in a.indices) if (abs(a[i]) > abs(a[best])) best = i; return best }

private fun dotOf(a: DoubleArray, b: DoubleArray): Double { var s = 0.0; for (i in a.indices) s += a[i] * b[i]; return s }
