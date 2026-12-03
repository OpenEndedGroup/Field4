package afield.graphics.scene.reading

import afield.geometry.path.FLine
import afield.math.linalg.*
import kotlin.math.*

/**
 * Light poured inside a closed path, drawn in the path's own plane. [color] null takes the path's
 * colour; [opacity] multiplies its alpha (score opacity and the `fill` channel multiply it again).
 * [feather] is the width, in diagram metres, over which the edge softens from inside to outside;
 * zero is a crisp antialiased edge. [evenOdd] picks the even-odd rule instead of non-zero winding,
 * so a contour inside another punches a hole whichever way it turns.
 */
data class DiagramFill(
    val opacity: Float = .15f,
    val feather: Float = 0f,
    val color: Vector4f? = null,
    val evenOdd: Boolean = false,
) {
    init {
        require(opacity.isFinite() && opacity >= 0f) { "Fill opacity must be finite and non-negative" }
        require(feather.isFinite() && feather >= 0f) { "Fill feather must be finite and non-negative" }
    }
}

/**
 * A path flattened into its best-fit plane: [origin] + x·[u] + y·[v]. Contours are closed implicitly;
 * open subpaths are closed by their chord, as any fill closes them.
 */
internal class ReadingPlanarShape(
    val origin: Vector3f,
    val u: Vector3f,
    val v: Vector3f,
    val contours: List<List<ReadingFramePoint>>,
) {
    val left = contours.minOfOrNull { c -> c.minOf { it.x } } ?: 0.0
    val right = contours.maxOfOrNull { c -> c.maxOf { it.x } } ?: 0.0
    val bottom = contours.minOfOrNull { c -> c.minOf { it.y } } ?: 0.0
    val top = contours.maxOfOrNull { c -> c.maxOf { it.y } } ?: 0.0

    /** Every contour edge, including each closing edge, in contour order: the winding is kept. */
    val edges: List<Pair<ReadingFramePoint, ReadingFramePoint>> by lazy {
        contours.flatMap { c -> c.indices.map { c[it] to c[(it + 1) % c.size] } }
    }

    /** Plane-local to diagram coordinates: columns u, v, normal and origin. */
    val localToDiagram: Matrix4f
        get() {
            val n = Vector3f(u).cross(v)
            return Matrix4f(
                u.x, u.y, u.z, 0f,
                v.x, v.y, v.z, 0f,
                n.x, n.y, n.z, 0f,
                origin.x, origin.y, origin.z, 1f,
            )
        }

    /** Non-zero (or even-odd) containment, the same rule the fill and frost shaders apply. */
    fun contains(p: ReadingFramePoint, evenOdd: Boolean = false): Boolean {
        var winding = 0
        for ((a, b) in edges) {
            val side = (b.x - a.x) * (p.y - a.y) - (p.x - a.x) * (b.y - a.y)
            if (a.y <= p.y) {
                if (b.y > p.y && side > 0) winding++
            } else if (b.y <= p.y && side < 0) winding--
        }
        return if (evenOdd) winding and 1 != 0 else winding != 0
    }
}

/** Centreline points of [line] per subpath, cubics subdivided to [tolerance] metres. */
internal fun readingFlatten(line: FLine, tolerance: Float): List<List<Vector3f>> {
    require(tolerance.isFinite() && tolerance > 0)
    val out = ArrayList<List<Vector3f>>()
    var contour = ArrayList<Vector3f>()
    fun finish() {
        val kept = ArrayList<Vector3f>()
        for (p in contour) if (kept.isEmpty() || kept[kept.lastIndex].distanceSquared(p) > 1e-16f) kept.add(p)
        if (kept.size > 1 && kept[0].distanceSquared(kept[kept.lastIndex]) <= 1e-16f) kept.removeAt(kept.lastIndex)
        if (kept.size >= 3) out.add(kept)
        contour = ArrayList()
    }
    for (node in line.nodes) when (node) {
        is FLine.MoveTo -> { finish(); contour.add(Vector3f(node.to)) }
        is FLine.LineTo -> contour.add(Vector3f(node.to))
        is FLine.CubicTo -> {
            if (contour.isEmpty()) continue
            fun split(a: Vector3f, b: Vector3f, c: Vector3f, d: Vector3f, depth: Int) {
                val chord = Vector3f(d).sub(a)
                val length = chord.length()
                fun deviation(p: Vector3f) =
                    if (length < 1e-8f) p.distance(a) else Vector3f(p).sub(a).cross(chord).length() / length
                if (depth >= 12 || max(deviation(b), deviation(c)) <= tolerance) {
                    contour.add(Vector3f(d))
                    return
                }
                val ab = Vector3f(a).lerp(b, .5f)
                val bc = Vector3f(b).lerp(c, .5f)
                val cd = Vector3f(c).lerp(d, .5f)
                val abc = Vector3f(ab).lerp(bc, .5f)
                val bcd = Vector3f(bc).lerp(cd, .5f)
                val mid = Vector3f(abc).lerp(bcd, .5f)
                split(a, ab, abc, mid, depth + 1)
                split(mid, bcd, cd, d, depth + 1)
            }
            split(contour[contour.lastIndex], node.c1, node.c2, node.to, 0)
        }
        is FLine.Close -> finish()
    }
    finish()
    return out
}

/**
 * Newell's normal over every contour gives the plane; a degenerate (collinear) path returns null.
 * Points off the plane are projected onto it: a fill is planar by construction.
 */
internal fun readingPlanarShape(line: FLine, tolerance: Float): ReadingPlanarShape? {
    val contours = readingFlatten(line, tolerance)
    if (contours.isEmpty()) return null
    val normal = Vector3f()
    val centroid = Vector3f()
    var count = 0
    for (c in contours) for (i in c.indices) {
        val a = c[i]
        val b = c[(i + 1) % c.size]
        normal.x += (a.y - b.y) * (a.z + b.z)
        normal.y += (a.z - b.z) * (a.x + b.x)
        normal.z += (a.x - b.x) * (a.y + b.y)
        centroid.add(a)
        count++
    }
    if (!normal.isFinite() || normal.lengthSquared() < 1e-20f) return null
    normal.normalize()
    // Keep a diagram-facing (+z) plane unmirrored, so an XY path's local x and y are the diagram's.
    if (normal.z < 0f || (normal.z == 0f && (normal.y < 0f || (normal.y == 0f && normal.x < 0f)))) normal.negate()
    centroid.div(count.toFloat())
    val reference = if (abs(normal.x) < .9f) Vector3f(1f, 0f, 0f) else Vector3f(0f, 1f, 0f)
    val u = Vector3f(reference).fma(-reference.dot(normal), normal).normalize()
    val v = Vector3f(normal).cross(u).normalize()
    val flat = contours.map { c ->
        c.map { p ->
            val d = Vector3f(p).sub(centroid)
            ReadingFramePoint(d.dot(u).toDouble(), d.dot(v).toDouble())
        }
    }
    return ReadingPlanarShape(centroid, u, v, flat)
}
