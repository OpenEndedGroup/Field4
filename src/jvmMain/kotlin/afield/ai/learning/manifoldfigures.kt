@file:afield.runtime.completion.CompletionCategory("Machine learning")

package afield.ai.learning

import afield.document.graph.Box
import afield.geometry.mesh.icosphereMesh
import afield.geometry.mesh.torusMesh
import afield.geometry.path.FLine
import afield.graphics.render.color
import afield.graphics.render.pointSize
import afield.graphics.render.pointed
import afield.graphics.render.stroked
import afield.graphics.render.thickness
import afield.graphics.three.ThreeCameraSpec
import afield.graphics.three.ThreeGeometryViewState
import afield.graphics.three.ThreeUpAxis
import afield.graphics.three.three
import afield.math.linalg.Vec3
import afield.math.linalg.Vec4
import afield.math.linalg.vec
import afield.ui.output.markdown
import afield.ui.visualization.Chart
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Density samples at increasing coordinates, with midpoint-rule integration over their cells. */
data class DensityCurve(
        /** Strictly increasing sample coordinates. */
        val x: List<Double>,
        /** Nonnegative density at each coordinate. */
        val y: List<Double>,
) {
    init {
        require(x.size == y.size && x.size >= 2) {
            "a density curve needs equally sized x and y arrays with at least two samples"
        }
        require(x.all { it.isFinite() } && y.all { it.isFinite() && it >= 0.0 }) {
            "density coordinates must be finite and densities finite and nonnegative"
        }
        require(x.zipWithNext().all { (a, b) -> b > a }) {
            "density coordinates must be strictly increasing"
        }
    }

    /** Largest sampled density whose coordinate lies in the inclusive interval `[lo, hi]`. */
    fun peakBetween(lo: Double, hi: Double): Double {
        require(lo <= hi) { "peak interval must be ordered, got $lo..$hi" }
        val candidates = x.indices.filter { x[it] in lo..hi }
        require(candidates.isNotEmpty()) { "no density samples in $lo..$hi" }
        return candidates.maxOf { y[it] }
    }

    /**
      * Midpoint-rule mass between [lo] and [hi]. Cell boundaries lie halfway between adjacent
      * coordinates, with half-cell extensions at both ends, so a normalized histogram stays normalized.
      */
    fun massBetween(lo: Double, hi: Double): Double {
        require(!lo.isNaN() && !hi.isNaN() && lo <= hi) {
            "mass interval must be ordered, got $lo..$hi"
        }
        return x.indices.sumOf { i ->
            val left = if (i == 0) x[0] - (x[1] - x[0]) / 2.0 else (x[i - 1] + x[i]) / 2.0
            val right = if (i == x.lastIndex) {
                x[i] + (x[i] - x[i - 1]) / 2.0
            } else {
                (x[i] + x[i + 1]) / 2.0
            }
            y[i] * max(0.0, min(right, hi) - max(left, lo))
        }
    }

    /** Mass in both tails, where `abs(x)` exceeds the nonnegative [threshold]. */
    fun tailMass(threshold: Double): Double {
        require(threshold >= 0.0 && threshold.isFinite()) {
            "tail threshold must be finite and nonnegative, got $threshold"
        }
        return massBetween(Double.NEGATIVE_INFINITY, -threshold) +
                massBetween(threshold, Double.POSITIVE_INFINITY)
    }
}

/**
  * A normalized histogram of one angular coordinate on `[-pi, pi)`. Values are wrapped before
  * binning, so a sample at either representation of the seam contributes to the same first bin.
  */
fun angularHistogram(
        samples: List<DoubleArray>,
        coordinate: Int = 0,
        bins: Int = 36,
): DensityCurve {
    require(samples.isNotEmpty()) { "a histogram needs at least one sample" }
    require(coordinate >= 0) { "histogram coordinate must be nonnegative, got $coordinate" }
    require(bins > 0) { "a histogram needs at least one bin, got $bins" }
    val width = 2.0 * PI / bins
    val counts = IntArray(bins)
    samples.forEach { point ->
        require(point.size > coordinate && point[coordinate].isFinite()) {
            "sample must contain a finite coordinate $coordinate"
        }
        val turns = (point[coordinate] + PI) / (2.0 * PI)
        val wrapped = (turns - floor(turns)) * (2.0 * PI) - PI
        val slot = ((wrapped + PI) / width).toInt().coerceIn(0, bins - 1)
        counts[slot]++
    }
    return DensityCurve(
            (0 until bins).map { -PI + (it + 0.5) * width },
            counts.map { it / (samples.size * width) },
    )
}

/** Adds the standard grey exact-density line and cyan generated-density points to this chart. */
fun Chart.densityComparison(target: DensityCurve, generated: DensityCurve): Chart {
    line("analytic target", target.x, target.y, color = vec(0.55, 0.55, 0.62, 1.0), thickness = 2.0)
    points("generated", generated.x, generated.y, color = vec(0.44, 0.83, 0.78, 1.0), size = 4.0)
    return this
}

/**
  * Displays a monospace metric block. Each row is a label/value pair separated by two spaces; an
  * empty value makes an unindented text line. Formatting lives here, while callers calculate metrics.
  */
fun Box.manifoldMetrics(channel: String, heading: String, vararg rows: Pair<String, String>) {
    val text = buildString {
        append("~~~\n").append(heading).append('\n')
        rows.forEach { (label, value) ->
            append(label)
            if (value.isNotEmpty()) append("  ").append(value)
            append('\n')
        }
        append("~~~")
    }
    markdown(channel, text)
}

private val targetGrey = vec(0.50, 0.52, 0.58, 0.70)
private val generatedCyan = vec(0.44, 0.83, 0.78, 0.95)
private val initialViolet = vec(0.60, 0.42, 0.85, 0.75)
private val pathGold = vec(0.95, 0.63, 0.20, 0.72)
private val euclideanOrange = vec(0.94, 0.55, 0.24, 0.90)

private fun Vec4.alpha(alpha: Double): Vec4 = vec(x.toDouble(), y.toDouble(), z.toDouble(), alpha)

private val torusToEmbed = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, -1f, 0f, 0f,
        0f, 0f, 0f, 1f,
)

internal fun manifoldCloud(points: List<Vec3>, color: Vec4, size: Double): FLine {
    val line = FLine()
    points.forEach { line.moveTo(it) }
    line.pointed = true
    line.stroked = false
    line.pointSize = size
    line.color = color
    return line
}

internal fun manifoldCloud(
        manifold: SplittingManifold,
        points: List<DoubleArray>,
        color: Vec4,
        size: Double,
): FLine = manifoldCloud(points.map { manifold.embed(it) }, color, size)

internal fun manifoldPath(
        manifold: SplittingManifold,
        path: List<TangentState>,
        color: Vec4,
        thickness: Double,
): FLine {
    require(path.isNotEmpty()) { "a drawn path needs at least one state" }
    val line = FLine()
    path.forEachIndexed { i, state ->
        val p = manifold.embed(state.point)
        if (i == 0) line.moveTo(p) else line.lineTo(p)
    }
    line.color = color
    line.thickness = thickness
    return line
}

/**
  * Draws the two forward-splitting panels: violet initial draws, gold paths and cyan terminal
  * points over faint wireframes. Simulation and residual measurement remain the caller's work.
  */
fun Box.showForwardSplittingFigure(
        sphere: SphereManifold,
        sphereStarts: List<DoubleArray>,
        spherePaths: List<List<TangentState>>,
        torus: FlatTorusManifold,
        torusStarts: List<DoubleArray>,
        torusPaths: List<List<TangentState>>,
): ThreeGeometryViewState {
    require(sphereStarts.size == spherePaths.size && torusStarts.size == torusPaths.size) {
        "each initial draw needs one forward path"
    }
    return three(name = "forward-splitting", width = 1100, height = 500) {
        background("#080b0c")
        helpers(false)
        hud(false)
        columns(2)
        panel(
                title = "Sphere · OU refresh + great-circle transport",
                camera = ThreeCameraSpec(yawDegrees = 32.0, pitchDegrees = 24.0, upAxis = ThreeUpAxis.Z),
        )
        mesh(icosphereMesh(3, 0.99), wireframe = true, opacity = 0.07, depthWrite = false, panel = 0)
        lines(spherePaths.map { manifoldPath(sphere, it, pathGold, 1.4) }, id = "sphere-trails", panel = 0)
        lines(
                listOf(
                        manifoldCloud(sphere, sphereStarts, initialViolet, 5.0),
                        manifoldCloud(sphere, spherePaths.map { it.last().point }, generatedCyan.alpha(0.75), 3.0),
                ),
                id = "sphere-endpoints",
                panel = 0,
        )
        panel(
                title = "Flat torus · OU + wrapped geodesics",
                camera = ThreeCameraSpec(yawDegrees = 32.0, pitchDegrees = 28.0, upAxis = ThreeUpAxis.Z),
        )
        mesh(
                torusMesh(64, 32, 1.0, 0.343),
                wireframe = true,
                opacity = 0.07,
                depthWrite = false,
                panel = 1,
                transform = torusToEmbed,
        )
        lines(torusPaths.map { manifoldPath(torus, it, pathGold, 1.4) }, id = "torus-trails", panel = 1)
        lines(
                listOf(
                        manifoldCloud(torus, torusStarts, initialViolet, 5.0),
                        manifoldCloud(torus, torusPaths.map { it.last().point }, generatedCyan.alpha(0.75), 3.0),
                ),
                id = "torus-endpoints",
                panel = 1,
        )
    }
}

/**
  * Draws manifold and unprojected Euclidean reverse samples side by side on the sphere. The caller
  * owns both training runs and must measure the raw Euclidean constraint residual separately.
  */
fun Box.showSphereReverseComparison(
        sphere: SphereManifold,
        training: List<DoubleArray>,
        generated: List<DoubleArray>,
        flatSamples: List<Vec3>,
        reversePaths: List<List<TangentState>>,
): ThreeGeometryViewState {
    return three(name = "sphere-reverse", width = 1100, height = 500) {
        background("#080b0c")
        helpers(false)
        hud(false)
        columns(2)
        val camera = ThreeCameraSpec(yawDegrees = 28.0, pitchDegrees = 22.0, upAxis = ThreeUpAxis.Z)
        panel(title = "Manifold reverse SDE · grey target, cyan samples", camera = camera)
        mesh(icosphereMesh(3, 0.985), wireframe = true, opacity = 0.12, depthWrite = false, panel = 0)
        lines(
                reversePaths.map { manifoldPath(sphere, it, generatedCyan.alpha(0.16), 0.7) },
                id = "sphere-reverse-paths",
                panel = 0,
        )
        lines(
                listOf(
                        manifoldCloud(sphere, training, targetGrey, 4.0),
                        manifoldCloud(sphere, generated, generatedCyan, 3.0),
                ),
                id = "sphere-reverse-clouds",
                panel = 0,
        )
        panel(title = "Euclidean flow · grey target, orange samples", camera = camera)
        mesh(icosphereMesh(3, 0.985), wireframe = true, opacity = 0.12, depthWrite = false, panel = 1)
        lines(
                listOf(manifoldCloud(sphere, training, targetGrey, 4.0), manifoldCloud(flatSamples, euclideanOrange, 3.0)),
                id = "sphere-flat-clouds",
                panel = 1,
        )
    }
}

/** Draws exact target and generated torus clouds with reverse paths; it does not train or sample. */
fun Box.showTorusReverseFigure(
        torus: FlatTorusManifold,
        training: List<DoubleArray>,
        generated: List<DoubleArray>,
        reversePaths: List<List<TangentState>>,
): ThreeGeometryViewState {
    return three(name = "torus-reverse", width = 1000, height = 480) {
        background("#080b0c")
        helpers(false)
        hud(false)
        panel(
                title = "Two modes · grey target, cyan samples",
                camera = ThreeCameraSpec(yawDegrees = 30.0, pitchDegrees = 28.0, upAxis = ThreeUpAxis.Z),
        )
        mesh(
                torusMesh(64, 32, 1.0, 0.343),
                wireframe = true,
                opacity = 0.12,
                depthWrite = false,
                transform = torusToEmbed,
        )
        lines(
                reversePaths.map { manifoldPath(torus, it, generatedCyan.alpha(0.15), 0.7) },
                id = "torus-reverse-paths",
        )
        lines(
                listOf(
                        manifoldCloud(torus, training, targetGrey.alpha(0.65), 4.0),
                        manifoldCloud(torus, generated, generatedCyan.alpha(0.90), 3.0),
                ),
                id = "torus-reverse-clouds",
        )
    }
}
