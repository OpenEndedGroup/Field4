package afield.graphics.render

import afield.graphics.scene.fabricated.GaussianSplatRenderer
import afield.math.statistics.SmileMdsDistance
import afield.math.statistics.smileTsne
import afield.math.linalg.Vector3f
import java.nio.FloatBuffer
import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Neighbourhood-fitted Gaussian splats for a 3D projection of high-dimensional data, after
 * "Topo-GS: Continuous Rendering of 3D Projections with Neighborhood-Fitted Gaussians"
 * (arXiv:2605.17011).
 *
 * A scatter plot of a projection (PCA, UMAP, ...) shows dots; whether the dots belong to a sheet,
 * a tube or a cloud is left to the eye. Topo-GS draws each sample as a Gaussian whose shape comes
 * from the sample's neighbourhood in the *original* space, so a manifold the projection kept reads as
 * a continuous surface or tube. There is no image loss and no differentiable rasterizer; the fit is
 * three geometric steps, each implemented here from the paper's description:
 *
 * 1. **Centres.** Each high-dimensional neighbourhood is mapped into the layout by an orthogonal
 *    Procrustes fit (rotation and scale) to where the layout put it; every sample then moves part of
 *    the way towards the average of the positions its neighbourhoods predict for it. This is an
 *    as-rigid-as-possible prior that pulls a ragged layout back towards the local shape of the data.
 * 2. **Covariance.** The local covariance of each refined neighbourhood gives the splat's axes.
 * 3. **Orientation.** The axis that defines the regime (the normal of a disc, the direction of a
 *    needle) is averaged with its neighbours' a few times, so adjacent splats line up.
 *
 * The analyst picks the regime: [fit]'s `surface` runs from 0 (trajectory: needles along the local
 * direction) to 1 (surface: discs in the local plane). The result packs into
 * [GaussianSplatRenderer]'s 16-float layout ([pack]), so it draws through [SplatRaster] on the CPU or
 * the GPU splat renderer unchanged. [trustworthiness], [continuity] and [stress1] measure the layout
 * against the original data before and after the centre refinement. For a trajectory, build the
 * neighbourhoods with [knn]'s `window` so they cannot jump between strands where the path crosses.
 */
object TopoSplats {

    /**
     * Samples in an original space ([high], one row per sample), with a parameter per sample ([t], in
     * 0..1) used for colour.
     */
    class Data(val high: Array<DoubleArray>, val t: DoubleArray) {
        /** Number of samples. */
        val size: Int get() = high.size

        /** Dimension of the original space. */
        val dims: Int get() = high[0].size
    }

    /**
     * A Swiss roll of [n] samples, lifted into [dims] dimensions by a random rotation, with Gaussian
     * [noise] on every coordinate. `t` runs along the spiral.
     */
    fun swissRoll(n: Int = 1500, dims: Int = 10, noise: Double = 0.05, seed: Long = 7): Data {
        val random = Random(seed)
        val rows = Array(n) { DoubleArray(3) }
        val t = DoubleArray(n)
        for (i in 0 until n) {
            val u = random.nextDouble()
            val angle = 1.5 * Math.PI * (1 + 2 * u)
            rows[i][0] = angle * cos(angle) / 10
            rows[i][1] = random.nextDouble() * 2.1 - 1.05
            rows[i][2] = angle * sin(angle) / 10
            t[i] = u
        }
        return Data(lift(rows, dims, noise, random), t)
    }

    /**
     * [n] samples along a Lorenz attractor trajectory (σ 10, ρ 28, β 8/3), scaled to about unit size,
     * lifted into [dims] dimensions by a random rotation, with Gaussian [noise]. `t` is time.
     *
     * A stand-in for the paper's molecular-dynamics trajectory: a 1D path that loops close to itself.
     */
    fun lorenz(n: Int = 2000, dims: Int = 10, noise: Double = 0.01, seed: Long = 11, stride: Int = 6): Data {
        val random = Random(seed)
        var x = 1.0
        var y = 1.0
        var z = 20.0
        val dt = 0.002
        repeat(2000) {
            val dx = 10 * (y - x); val dy = x * (28 - z) - y; val dz = x * y - 8.0 / 3 * z
            x += dx * dt; y += dy * dt; z += dz * dt
        }
        val rows = Array(n) { DoubleArray(3) }
        for (i in 0 until n) {
            repeat(stride) {
                val dx = 10 * (y - x); val dy = x * (28 - z) - y; val dz = x * y - 8.0 / 3 * z
                x += dx * dt; y += dy * dt; z += dz * dt
            }
            rows[i][0] = x / 20; rows[i][1] = y / 20; rows[i][2] = (z - 25) / 20
        }
        return Data(lift(rows, dims, noise, random), DoubleArray(n) { it / (n - 1.0) })
    }

    /**
     * A Takens delay embedding of a sampled [signal]: [count] rows, row `i` being
     * `signal[s], signal[s + lag], ..., signal[s + (dims - 1) * lag]` with `s = start + i * stride`.
     * `t` runs from 0 to 1 along the rows (time).
     *
     * A sound becomes a trajectory: a steady tone is a closed loop traced once per period, harmonics
     * twist and knot the loop, and noise spreads it into a cloud. [lag] in samples sets how far apart
     * the coordinates look; about a quarter of a period of the fundamental opens a sine into a circle.
     * Project the rows with [pca] and draw them with [fit] and `knn(..., window = ...)` like any other
     * trajectory.
     */
    fun takens(signal: FloatArray, lag: Int, dims: Int = 8, count: Int = 2000, start: Int = 0, stride: Int = 1): Data {
        require(lag >= 1 && dims >= 3 && count >= 2 && stride >= 1 && start >= 0) {
            "need lag >= 1, dims >= 3, count >= 2, stride >= 1, start >= 0; got lag $lag dims $dims count $count stride $stride start $start"
        }
        val last = start + (count - 1) * stride + (dims - 1) * lag
        require(last < signal.size) { "the embedding reads sample $last of a ${signal.size}-sample signal" }
        val rows = Array(count) { i ->
            val s = start + i * stride
            DoubleArray(dims) { k -> signal[s + k * lag].toDouble() }
        }
        return Data(rows, DoubleArray(count) { it / (count - 1.0) })
    }

    /** The first sample of the loudest [window]-sample stretch of [signal] (by summed |x|). */
    fun loudest(signal: FloatArray, window: Int): Int {
        require(window in 1..signal.size) { "window $window outside 1..${signal.size}" }
        var sum = 0.0
        for (i in 0 until window) sum += abs(signal[i])
        var best = sum
        var at = 0
        for (i in window until signal.size) {
            sum += abs(signal[i]) - abs(signal[i - window])
            if (sum > best) { best = sum; at = i - window + 1 }
        }
        return at
    }

    private fun lift(rows: Array<DoubleArray>, dims: Int, noise: Double, random: Random): Array<DoubleArray> {
        require(dims >= 3) { "dims must be at least 3, got $dims" }
        // A random orthonormal 3-frame in `dims` dimensions, by Gram-Schmidt on Gaussian columns.
        val basis = Array(3) { DoubleArray(dims) { random.nextGaussian() } }
        for (a in 0 until 3) {
            for (b in 0 until a) {
                val d = dot(basis[a], basis[b])
                for (k in 0 until dims) basis[a][k] -= d * basis[b][k]
            }
            val l = sqrt(dot(basis[a], basis[a]))
            for (k in 0 until dims) basis[a][k] /= l
        }
        return Array(rows.size) { i ->
            DoubleArray(dims) { k ->
                rows[i][0] * basis[0][k] + rows[i][1] * basis[1][k] + rows[i][2] * basis[2][k] +
                    noise * random.nextGaussian()
            }
        }
    }

    /** The first three principal components of [high], one 3D row per sample. */
    fun pca(high: Array<DoubleArray>): Array<DoubleArray> {
        val d = high[0].size
        val mean = DoubleArray(d)
        for (row in high) for (k in 0 until d) mean[k] += row[k] / high.size
        val cov = Array(d) { DoubleArray(d) }
        for (row in high) for (a in 0 until d) for (b in 0 until d) cov[a][b] += (row[a] - mean[a]) * (row[b] - mean[b])
        val (_, vectors) = symmetricEigen(cov)
        return Array(high.size) { i ->
            DoubleArray(3) { c -> var s = 0.0; for (k in 0 until d) s += (high[i][k] - mean[k]) * vectors[k][c]; s }
        }
    }

    /**
     * A 3D t-SNE of [data] (Smile's exact t-SNE through [smileTsne], Euclidean), centred and scaled
     * by [normalized]. A real nonlinear projection, with the local tearing and folding such
     * projections leave.
     */
    fun tsne(data: Data, perplexity: Double = 30.0, seed: Long = 184_921L): Array<DoubleArray> =
        normalized(smileTsne(data.high, dimensions = 3, distance = SmileMdsDistance.EUCLIDEAN, perplexity = perplexity, seed = seed).coordinates)

    /** [layout] centred on its mean and scaled so the root-mean-square distance from the centre is [radius]. */
    fun normalized(layout: Array<DoubleArray>, radius: Double = 0.8): Array<DoubleArray> {
        val mean = DoubleArray(3)
        for (row in layout) for (c in 0 until 3) mean[c] += row[c] / layout.size
        var sum = 0.0
        for (row in layout) for (c in 0 until 3) sum += (row[c] - mean[c]) * (row[c] - mean[c])
        val scale = radius / sqrt(sum / layout.size)
        return Array(layout.size) { i -> DoubleArray(3) { c -> (layout[i][c] - mean[c]) * scale } }
    }

    /**
     * The [k] nearest neighbours of each row of [points] (excluding itself), nearest first.
     *
     * With [window] > 0 the rows are a sequence (a trajectory) and a neighbour must also be within
     * [window] places of the row in that sequence: close in space **and** in time. That is what keeps a
     * trajectory's neighbourhoods on one strand where the path crosses or passes close to itself.
     */
    fun knn(points: Array<DoubleArray>, k: Int, window: Int = 0): Array<IntArray> {
        val n = points.size
        return Array(n) { i ->
            val candidates = if (window > 0) ((i - window).coerceAtLeast(0)..(i + window).coerceAtMost(n - 1)).filter { it != i }
            else (0 until n).filter { it != i }
            val sorted = candidates.sortedBy { squaredDistance(points[i], points[it]) }
            IntArray(min(k, sorted.size)) { sorted[it] }
        }
    }

    /**
     * A fitted cloud: refined [centres] (3D) and, per sample, the six unique entries of its
     * covariance (`xx, xy, xz, yy, yz, zz`) in [covariance].
     */
    class Fit(val centres: Array<DoubleArray>, val covariance: Array<DoubleArray>) {
        /** Number of splats. */
        val size: Int get() = centres.size
    }

    /**
     * Fit one Gaussian per sample of [layout], shaped by its neighbourhood [neighbours] in the
     * original space [high] (from [knn] on `high`).
     *
     * @param surface the regime, 0 (trajectory: needles) to 1 (surface: discs); between the two the
     *   second axis grows from [thickness] to the first.
     * @param procrustesSteps how many centre-refinement passes to run, each moving a sample a fraction
     *   [procrustesWeight] of the way to its predicted position.
     * @param alignSteps how many passes of neighbour-averaging the regime axis gets.
     * @param scale splat size as a multiple of the neighbourhood's standard deviation along its axes.
     * @param thickness the standard deviation of the thin axes, as a fraction of the first axis.
     * @param maxSize a splat's first axis is clamped to this multiple of the median first axis. Where
     *   a nonlinear projection tore the data, a neighbourhood that is tight in the original space is
     *   spread across the layout, and its unclamped splat would cover the whole picture.
     */
    fun fit(
        high: Array<DoubleArray>,
        layout: Array<DoubleArray>,
        neighbours: Array<IntArray>,
        surface: Double = 1.0,
        procrustesSteps: Int = 3,
        procrustesWeight: Double = 0.5,
        alignSteps: Int = 2,
        scale: Double = 1.0,
        thickness: Double = 0.12,
        maxSize: Double = 3.0
    ): Fit {
        var centres = Array(layout.size) { layout[it].copyOf() }
        repeat(procrustesSteps) { centres = procrustesStep(high, centres, neighbours, procrustesWeight) }

        val n = centres.size
        val axes = Array(n) { Array(3) { DoubleArray(3) } }
        val sigma = Array(n) { DoubleArray(3) }
        for (i in 0 until n) {
            val nb = neighbours[i]
            val mean = DoubleArray(3)
            for (j in nb) for (c in 0 until 3) mean[c] += centres[j][c] / nb.size
            val cov = Array(3) { DoubleArray(3) }
            for (j in nb) for (a in 0 until 3) for (b in 0 until 3) {
                cov[a][b] += (centres[j][a] - mean[a]) * (centres[j][b] - mean[b]) / nb.size
            }
            val (values, vectors) = symmetricEigen(cov)
            for (c in 0 until 3) {
                sigma[i][c] = sqrt(max(values[c], 0.0))
                for (r in 0 until 3) axes[i][c][r] = vectors[r][c]
            }
        }

        // Orientation: average the regime axis over the neighbours (sign-aligned), then rebuild a frame.
        val regimeAxis = if (surface >= 0.5) 2 else 0
        repeat(alignSteps) {
            val next = Array(n) { i ->
                val a = axes[i][regimeAxis].copyOf()
                for (j in neighbours[i]) {
                    val b = axes[j][regimeAxis]
                    val s = if (dot(a, b) < 0) -1.0 else 1.0
                    for (c in 0 until 3) a[c] += s * b[c]
                }
                normalize(a)
            }
            for (i in 0 until n) {
                axes[i][regimeAxis] = next[i]
                orthonormalize(axes[i], regimeAxis)
            }
        }

        val median = sigma.map { it[0] }.sorted()[n / 2]
        val covariance = Array(n) { i ->
            val s0 = min(sigma[i][0], maxSize * median) * scale
            val thin = s0 * thickness
            val s1 = thin + (s0 - thin) * surface.coerceIn(0.0, 1.0)
            val s = doubleArrayOf(s0, s1, thin)
            val out = DoubleArray(6)
            var o = 0
            for (a in 0 until 3) for (b in a until 3) {
                var v = 0.0
                for (c in 0 until 3) v += axes[i][c][a] * axes[i][c][b] * s[c] * s[c]
                out[o++] = v
            }
            out
        }
        return Fit(centres, covariance)
    }

    private fun procrustesStep(
        high: Array<DoubleArray>,
        centres: Array<DoubleArray>,
        neighbours: Array<IntArray>,
        weight: Double
    ): Array<DoubleArray> {
        val n = centres.size
        val d = high[0].size
        val sum = Array(n) { DoubleArray(3) }
        val count = IntArray(n)
        for (i in 0 until n) {
            val members = intArrayOf(i) + neighbours[i]
            val hx = DoubleArray(d)
            val ly = DoubleArray(3)
            for (j in members) {
                for (k in 0 until d) hx[k] += high[j][k] / members.size
                for (c in 0 until 3) ly[c] += centres[j][c] / members.size
            }
            // M = sum (x - hx)(y - ly)^T, d x 3; the best orthonormal R (d x 3) is M (M^T M)^(-1/2).
            val m = Array(d) { DoubleArray(3) }
            var xx = 0.0
            for (j in members) for (k in 0 until d) {
                val xk = high[j][k] - hx[k]
                xx += xk * xk
                for (c in 0 until 3) m[k][c] += xk * (centres[j][c] - ly[c])
            }
            val mtm = Array(3) { a -> DoubleArray(3) { b -> var s = 0.0; for (k in 0 until d) s += m[k][a] * m[k][b]; s } }
            val (values, vectors) = symmetricEigen(mtm)
            val inverseRoot = Array(3) { a ->
                DoubleArray(3) { b ->
                    var s = 0.0
                    for (c in 0 until 3) s += vectors[a][c] * vectors[b][c] / sqrt(max(values[c], 1e-18))
                    s
                }
            }
            val r = Array(d) { k -> DoubleArray(3) { b -> var s = 0.0; for (a in 0 until 3) s += m[k][a] * inverseRoot[a][b]; s } }
            var trace = 0.0
            for (k in 0 until d) for (c in 0 until 3) trace += r[k][c] * m[k][c]
            val s = if (xx > 0) trace / xx else 1.0
            for (j in members) {
                for (c in 0 until 3) {
                    var p = ly[c]
                    for (k in 0 until d) p += s * r[k][c] * (high[j][k] - hx[k])
                    sum[j][c] += p
                }
                count[j]++
            }
        }
        return Array(n) { i -> DoubleArray(3) { c -> (1 - weight) * centres[i][c] + weight * sum[i][c] / count[i] } }
    }

    /** Pack [fit] into [GaussianSplatRenderer]'s 16-float layout, coloured along [t] by [ramp]. */
    fun pack(fit: Fit, t: DoubleArray, opacity: Float = 0.8f, ramp: (Double) -> Vector3f = ::ramp): FloatBuffer {
        val packed = SplatRaster.allocatePacked(fit.size)
        for (i in 0 until fit.size) {
            put(packed, i, fit.centres[i], fit.covariance[i], ramp(t[i]), opacity)
        }
        return packed
    }

    /** Pack [layout] as small round splats of standard deviation [radius]: the scatter plot. */
    fun packPoints(layout: Array<DoubleArray>, t: DoubleArray, radius: Double = 0.012, opacity: Float = 0.95f): FloatBuffer {
        val packed = SplatRaster.allocatePacked(layout.size)
        val c = radius * radius
        val cov = doubleArrayOf(c, 0.0, 0.0, c, 0.0, c)
        for (i in layout.indices) put(packed, i, layout[i], cov, ramp(t[i]), opacity)
        return packed
    }

    private fun put(packed: FloatBuffer, i: Int, centre: DoubleArray, cov: DoubleArray, colour: Vector3f, opacity: Float) {
        val o = i * GaussianSplatRenderer.SPLAT_FLOAT_STRIDE
        for (c in 0 until 3) packed.put(o + c, centre[c].toFloat())
        packed.put(o + 3, opacity)
        packed.put(o + 4, colour.x); packed.put(o + 5, colour.y); packed.put(o + 6, colour.z)
        packed.put(o + 7, 0f)
        for (k in 0 until 6) packed.put(o + 8 + k, cov[k].toFloat())
        packed.put(o + 14, 0f); packed.put(o + 15, 0f)
    }

    /** A blue-to-yellow colour ramp (a few viridis stops, linearly interpolated). */
    fun ramp(t: Double): Vector3f {
        val stops = arrayOf(
            floatArrayOf(0.27f, 0.00f, 0.33f), floatArrayOf(0.23f, 0.32f, 0.55f), floatArrayOf(0.13f, 0.57f, 0.55f),
            floatArrayOf(0.37f, 0.79f, 0.38f), floatArrayOf(0.99f, 0.91f, 0.14f)
        )
        val x = t.coerceIn(0.0, 1.0) * (stops.size - 1)
        val a = min(x.toInt(), stops.size - 2)
        val f = (x - a).toFloat()
        return Vector3f(
            stops[a][0] + (stops[a + 1][0] - stops[a][0]) * f,
            stops[a][1] + (stops[a + 1][1] - stops[a][1]) * f,
            stops[a][2] + (stops[a + 1][2] - stops[a][2]) * f
        )
    }

    /**
     * Rasterize [count] packed splats on the CPU, looking at the origin from [eye], as ARGB pixels.
     */
    fun render(packed: FloatBuffer, count: Int, eye: Vector3f, width: Int = 420, height: Int = 320, background: Int = 0xff101014.toInt()): IntArray {
        val view = SplatRaster.View.lookAt(eye = eye, target = Vector3f(0f, 0f, 0f), width = width, height = height)
        return SplatRaster.rasterize(packed, count, view, SplatRaster.RasterConfig(minScreenRadius = 0.5f)).image.toArgb(background)
    }

    // ------------------------------------------------------------------------
    // Quality of a layout against the original data
    // ------------------------------------------------------------------------

    /**
     * Trustworthiness at [k] (Venna and Kaski): 1 when every layout neighbour is also a neighbour in
     * the original space; it falls as the layout invents neighbours.
     */
    fun trustworthiness(high: Array<DoubleArray>, low: Array<DoubleArray>, k: Int = 10): Double = rankPenalty(high, low, k)

    /** Continuity at [k]: 1 when every original neighbour is kept in the layout; it falls as the layout tears. */
    fun continuity(high: Array<DoubleArray>, low: Array<DoubleArray>, k: Int = 10): Double = rankPenalty(low, high, k)

    // Penalise points that are among the k nearest in `inner` but not in `outer`, by their rank in `outer`.
    private fun rankPenalty(outer: Array<DoubleArray>, inner: Array<DoubleArray>, k: Int): Double {
        val n = outer.size
        var penalty = 0.0
        val rank = IntArray(n)
        val distances = DoubleArray(n)
        for (i in 0 until n) {
            for (j in 0 until n) distances[j] = squaredDistance(outer[i], outer[j])
            val order = (0 until n).sortedBy { distances[it] }
            for ((r, j) in order.withIndex()) rank[j] = r
            for (j in (0 until n).sortedBy { squaredDistance(inner[i], inner[it]) }.subList(1, k + 1)) {
                if (rank[j] > k) penalty += rank[j] - k
            }
        }
        return 1 - 2.0 / (n * k * (2.0 * n - 3 * k - 1)) * penalty
    }

    /**
     * Kruskal's Stress-1 between all pairwise distances, with the layout optimally scaled first:
     * 0 is a perfect metric fit.
     */
    fun stress1(high: Array<DoubleArray>, low: Array<DoubleArray>): Double {
        var hl = 0.0; var ll = 0.0; var hh = 0.0
        for (i in high.indices) for (j in i + 1 until high.size) {
            val h = sqrt(squaredDistance(high[i], high[j])); val l = sqrt(squaredDistance(low[i], low[j]))
            hl += h * l; ll += l * l; hh += h * h
        }
        val a = hl / ll
        var residual = 0.0
        for (i in high.indices) for (j in i + 1 until high.size) {
            val h = sqrt(squaredDistance(high[i], high[j])); val l = sqrt(squaredDistance(low[i], low[j]))
            residual += (h - a * l) * (h - a * l)
        }
        return sqrt(residual / hh)
    }

    // ------------------------------------------------------------------------
    // Small numerics
    // ------------------------------------------------------------------------

    /**
     * Eigen-decomposition of a small symmetric matrix by cyclic Jacobi: eigenvalues largest first, and
     * eigenvectors as the matching *columns* of the returned matrix.
     */
    fun symmetricEigen(matrix: Array<DoubleArray>): Pair<DoubleArray, Array<DoubleArray>> {
        val n = matrix.size
        val a = Array(n) { matrix[it].copyOf() }
        val v = Array(n) { r -> DoubleArray(n) { c -> if (r == c) 1.0 else 0.0 } }
        repeat(60) {
            var off = 0.0
            for (p in 0 until n) for (q in p + 1 until n) off += a[p][q] * a[p][q]
            if (off < 1e-24) return@repeat
            for (p in 0 until n) for (q in p + 1 until n) {
                if (abs(a[p][q]) < 1e-300) continue
                val theta = (a[q][q] - a[p][p]) / (2 * a[p][q])
                val t = (if (theta >= 0) 1.0 else -1.0) / (abs(theta) + sqrt(theta * theta + 1))
                val c = 1 / sqrt(t * t + 1); val s = t * c
                for (k in 0 until n) {
                    val akp = a[k][p]; val akq = a[k][q]
                    a[k][p] = c * akp - s * akq; a[k][q] = s * akp + c * akq
                }
                for (k in 0 until n) {
                    val apk = a[p][k]; val aqk = a[q][k]
                    a[p][k] = c * apk - s * aqk; a[q][k] = s * apk + c * aqk
                }
                for (k in 0 until n) {
                    val vkp = v[k][p]; val vkq = v[k][q]
                    v[k][p] = c * vkp - s * vkq; v[k][q] = s * vkp + c * vkq
                }
            }
        }
        val order = (0 until n).sortedByDescending { a[it][it] }
        return DoubleArray(n) { a[order[it]][order[it]] } to Array(n) { r -> DoubleArray(n) { c -> v[r][order[c]] } }
    }

    private fun orthonormalize(frame: Array<DoubleArray>, keep: Int) {
        val others = (0 until 3).filter { it != keep }
        val first = frame[others[0]]
        val d = dot(first, frame[keep])
        for (c in 0 until 3) first[c] -= d * frame[keep][c]
        frame[others[0]] = normalize(first)
        val k = frame[keep]; val f = frame[others[0]]
        val cross = doubleArrayOf(k[1] * f[2] - k[2] * f[1], k[2] * f[0] - k[0] * f[2], k[0] * f[1] - k[1] * f[0])
        val second = others[1]
        frame[second] = if (dot(cross, frame[second]) < 0) DoubleArray(3) { -cross[it] } else cross
    }

    private fun normalize(a: DoubleArray): DoubleArray {
        val l = sqrt(dot(a, a))
        return if (l > 0) DoubleArray(a.size) { a[it] / l } else a
    }

    private fun dot(a: DoubleArray, b: DoubleArray): Double {
        var s = 0.0
        for (k in a.indices) s += a[k] * b[k]
        return s
    }

    private fun squaredDistance(a: DoubleArray, b: DoubleArray): Double {
        var s = 0.0
        for (k in a.indices) { val d = a[k] - b[k]; s += d * d }
        return s
    }
}
