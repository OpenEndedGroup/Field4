/**
 * String art: one thread wound around a ring of pins until its straight chords trace a shape.
 *
 * [stringArt] takes any [FLine] as the target, its outline (or, with `filled = true`, its inside),
 * and greedily picks the next pin from the current one, choosing the chord that covers the most
 * target not yet covered. Each chord drawn is subtracted from the target, so later chords go where
 * earlier ones have not. This is Petros Vrellis's "A new way to knit" algorithm, which Erik and
 * Martin Demaine used for their 1,500-string font: 200 pins on a circle, 1,500 wraps of a single
 * string, an outlined letter as the target. The pins sit on a circle around the shape by default,
 * or along any other line you pass as `frame`, such as a square, a blob, or the shape itself.
 *
 * ```kotlin
 * val m = layoutText("m", typeface("Helvetica", 400.0)).toFLine()
 * val art = m.stringArt(strings = 1500, pins = 200)
 * lines(art.chordLines() + art.pinDots(), w = 500.0, h = 500.0, fitToSize = true)
 * ```
 *
 * Every chord is an unordered pair of pins, and those pairs form a Möbius strip ([pinPairToStrip]).
 * [stringArtGeneratrix] fits whole families of strings given by curves on that strip ([Generatrix])
 * instead of one chord at a time, after *Möbius string art* (arXiv:2611.33918).
 *
 * Tests: `StringArtTest`.
 */

package afield.geometry.path

import afield.graphics.render.color
import afield.graphics.render.pointSize
import afield.graphics.render.pointed
import afield.graphics.render.stroked
import afield.graphics.render.thickness
import afield.math.linalg.Vec3
import afield.math.linalg.Vec4
import afield.math.linalg.vec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The result of [stringArt]: where the pins are and the order the string visits them.
 *
 * @property pins the pin positions, in the target's coordinates.
 * @property path pin indices in the order the string visits them; chord `i` runs from
 *   `pins[path[i]]` to `pins[path[i + 1]]`.
 * @property target the line the string was fitted to.
 * @property remaining how much of the target the string left uncovered, from 0 (all of it covered)
 *   to 1 (none of it). It is measured on the raster the solver worked on.
 */
class StringArt internal constructor(
    val pins: List<Vec3>,
    val path: IntArray,
    val target: FLine,
    val remaining: Double,
) {
    /** How many chords the string has: one fewer than the pins it visits. */
    val strings: Int get() = max(0, path.size - 1)

    /**
     * The string as one [FLine], a single unbroken path from pin to pin.
     *
     * @param upTo draw only the first `upTo` chords, for watching it being wound.
     * @param color the string's colour; the default is translucent so crossings build up tone.
     * @param thickness the string's stroke width.
     */
    fun string(
        upTo: Int = strings,
        color: Vec4 = vec(1.0, 1.0, 1.0, 0.35),
        thickness: Double = 0.6,
    ): FLine {
        val f = FLine()
        val n = upTo.coerceIn(0, strings)
        if (path.isNotEmpty()) {
            f.moveTo(pins[path[0]])
            for (i in 1..n) f.lineTo(pins[path[i]])
        }
        f.color = Vec4(color)
        f.thickness = thickness
        return f
    }

    /**
     * The string as one [FLine] per chord, so that where chords cross they build up brightness.
     *
     * Draw this rather than [string] to see the picture. A single line is painted as one stroke with
     * one opacity, so its self-crossings never add up; separate lines composite over each other,
     * and `n` chords through a point give `1 - (1 - alpha)^n` of [color], nearly additive while
     * alpha is small.
     *
     * @param upTo draw only the first `upTo` chords.
     * @param color each chord's colour; keep alpha low, since density is the picture.
     * @param thickness each chord's stroke width.
     */
    fun chordLines(
        upTo: Int = strings,
        color: Vec4 = vec(1.0, 1.0, 1.0, 0.12),
        thickness: Double = 0.6,
    ): List<FLine> = (0 until upTo.coerceIn(0, strings)).map { i ->
        FLine().moveTo(pins[path[i]]).lineTo(pins[path[i + 1]]).also {
            it.color = Vec4(color)
            it.thickness = thickness
        }
    }

    /**
     * The pins as dots.
     *
     * @param size the dot size.
     * @param color the dot colour.
     */
    fun pinDots(size: Double = 0.6, color: Vec4 = vec(1.0, 0.55, 0.25, 0.9)): FLine {
        val f = FLine()
        pins.forEach { f.moveTo(it) }
        f.stroked = false
        f.pointed = true
        f.pointSize = size
        f.color = Vec4(color)
        return f
    }

    /** The chords as pairs of pin indices, in winding order. */
    fun chords(): List<Pair<Int, Int>> = (0 until strings).map { path[it] to path[it + 1] }

    override fun toString(): String =
        "StringArt(${pins.size} pins, $strings strings, ${"%.1f".format(remaining * 100)}% uncovered)"
}

/**
 * Wind one string around a ring of pins so that its chords trace this line.
 *
 * Each step looks at every chord from the current pin and takes the one that runs over the most
 * target the string has not yet covered (the Vrellis greedy step). It never takes the same chord
 * twice, and it skips pins closer than [minSkip] along the frame, whose chords would be too short
 * to show. When every chord from the current pin would only cross covered target or empty space it
 * still takes the least bad one, because a wound string has to go somewhere; the over-covered pixels
 * it leaves push later chords elsewhere. [stopWhenNoGain] stops there instead.
 *
 * The target is drawn into a [resolution]-pixel raster: this line's outline at [lineWidth], or,
 * with [filled], the area inside it (non-zero winding, so a glyph's counters stay empty). Each chord
 * then darkens the pixels it crosses by [stringWeight]; where the target is 1, about
 * `1 / stringWeight` chords are wanted.
 *
 * @param strings how many chords to wind.
 * @param pins how many pins.
 * @param frame where the pins go: they are spaced evenly by arc length along it. `null` puts them on
 *   a circle around this line's bounds, starting at the top.
 * @param resolution the raster's longer side, in pixels.
 * @param lineWidth the outline's width in this line's units; `null` is 1.2% of the pin ring's size.
 * @param filled fit the inside of this line rather than its outline.
 * @param stringWeight how much one chord covers, from 0 to 1, of a target pixel it passes.
 * @param background how much a chord is penalised for crossing empty space, per pixel, relative to
 *   the reward for crossing target. 0 lets chords cross empty space freely until covered target
 *   pushes them elsewhere.
 * @param lengthBias how a chord's score is divided by its length in pixels, as `sum / length^lengthBias`.
 *   1 (the default) scores the mean coverage along the chord, so a long chord tangent to an edge and
 *   a short one that crosses it compete fairly, and once the target is covered the string does not
 *   retreat into short chords along the rim. 0 scores the plain sum, which favours long chords.
 * @param stopWhenNoGain stop before [strings] once no chord from the current pin would add coverage.
 * @param minSkip the closest two pins can be, counted along the frame, and still be joined; `null`
 *   is a twentieth of [pins].
 */
fun FLine.stringArt(
    strings: Int = 1500,
    pins: Int = 200,
    frame: FLine? = null,
    resolution: Int = 400,
    lineWidth: Double? = null,
    filled: Boolean = false,
    stringWeight: Double = 0.2,
    background: Double = 0.5,
    minSkip: Int? = null,
    stopWhenNoGain: Boolean = false,
    lengthBias: Double = 1.0,
): StringArt {
    require(pins >= 3) { "stringArt needs at least 3 pins, got $pins" }
    require(strings >= 0) { "stringArt needs strings >= 0, got $strings" }
    require(resolution >= 16) { "stringArt needs resolution >= 16, got $resolution" }
    require(stringWeight > 0.0) { "stringArt needs stringWeight > 0, got $stringWeight" }

    val r = StringArtRaster(this, pins, frame, resolution, lineWidth, filled, stringWeight, background, minSkip, lengthBias)
    val score = r::score
    val draw = r::draw
    val apart = r::apart

    val used = HashSet<Long>()
    fun key(a: Int, b: Int): Long = min(a, b).toLong() * pins + max(a, b)

    val path = ArrayList<Int>(strings + 1)
    if (strings > 0) {
        // Start on the best chord anywhere.
        var bestA = 0; var bestB = -1; var best = Float.NEGATIVE_INFINITY
        for (a in 0 until pins) for (b in a + 1 until pins) {
            if (!apart(a, b)) continue
            val s = score(a, b)
            if (s > best) { best = s; bestA = a; bestB = b }
        }
        if (bestB >= 0 && (best > 0f || !stopWhenNoGain)) {
            path.add(bestA); path.add(bestB)
            used.add(key(bestA, bestB)); draw(bestA, bestB)
            var cur = bestB
            while (path.size <= strings) {
                var next = -1; var nb = Float.NEGATIVE_INFINITY
                for (b in 0 until pins) {
                    if (b == cur || !apart(cur, b) || key(cur, b) in used) continue
                    val s = score(cur, b)
                    if (s > nb) { nb = s; next = b }
                }
                if (next < 0 || (stopWhenNoGain && nb <= 0f)) break
                path.add(next); used.add(key(cur, next)); draw(cur, next)
                cur = next
            }
        }
    }

    return StringArt(r.pinList(), path.toIntArray(), this, r.remaining())
}

/** Each subpath of [line] as interleaved x,y doubles, curves cut into [segmentsPerCubic] pieces. */
internal fun flattenForStringArt(line: FLine, segmentsPerCubic: Int): List<DoubleArray> {
    val out = ArrayList<DoubleArray>()
    var cur = ArrayList<Double>()
    var startX = 0.0; var startY = 0.0
    var lastX = 0.0; var lastY = 0.0
    fun flush() {
        if (cur.size >= 4) out.add(cur.toDoubleArray())
        cur = ArrayList()
    }
    fun add(x: Double, y: Double) { cur.add(x); cur.add(y); lastX = x; lastY = y }
    for (node in line.nodes) {
        when (node) {
            is FLine.MoveTo -> {
                flush()
                startX = node.storage[0].x.toDouble(); startY = node.storage[0].y.toDouble()
                add(startX, startY)
            }
            is FLine.CubicTo -> {
                if (cur.isEmpty()) add(lastX, lastY)
                val x0 = lastX; val y0 = lastY
                val e = node.storage[0]; val c1 = node.storage[1]; val c2 = node.storage[2]
                for (i in 1..segmentsPerCubic) {
                    val t = i.toDouble() / segmentsPerCubic
                    val u = 1 - t
                    val b0 = u * u * u; val b1 = 3 * u * u * t; val b2 = 3 * u * t * t; val b3 = t * t * t
                    add(
                        b0 * x0 + b1 * c1.x + b2 * c2.x + b3 * e.x,
                        b0 * y0 + b1 * c1.y + b2 * c2.y + b3 * e.y,
                    )
                }
            }
            is FLine.Close -> if (cur.size >= 2) add(startX, startY)
            else -> if (node.storage.isNotEmpty()) {
                if (cur.isEmpty()) { startX = node.storage[0].x.toDouble(); startY = node.storage[0].y.toDouble() }
                add(node.storage[0].x.toDouble(), node.storage[0].y.toDouble())
            }
        }
    }
    flush()
    return out
}

private fun boundsOf(polys: List<DoubleArray>): DoubleArray {
    val b = doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE)
    for (p in polys) for (i in p.indices step 2) {
        b[0] = min(b[0], p[i]); b[1] = min(b[1], p[i + 1])
        b[2] = max(b[2], p[i]); b[3] = max(b[3], p[i + 1])
    }
    return b
}

/** [count] points evenly spaced by arc length along the polyline [xy]; a closed one wraps around. */
private fun spacedAlong(xy: DoubleArray, count: Int, closed: Boolean): DoubleArray {
    val n = xy.size / 2
    val cum = DoubleArray(n)
    for (i in 1 until n) cum[i] = cum[i - 1] + hypot(xy[2 * i] - xy[2 * i - 2], xy[2 * i + 1] - xy[2 * i - 1])
    val total = cum[n - 1]
    val out = DoubleArray(count * 2)
    var seg = 1
    for (k in 0 until count) {
        val s = if (closed) total * k / count else total * k / max(1, count - 1)
        while (seg < n - 1 && cum[seg] < s) seg++
        val l = cum[seg] - cum[seg - 1]
        val t = if (l > 0) ((s - cum[seg - 1]) / l).coerceIn(0.0, 1.0) else 0.0
        out[2 * k] = xy[2 * seg - 2] + t * (xy[2 * seg] - xy[2 * seg - 2])
        out[2 * k + 1] = xy[2 * seg - 1] + t * (xy[2 * seg + 1] - xy[2 * seg - 1])
    }
    return out
}

/** Max-composite an antialiased stroke of every segment, [halfWidth] pixels either side, into [img]. */
private fun strokeInto(polys: List<DoubleArray>, img: FloatArray, w: Int, h: Int, halfWidth: Double) {
    val reach = halfWidth + 1.0
    for (p in polys) for (i in 0 until p.size / 2 - 1) {
        val ax = p[2 * i]; val ay = p[2 * i + 1]; val bx = p[2 * i + 2]; val by = p[2 * i + 3]
        val x0 = max(0, (min(ax, bx) - reach).toInt()); val x1 = min(w - 1, ceil(max(ax, bx) + reach).toInt())
        val y0 = max(0, (min(ay, by) - reach).toInt()); val y1 = min(h - 1, ceil(max(ay, by) + reach).toInt())
        val dx = bx - ax; val dy = by - ay
        val ll = dx * dx + dy * dy
        for (y in y0..y1) for (x in x0..x1) {
            val t = if (ll > 0) (((x - ax) * dx + (y - ay) * dy) / ll).coerceIn(0.0, 1.0) else 0.0
            val d = hypot(x - (ax + t * dx), y - (ay + t * dy))
            val v = (halfWidth + 0.5 - d).coerceIn(0.0, 1.0).toFloat()
            val idx = y * w + x
            if (v > img[idx]) img[idx] = v
        }
    }
}

/** Fill the inside of [polys] (each treated as closed, non-zero winding) into [img] with 1. */
private fun fillNonZero(polys: List<DoubleArray>, img: FloatArray, w: Int, h: Int) {
    val xs = ArrayList<Pair<Double, Int>>()
    for (y in 0 until h) {
        xs.clear()
        val sy = y.toDouble()
        for (p in polys) {
            val n = p.size / 2
            for (i in 0 until n) {
                val j = (i + 1) % n
                val ay = p[2 * i + 1]; val by = p[2 * j + 1]
                if (ay == by) continue
                val up = ay < by
                if ((up && sy >= ay && sy < by) || (!up && sy >= by && sy < ay)) {
                    val ax = p[2 * i]; val bx = p[2 * j]
                    xs.add((ax + (sy - ay) / (by - ay) * (bx - ax)) to (if (up) 1 else -1))
                }
            }
        }
        if (xs.isEmpty()) continue
        xs.sortBy { it.first }
        var wind = 0
        for (k in 0 until xs.size - 1) {
            wind += xs[k].second
            if (wind == 0) continue
            val from = max(0, ceil(xs[k].first).toInt())
            val to = min(w - 1, xs[k + 1].first.toInt())
            for (x in from..to) img[y * w + x] = 1f
        }
    }
}

/**
 * The pins and the target as a raster, shared by [stringArt] and [stringArtGeneratrix].
 *
 * `residual` starts as the target minus the [background] penalty on empty pixels; [draw] lowers it
 * by `stringWeight` along a chord and [score] reads it back, so both solvers ask the same question
 * of a chord: how much uncovered target does it run over.
 */
internal class StringArtRaster(
    shape: FLine,
    val pins: Int,
    frame: FLine?,
    resolution: Int,
    lineWidth: Double?,
    filled: Boolean,
    val stringWeight: Double,
    val background: Double,
    minSkip: Int?,
    val lengthBias: Double,
) {
    val z: Float = shape.nodes.firstOrNull()?.storage?.firstOrNull()?.z ?: 0f
    val pinXY: DoubleArray
    val closedFrame: Boolean
    val skip: Int
    val w: Int
    val h: Int
    val target: FloatArray
    val residual: FloatArray
    val ppx: DoubleArray
    val ppy: DoubleArray
    private val bg = background.toFloat()
    private val targetTotal: Double

    init {
        val targetPolys = flattenForStringArt(shape, segmentsPerCubic = 48)
        require(targetPolys.any { it.size >= 4 }) { "stringArt needs a target line with at least one segment" }
        val tb = boundsOf(targetPolys)
        if (frame == null) {
            val cx = (tb[0] + tb[2]) / 2
            val cy = (tb[1] + tb[3]) / 2
            val r = 0.5 * hypot(tb[2] - tb[0], tb[3] - tb[1]) * 1.06
            pinXY = DoubleArray(pins * 2) { k ->
                val a = -PI / 2 + 2 * PI * (k / 2) / pins
                if (k % 2 == 0) cx + r * cos(a) else cy + r * sin(a)
            }
            closedFrame = true
        } else {
            val framePolys = flattenForStringArt(frame, segmentsPerCubic = 64)
            val chain = framePolys.filter { it.size >= 4 }.flatMap { it.asIterable() }.toDoubleArray()
            require(chain.size >= 4) { "stringArt needs a frame with at least one segment" }
            closedFrame = hypot(chain[0] - chain[chain.size - 2], chain[1] - chain[chain.size - 1]) <
                1e-6 * max(1.0, hypot(tb[2] - tb[0], tb[3] - tb[1])) || frame.nodes.any { it is FLine.Close }
            pinXY = spacedAlong(chain, pins, closedFrame)
        }
        skip = (minSkip ?: max(1, pins / 20)).coerceIn(1, pins / 2)

        var minX = tb[0]; var minY = tb[1]; var maxX = tb[2]; var maxY = tb[3]
        for (i in 0 until pins) {
            minX = min(minX, pinXY[2 * i]); maxX = max(maxX, pinXY[2 * i])
            minY = min(minY, pinXY[2 * i + 1]); maxY = max(maxY, pinXY[2 * i + 1])
        }
        val span = max(maxX - minX, maxY - minY).coerceAtLeast(1e-9)
        val scale = (resolution - 1) / span
        w = ((maxX - minX) * scale).toInt() + 1
        h = ((maxY - minY) * scale).toInt() + 1
        val x0 = minX; val y0 = minY
        val pxPolys = targetPolys.map { p ->
            DoubleArray(p.size) { i -> if (i % 2 == 0) (p[i] - x0) * scale else (p[i] - y0) * scale }
        }
        target = FloatArray(w * h)
        if (filled) fillNonZero(pxPolys, target, w, h)
        else strokeInto(pxPolys, target, w, h, halfWidth = 0.5 * (lineWidth ?: (0.012 * span)) * scale)
        residual = FloatArray(w * h) { target[it] - bg * (1f - target[it]) }
        targetTotal = target.sum().toDouble().coerceAtLeast(1e-9)
        ppx = DoubleArray(pins) { (pinXY[2 * it] - x0) * scale }
        ppy = DoubleArray(pins) { (pinXY[2 * it + 1] - y0) * scale }
    }

    /** Calls [visit] with the raster index of every pixel the chord from pin [a] to pin [b] crosses. */
    inline fun walk(a: Int, b: Int, visit: (Int) -> Unit): Int {
        val dx = ppx[b] - ppx[a]
        val dy = ppy[b] - ppy[a]
        val n = max(1, ceil(max(abs(dx), abs(dy))).toInt())
        for (k in 0..n) {
            val x = (ppx[a] + dx * k / n).roundToInt().coerceIn(0, w - 1)
            val y = (ppy[a] + dy * k / n).roundToInt().coerceIn(0, h - 1)
            visit(y * w + x)
        }
        return n + 1
    }

    fun score(a: Int, b: Int): Float {
        var s = 0f
        val n = walk(a, b) { s += residual[it] }
        val bias = lengthBias.toFloat()
        return if (bias == 0f) s else s / Math.pow(n.toDouble(), bias.toDouble()).toFloat()
    }

    fun draw(a: Int, b: Int) {
        val wt = stringWeight.toFloat()
        walk(a, b) { residual[it] -= wt }
    }

    fun apart(a: Int, b: Int): Boolean {
        val d = abs(a - b)
        return (if (closedFrame) min(d, pins - d) else d) >= skip
    }

    /** The fraction of the target left uncovered, measured on [residual]. */
    fun remaining(): Double {
        var left = 0.0
        for (i in target.indices) {
            if (target[i] <= 0f) continue
            val covered = (target[i] - bg * (1f - target[i]) - residual[i]).coerceIn(0f, target[i])
            left += target[i] - covered
        }
        return left / targetTotal
    }

    fun pinList(): List<Vec3> = (0 until pins).map { Vec3(pinXY[2 * it].toFloat(), pinXY[2 * it + 1].toFloat(), z) }
}

// ---------------------------------------------------------------------------------------------
// The pin-pair Möbius strip and generatrix string families
// ---------------------------------------------------------------------------------------------

/**
 * Where the unordered pin pair `{a, b}` sits on the pin-pair Möbius strip, for [pins] pins.
 *
 * Every chord of a ring of `N` pins is an unordered pair of pin indices. Ordered pairs `(a, b)` fill
 * a torus, both indices running round the ring; forgetting the order folds the torus in half, and
 * what is left is a Möbius strip. This function gives that strip the coordinates of its fundamental
 * domain, a rectangle `0 <= m < N/2`, `0 <= k <= N`:
 *
 * - `k`, the gap, is how many pins the chord spans going forward from one end to the other. `k`
 *   near 0 or `N` is a short chord near the rim; `k = N/2` is a diameter.
 * - `m`, the middle, is the pin index halfway along that span: the direction the chord faces.
 *
 * Going once along the strip turns a chord half a turn and lands it on itself with its ends swapped,
 * so the left and right edges of the rectangle are glued with a flip: `(N/2, k)` is the same chord
 * as `(0, N - k)`. That is the twist. Indices may be fractional, for points between pins.
 *
 * Following *Möbius string art* (arXiv:2611.33918), which reads string-art designs as curves on
 * this strip.
 *
 * @return `m` and `k`, in that order.
 */
fun pinPairToStrip(a: Double, b: Double, pins: Int): Pair<Double, Double> {
    require(pins >= 2) { "pinPairToStrip needs at least 2 pins, got $pins" }
    val n = pins.toDouble()
    var k = floorMod(b - a, n)
    var m = floorMod(a + k / 2, n)
    if (m >= n / 2) {
        m -= n / 2
        k = n - k
    }
    return m to k
}

/** [pinPairToStrip] for whole pin indices. */
fun pinPairToStrip(a: Int, b: Int, pins: Int): Pair<Double, Double> = pinPairToStrip(a.toDouble(), b.toDouble(), pins)

/**
 * The chord at point `(m, k)` of the pin-pair Möbius strip, as fractional pin indices in `[0, pins)`:
 * the inverse of [pinPairToStrip]. Any `m` is accepted; it wraps with the strip's flip.
 */
fun stripToPinPair(m: Double, k: Double, pins: Int): Pair<Double, Double> {
    val n = pins.toDouble()
    return floorMod(m - k / 2, n) to floorMod(m + k / 2, n)
}

private fun floorMod(x: Double, n: Double): Double {
    val r = x - n * kotlin.math.floor(x / n)
    return if (r >= n) r - n else r
}

/**
 * A family of strings given by one curve on the pin-pair torus. As `u` runs from 0 to 1, chord `u`
 * joins pin `t = start + span * N * u` to pin
 * `offset + multiplier * t + amplitude * sin(2π * frequency * t / N + phase) + Σ wave`, where the
 * waves are [harmonics] laid along the family itself.
 *
 * Classic string-art figures are such curves. `multiplier = 2` joins pin `t` to pin `2t`, whose
 * chords envelope a cardioid; `3` a nephroid; `1` keeps every chord the same length, enveloping a
 * circle; `-1` makes them all parallel. On the [pinPairToStrip] Möbius strip each is a line.
 * [amplitude] and [harmonics] bend it, so the envelope bends too, and a [span] less than 1 keeps
 * only part of it, an arc of the envelope. Fit some to a picture with [stringArtGeneratrix], or lay
 * one out by hand.
 *
 * @property offset where the chord from pin 0 lands, in pins.
 * @property multiplier how fast the far end runs round the ring as the near end goes once round.
 * @property amplitude how far a sine wave over the whole ring pushes the far end, in pins.
 * @property frequency how many of those waves fit once round the ring.
 * @property phase where that wave starts, in radians.
 * @property start the pin the family starts from.
 * @property span how much of the ring the near end covers, from 0 to 1.
 * @property harmonics extra bends along the family, in pins: cosine and sine weights of one wave,
 *   then of two waves, and so on, over the family's own length.
 */
data class Generatrix(
    val offset: Double,
    val multiplier: Double = 2.0,
    val amplitude: Double = 0.0,
    val frequency: Double = 1.0,
    val phase: Double = 0.0,
    val start: Double = 0.0,
    val span: Double = 1.0,
    val harmonics: List<Double> = emptyList(),
) {
    /** The chord at [u] from 0 to 1 along the family, as fractional pin indices, not yet wrapped. */
    fun chordAt(u: Double, pins: Int): Pair<Double, Double> {
        val t = start + span * pins * u
        var b = offset + multiplier * t + amplitude * sin(2 * PI * frequency * t / pins + phase)
        for (j in harmonics.indices) {
            val w = 2 * PI * (j / 2 + 1) * u
            b += harmonics[j] * if (j % 2 == 0) cos(w) else sin(w)
        }
        return t to b
    }

    /**
     * [count] chords spaced evenly along the family, each rounded to its nearest pins and wrapped
     * into `[0, pins)`. Chords that round to a single pin are dropped, so there may be fewer than
     * [count]; repeats are kept, since a real string can wrap the same pair twice.
     */
    fun chords(count: Int, pins: Int): List<Pair<Int, Int>> = (0 until count).mapNotNull { i ->
        val (a, b) = chordAt(if (span >= 1.0) i.toDouble() / count else i / max(1.0, count - 1.0), pins)
        val ia = Math.floorMod(a.roundToInt(), pins)
        val ib = Math.floorMod(b.roundToInt(), pins)
        if (ia == ib) null else ia to ib
    }

    /**
     * This family's curve on the pin-pair Möbius strip, drawn in a [width] by [height] rectangle
     * laid out as [pinPairStrip] lays it out. Where the curve crosses the glued edge it is broken
     * and continues from the other side, flipped.
     *
     * @param samples how many points to sample along the family.
     */
    fun stripCurve(
        pins: Int,
        width: Double = 400.0,
        height: Double = 400.0,
        samples: Int = 800,
        color: Vec4 = vec(0.35, 0.8, 1.0, 0.9),
        thickness: Double = 1.5,
    ): FLine {
        val f = FLine()
        var last: Pair<Double, Double>? = null
        for (i in 0..samples) {
            val (a, b) = chordAt(i.toDouble() / samples, pins)
            val (m, k) = pinPairToStrip(a, b, pins)
            val x = m / (pins / 2.0) * width
            val y = k / pins * height
            val p = last
            if (p == null || abs(x - p.first) > width / 2 || abs(y - p.second) > height / 2) f.moveTo(x, y)
            else f.lineTo(x, y)
            last = x to y
        }
        f.color = Vec4(color)
        f.thickness = thickness
        return f
    }
}

/**
 * The fundamental domain of the pin-pair Möbius strip as a drawing: a [width] by [height]
 * rectangle with the middle `m` across and the gap `k` up, the line of diameters dashed across
 * its middle, and arrows on the left and right edges pointing opposite ways to show that those
 * edges are glued with a flip. Plot chords on it with [StringArt.stripDots].
 */
fun pinPairStrip(
    width: Double = 400.0,
    height: Double = 400.0,
    color: Vec4 = vec(1.0, 1.0, 1.0, 0.5),
): List<FLine> {
    fun styled(f: FLine, alpha: Double = 1.0) = f.also {
        it.color = vec(color.x, color.y, color.z, color.w * alpha)
        it.thickness = 1.0
    }
    val box = FLine().moveTo(0, 0).lineTo(width, 0).moveTo(0, height).lineTo(width, height)
    val diameters = FLine()
    val dash = width / 40
    var x = 0.0
    while (x < width) { diameters.moveTo(x, height / 2).lineTo(min(width, x + dash / 2), height / 2); x += dash }
    val a = height * 0.06
    // left edge points up, right edge points down: (N/2, k) is glued to (0, N - k)
    val left = FLine().moveTo(0, 0).lineTo(0, height)
        .moveTo(-a / 2, height / 2 - a / 2).lineTo(0, height / 2 + a / 2).lineTo(a / 2, height / 2 - a / 2)
    val right = FLine().moveTo(width, 0).lineTo(width, height)
        .moveTo(width - a / 2, height / 2 + a / 2).lineTo(width, height / 2 - a / 2).lineTo(width + a / 2, height / 2 + a / 2)
    return listOf(styled(box), styled(diameters, 0.5), styled(left), styled(right))
}

/**
 * Each chord as a dot on the pin-pair Möbius strip (see [pinPairToStrip]), laid out in a [width] by
 * [height] rectangle the way [pinPairStrip] draws it.
 *
 * @param upTo plot only the first `upTo` chords.
 */
fun StringArt.stripDots(
    width: Double = 400.0,
    height: Double = 400.0,
    upTo: Int = strings,
    size: Double = 2.0,
    color: Vec4 = vec(1.0, 1.0, 1.0, 0.6),
): FLine = stripDotsOf(chords().take(upTo.coerceIn(0, strings)), pins.size, width, height, size, color)

/** [StringArt.stripDots] for a family fit. */
fun StringFamilies.stripDots(
    width: Double = 400.0,
    height: Double = 400.0,
    size: Double = 2.0,
    color: Vec4 = vec(1.0, 1.0, 1.0, 0.6),
): FLine = stripDotsOf(chords, pins.size, width, height, size, color)

private fun stripDotsOf(chords: List<Pair<Int, Int>>, pins: Int, width: Double, height: Double, size: Double, color: Vec4): FLine {
    val f = FLine()
    for ((a, b) in chords) {
        val (m, k) = pinPairToStrip(a, b, pins)
        f.moveTo(m / (pins / 2.0) * width, k / pins * height)
    }
    f.stroked = false
    f.pointed = true
    f.pointSize = size
    f.color = Vec4(color)
    return f
}

/**
 * The result of [stringArtGeneratrix]: the pins, the fitted [generatrices], and the chords they give.
 *
 * Unlike [StringArt] the chords are not one wound path; each family is a set of strings, as in
 * classic thread-on-nails pieces.
 *
 * @property pins the pin positions, in the target's coordinates.
 * @property generatrices the fitted families, in the order they were fitted.
 * @property families for each family, its chords as pin-index pairs.
 * @property target the line the families were fitted to.
 * @property remaining how much of the target is left uncovered, from 0 to 1, measured exactly as
 *   [StringArt.remaining] is, so the two can be compared at the same string budget.
 */
class StringFamilies internal constructor(
    val pins: List<Vec3>,
    val generatrices: List<Generatrix>,
    val families: List<List<Pair<Int, Int>>>,
    val target: FLine,
    val remaining: Double,
) {
    /** Every chord of every family. */
    val chords: List<Pair<Int, Int>> get() = families.flatten()

    /** How many strings all the families use together. */
    val strings: Int get() = families.sumOf { it.size }

    /**
     * One [FLine] per chord, so crossings build up brightness as in [StringArt.chordLines].
     *
     * @param colors a colour per family, cycled; one colour for all by default.
     */
    fun chordLines(
        colors: List<Vec4> = listOf(vec(1.0, 1.0, 1.0, 0.12)),
        thickness: Double = 0.6,
    ): List<FLine> = families.flatMapIndexed { fi, fam ->
        fam.map { (a, b) ->
            FLine().moveTo(pins[a]).lineTo(pins[b]).also {
                it.color = Vec4(colors[fi % colors.size])
                it.thickness = thickness
            }
        }
    }

    /** The pins as dots. */
    fun pinDots(size: Double = 0.6, color: Vec4 = vec(1.0, 0.55, 0.25, 0.9)): FLine {
        val f = FLine()
        pins.forEach { f.moveTo(it) }
        f.stroked = false
        f.pointed = true
        f.pointSize = size
        f.color = Vec4(color)
        return f
    }

    /**
     * Each family's curve on the pin-pair Möbius strip; see [Generatrix.stripCurve].
     *
     * @param colors a colour per family, cycled.
     */
    fun stripCurves(
        width: Double = 400.0,
        height: Double = 400.0,
        colors: List<Vec4> = listOf(vec(0.35, 0.8, 1.0, 0.9)),
    ): List<FLine> = generatrices.mapIndexed { i, g -> g.stripCurve(pins.size, width, height, color = colors[i % colors.size]) }

    override fun toString(): String =
        "StringFamilies(${pins.size} pins, ${generatrices.size} families, $strings strings, ${"%.1f".format(remaining * 100)}% uncovered)"
}

/**
 * Fit [families] generatrix string families to this line, [strings] strings in all.
 *
 * Where [stringArt] picks one chord at a time, this picks whole curves on the pin-pair Möbius strip
 * (see [pinPairToStrip] and [Generatrix]) and lets each lay down `strings / families` chords spaced
 * along it. The families are fitted one after another, each against what the earlier ones left
 * uncovered: a coarse search over [Generatrix.offset], [Generatrix.multiplier] (from [multipliers])
 * and arcs of the ring (from [spans]), then coordinate descent over every parameter, [harmonics]
 * included, with shrinking steps. A family is scored the way
 * [stringArt] scores a chord, target covered minus [background] times empty space crossed,
 * averaged along each chord and summed over the family's chords as they are drawn.
 *
 * The method follows *Möbius string art* (arXiv:2611.33918), which optimises such curves with a
 * differentiable renderer; this fit uses plain coordinate descent on the same raster [stringArt]
 * uses, so the two compare fairly at the same budget.
 *
 * @param strings the string budget across all families.
 * @param families how many families to fit.
 * @param multipliers the multipliers the coarse search starts from.
 * @param spans the arcs of the ring, as fractions, that the coarse search tries for a family.
 * @param harmonics how many [Generatrix.harmonics] weights each family may bend with.
 * @param iterations coordinate-descent passes per family.
 * @param pins how many pins.
 * @param frame where the pins go; see [stringArt].
 * @param resolution the raster's longer side, in pixels.
 * @param lineWidth the outline's width; see [stringArt].
 * @param filled fit the inside of this line rather than its outline.
 * @param stringWeight how much one chord covers of a target pixel it passes.
 * @param background the penalty, per pixel, for a chord crossing empty space.
 */
fun FLine.stringArtGeneratrix(
    strings: Int = 1500,
    families: Int = 3,
    pins: Int = 200,
    frame: FLine? = null,
    resolution: Int = 400,
    lineWidth: Double? = null,
    filled: Boolean = false,
    stringWeight: Double = 0.2,
    background: Double = 0.5,
    multipliers: List<Double> = listOf(-1.0, 1.0, 2.0, 3.0, 4.0, -2.0),
    spans: List<Double> = listOf(1.0, 0.5, 0.25),
    harmonics: Int = 4,
    iterations: Int = 12,
): StringFamilies {
    require(pins >= 3) { "stringArtGeneratrix needs at least 3 pins, got $pins" }
    require(families >= 1) { "stringArtGeneratrix needs at least 1 family, got $families" }
    require(strings >= families) { "stringArtGeneratrix needs at least one string per family" }
    val r = StringArtRaster(this, pins, frame, resolution, lineWidth, filled, stringWeight, background, null, 1.0)
    val wt = stringWeight.toFloat()
    val scratch = r.residual.copyOf()
    val touched = IntArray(r.w * r.h)
    var stamp = 0

    // What laying down these chords on top of the current residual would gain.
    fun gain(chords: List<Pair<Int, Int>>): Double {
        System.arraycopy(r.residual, 0, scratch, 0, scratch.size)
        stamp++
        var s = 0.0
        for ((a, b) in chords) {
            // a family must spend its strings: a chord too short to wind costs as much as one
            // that crosses only empty space
            if (!r.apart(a, b)) { s -= wt * background; continue }
            var cs = 0.0
            val n = r.walk(a, b) { i ->
                if (touched[i] == stamp) return@walk // a chord covers a pixel once
                touched[i] = stamp
                val v = scratch[i]
                cs += if (v > 0f) min(v, wt) else if (r.target[i] > 0f) 0.0f else -wt * background.toFloat()
                scratch[i] = v - wt
            }
            s += cs / n // mean over the chord, as stringArt's default lengthBias = 1 scores it
            stamp++
        }
        return s
    }

    val counts = List(families) { strings / families + if (it < strings % families) 1 else 0 }
    val fitted = ArrayList<Generatrix>()
    val chosen = ArrayList<List<Pair<Int, Int>>>()
    for (fam in 0 until families) {
        val count = counts[fam]
        fun eval(g: Generatrix): Double {
            val chords = g.chords(count, pins)
            return gain(chords) - (count - chords.size) * wt * background
        }

        var best = Generatrix(0.0, multipliers.first())
        var bestScore = Double.NEGATIVE_INFINITY
        fun consider(g: Generatrix) {
            val s = eval(g)
            if (s > bestScore) { bestScore = s; best = g }
        }
        for (q in multipliers) for (o in 0 until 24) for (span in spans) {
            val starts = if (span >= 1.0) 1 else 8
            for (st in 0 until starts) {
                consider(Generatrix(offset = o * pins / 24.0, multiplier = q, start = st * pins / 8.0, span = span))
            }
        }
        best = best.copy(harmonics = List(harmonics) { 0.0 })

        // coordinate descent: offset, multiplier, amplitude, frequency, phase, start, span, harmonics...
        var steps = doubleArrayOf(pins / 48.0, 0.25, pins / 24.0, 1.0, PI / 4, pins / 32.0, 0.1) +
            DoubleArray(harmonics) { pins / 24.0 }
        repeat(iterations) {
            for (p in steps.indices) for (dir in listOf(1.0, -1.0)) {
                val d = steps[p] * dir
                consider(
                    when (p) {
                        0 -> best.copy(offset = best.offset + d)
                        1 -> best.copy(multiplier = best.multiplier + d)
                        2 -> best.copy(amplitude = best.amplitude + d)
                        3 -> best.copy(frequency = (best.frequency + d).coerceAtLeast(0.0))
                        4 -> best.copy(phase = best.phase + d)
                        5 -> best.copy(start = best.start + d)
                        6 -> best.copy(span = (best.span + d).coerceIn(0.05, 1.0))
                        else -> best.copy(harmonics = best.harmonics.toMutableList().also { it[p - 7] += d })
                    }
                )
            }
            steps = DoubleArray(steps.size) { steps[it] * 0.7 }
        }
        val chords = best.chords(count, pins).filter { (a, b) -> r.apart(a, b) }
        chords.forEach { (a, b) -> r.draw(a, b) }
        fitted.add(best)
        chosen.add(chords)
    }
    return StringFamilies(r.pinList(), fitted, chosen, this, r.remaining())
}
