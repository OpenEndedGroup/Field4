package afield.geometry.path

import afield.math.linalg.Vec3
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A cross-section at fraction [t] from the first attachment to the last. */
data class LobeSection(val t: Double, val coarse: Vec3, val fine: Vec3) {
    /** Minus one is the parent edge, zero the spine and one the refined edge. */
    fun at(across: Double): Vec3 {
        require(across in -1.0..1.0)
        return Vec3(coarse).lerp(fine, ((across + 1) / 2).toFloat())
    }
    val midpoint get() = at(0.0)
    val thickness get() = coarse.distance(fine).toDouble()
}

/** Distances on the input corresponding to the two sides of a projected crossing. */
data class LobeAttachment(val coarseDistance: Double, val fineDistance: Double, val section: LobeSection)

/**
 * One region between consecutive, ordered contacts on two sampled cuts.
 * The axis joins midpoints of corresponding samples. Thickness measures the
 * 3D length of that crossbar. [signedArea] is projected onto the chosen plane.
 */
class CurveLobe internal constructor(
    val depth: Int,
    val index: Int,
    val start: LobeAttachment,
    val end: LobeAttachment,
    val profile: List<LobeSection>,
    val signedArea: Double
) {
    val id = "$depth.$index"
    val widest = profile.maxBy { it.thickness }
    val maxThickness get() = widest.thickness
    var parent: CurveLobe? = null
        internal set
    var children: List<CurveLobe> = emptyList()
        internal set

    fun descendants(): Sequence<CurveLobe> = children.asSequence().flatMap { sequenceOf(it) + it.descendants() }

    /** Interpolate on the sampled strip. The normalized address is local to this lobe. */
    fun section(t: Double): LobeSection {
        require(t in 0.0..1.0)
        val i = profile.binarySearchBy(t) { it.t }
        if (i >= 0) return profile[i]
        val a = profile[-i - 2]
        val b = profile[-i - 1]
        val f = ((t - a.t) / (b.t - a.t)).toFloat()
        return LobeSection(t, Vec3(a.coarse).lerp(b.coarse, f), Vec3(a.fine).lerp(b.fine, f))
    }

    fun point(t: Double, across: Double = 0.0) = section(t).at(across)

    fun axis() = FLine().apply {
        moveTo(profile.first().midpoint)
        profile.drop(1).forEach { lineTo(it.midpoint) }
    }

    fun outline() = FLine().apply {
        moveTo(profile.first().coarse)
        profile.drop(1).forEach { lineTo(it.coarse) }
        profile.asReversed().forEach { lineTo(it.fine) }
        close()
    }

    /** Paired tapered leaves. Sweep bends each tip towards the end of the axis. */
    fun grow(pairs: Int = 9, sweep: Double = 0.22, spread: Double = 0.9): List<FLine> = buildList {
        require(pairs > 0 && sweep in 0.0..1.0 && spread in 0.0..1.0)
        for (i in 0 until pairs) for (side in listOf(-1, 1)) {
            val root = (i + 0.5) / pairs
            val tip = root + sweep * (1 - root)
            val leaf = FLine()
            for (j in 0..32) {
                val u = 1 - abs(j - 16) / 16.0
                val bend = (if (j < 16) -1 else 1) * 0.41 / pairs * sin(Math.PI * u)
                val t = (root + (tip - root) * u * u + bend).coerceIn(0.0, 1.0)
                val p = point(t, side * u * spread)
                if (j == 0) leaf.moveTo(p) else leaf.lineTo(p)
            }
            leaf.close()
            add(leaf)
        }
    }
}

/** Address lobes by depth and ordinal in source order. IDs belong to this fit and sampling. */
class CurveLobes internal constructor(val pyramid: CurvePyramid, val levels: List<List<CurveLobe>>) {
    val all = levels.flatten()
    private val byId = all.associateBy { it.id }
    operator fun get(id: String): CurveLobe = byId.getValue(id)
    operator fun get(depth: Int, index: Int) = levels[depth][index]
}

/**
 * Find crossings in the plane perpendicular to [normal]. Increasing [perSpan] resolves
 * smaller features. Contacts must preserve traversal order on both boundaries. [minArea]
 * filters by absolute projected area, in squared drawing units.
 */
fun CurvePyramid.lobes(
    perSpan: Int = 24,
    minArea: Double = 0.0,
    normal: Vec3 = Vec3(0f, 0f, 1f)
): CurveLobes {
    require(perSpan > 1 && minArea.isFinite() && minArea >= 0)
    require(normal.isFinite() && normal.lengthSquared() > 0)
    val n = Vec3(normal).normalize()
    val levels = cuts.zipWithNext().mapIndexed { depth, (a, b) ->
        val lobes = mutableListOf<CurveLobe>()
        for (band in CurveRefinement(a, b).bands(perSpan)) {
            band.extractLobes(depth, n, minArea, lobes)
        }
        lobes.toList()
    }
    for ((parents, children) in levels.zipWithNext()) {
        for (child in children) {
            fun overlap(p: CurveLobe) = min(p.end.fineDistance, child.end.coarseDistance) -
                max(p.start.fineDistance, child.start.coarseDistance)
            child.parent = parents.maxByOrNull(::overlap)?.takeIf { overlap(it) > 0 }
        }
        for ((parent, group) in children.groupBy { it.parent }) parent?.children = group
    }
    return CurveLobes(this, levels)
}

internal fun CurveBand.extractLobes(depth: Int, n: Vec3, minArea: Double, out: MutableList<CurveLobe>) {
    fun cross(a: Vec3, b: Vec3): Double =
        n.x * (a.y.toDouble() * b.z - a.z.toDouble() * b.y) +
        n.y * (a.z.toDouble() * b.x - a.x.toDouble() * b.z) +
        n.z * (a.x.toDouble() * b.y - a.y.toDouble() * b.x)
    val span = distances.last() - distances.first()
    val epsilon = span * 1e-7
    fun sample(edge: List<Vec3>, distance: Double): Vec3 {
        val s = distance.coerceIn(distances.first(), distances.last())
        val hit = distances.binarySearch(s)
        if (hit >= 0) return Vec3(edge[hit])
        val i = -hit - 2
        return Vec3(edge[i]).lerp(edge[i + 1], ((s - distances[i]) / (distances[i + 1] - distances[i])).toFloat())
    }
    // Exact shared addresses take priority over incidental intersections on a returning stroke.
    val contacts = java.util.TreeMap<Double, Double>()
    for (i in distances.indices) if (coarse[i] == fine[i]) contacts[distances[i]] = distances[i]
    val hits = mutableListOf<Pair<Double, Double>>()
    val steps = fine.zipWithNext { a, b -> Vec3(b).sub(a) }
    val d = Vec3()
    for (i in steps.indices) {
        val u = Vec3(coarse[i + 1]).sub(coarse[i])
        for ((j, v) in steps.withIndex()) {
            val det = cross(u, v)
            if (det == 0.0) continue
            d.set(fine[j]).sub(coarse[i])
            val x = cross(d, v) / det
            if (x !in 0.0..1.0) continue
            val y = cross(d, u) / det
            if (y !in 0.0..1.0) continue
            hits.add(distances[i] + (distances[i + 1] - distances[i]) * x to
                distances[j] + (distances[j + 1] - distances[j]) * y)
        }
    }
    for ((x, y) in hits.sortedBy { abs(it.first - it.second) }) {
        val before = contacts.floorEntry(x) ?: continue
        val after = contacts.ceilingEntry(x) ?: continue
        if (x - before.key > epsilon && after.key - x > epsilon &&
            y - before.value > epsilon && after.value - y > epsilon) contacts[x] = y
    }
    for ((a, b) in contacts.entries.zipWithNext()) {
        val dc = b.key - a.key
        val df = b.value - a.value
        if (min(dc, df) <= epsilon) continue
        if (a.key == a.value && b.key == b.value) {
            val from = distances.binarySearch(a.key)
            val to = distances.binarySearch(b.key)
            if (from >= 0 && to == from + 1 && coarse[from] == fine[from] && coarse[to] == fine[to]) continue
        }
        val knots = sortedSetOf(0.0, 1.0)
        for (s in distances) {
            if (s > a.key && s < b.key) knots.add((s - a.key) / dc)
            if (s > a.value && s < b.value) knots.add((s - a.value) / df)
        }
        val profile = knots.map { t ->
            LobeSection(t, sample(coarse, a.key + t * dc), sample(fine, a.value + t * df))
        }
        val origin = profile.first().coarse
        val boundary = (profile.map { it.coarse } + profile.asReversed().map { it.fine }).map { Vec3(it).sub(origin) }
        val area = boundary.zipWithNext().sumOf { (p, q) -> cross(p, q) } / 2
        if (abs(area) <= max(minArea, span * span * 1e-12)) continue
        out.add(CurveLobe(depth, out.size, LobeAttachment(a.key, a.value, profile.first()),
            LobeAttachment(b.key, b.value, profile.last()), profile, area))
    }
}
