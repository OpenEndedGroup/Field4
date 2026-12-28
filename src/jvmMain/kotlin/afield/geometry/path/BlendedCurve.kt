package afield.geometry.path

import afield.math.linalg.Vec3
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** A single distance-addressable piece. Points are copied in and out since Field vectors are mutable. */
sealed class CurvePiece(start: Vec3, end: Vec3) {
    protected val a = Vec3(start)
    protected val b = Vec3(end)
    val start get() = Vec3(a)
    val end get() = Vec3(b)
    abstract val length: Double

    init { require(a.isFinite() && b.isFinite()) }

    /** Distance in drawing units, clamped to the piece. */
    fun at(distance: Double): Vec3 {
        require(distance.isFinite())
        return when {
            distance <= 0 -> start
            distance >= length -> end
            else -> interior(distance)
        }
    }

    protected abstract fun interior(distance: Double): Vec3
    internal abstract fun direction(atEnd: Boolean): Vec3

    class Line(start: Vec3, end: Vec3) : CurvePiece(start, end) {
        override val length = a.distance(b).toDouble()
        override fun interior(distance: Double) = Vec3(a).lerp(b, (distance / length).toFloat())
        override fun direction(atEnd: Boolean) = Vec3(b).sub(a).normalize()
    }

    /**
     * [middle] specifies the halfway point on the arc. Its component along the chord
     * is discarded. A bow taller than half the chord gives the long way round.
     */
    class Arc(start: Vec3, middle: Vec3, end: Vec3) : CurvePiece(start, end) {
        private val half = a.distance(b) * 0.5
        private val axis = Vec3(b).sub(a).normalize()
        private val mid = Vec3(a).lerp(b, 0.5f)
        private val y = Vec3(middle).sub(mid).apply { fma(-dot(axis), axis) }
        private val height = y.length().toDouble()
        init {
            require(half > 0 && height.isFinite() && height > half * 1e-6) { "Arc needs a chord and a bow" }
            y.normalize()
        }
        val radius = (half * half + height * height) / (2 * height)
        val sweep = 4 * atan(height / half)
        val middle get() = Vec3(mid).fma(height.toFloat(), y)
        val center get() = Vec3(mid).fma((height - radius).toFloat(), y)
        override val length = radius * sweep

        override fun interior(distance: Double): Vec3 {
            val t = distance / radius - sweep / 2
            return Vec3(mid).fma((radius * sin(t)).toFloat(), axis)
                .fma((height - 2 * radius * sin(t / 2) * sin(t / 2)).toFloat(), y)
        }

        override fun direction(atEnd: Boolean): Vec3 {
            val t = if (atEnd) sweep / 2 else -sweep / 2
            return Vec3(axis).mul(cos(t).toFloat()).fma(-sin(t).toFloat(), y)
        }
    }

    /** Quadratic Bézier with an inverse chord-length table, including both endpoints. */
    class Quadratic(start: Vec3, control: Vec3, end: Vec3) : CurvePiece(start, end) {
        private val c = Vec3(control)
        init { require(c.isFinite()) }
        val control get() = Vec3(c)
        private fun point(t: Float) = Vec3(a).lerp(c, t).lerp(Vec3(c).lerp(b, t), t)
        private val distances = DoubleArray(129).also { table ->
            var previous = Vec3(a)
            for (i in 1..table.lastIndex) {
                val next = point(i.toFloat() / table.lastIndex)
                table[i] = table[i - 1] + previous.distance(next)
                previous = next
            }
        }
        override val length = distances.last()
        override fun interior(distance: Double): Vec3 {
            val hit = distances.binarySearch(distance)
            if (hit >= 0) return point(hit.toFloat() / distances.lastIndex)
            val i = -hit - 2
            val f = (distance - distances[i]) / (distances[i + 1] - distances[i])
            return point(((i + f) / distances.lastIndex).toFloat())
        }

        override fun direction(atEnd: Boolean): Vec3 {
            val d = if (atEnd) Vec3(b).sub(c) else Vec3(c).sub(a)
            return (if (d.lengthSquared() == 0f) Vec3(b).sub(a) else d).normalize()
        }
    }
}

/** Compact radial kernels, normalized in pairs across each join. */
fun interface CurveBasis {
    /** Radius is in [0,1]. Use a nonnegative weight that falls to zero at one. */
    fun weight(r: Double): Double
}

enum class CurveKernel : CurveBasis {
    WENDLAND, CUBIC;

    override fun weight(r: Double): Double {
        val u = 1 - r
        return when (this) {
            WENDLAND -> u * u * u * u * (1 + 4 * r)
            CUBIC -> u * u * (1 + 2 * r)
        }
    }
}

/**
 * A connected chain. Each width is a half-width in drawing units, at most half
 * the shorter adjoining piece. Zero preserves a hard corner. The coordinate
 * remains the sum of piece lengths even when the blend changes actual speed.
 */
class BlendedCurve(
    pieces: List<CurvePiece>,
    widths: List<Double> = pieces.zipWithNext { l, r -> min(l.length, r.length) * 0.2 },
    val kernel: CurveKernel = CurveKernel.WENDLAND,
    bases: List<CurveBasis> = List(widths.size) { kernel }
) {
    val pieces = pieces.toList()
    val widths = widths.toList()
    val bases = bases.toList()
    val knots = pieces.runningFold(0.0) { s, p -> s + p.length }
    val length = knots.last()

    init {
        require(bases.size == widths.size)
        require(pieces.isNotEmpty() && widths.size == pieces.size - 1)
        require(pieces.all { it.length.isFinite() && it.length > 0 })
        for (i in widths.indices) {
            val l = pieces[i]
            val r = pieces[i + 1]
            require(l.end.distance(r.start) == 0f) { "Disconnected join $i" }
            require(widths[i] in 0.0..min(l.length, r.length) * 0.5)
        }
    }

    fun withWidth(join: Int, width: Double) = withBlend(join, width)

    /** Set either half-width or basis at a single join without disturbing its neighbours. */
    fun withBlend(join: Int, width: Double = widths[join], basis: CurveBasis = bases[join]) =
        BlendedCurve(pieces, widths.toMutableList().apply { this[join] = width }, kernel,
            bases.toMutableList().apply { this[join] = basis })

    /** Substitute a piece and shorten adjacent blend windows if necessary. */
    fun replace(index: Int, piece: CurvePiece): BlendedCurve {
        val edited = pieces.toMutableList().apply { this[index] = piece }
        return BlendedCurve(edited, widths.mapIndexed { i, w ->
            min(w, min(edited[i].length, edited[i + 1].length) / 2)
        }, kernel, bases)
    }

    fun at(distance: Double): Vec3 {
        require(distance.isFinite())
        val s = distance.coerceIn(0.0, length)
        val hit = knots.binarySearch(s)
        if (hit >= 0) return if (hit == pieces.size) pieces.last().end else pieces[hit].start
        val i = -hit - 2
        val local = s - knots[i]
        val p = pieces[i].at(local)
        for (j in i - 1..i) {
            if (j !in widths.indices) continue
            val d = s - knots[j + 1]
            val w = widths[j]
            if (kotlin.math.abs(d) >= w) continue
            // Extend the other piece on its tangent to avoid folding short arcs back on themselves.
            val tangent = if (j == i) pieces[j + 1].direction(false) else pieces[j].direction(true)
            val extension = pieces[j].end.fma(d.toFloat(), tangent)
            val t = (1 + kotlin.math.abs(d) / w) / 2
            val other = bases[j].weight(t)
            val own = bases[j].weight(1 - t)
            require(other >= 0 && own >= 0 && (other + own).isFinite() && other + own > 0) {
                "Invalid pair of radial weights at join $j"
            }
            return p.lerp(extension, (other / (other + own)).toFloat())
        }
        return p
    }

    /** Keep joins and sample each half-window separately, even on very unequal spans. */
    fun sample(perSpan: Int = 16): List<Vec3> = buildList {
        require(perSpan > 0)
        add(pieces.first().start)
        for (i in pieces.indices) {
            val a = knots[i]
            val b = knots[i + 1]
            val cuts = listOf(a, a + widths.getOrElse(i - 1) { 0.0 }, b - widths.getOrElse(i) { 0.0 }, b)
            for ((lo, hi) in cuts.zipWithNext()) if (hi > lo) {
                for (k in 1..perSpan) add(at(if (k == perSpan) hi else lo + (hi - lo) * k / perSpan))
            }
        }
    }

    fun toFLine(perSpan: Int = 16) = FLine().apply {
        sample(perSpan).forEachIndexed { i, p -> if (i == 0) moveTo(p) else lineTo(p) }
    }
}
