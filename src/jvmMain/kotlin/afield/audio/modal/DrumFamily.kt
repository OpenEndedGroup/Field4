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
 * @param h mesh spacing on the unit disk that every shape is stretched from.
 */
class DrumFamily @JvmOverloads constructor(
    val uRange: ClosedFloatingPointRange<Double>,
    val vRange: ClosedFloatingPointRange<Double> = 0.0..0.0,
    val uSamples: Int = 9,
    val vSamples: Int = 1,
    val count: Int = 12,
    val guard: Int = 8,
    h: Double = 0.08,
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
     * The worst agreement between neighbouring samples' subspaces: the cosine of the largest angle
     * between them, 1 when they coincide. Near 0 a sample's frame says nothing about its neighbour's;
     * use more samples, or more guard modes.
     */
    val alignment: Double

    /** λ of the lowest mode in the middle of the family; [DrumPose.ratios] are relative to it. */
    val referenceLambda: Double

    init {
        require(uSamples >= 2 && vSamples >= 1) { "need at least 2 samples in u and 1 in v, got $uSamples × $vSamples" }
        require(count >= 1 && guard >= 0) { "need count ≥ 1 and guard ≥ 0, got $count and $guard" }
        val meshes = Array(uSamples * vSamples) { meshAt(sampleU(it / vSamples), sampleV(it % vSamples)) }
        val solved = arrayOfNulls<DrumModes>(meshes.size)
        IntStream.range(0, meshes.size).parallel().forEach { solved[it] = meshes[it].modes(size, tolerance = 1e-9) }
        val raw = Array(meshes.size) { s ->
            DoubleArray(base.nodeCount * size) { i -> solved[s]!!.shapes[i % size][i / size] }
        }
        val mass = Array(meshes.size) { meshes[it].nodeMass() }
        // Transport along v on the first column, then along u on every row.
        var worst = 1.0
        for (iv in 1 until vSamples) worst = min(worst, alignFrame(raw[iv], mass[iv], raw[iv - 1], mass[iv - 1], size))
        for (iu in 1 until uSamples) for (iv in 0 until vSamples) {
            val s = iu * vSamples + iv; val previous = s - vSamples
            worst = min(worst, alignFrame(raw[s], mass[s], raw[previous], mass[previous], size))
        }
        frames = raw
        alignment = worst
        referenceLambda = at(0.5 * (uRange.start + uRange.endInclusive), 0.5 * (vRange.start + vRange.endInclusive)).modes.lambda[0]
    }

    private fun sampleU(i: Int) = uRange.start + (uRange.endInclusive - uRange.start) * i / (uSamples - 1)

    private fun sampleV(i: Int) = if (vSamples == 1) vRange.start else vRange.start + (vRange.endInclusive - vRange.start) * i / (vSamples - 1)

    /** The mesh of the drum at (u, v): [base], stretched. */
    fun meshAt(u: Double, v: Double = vRange.start): DrumMesh {
        val outline = shape(u, v)
        require(outline.minRadius(120) > 0.05) { "the outline at ($u, $v) folds through its centre" }
        return base.polarMorphed(outline)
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
     * and a series of short ones keeps the pitch curve.
     */
    fun follow(previous: DrumPose, u: Double, v: Double = vRange.start): DrumPose {
        require(previous.family === this) { "the previous pose belongs to another family" }
        return solve(u, v, previous)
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
        val s = inverseSqrt(mr).first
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
        val r = family.shape(u, v).radius(kotlin.math.atan2(y, x))
        return DoubleArray(modes.count) { modes.valueAt(it, x * r, y * r) }
    }

    override fun toString(): String = "drum at (%.3f, %.3f): %d modes + %d guards".format(u, v, family.count, family.guard)
}

/** Two modes closer in λ than this (relative) are treated as sharing a pitch. */
private const val SAME_PITCH = 1e-3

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
            val q = polarFactor(c).first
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

/**
 * Turn [frame] in place to agree with [target]: the orthogonal Q minimising the mass-weighted distance
 * between frame·Q and target. Returns the cosine of the largest angle between the two subspaces.
 */
private fun alignFrame(frame: DoubleArray, mass: DoubleArray, target: DoubleArray, targetMass: DoubleArray, p: Int): Double {
    val c = Array(p) { DoubleArray(p) }
    for (n in mass.indices) {
        val w = sqrt(mass[n] * targetMass[n])
        if (w == 0.0) continue
        for (a in 0 until p) { val x = w * frame[n * p + a]; for (b in 0 until p) c[a][b] += x * target[n * p + b] }
    }
    val (q, smallest) = polarFactor(c)
    val row = DoubleArray(p)
    for (n in mass.indices) {
        for (b in 0 until p) { var s = 0.0; for (a in 0 until p) s += frame[n * p + a] * q[a][b]; row[b] = s }
        row.copyInto(frame, n * p)
    }
    return smallest
}

/** The orthogonal matrix nearest [c], and [c]'s smallest singular value. */
private fun polarFactor(c: Array<DoubleArray>): Pair<Array<DoubleArray>, Double> {
    val p = c.size
    val (root, smallest) = inverseSqrt(Array(p) { i -> DoubleArray(p) { j -> var s = 0.0; for (k in 0 until p) s += c[k][i] * c[k][j]; s } })
    return multiply(c, root) to sqrt(max(0.0, smallest))
}

/** S^(−1/2) of a symmetric positive matrix, and its smallest eigenvalue. */
private fun inverseSqrt(a: Array<DoubleArray>): Pair<Array<DoubleArray>, Double> {
    val p = a.size
    val vectors = Array(p) { DoubleArray(p) }
    val values = jacobiEigen(a, vectors)
    val scale = DoubleArray(p) { 1 / sqrt(max(values[it], 1e-14)) }
    return Array(p) { i -> DoubleArray(p) { j -> var s = 0.0; for (k in 0 until p) s += vectors[i][k] * scale[k] * vectors[j][k]; s } } to values.min()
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
