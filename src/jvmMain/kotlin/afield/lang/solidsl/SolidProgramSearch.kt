@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.lang.solidsl

import afield.math.autodiff.OptimizeMethod
import afield.study.search.Evaluation
import afield.study.search.GenomeOps
import afield.study.search.Objective
import afield.study.search.PopulationSearch
import afield.study.search.Variation
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * **Structure search**: recover a construction program, a list of extrude, revolve and boolean
 * features, from nothing but a sampled field.
 *
 * [fitParameters] tunes the numbers of a program somebody wrote. It cannot add a hole the program
 * does not have, take away a boss it has too many of, or decide that a part is a revolution rather
 * than a block. This file supplies that discrete half, after the method of *ICAD* (arXiv
 * 2611.37246, CC-BY-4.0, no code published; this is built from the paper's description):
 *
 *  1. **Primitive detectors** read the samples and propose whole programs: the inside points'
 *     bounding block and cylinder, a four-sided prism, the best regular 3- to 8-gon prism, a stepped
 *     revolution read off the radius of each z slice, and the bottom and top slab of a plate. Each
 *     is fitted, and each is offered again with a **through-bore** cut where it holds material the
 *     target does not.
 *  2. A **genetic search** over the *discrete* structure, one [PopulationSearch.evolve] generation
 *     at a time: add a feature where material is missing, cut one (often a through-bore) where there
 *     is too much, remove a feature, flip its operation, change its kind, add or drop a profile
 *     vertex, snap a prism to a regular polygon, jitter. The population is cut back one structure
 *     at a time, so a new hole is not crowded out by jittered copies of the leader.
 *  3. Each generation the **top half is refined by gradient descent** through [fitParameters], and
 *     the refined numbers are written back into the genome (Lamarckian, as the paper does it).
 *  4. A **post-pass** prunes features whose removal costs nothing (including the swallowed children
 *     a hard union leaves with zero gradient, which [SolidFit.deadParameters] names), tries each
 *     feature as a cylinder and as a block, drops profile vertices that do not earn their place,
 *     and refits.
 *
 * **Sample the target near its surface** ([sampleSurfaceField]). With uniform samples a 0.22 hole
 * through a 0.3 plate holds five points of 1200, and the true three-feature bracket scores *worse*
 * than the two-feature one without its hole: the search stops at generation two and is right to,
 * because its objective is wrong. With 70% of the points in a thin shell the true program wins by a
 * factor of two and the search climbs to it.
 *
 * ```kotlin
 * val target = bracket.sampleSurfaceField(count = 900, seed = 3)   // the search never sees `bracket`
 * val result = target.searchProgram()
 * println(result.report())
 * result.best.toExpr()         // an ordinary SolidExpr
 * result.best.toCode()         // the same program as SolidSL box code
 * ```
 *
 * The vocabulary is deliberately CAD's and nothing more: axis-aligned blocks, Z cylinders, polygon
 * prisms extruded along Z, and polygon profiles revolved about a Z axis, combined as one union of
 * additive features minus a union of subtractive ones. Any of these reads back as box code a person
 * would write.
 */
enum class SolidFeatureKind { BLOCK, CYLINDER, PRISM, REVOLVE }

/**
 * One feature of a [SolidProgram].
 *
 * The parameter layout, per kind:
 *  - [SolidFeatureKind.BLOCK]: `cx, cy, cz, sx, sy, sz` → `cuboid(sx, sy, sz).at(cx, cy, cz)`
 *  - [SolidFeatureKind.CYLINDER]: `cx, cy, cz, h, r` → `cylinder(h, r).at(cx, cy, cz)`
 *  - [SolidFeatureKind.PRISM]: `z0, h, x1, y1, …` → `polygon(…).extruded(h).at(0, 0, z0)`
 *  - [SolidFeatureKind.REVOLVE]: `cx, cy, r1, z1, …` → `polygon(…).revolved().at(cx, cy, 0)`
 */
class SolidFeature(val kind: SolidFeatureKind, val subtract: Boolean, val params: DoubleArray) {

    /** Profile vertices for PRISM and REVOLVE, zero otherwise. */
    val vertexCount: Int get() = when (kind) {
        SolidFeatureKind.PRISM, SolidFeatureKind.REVOLVE -> (params.size - 2) / 2
        else -> 0
    }

    /** This feature with [p] in place of its numbers, made legal (positive sizes, revolve profile at x >= 0). */
    fun with(p: DoubleArray = params, subtract: Boolean = this.subtract): SolidFeature = SolidFeature(kind, subtract, legal(kind, p.copyOf()))

    /** This feature as a [SolidExpr], reading its numbers through [v] (the sentinel trick in [SolidProgram.template] uses this). */
    internal fun toExpr(v: (Int) -> Double): SolidExpr = when (kind) {
        SolidFeatureKind.BLOCK -> SolidExpr.Translate(SolidExpr.Cuboid(v(3), v(4), v(5)), v(0), v(1), v(2))
        SolidFeatureKind.CYLINDER -> SolidExpr.Translate(SolidExpr.Cylinder(v(3), v(4), v(4)), v(0), v(1), v(2))
        SolidFeatureKind.PRISM -> SolidExpr.Translate(
            SolidExpr.Extrude(Profile.Polygon((0 until vertexCount).map { P2(v(2 + 2 * it), v(3 + 2 * it)) }), v(1)),
            0.0, 0.0, v(0),
        )
        SolidFeatureKind.REVOLVE -> SolidExpr.Translate(
            SolidExpr.Revolve(Profile.Polygon((0 until vertexCount).map { P2(v(2 + 2 * it), v(3 + 2 * it)) })),
            v(0), v(1), 0.0,
        )
    }

    /**
     * Box code for this feature alone, on one line. A polygon feature names its profile, [profile],
     * rather than spelling the points inline, so the line stays short; [profileCode] is the matching
     * declaration.
     */
    fun toCode(profile: String = "profile"): String {
        val p = params
        return when (kind) {
            SolidFeatureKind.BLOCK -> "cuboid(${f(p[3])}, ${f(p[4])}, ${f(p[5])}).at(${f(p[0])}, ${f(p[1])}, ${f(p[2])})"
            SolidFeatureKind.CYLINDER -> "cylinder(${f(p[3])}, ${f(p[4])}).at(${f(p[0])}, ${f(p[1])}, ${f(p[2])})"
            SolidFeatureKind.PRISM -> "$profile.extruded(${f(p[1])}).at(0.0, 0.0, ${f(p[0])})"
            SolidFeatureKind.REVOLVE -> "$profile.revolved().at(${f(p[0])}, ${f(p[1])}, 0.0)"
        }
    }

    /**
     * `val <name> = Profile.polygon([...])` for a PRISM or REVOLVE feature, three points to a line,
     * so no line breaks inside a call; `null` for the other kinds.
     */
    fun profileCode(name: String): String? {
        if (vertexCount == 0) return null
        val pts = (0 until vertexCount).map { "P2(${f(params[2 + 2 * it])}, ${f(params[3 + 2 * it])})" }
        return "val $name = Profile.polygon([\n" + pts.chunked(3).joinToString("\n") { "    " + it.joinToString(", ") + "," } + "\n])"
    }

    private fun f(x: Double) = "%.3f".format(x).let { if (it == "-0.000") "0.000" else it }

    override fun toString(): String = (if (subtract) "- " else "+ ") + toCode()

    /** This feature as a cut: the same shape, subtracted from the program instead of joined to it. */
    fun cut(): SolidFeature = SolidFeature(kind, true, params)

    companion object {
        /** A [SolidFeatureKind.BLOCK]: `cuboid(sx, sy, sz).at(cx, cy, cz)`. Joined; call [cut] to subtract it. */
        fun block(sx: Double, sy: Double, sz: Double, cx: Double = 0.0, cy: Double = 0.0, cz: Double = 0.0): SolidFeature =
            SolidFeature(SolidFeatureKind.BLOCK, false, [cx, cy, cz, sx, sy, sz])

        /** A [SolidFeatureKind.CYLINDER] along Z: `cylinder(h, r).at(cx, cy, cz)`. Joined; call [cut] to subtract it. */
        fun cylinder(h: Double, r: Double, cx: Double = 0.0, cy: Double = 0.0, cz: Double = 0.0): SolidFeature =
            SolidFeature(SolidFeatureKind.CYLINDER, false, [cx, cy, cz, h, r])

        /** A [SolidFeatureKind.PRISM]: [profile] extruded along Z from [z0] by [h]. Joined; call [cut] to subtract it. */
        fun prism(profile: List<P2>, h: Double, z0: Double = 0.0): SolidFeature =
            SolidFeature(SolidFeatureKind.PRISM, false, doubleArrayOf(z0, h) + profile.flatMap { [it.x, it.y] })

        /** A [SolidFeatureKind.REVOLVE]: [profile] (x is the radius, y is z) revolved about the Z axis through ([cx], [cy]). */
        fun revolve(profile: List<P2>, cx: Double = 0.0, cy: Double = 0.0): SolidFeature =
            SolidFeature(SolidFeatureKind.REVOLVE, false, doubleArrayOf(cx, cy) + profile.flatMap { [it.x, it.y] })

        internal fun legal(kind: SolidFeatureKind, p: DoubleArray): DoubleArray {
            when (kind) {
                SolidFeatureKind.BLOCK -> for (i in 3..5) p[i] = max(abs(p[i]), 1e-3)
                SolidFeatureKind.CYLINDER -> { p[3] = max(abs(p[3]), 1e-3); p[4] = max(abs(p[4]), 1e-3) }
                SolidFeatureKind.PRISM -> p[1] = max(abs(p[1]), 1e-3)
                SolidFeatureKind.REVOLVE -> for (i in 2 until p.size step 2) p[i] = max(p[i], 0.0)
            }
            return p
        }
    }
}

/**
 * A construction program: the union of the additive features, minus the union of the subtractive
 * ones. Immutable; every mutation returns a new one.
 */
class SolidProgram(val features: List<SolidFeature>) {

    /** Features that add material. */
    val additive: List<SolidFeature> get() = features.filter { !it.subtract }

    /** Features that cut it away. */
    val subtractive: List<SolidFeature> get() = features.filter { it.subtract }

    /** How many numbers the program carries: the size of the continuous problem. */
    val parameterCount: Int get() = features.sumOf { it.params.size }

    private fun assemble(parts: List<SolidExpr>, subtract: List<Boolean>): SolidExpr {
        val adds = parts.filterIndexed { i, _ -> !subtract[i] }
        val subs = parts.filterIndexed { i, _ -> subtract[i] }
        val body = when (adds.size) {
            0 -> SolidExpr.Empty
            1 -> adds[0]
            else -> SolidExpr.Union(adds)
        }
        return if (subs.isEmpty()) body else SolidExpr.Difference(listOf(body) + subs)
    }

    /** This program as an ordinary [SolidExpr]: marchable, GLSL-able, fittable. */
    fun toExpr(): SolidExpr = assemble(features.map { f -> f.toExpr { f.params[it] } }, features.map { it.subtract })

    /**
     * Every number in the program as a named parameter, `f<feature>_<index>`.
     *
     * The slot paths are found by building the expression once with a unique sentinel in every
     * parameter position and reading [numericSlots] back, so the binding cannot drift from the
     * construction in [SolidFeature.toExpr]. A cylinder's one radius reaches both `radiusLow` and
     * `radiusHigh`, so it is one parameter driving two slots, which keeps a cylinder a cylinder.
     */
    fun template(): SolidTemplate {
        val names = ArrayList<String>()
        val values = ArrayList<Double>()
        val sentinelParts = features.mapIndexed { fi, f ->
            val base = names.size
            f.params.forEachIndexed { pi, v -> names += "f${fi}_$pi"; values += v }
            f.toExpr { SENTINEL + base + it }
        }
        val sentinel = assemble(sentinelParts, features.map { it.subtract })
        val slotsOf = linkedMapOf<String, MutableList<String>>()
        for (slot in sentinel.numericSlots()) {
            val k = slot.value - SENTINEL
            if (k < 0 || k != Math.rint(k)) continue
            slotsOf.getOrPut(names[k.toInt()]) { mutableListOf() } += slot.path
        }
        return SolidTemplate(toExpr(), names.toList(), names.associateWith { slotsOf[it].orEmpty().toList() }, values.toDoubleArray())
    }

    /** The program with the numbers of [template] replaced by [values], in [template]'s order. */
    fun withValues(values: DoubleArray): SolidProgram {
        var k = 0
        return SolidProgram(features.map { f -> f.with(DoubleArray(f.params.size) { values[k++] }) })
    }

    /**
     * Box code that builds this program: paste it into a box and `part` is the recovered solid.
     *
     * One feature per line, and no line breaks inside a call: polygon profiles are declared first,
     * as `profile1`, `profile2`, …, so two programs printed side by side line up feature by feature.
     */
    fun toCode(name: String = "part"): String = buildString {
        val names = HashMap<SolidFeature, String>()
        var k = 0
        for (feat in features) feat.profileCode("profile${k + 1}")?.let { appendLine(it); names[feat] = "profile${++k}" }
        fun code(feat: SolidFeature) = feat.toCode(names[feat] ?: "profile")
        val adds = additive
        val subs = subtractive
        append("val $name =")
        if (adds.size == 1 && subs.isEmpty()) { append(" ").append(code(adds[0])); return@buildString }
        appendLine()
        val open = if (subs.isEmpty()) "    " else "    ("
        adds.forEachIndexed { i, f ->
            if (i == 0) append(open).append(code(f)) else append("\n        + ").append(code(f))
        }
        if (subs.isNotEmpty()) append(")")
        subs.forEach { append("\n        - ").append(code(it)) }
    }

    override fun toString(): String = features.joinToString("\n")

    private companion object {
        const val SENTINEL = 1_000_000.0
    }
}

/**
 * The knobs of [searchProgram]. The defaults are what the recovery test uses.
 *
 * @param band the residual clamp, as for [SolidFitOptions.band], in units of the target's size; a
 *   structure search is about the surface, and far-field disagreement between two programs that
 *   look the same is not a reason to prefer either.
 * @param featureCost what each feature costs in the fitness, in units of the target's banded mean
 *   squared distance. Without it the search pays nothing for a sliver that fits one sample.
 */
data class SolidSearchOptions(
    val generations: Int = 14,
    val mu: Int = 10,
    val lambda: Int = 16,
    val fitIterations: Int = 30,
    val band: Double = 0.12,
    val featureCost: Double = 0.004,
    val maxFeatures: Int = 6,
    val seed: Long = 1L,
    /**
     * Draw a progress bar in the running box's output, one step per generation and moving with each
     * gradient fit inside it ([afield.ui.output.progressReporter]; inert outside a box). `false`
     * for a search run inside a loop that keeps its own bar.
     */
    val showProgress: Boolean = true,
)

/**
 * One generation's record: the best program the search held after it, and what that program scored.
 *
 * [program] is what makes a run readable as a story rather than a curve: print the history's
 * programs where [bestFitness] changed and you watch the code grow toward the answer.
 *
 * ```kotlin
 * result.history.zipWithNext().filter { (a, b) -> b.bestFitness > a.bestFitness }
 *     .forEach { (_, g) -> println("gen ${g.generation}  ${g.bestFitness}\n${g.program.toCode()}") }
 * ```
 */
data class SolidSearchGeneration(
    val generation: Int,
    val bestFitness: Double,
    val bestLoss: Double,
    val features: Int,
    val evaluations: Int,
    /** The best program after this generation, before the post-pass. */
    val program: SolidProgram,
)

/**
 * What [searchProgram] found and how it got there.
 *
 * @param best the winner after the post-pass.
 * @param history best fitness per generation, refined, for the curve.
 * @param early the population after the first generation's refinement, best first.
 * @param late the population at the end of the search, before the post-pass, best first.
 */
class SolidSearchResult(
    val best: SolidProgram,
    val loss: Double,
    val history: List<SolidSearchGeneration>,
    val early: List<SolidProgram>,
    val late: List<SolidProgram>,
    val pruned: List<String>,
    val evaluations: Int,
    val fits: Int,
    private val score: (SolidProgram) -> Double = { Double.NaN },
) {
    /** Any program's fitness under this search's objective, so a known answer can be compared with the found one. */
    fun fitnessOf(p: SolidProgram): Double = score(p)

    /**
     * The generations in which the best program changed in a way worth showing, starting with
     * generation zero (the fitted detector seeds): its structure (kinds, joins and cuts, vertex
     * counts) changed, or its fitness rose by more than 10% since the last step shown. A number
     * twitching in the fourth decimal is not a step.
     */
    val steps: List<SolidSearchGeneration>
        get() {
            val out = ArrayList<SolidSearchGeneration>()
            for (g in history) {
                val last = out.lastOrNull()
                if (last == null || structureOf(g.program) != structureOf(last.program) ||
                    g.bestFitness - last.bestFitness > 0.1 * abs(last.bestFitness)
                ) out += g
            }
            return out
        }

    /** For a `println` in a box. */
    fun report(): String = buildString {
        appendLine("structure search: ${history.size - 1} generations, $evaluations evaluations, $fits gradient fits")
        appendLine("  features ${best.features.size} (${best.additive.size} add, ${best.subtractive.size} cut), ${best.parameterCount} numbers")
        appendLine("  banded rms ${"%.4g".format(sqrt(max(0.0, loss)))}")
        if (pruned.isNotEmpty()) appendLine("  post-pass: ${pruned.joinToString("; ")}")
        append(best.toCode())
    }
}

/** The target's scale and the residual helpers every stage of the search shares. */
private const val WINDOW_MARGIN = 0.15
private const val WINDOW_COST = 0.05

private class SearchContext(val target: SolidSamples, val options: SolidSearchOptions) {
    /** Gradient fits run so far, everywhere in the search. */
    var fits = 0

    /** Called after every gradient fit, so a progress bar can move inside a slow generation. */
    var onFit: (() -> Unit)? = null
    val inside = target.distances.indices.filter { target.distances[it] < 0.0 }
    val lo = DoubleArray(3) { Double.POSITIVE_INFINITY }
    val hi = DoubleArray(3) { Double.NEGATIVE_INFINITY }
    init {
        require(inside.size >= 8) { "the target has ${inside.size} inside samples; a structure search needs a solid to look at" }
        for (i in inside) {
            val p = doubleArrayOf(target.xs[i], target.ys[i], target.zs[i])
            for (a in 0..2) { lo[a] = min(lo[a], p[a]); hi[a] = max(hi[a], p[a]) }
        }
    }
    val scale = (0..2).maxOf { hi[it] - lo[it] }
    val band = options.band * scale
    val clampedTarget = DoubleArray(target.size) { target.distances[it].coerceIn(-band, band) }
    /** The banded mean square of the target itself: what "fit nothing" costs, and the unit [SolidSearchOptions.featureCost] is in. */
    val unit = clampedTarget.sumOf { it * it } / target.size

    fun loss(p: SolidProgram): Double {
        val f = p.toExpr().toField3()
        var s = 0.0
        for (i in 0 until target.size) {
            val e = f.at(target.xs[i], target.ys[i], target.zs[i]).coerceIn(-band, band) - clampedTarget[i]
            s += e * e
        }
        return s / target.size
    }

    /** The window a feature may occupy: the inside samples' bounds grown by [WINDOW_MARGIN] of the part. */
    val windowLo = DoubleArray(3) { lo[it] - WINDOW_MARGIN * scale }
    val windowHi = DoubleArray(3) { hi[it] + WINDOW_MARGIN * scale }

    /**
     * How far, in units of the part, the program's features reach outside the window.
     *
     * Without this the cheapest way to trim a body is a cut eleven times the part's size placed so
     * that only its corner touches: the loss cannot tell that from a sensible cut, but nobody would
     * draw it, and it is not the program the part was made with.
     */
    fun excess(p: SolidProgram): Double = p.features.sumOf { f ->
        val b = f.toExpr { f.params[it] }.bounds() ?: return@sumOf 0.0
        val l = doubleArrayOf(b.min.x.toDouble(), b.min.y.toDouble(), b.min.z.toDouble())
        val h = doubleArrayOf(b.max.x.toDouble(), b.max.y.toDouble(), b.max.z.toDouble())
        (0..2).sumOf { max(0.0, windowLo[it] - l[it]) + max(0.0, h[it] - windowHi[it]) } / scale
    }

    fun fitness(p: SolidProgram, loss: Double = loss(p)): Double =
        -(loss / unit) - options.featureCost * p.features.size - WINDOW_COST * excess(p)

    /**
     * Blocks clipped to the window. Inside the window a clipped block is the same solid, so the loss
     * does not change, and the program no longer carries a cut the size of a room.
     */
    fun clipped(p: SolidProgram): SolidProgram = SolidProgram(p.features.map { f ->
        if (f.kind != SolidFeatureKind.BLOCK) f else {
            val q = f.params.copyOf()
            for (a in 0..2) {
                val l = max(q[a] - q[3 + a] / 2, windowLo[a]); val h = min(q[a] + q[3 + a] / 2, windowHi[a])
                if (h > l) { q[a] = (l + h) / 2; q[3 + a] = h - l }
            }
            f.with(q)
        }
    })

    /**
     * Samples where the target has material the program lacks (missing = true), or the reverse.
     *
     * Read off the distance residual, not the inside/outside sign: a boss a quarter of the part wide
     * holds two of 1200 uniform samples, too few to place a feature on, but the samples *around* it
     * all read the target nearer than the program does. Those are the ones taken here: residual
     * beyond a third of the band, at points within half a band of the surface that wants to move.
     */
    fun residualPoints(p: SolidProgram, missing: Boolean): List<Int> {
        val f = p.toExpr().toField3()
        return (0 until target.size).filter {
            val t = target.distances[it]
            val m = f.at(target.xs[it], target.ys[it], target.zs[it])
            if (missing) t - m < -band / 3 && t < band / 2 else t - m > band / 3 && m < band / 2
        }
    }
}

// ---- detectors ----

/** A block, a cylinder or a vertical-axis feature fitted around a cluster of sample indices. */
private fun SearchContext.featureAround(points: List<Int>, kind: SolidFeatureKind, subtract: Boolean): SolidFeature {
    val l = DoubleArray(3) { Double.POSITIVE_INFINITY }
    val h = DoubleArray(3) { Double.NEGATIVE_INFINITY }
    for (i in points) {
        val p = doubleArrayOf(target.xs[i], target.ys[i], target.zs[i])
        for (a in 0..2) { l[a] = min(l[a], p[a]); h[a] = max(h[a], p[a]) }
    }
    val c = DoubleArray(3) { (l[it] + h[it]) / 2 }
    val s = DoubleArray(3) { max(h[it] - l[it], 0.04 * scale) }
    // a cut that only reaches the surface leaves a skin; make it overshoot along z
    if (subtract) s[2] *= 1.3
    return when (kind) {
        SolidFeatureKind.BLOCK -> SolidFeature(kind, subtract, doubleArrayOf(c[0], c[1], c[2], s[0], s[1], s[2]))
        SolidFeatureKind.CYLINDER -> SolidFeature(kind, subtract, doubleArrayOf(c[0], c[1], c[2], s[2], (s[0] + s[1]) / 4))
        SolidFeatureKind.PRISM -> SolidFeature(kind, subtract, doubleArrayOf(l[2], s[2]) + ngonPoints(4, c[0], c[1], s[0] / 2, s[1] / 2))
        SolidFeatureKind.REVOLVE -> {
            val r = (s[0] + s[1]) / 4
            SolidFeature(kind, subtract, doubleArrayOf(c[0], c[1], 0.0, l[2], r, l[2], r, h[2], 0.0, h[2]))
        }
    }.with()
}

private fun ngonPoints(n: Int, cx: Double, cy: Double, rx: Double, ry: Double): DoubleArray =
    DoubleArray(2 * n) { k -> val a = 2 * PI * (k / 2) / n + PI / n; if (k % 2 == 0) cx + rx * sqrt(2.0) * cos(a) else cy + ry * sqrt(2.0) * sin(a) }

/**
 * A stepped revolution about the inside points' vertical centroid axis: the largest radius in each of
 * [slices] z bands, as a staircase profile. The detector for turned parts.
 */
private fun SearchContext.revolveDetector(slices: Int): SolidFeature {
    val cx = inside.sumOf { target.xs[it] } / inside.size
    val cy = inside.sumOf { target.ys[it] } / inside.size
    val dz = (hi[2] - lo[2]) / slices
    val radii = DoubleArray(slices)
    for (i in inside) {
        val b = ((target.zs[i] - lo[2]) / dz).toInt().coerceIn(0, slices - 1)
        val r = sqrt((target.xs[i] - cx).let { it * it } + (target.ys[i] - cy).let { it * it })
        radii[b] = max(radii[b], r)
    }
    // Merge neighbouring bands of nearly the same radius, so a two-step part reads as two steps.
    val steps = ArrayList<Triple<Double, Double, Double>>() // z0, z1, r
    for (b in 0 until slices) {
        val z0 = lo[2] + b * dz
        val last = steps.lastOrNull()
        if (last != null && abs(last.third - radii[b]) < 0.12 * scale) steps[steps.lastIndex] = Triple(last.first, z0 + dz, max(last.third, radii[b]))
        else steps += Triple(z0, z0 + dz, radii[b])
    }
    val pts = ArrayList<Double>()
    pts += 0.0; pts += lo[2]
    for ((z0, z1, r) in steps) { pts += r; pts += z0; pts += r; pts += z1 }
    pts += 0.0; pts += hi[2]
    return SolidFeature(SolidFeatureKind.REVOLVE, false, doubleArrayOf(cx, cy) + pts.toDoubleArray()).with()
}

/** A regular [n]-gon prism of circumradius [r] about ([cx], [cy]), first vertex at [degrees]. */
private fun ngonPrism(n: Int, cx: Double, cy: Double, r: Double, degrees: Double, z0: Double, h: Double, subtract: Boolean = false): SolidFeature =
    SolidFeature(
        SolidFeatureKind.PRISM, subtract,
        doubleArrayOf(z0, h) + DoubleArray(2 * n) { k ->
            val a = 2 * PI * (k / 2) / n + degrees * PI / 180
            if (k % 2 == 0) cx + r * cos(a) else cy + r * sin(a)
        },
    ).with()

/**
 * The detector for polygonal stock: regular 3- to 8-gon prisms about the inside points' centroid, at
 * six turns each through one sector, scored by the banded loss; the best one. A hexagon nut read by a
 * four-sided prism has to grow two vertices one mutation at a time, and each half-way step fits worse
 * than the circle a revolve gives, so without this the hexagon is never found.
 */
private fun SearchContext.ngonDetector(): SolidFeature {
    val cx = inside.sumOf { target.xs[it] } / inside.size
    val cy = inside.sumOf { target.ys[it] } / inside.size
    val r = inside.maxOf { sqrt((target.xs[it] - cx).let { d -> d * d } + (target.ys[it] - cy).let { d -> d * d }) }
    val candidates = (3..8).flatMap { n -> (0 until 6).map { t -> ngonPrism(n, cx, cy, r, 360.0 / n * t / 6, lo[2], hi[2] - lo[2]) } }
    return candidates.minBy { loss(SolidProgram(listOf(it))) }
}

/**
 * A through-bore cut at the program's excess: the samples it holds inside that the target has outside,
 * gathered round their densest point, cut by a Z cylinder through the whole part. Holes in CAD parts
 * go through, and a through-cut is one feature where a blind cut sized to five samples would leave a
 * skin the next mutation has to find.
 */
private fun SearchContext.boreCut(p: SolidProgram, rng: Random): SolidFeature? {
    val pts = residualPoints(p, missing = false)
    if (pts.size < 3) return null
    val cl = cluster(pts, rng)
    val cx = cl.sumOf { target.xs[it] } / cl.size
    val cy = cl.sumOf { target.ys[it] } / cl.size
    val r = max(cl.maxOf { sqrt((target.xs[it] - cx).let { d -> d * d } + (target.ys[it] - cy).let { d -> d * d }) } / 2, 0.03 * scale)
    val h = (hi[2] - lo[2]) * 1.4
    return SolidFeature(SolidFeatureKind.CYLINDER, true, doubleArrayOf(cx, cy, (lo[2] + hi[2]) / 2, h, r)).with()
}

/**
 * The detector for plates and flanges: the bottom-most and the top-most run of z slices whose inside
 * points span at least half the widest slice's footprint, as a block. A plate with bosses read by its
 * bounding block is a block as tall as the bosses, and the cheapest repair of that from there is to
 * carve, not to rebuild; seeded with the slab, the bosses are residual the search adds.
 */
private fun SearchContext.slabDetectors(slices: Int = 10): List<SolidFeature> {
    val dz = (hi[2] - lo[2]) / slices
    val bands = List(slices) { b -> inside.filter { ((target.zs[it] - lo[2]) / dz).toInt().coerceIn(0, slices - 1) == b } }
    fun area(pts: List<Int>) = if (pts.size < 2) 0.0 else
        (pts.maxOf { target.xs[it] } - pts.minOf { target.xs[it] }) * (pts.maxOf { target.ys[it] } - pts.minOf { target.ys[it] })
    val areas = bands.map(::area)
    val wide = areas.max() * 0.5
    fun run(order: IntProgression): SolidFeature? {
        val picked = order.takeWhile { areas[it] >= wide }.ifEmpty { return null }
        val pts = picked.flatMap { bands[it] }
        if (pts.size < 4) return null
        val f = featureAround(pts, SolidFeatureKind.BLOCK, false)
        // the slab spans whole slices, not just the points that happen to fall in them
        val z0 = lo[2] + picked.min() * dz; val z1 = lo[2] + (picked.max() + 1) * dz
        return f.with(f.params.copyOf().also { it[2] = (z0 + z1) / 2; it[5] = z1 - z0 })
    }
    return listOfNotNull(run(0 until slices), run((slices - 1) downTo 0))
}

private fun SearchContext.detectorSeeds(): List<SolidProgram> {
    val block = featureAround(inside, SolidFeatureKind.BLOCK, false)
    val cyl = featureAround(inside, SolidFeatureKind.CYLINDER, false)
    val prism = featureAround(inside, SolidFeatureKind.PRISM, false)
    val ngon = ngonDetector()
    val rev = revolveDetector(8)
    return (listOf(block, cyl, prism, ngon, rev) + slabDetectors()).map { SolidProgram(listOf(it)) }
}

/** Each fitted body seed, and the same body with a through-bore at its excess: the hole detector. */
private fun SearchContext.withBores(bodies: List<SolidProgram>): List<SolidProgram> {
    val rng = Random(options.seed)
    return bodies + bodies.mapNotNull { b -> boreCut(b, rng)?.let { refine(SolidProgram(b.features + it)).first } }
}

// ---- variation ----

/** Grow a cluster of residual samples around a random seed sample, within a fifth of the part. */
private fun SearchContext.cluster(points: List<Int>, rng: Random): List<Int> {
    val c = points[rng.nextInt(points.size)]
    val r = (0.12 + 0.25 * rng.nextDouble()) * scale
    return points.filter {
        val dx = target.xs[it] - target.xs[c]; val dy = target.ys[it] - target.ys[c]; val dz = target.zs[it] - target.zs[c]
        dx * dx + dy * dy + dz * dz < r * r
    }
}

private fun SearchContext.residualFeature(p: SolidProgram, rng: Random, missing: Boolean): SolidProgram {
    require(p.features.size < options.maxFeatures) { "program is at the feature limit" }
    val pts = residualPoints(p, missing)
    require(pts.size >= 3) { "no residual to explain" }
    val cl = cluster(pts, rng)
    val kind = if (rng.nextBoolean()) SolidFeatureKind.BLOCK else SolidFeatureKind.CYLINDER
    if (!missing && rng.nextBoolean()) {
        boreCut(p, rng)?.let { return refine(SolidProgram(p.features + it), iterations = 10).first }
    }
    // A new feature is born with a short descent, so it competes with numbers that fit rather than
    // with the bounding box of a handful of residual samples.
    return refine(SolidProgram(p.features + featureAround(cl, kind, subtract = !missing)), iterations = 10).first
}

private fun SearchContext.mutations(): List<Variation<SolidProgram>> = listOf(
    Variation("add where missing") { p, rng -> residualFeature(p, rng, missing = true) },
    Variation("cut where extra") { p, rng -> residualFeature(p, rng, missing = false) },
    Variation("remove feature") { p, rng ->
        require(p.features.size > 1)
        val k = rng.nextInt(p.features.size)
        SolidProgram(p.features.filterIndexed { i, _ -> i != k }).also { require(it.additive.isNotEmpty()) }
    },
    Variation("flip op") { p, rng ->
        val k = rng.nextInt(p.features.size)
        SolidProgram(p.features.mapIndexed { i, f -> if (i == k) f.with(subtract = !f.subtract) else f }).also { require(it.additive.isNotEmpty()) }
    },
    Variation("swap kind") { p, rng ->
        val k = rng.nextInt(p.features.size)
        val f = p.features[k]
        val swapped = when (f.kind) {
            SolidFeatureKind.BLOCK -> SolidFeature(SolidFeatureKind.CYLINDER, f.subtract, doubleArrayOf(f.params[0], f.params[1], f.params[2], f.params[5], (f.params[3] + f.params[4]) / 4))
            SolidFeatureKind.CYLINDER -> SolidFeature(SolidFeatureKind.BLOCK, f.subtract, doubleArrayOf(f.params[0], f.params[1], f.params[2], 2 * f.params[4], 2 * f.params[4], f.params[3]))
            else -> error("only blocks and cylinders swap")
        }
        SolidProgram(p.features.mapIndexed { i, g -> if (i == k) swapped.with() else g })
    },
    Variation("add vertex") { p, rng ->
        val idx = p.features.indices.filter { p.features[it].vertexCount in 3..9 }
        val k = idx[rng.nextInt(idx.size)]
        val f = p.features[k]
        val n = f.vertexCount
        val e = rng.nextInt(n)
        val a = 2 + 2 * e; val b = 2 + 2 * ((e + 1) % n)
        val mid = doubleArrayOf((f.params[a] + f.params[b]) / 2, (f.params[a + 1] + f.params[b + 1]) / 2)
        val np = f.params.copyOfRange(0, a + 2) + mid + f.params.copyOfRange(a + 2, f.params.size)
        SolidProgram(p.features.mapIndexed { i, g -> if (i == k) g.with(np) else g })
    },
    Variation("drop vertex") { p, rng ->
        val idx = p.features.indices.filter { p.features[it].vertexCount > 3 }
        val k = idx[rng.nextInt(idx.size)]
        SolidProgram(p.features.mapIndexed { i, g -> if (i == k) dropVertex(g, rng.nextInt(g.vertexCount)) else g })
    },
    Variation("regular polygon") { p, rng ->
        // A prism's profile replaced by the regular n-gon (n = its vertex count, or one either side)
        // with the same centroid, mean radius and first-vertex angle.
        val idx = p.features.indices.filter { p.features[it].kind == SolidFeatureKind.PRISM }
        val k = idx[rng.nextInt(idx.size)]
        val f = p.features[k]
        val n0 = f.vertexCount
        val xs = DoubleArray(n0) { f.params[2 + 2 * it] }
        val ys = DoubleArray(n0) { f.params[3 + 2 * it] }
        val cx = xs.average(); val cy = ys.average()
        val r = (0 until n0).map { sqrt((xs[it] - cx) * (xs[it] - cx) + (ys[it] - cy) * (ys[it] - cy)) }.average()
        val a0 = Math.toDegrees(kotlin.math.atan2(ys[0] - cy, xs[0] - cx))
        val n = (n0 + rng.nextInt(3) - 1).coerceIn(3, 10)
        SolidProgram(p.features.mapIndexed { i, g -> if (i == k) ngonPrism(n, cx, cy, r, a0, f.params[0], f.params[1], f.subtract) else g })
    },
    Variation("jitter") { p, rng ->
        val k = rng.nextInt(p.features.size)
        val f = p.features[k]
        SolidProgram(p.features.mapIndexed { i, g -> if (i == k) g.with(DoubleArray(f.params.size) { f.params[it] + rng.nextGaussianish() * 0.05 * scale }) else g })
    },
)

private fun Random.nextGaussianish(): Double = (nextDouble() + nextDouble() + nextDouble() - 1.5) * 2.0

private fun dropVertex(f: SolidFeature, v: Int): SolidFeature {
    val a = 2 + 2 * v
    return f.with(f.params.copyOfRange(0, a) + f.params.copyOfRange(a + 2, f.params.size))
}

private fun signatureOf(p: SolidProgram): String =
    p.features.joinToString("|") { f -> f.kind.name + f.subtract + f.params.joinToString(",") { "%.5g".format(it) } }

// ---- the search ----

/** The program's structure with its numbers forgotten: kinds, operations and vertex counts. */
internal fun structureOf(p: SolidProgram): String =
    p.features.map { (if (it.subtract) "-" else "+") + it.kind.name + (if (it.vertexCount > 0) it.vertexCount else "") }.sorted().joinToString(" ")

/**
 * Keep [mu] programs from [ranked] (best first): the best of each distinct structure first, in
 * fitness order, then the remaining places by fitness. The top half of what this returns is what
 * gets refined, so every structure the generation produced gets its numbers tuned before it is
 * judged against a leader whose numbers already have been.
 */
private fun nicheTruncate(ranked: List<SolidProgram>, mu: Int): List<SolidProgram> {
    val seen = HashSet<String>()
    // The incumbent leader's structure comes first, then structures in order of their best member.
    val leaders = ranked.filter { seen.add(structureOf(it)) }
    val rest = ranked.filter { it !in leaders }
    return (leaders + rest).take(mu)
}

/**
 * Refine [p]'s numbers by [fitParameters]; keep the result only if the banded loss went down.
 *
 * L-BFGS first. When its line search gives up without moving (it does, at the start, on a fair
 * share of detector seeds: a cylinder sitting exactly on its bounding samples, a revolve profile
 * with a vertex on the axis), Adam takes over with a step a hundredth of the part, which is the
 * fallback [SolidFitOptions] recommends.
 */
private fun SearchContext.refine(p: SolidProgram, iterations: Int = options.fitIterations): Pair<SolidProgram, SolidFit?> {
    val t = p.template()
    fun attempt(o: SolidFitOptions, start: DoubleArray = t.seed): SolidFit? =
        runCatching { t.fitParameters(target, start, o) }.getOrNull().also { fits++; onFit?.invoke() }
            ?.takeIf { f -> f.values.all { it.isFinite() } }
    var fit = attempt(SolidFitOptions(band = band, iterations = iterations))
    if (fit == null || fit.loss >= fit.initialLoss * 0.999) {
        fit = attempt(SolidFitOptions(band = band, iterations = iterations * 3, method = OptimizeMethod.ADAM, learningRate = 0.01 * scale)) ?: fit
    }
    if (fit == null || fit.loss >= fit.initialLoss * 0.999) {
        // Both stalled on the first step: the seed sits on a kink (a detector puts vertices exactly on
        // sample extremes and on the axis). A nudge of 1e-3 of the part, deterministic, gets off it.
        val nudged = DoubleArray(t.size) { t.seed[it] + 1e-3 * scale * (if (it % 2 == 0) 1 else -1) }
        fit = attempt(SolidFitOptions(band = band, iterations = iterations), nudged) ?: fit
    }
    if (fit == null) return p to null
    val refined = clipped(p.withValues(fit.values))
    return (if (fitness(refined) > fitness(p)) refined else p) to fit
}

/**
 * Search for a construction program whose field matches these samples. See the file overview for
 * the method; the result's [SolidSearchResult.best] is the recovered program.
 */
fun SolidSamples.searchProgram(options: SolidSearchOptions = SolidSearchOptions()): SolidSearchResult {
    val ctx = SearchContext(this, options)
    val reporter = if (options.showProgress) afield.ui.output.progressReporter("structure search") else null
    // The bar's units: generation zero, the generations, and the post-pass, each one unit. Inside a
    // unit it creeps with every gradient fit, towards (never past) the unit's end.
    val units = options.generations + 2.0
    var unit = 0
    var label = "detector seeds"
    var fitsAtUnitStart = 0
    ctx.onFit = {
        val inner = 1.0 - 1.0 / (1.0 + (ctx.fits - fitsAtUnitStart) / 8.0)
        reporter?.update((unit + 0.95 * inner) / units, "$label · fit ${ctx.fits}")
    }
    fun enter(u: Int, what: String) {
        unit = u; label = what; fitsAtUnitStart = ctx.fits
        reporter?.update(u / units, what)
    }
    try {
        val ops = object : GenomeOps<SolidProgram> {
            val seeds = ctx.detectorSeeds()
            override fun random(rng: Random): SolidProgram {
                // a detector seed, possibly with one residual feature added — the immigrant pool
                val s = seeds[rng.nextInt(seeds.size)]
                return if (rng.nextBoolean()) runCatching { ctx.residualFeature(s, rng, rng.nextBoolean()) }.getOrDefault(s) else s
            }
            override val mutations = ctx.mutations()
            override fun signature(g: SolidProgram): String = signatureOf(g)
        }
        val objective = Objective<SolidProgram> { Evaluation(ctx.fitness(it)) }

        var evaluations = 0
        // Generation zero: refine the detector seeds, so the first selection compares fitted programs.
        var population = ctx.withBores(ops.seeds.map { s -> ctx.refine(s).first })
            .sortedByDescending { ctx.fitness(it) }.take(options.mu)
        val generationZero = population.first().let { SolidSearchGeneration(0, ctx.fitness(it), ctx.loss(it), it.features.size, 0, it) }
        val history = arrayListOf(generationZero)
        var early: List<SolidProgram> = emptyList()

        for (g in 1..options.generations) {
            history.last().let { h ->
                enter(g, "gen $g/${options.generations} · best %.4f · ${h.features} feature${if (h.features == 1) "" else "s"}".format(h.bestFitness))
            }
            // mu = everything, so the run hands back every child and the truncation below can niche by
            // structure: a freshly added hole, unrefined, scores worse than a jittered copy of the leader
            // and would never survive a plain fitness cut long enough to be refined.
            val run = PopulationSearch.evolve(
                ops, objective,
                budget = population.size + options.lambda,
                seed = options.seed * 7919 + g,
                mu = population.size + options.lambda,
                lambda = options.lambda,
                immigrantRate = 0.1,
                seeds = population,
                label = "solid structure gen $g",
            )
            evaluations += run.evaluations
            val ranked = nicheTruncate(run.survivors.map { it.genome }, options.mu)
            // Lamarckian refinement of the top half: the descent's numbers go back into the genome.
            // The top half by rank, which nicheTruncate has filled with one program per structure first.
            val half = (ranked.size + 1) / 2
            val refined = ranked.mapIndexed { i, p -> if (i < half) ctx.refine(p).first else p }
            population = refined.sortedByDescending { ctx.fitness(it) }
            val best = population.first()
            val bl = ctx.loss(best)
            history += SolidSearchGeneration(g, ctx.fitness(best, bl), bl, best.features.size, evaluations, best)
            if (g == 1) early = population
        }
        val late = population

        enter(options.generations + 1, "post-pass · best %.4f".format(history.last().bestFitness))
        // Post-pass: prune features that cost nothing to remove, drop vertices that do not earn their place.
        val pruned = ArrayList<String>()
        var best = population.first()
        val (refinedBest, lastFit) = ctx.refine(best, iterations = options.fitIterations * 3)
        best = refinedBest
        // A swallowed child (wholly inside another under a hard union) has zero gradient and looks
        // converged; the prune loop below removes it because removing it costs nothing. Say so.
        lastFit?.let { f ->
            val stuck = best.features.indices.filter { fi -> best.features[fi].params.indices.all { "f${fi}_$it" in f.deadParameters } }
            if (stuck.isNotEmpty() && f.loss < f.initialLoss) pruned += "features ${stuck.joinToString()} had zero gradient in the final fit"
        }
        var improved = true
        while (improved && best.features.size > 1) {
            improved = false
            val f0 = ctx.fitness(best)
            for (k in best.features.indices) {
                val without = SolidProgram(best.features.filterIndexed { i, _ -> i != k })
                if (without.additive.isEmpty()) continue
                val (r, _) = ctx.refine(without)
                if (ctx.fitness(r) >= f0) {
                    pruned += "removed ${best.features[k]}"
                    best = r; improved = true; break
                }
            }
        }
        // Kind pass: each feature tried as the plainest kinds that fill its bounds. A boss the mutations
        // reached as a pentagon prism, or as a square block, is a cylinder if a cylinder fits better.
        for (k in best.features.indices) {
            val f = best.features[k]
            val b = f.toExpr { f.params[it] }.bounds() ?: continue
            val l = doubleArrayOf(b.min.x.toDouble(), b.min.y.toDouble(), b.min.z.toDouble())
            val h = doubleArrayOf(b.max.x.toDouble(), b.max.y.toDouble(), b.max.z.toDouble())
            val c = DoubleArray(3) { (l[it] + h[it]) / 2 }; val sz = DoubleArray(3) { h[it] - l[it] }
            val options = listOfNotNull(
                SolidFeature(SolidFeatureKind.CYLINDER, f.subtract, doubleArrayOf(c[0], c[1], c[2], sz[2], (sz[0] + sz[1]) / 4)).takeIf { f.kind != SolidFeatureKind.CYLINDER },
                SolidFeature(SolidFeatureKind.BLOCK, f.subtract, doubleArrayOf(c[0], c[1], c[2], sz[0], sz[1], sz[2])).takeIf { f.kind != SolidFeatureKind.BLOCK && f.kind != SolidFeatureKind.REVOLVE },
            )
            for (o in options) {
                val (r, _) = ctx.refine(SolidProgram(best.features.mapIndexed { i, g -> if (i == k) o.with() else g }))
                if (r.features[k].kind == o.kind && ctx.fitness(r) > ctx.fitness(best)) {
                    pruned += "feature $k: ${f.kind.name.lowercase()} -> ${o.kind.name.lowercase()}"
                    best = r
                }
            }
        }
        for (k in best.features.indices) {
            while (best.features[k].vertexCount > 3) {
                val f0 = ctx.fitness(best)
                val f = best.features[k]
                val trials = (0 until f.vertexCount).map { v ->
                    SolidProgram(best.features.mapIndexed { i, g -> if (i == k) dropVertex(g, v) else g })
                }
                val cand = trials.maxBy { ctx.fitness(it) }
                val (r, _) = ctx.refine(cand)
                // a vertex is worth a tenth of a feature
                if (ctx.fitness(r) + options.featureCost * 0.1 >= f0) {
                    best = r
                    pruned += "dropped a profile vertex of feature $k"
                } else break
            }
        }
        reporter?.update(1.0, "done · ${best.features.size} features · ${ctx.fits} fits")
        return SolidSearchResult(best, ctx.loss(best), history, early, late, pruned, evaluations, ctx.fits, { ctx.fitness(it) })
    } finally {
        reporter?.finish()
    }
}

/**
 * Intersection over union of two solids' insides, at one point in each cell of a [resolution]³ grid
 * over [a]'s bounds (expanded by 10%). The recovery measure: unlike the field residual it does not
 * care how either side's field behaves away from the surface.
 *
 * The point is placed at random within its cell (a fixed seed, so the number is reproducible). At
 * the cell centres a flat face lying on a plane of centres flips a whole layer of cells for an error
 * of 5e-7: a recovered flange at z = 0.2500005 against a true one at 0.25 read as IoU 0.935.
 */
fun solidIoU(a: SolidExpr, b: SolidExpr, resolution: Int = 48): Double {
    val box = (a.bounds() ?: error("solidIoU needs a bounded first argument")).let { it.expandedBy(maxOf(it.size.x, it.size.y, it.size.z).toDouble() * 0.1) }
    val fa = a.toField3(); val fb = b.toField3()
    val rng = Random(1)
    var inter = 0; var uni = 0
    for (i in 0 until resolution) for (j in 0 until resolution) for (k in 0 until resolution) {
        val x = box.min.x + (i + rng.nextDouble()) / resolution * (box.max.x - box.min.x)
        val y = box.min.y + (j + rng.nextDouble()) / resolution * (box.max.y - box.min.y)
        val z = box.min.z + (k + rng.nextDouble()) / resolution * (box.max.z - box.min.z)
        val ia = fa.at(x, y, z) < 0.0; val ib = fb.at(x, y, z) < 0.0
        if (ia && ib) inter++
        if (ia || ib) uni++
    }
    return if (uni == 0) 1.0 else inter.toDouble() / uni
}

/**
 * Mean |distance| of [recovered]'s field at points on [truth]'s surface, found as the grid points of
 * a [resolution]³ lattice (one random point per cell, as in [solidIoU]) within half a cell of it.
 * Read against the part's size.
 */
fun solidSurfaceDeviation(truth: SolidExpr, recovered: SolidExpr, resolution: Int = 48): Double {
    val box = (truth.bounds() ?: error("needs a bounded truth")).let { it.expandedBy(maxOf(it.size.x, it.size.y, it.size.z).toDouble() * 0.1) }
    val ft = truth.toField3(); val fr = recovered.toField3()
    val cell = maxOf(box.max.x - box.min.x, box.max.y - box.min.y, box.max.z - box.min.z) / resolution
    val rng = Random(2)
    var s = 0.0; var n = 0
    for (i in 0 until resolution) for (j in 0 until resolution) for (k in 0 until resolution) {
        val x = box.min.x + (i + rng.nextDouble()) / resolution * (box.max.x - box.min.x)
        val y = box.min.y + (j + rng.nextDouble()) / resolution * (box.max.y - box.min.y)
        val z = box.min.z + (k + rng.nextDouble()) / resolution * (box.max.z - box.min.z)
        if (abs(ft.at(x, y, z)) < cell / 2) { s += abs(fr.at(x, y, z)); n++ }
    }
    return if (n == 0) Double.NaN else s / n
}

/**
 * [sampleField] with most of the points drawn near the surface: [shellFraction] of the [count]
 * points have `|distance| < shell × size`, found by rejection from the same uniform window, and the
 * rest are uniform.
 *
 * A structure search wants this. Uniform points spend almost nothing on a hole: a 0.22 bore through a
 * 0.3 plate holds about five of 1200 uniform samples, and missing it costs less than one feature. A
 * shell sample is what a scanner would give anyway, a point near the surface with its distance.
 */
fun SolidExpr.sampleSurfaceField(
    count: Int = 900,
    seed: Int = 0,
    shellFraction: Double = 0.7,
    shell: Double = 0.06,
    margin: Double = 0.25,
): SolidSamples {
    require(count > 0) { "count must be positive, got $count" }
    require(shellFraction in 0.0..1.0) { "shellFraction must be in 0..1, got $shellFraction" }
    val raw = bounds() ?: error("cannot sample $this: it is unbounded")
    val longest = maxOf(raw.size.x, raw.size.y, raw.size.z).toDouble()
    val box = raw.expandedBy(longest * margin)
    val f = toField3()
    val rng = Random(seed)
    val near = (count * shellFraction).toInt()
    val band = shell * longest
    val xs = DoubleArray(count); val ys = DoubleArray(count); val zs = DoubleArray(count); val ds = DoubleArray(count)
    var i = 0
    var tries = 0L
    while (i < count) {
        val x = box.min.x + rng.nextDouble() * (box.max.x - box.min.x)
        val y = box.min.y + rng.nextDouble() * (box.max.y - box.min.y)
        val z = box.min.z + rng.nextDouble() * (box.max.z - box.min.z)
        val d = f.at(x, y, z)
        tries++
        // the first `near` points must lie in the shell; give up on that after a million draws
        if (i < near && abs(d) >= band && tries < 1_000_000L) continue
        xs[i] = x; ys[i] = y; zs[i] = z; ds[i] = d
        i++
    }
    return SolidSamples(xs, ys, zs, ds)
}
