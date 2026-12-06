/**
 * An engraved atlas plate from a heightmap: contour strokes, hachures that run down the fall line,
 * cross-hatching on the steepest ground, a heavy coastline with ripple lines laid on the sea, and a
 * colour wash in the manner of a hand-coloured sixteenth-century map.
 *
 * Everything is ordinary [FLine] geometry, so it draws with `lines(...)` and plots with
 * `plotterSvg(...)`. The level sets come from [generateIsoContours] (marching squares); the sea
 * ripples are level sets of a distance-from-land field fed to the same marcher.
 *
 * The idea, and the six colouring styles, follow Hugo Duprez's "Making a fantasy map like a 16th
 * century atlas" (Sprite Fusion blog, November 2026); the post shows the look but not the method, so
 * every algorithm here is our own. Tests: `EngravingTest`.
 */

package afield.geometry.terrain

import afield.ai.learning.pen.HersheyFont
import afield.geometry.path.ClassicPerlin2D
import afield.geometry.path.FLine
import afield.geometry.path.ScalarField2D
import afield.geometry.path.generateIsoContours
import afield.geometry.path.polylineFrom
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.stroked
import afield.graphics.render.thickness
import afield.math.linalg.Vec2
import afield.math.linalg.Vec3
import afield.math.linalg.Vector4f
import afield.math.linalg.vec
import java.io.File
import java.net.URI
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * A grid of heights, [width] × [height] samples, row-major, row 0 at the top (y down, as `lines(...)`
 * draws). Heights are in `0..1` after [normalized]; [seaLevel] is the height of the coast. [geo], when
 * the heights came from map tiles, says where each sample is on the Earth; every transform below
 * carries it along, so [project] puts a longitude and latitude on the right sample however the map
 * was cropped or resampled.
 *
 * ```kotlin
 * val map = Heightmap.procedural(seed = 7, size = 200)
 * lines(engrave(map).all())
 * ```
 */
class Heightmap(val width: Int, val height: Int, val data: FloatArray, val seaLevel: Double = 0.0, val geo: MapExtent? = null) {
    init {
        require(width >= 2 && height >= 2 && data.size == width * height) { "a ${width}x$height heightmap needs ${width * height} samples, got ${data.size}" }
    }

    /** The sample at column [i], row [j], clamped to the grid. */
    operator fun get(i: Int, j: Int): Double = data[j.coerceIn(0, height - 1) * width + i.coerceIn(0, width - 1)].toDouble()

    /** The bilinear height at ([x], [y]) in grid units, clamped at the edges. */
    fun at(x: Double, y: Double): Double {
        val cx = x.coerceIn(0.0, width - 1.0)
        val cy = y.coerceIn(0.0, height - 1.0)
        val i = min(floor(cx).toInt(), width - 2)
        val j = min(floor(cy).toInt(), height - 2)
        val u = cx - i
        val v = cy - j
        return (this[i, j] * (1 - u) + this[i + 1, j] * u) * (1 - v) + (this[i, j + 1] * (1 - u) + this[i + 1, j + 1] * u) * v
    }

    /** The gradient (height per grid unit) at ([x], [y]), by central differences of [at]. */
    fun gradient(x: Double, y: Double): Vec2 {
        val gx = (at(x + 0.5, y) - at(x - 0.5, y))
        val gy = (at(x, y + 0.5) - at(x, y - 0.5))
        return vec(gx, gy)
    }

    /**
     * The heights as a [ScalarField2D] over grid units. Outside the grid it falls well below the sea,
     * so every contour closes and can be filled.
     */
    fun field(): ScalarField2D = { x, y ->
        if (x < 0.0 || y < 0.0 || x > width - 1.0 || y > height - 1.0) seaLevel - 1.0 else at(x, y)
    }

    /** A copy rescaled so the lowest sample is 0 and the highest 1, with [seaLevel] moved along. */
    fun normalized(): Heightmap {
        var lo = Float.MAX_VALUE
        var hi = -Float.MAX_VALUE
        for (v in data) { lo = min(lo, v); hi = max(hi, v) }
        val span = max(hi - lo, 1e-9f)
        return Heightmap(width, height, FloatArray(data.size) { (data[it] - lo) / span }, (seaLevel - lo) / span, geo?.withHeightUnit(geo.metresPerUnit * span))
    }

    /** A copy resampled to [newWidth] columns (rows follow the aspect ratio unless given). */
    fun resized(newWidth: Int, newHeight: Int = max(2, (newWidth.toDouble() * height / width).toInt())): Heightmap =
        Heightmap(newWidth, newHeight, FloatArray(newWidth * newHeight) { k ->
            at((k % newWidth) * (width - 1.0) / (newWidth - 1), (k / newWidth) * (height - 1.0) / (newHeight - 1))
                .toFloat()
        }, seaLevel, geo?.resampled((width - 1.0) / (newWidth - 1), (height - 1.0) / (newHeight - 1)))

    /** The [w] × [h] samples from column [x], row [y]: a window onto a larger map. */
    fun cropped(x: Int, y: Int, w: Int, h: Int): Heightmap {
        require(x >= 0 && y >= 0 && w >= 2 && h >= 2 && x + w <= width && y + h <= height) { "crop $x,$y ${w}x$h is outside ${width}x$height" }
        return Heightmap(w, h, FloatArray(w * h) { this[x + it % w, y + it / w].toFloat() }, seaLevel, geo?.shifted(x.toDouble(), y.toDouble()))
    }

    /**
     * A copy blurred [passes] times by a 3 × 3 box: contours come out smooth instead of following
     * the grid, and the slope changes gradually, so strokes that follow it do not zig-zag.
     */
    fun smoothed(passes: Int = 1): Heightmap {
        var d = data
        repeat(passes) {
            val src = d
            d = FloatArray(src.size) { k ->
                val i = k % width
                val j = k / width
                var sum = 0f
                for (dj in -1..1) for (di in -1..1) sum += src[(j + dj).coerceIn(0, height - 1) * width + (i + di).coerceIn(0, width - 1)]
                sum / 9f
            }
        }
        return Heightmap(width, height, d, seaLevel, geo)
    }

    /** A copy with every height below [floor] raised to it: shallows the sea so land gets the whole range after [normalized]. */
    fun floored(floor: Double): Heightmap = Heightmap(width, height, FloatArray(data.size) { max(data[it], floor.toFloat()) }, seaLevel, geo)

    /** The same heights with a different coast. */
    fun withSeaLevel(level: Double) = Heightmap(width, height, data, level, geo)

    /** The fraction of samples above [seaLevel]. */
    fun landFraction(): Double = data.count { it > seaLevel }.toDouble() / data.size

    companion object {
        /**
         * An island from noise: [octaves] of Perlin fBm, [ridged] folds each octave into sharp crests,
         * a falloff that leaves the middle alone and drops steeply toward the border pulls the edges under the sea, and a few passes of slope-limited smoothing
         * stand in for erosion by rounding the valleys while keeping the ridges. The result is
         * normalised, with the sea at [sea].
         */
        fun procedural(
            seed: Long = 0, size: Int = 200, octaves: Int = 6, frequency: Double = 3.0,
            ridged: Double = 0.55, falloff: Double = 2.0, erosion: Int = 4, sea: Double = 0.45,
        ): Heightmap {
            val r = Random(seed)
            val ox = r.nextDouble(0.0, 200.0)
            val oy = r.nextDouble(0.0, 200.0)
            val d = FloatArray(size * size) { k ->
                val x = (k % size) / (size - 1.0)
                val y = (k / size) / (size - 1.0)
                var f = frequency
                var a = 1.0
                var sum = 0.0
                var norm = 0.0
                repeat(octaves) {
                    val n = ClassicPerlin2D.noise(x * f + ox, y * f + oy)
                    val ridge = 1.0 - abs(n) * 2.0
                    sum += a * ((1 - ridged) * (n + 0.5) + ridged * ridge * ridge)
                    norm += a
                    f *= 2.03
                    a *= 0.5
                }
                val dx = x - 0.5
                val dy = y - 0.5
                // no pull in the middle, then a steepening drop that drowns the border
                val edge = max(0.0, hypot(dx, dy) * 2.0 - 0.35).let { it * it } * falloff
                (sum / norm - min(edge, 1.0)).toFloat()
            }
            var map = Heightmap(size, size, d).normalized()
            repeat(erosion) { map = map.eroded() }
            return map.normalized().withSeaLevel(sea)
        }

        /**
         * Real elevation from the public Terrain Tiles on AWS (Mapzen "terrarium" PNGs, height in
         * metres = R·256 + G + B/256 − 32768), [nx] × [ny] tiles from tile ([x], [y]) at [zoom],
         * stitched. Tiles are cached under `~/.afield/cache/terrarium/` and read from there
         * afterwards, so a page that used them once works offline. Sea level is 0 m.
         *
         * Attribution: Terrain Tiles, Mapzen and AWS Open Data; sources listed at
         * https://github.com/tilezen/joerd/blob/master/docs/attribution.md.
         */
        fun terrarium(zoom: Int, x: Int, y: Int, nx: Int = 1, ny: Int = 1, cache: File = File(System.getProperty("user.home"), ".afield/cache/terrarium")): Heightmap {
            val w = nx * 256
            val h = ny * 256
            val out = FloatArray(w * h)
            for (tx in 0 until nx) for (ty in 0 until ny) {
                val file = File(cache, "$zoom/${x + tx}/${y + ty}.png")
                if (!file.exists()) {
                    file.parentFile.mkdirs()
                    val url = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/$zoom/${x + tx}/${y + ty}.png"
                    URI(url).toURL().openStream().use { s -> file.writeBytes(s.readBytes()) }
                }
                val img = ImageIO.read(file) ?: error("not a PNG: $file")
                for (j in 0 until 256) for (i in 0 until 256) {
                    val rgb = img.getRGB(i, j)
                    val m = ((rgb shr 16) and 255) * 256.0 + ((rgb shr 8) and 255) + (rgb and 255) / 256.0 - 32768.0
                    out[(ty * 256 + j) * w + tx * 256 + i] = m.toFloat()
                }
            }
            return Heightmap(w, h, out, 0.0, MapExtent.ofTiles(zoom, x, y))
        }
    }

    // one pass of thermal-style smoothing: material moves downhill only where the drop to a neighbour
    // is steep, so sharp spikes slump and wide slopes keep their shape
    private fun eroded(talus: Double = 0.012): Heightmap {
        val d = data.copyOf()
        for (j in 1 until height - 1) for (i in 1 until width - 1) {
            val h0 = this[i, j]
            var lowest = h0
            var li = i
            var lj = j
            for ((di, dj) in NEIGHBOURS) if (this[i + di, j + dj] < lowest) { lowest = this[i + di, j + dj]; li = i + di; lj = j + dj }
            val drop = h0 - lowest
            if (drop > talus) {
                val move = ((drop - talus) * 0.25).toFloat()
                d[j * width + i] -= move
                d[lj * width + li] += move
            }
        }
        return Heightmap(width, height, d, seaLevel, geo)
    }
}

private val NEIGHBOURS = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)

/**
 * The knobs of [engrave]. Lengths are in grid units of the heightmap; every one is safe to drive
 * from a slider.
 *
 * @param contourInterval height between contour strokes, in normalised height; 0 draws none (the
 *   hachures still stand in rows this far apart, at 0.08 when it is 0).
 * @param hatchSpacing distance between neighbouring hachures along a contour.
 * @param hatchLength a quarter of the longest a hachure may run before it reaches the next contour,
 *   which bounds the strokes on gentle ground where the contours are far apart.
 * @param light the direction the light comes *from*, in the plate (x right, y down); the default is
 *   the engraver's north-west.
 * @param relief how much heights are exaggerated before the slope is lit.
 * @param minDarkness ground lit brighter than this gets no hachures.
 * @param crossHatchSlope slopes steeper than this (height per grid unit, after [relief]) and in
 *   shadow also get cross-hatching: contour lines at the thirds between the real ones.
 * @param ripples how many ripple lines follow the coast out to sea, [rippleSpacing] apart.
 * @param ink the colour of every stroke.
 */
data class EngravingStyle(
    val contourInterval: Double = 0.06,
    val hatchSpacing: Double = 1.5,
    val hatchLength: Double = 6.0,
    val light: Vec2 = vec(-1.0, -1.0),
    val relief: Double = 20.0,
    val minDarkness: Double = 0.18,
    val crossHatchSlope: Double = 2.5,
    val ripples: Int = 7,
    val rippleSpacing: Double = 2.4,
    val ink: Vector4f = vec(0.16, 0.12, 0.09, 1.0),
    val seed: Long = 1,
)

/** The strokes of one plate, by kind; [all] is them in drawing order. */
class Engraving(
    val coast: List<FLine>,
    val contours: List<FLine>,
    val hachures: List<FLine>,
    val crossHatches: List<FLine>,
    val ripples: List<FLine>,
) {
    /** Every stroke, sea first and coast last so it sits on top. */
    fun all(): List<FLine> = ripples + contours + hachures + crossHatches + coast

    /** How many strokes of each kind, for a caption. */
    fun summary(): String = "${coast.size} coast, ${contours.size} contours, ${hachures.size} hachures, ${crossHatches.size} cross-hatches, ${ripples.size} ripples"
}

private fun FLine.inked(c: Vector4f, w: Double) = apply { color = vec(c.x, c.y, c.z, c.w); thickness = w }

/**
 * The closed level sets of the heights at [iso], as point lists in grid units: the coast at
 * [seaLevel], a contour above it. Marching squares, by [generateIsoContours].
 */
fun Heightmap.levels(iso: Double): List<List<Vec2>> =
    generateIsoContours(field(), -1.0, width.toDouble(), -1.0, height.toDouble(), width + 1, height + 1, iso)
        .filter { it.size >= 3 }

/**
 * Points [spacing] apart along the polyline [points], measured along it, starting half a spacing
 * in: where the strokes of one row of hachures start.
 */
fun everyAlong(points: List<Vec2>, spacing: Double): List<Vec2> {
    val out = ArrayList<Vec2>()
    var next = spacing * 0.5
    var walked = 0.0
    for (k in 1 until points.size) {
        val a = points[k - 1]
        val b = points[k]
        val d = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble())
        while (next <= walked + d && d > 0) {
            val t = (next - walked) / d
            out += vec(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
            next += spacing
        }
        walked += d
    }
    return out
}

/**
 * The path water would take from [start]: steps of [step] straight down the gradient until the
 * ground falls to [stopBelow], reaches the sea, flattens out, or the path is [maxLength] long.
 */
fun Heightmap.downhill(start: Vec2, stopBelow: Double, maxLength: Double, step: Double = 0.4): List<Vec2> {
    val pts = arrayListOf(start)
    var x = start.x.toDouble()
    var y = start.y.toDouble()
    var walked = 0.0
    var dx = 0.0
    var dy = 0.0
    while (walked < maxLength) {
        val g = gradient(x, y)
        val gl = hypot(g.x.toDouble(), g.y.toDouble())
        if (gl < 1e-6) break
        val nx = -g.x / gl
        val ny = -g.y / gl
        // a turn of more than about 45° means the path has reached a valley floor and would
        // zig-zag down it; stop there
        if (walked > 0 && nx * dx + ny * dy < 0.7) break
        dx = nx
        dy = ny
        x += nx * step
        y += ny * step
        walked += step
        val h = at(x, y)
        if (h <= seaLevel || h <= stopBelow) break
        pts += vec(x, y)
    }
    return pts
}

/**
 * How dark the ground at ([x], [y]) is under [style]'s light, `0` (fully lit or flat) to `1`
 * (facing straight away), from a Lambert term on the exaggerated surface normal. Flat ground reads
 * as `0` so the plains stay white, as on an engraved plate.
 */
fun Heightmap.darkness(x: Double, y: Double, style: EngravingStyle = EngravingStyle()): Double {
    val g = gradient(x, y)
    val nx = -g.x * style.relief
    val ny = -g.y * style.relief
    val nl = sqrt(nx * nx + ny * ny + 1.0)
    val ll = hypot(style.light.x.toDouble(), style.light.y.toDouble())
    val lx = style.light.x / ll * 0.7071
    val ly = style.light.y / ll * 0.7071
    val lit = (nx * lx + ny * ly + 0.7071) / nl
    val flatLit = 0.7071
    return ((flatLit - lit) / flatLit).coerceIn(0.0, 1.0) +
        // steep ground darkens a little even facing the light, so mountains read as mountains
        (hypot(nx, ny) / nl * 0.25).coerceIn(0.0, 0.25)
}

/**
 * Hachures in ordered rows, as an engraver cuts them: in every band between two contours
 * [EngravingStyle.hatchSpacing] apart along the upper contour, one stroke runs [downhill] to just
 * above the next contour down. Where the ground is lit the stroke is left out; the darker it is, the
 * heavier the stroke. Ground steeper than [EngravingStyle.crossHatchSlope] also gets cross-hatching:
 * extra contour lines between the real ones, kept only where it is that steep. Returns
 * `(hachures, crossHatches)`.
 */
fun hatch(map: Heightmap, style: EngravingStyle = EngravingStyle()): Pair<List<FLine>, List<FLine>> {
    val strokes = ArrayList<FLine>()
    val cross = ArrayList<FLine>()
    val interval = if (style.contourInterval > 0) style.contourInterval else 0.08
    var level = map.seaLevel + interval
    while (level < 1.0) {
        for (contour in map.levels(level)) for (p in everyAlong(contour, style.hatchSpacing)) {
            val dark = map.darkness(p.x.toDouble(), p.y.toDouble(), style)
            if (dark < style.minDarkness) continue
            // stop a little short of the next contour, so each row reads as a row
            val pts = map.downhill(p, level - interval * 0.85, style.hatchLength * 4)
            if (pts.size >= 2) strokes += polylineFrom(pts).inked(style.ink, 0.3 + 0.9 * dark)
        }
        // cross-hatching: the two thirds between this contour and the next, only on steep ground
        for (third in 1..2) {
            for (c in map.levels(level - interval * third / 3.0)) {
                var run = ArrayList<Vec2>()
                fun flush() {
                    if (run.size >= 3) {
                        val m = run[run.size / 2]
                        cross += polylineFrom(run).inked(style.ink, 0.3 + 0.5 * map.darkness(m.x.toDouble(), m.y.toDouble(), style))
                    }
                    run = ArrayList()
                }
                for (q in c) {
                    val g = map.gradient(q.x.toDouble(), q.y.toDouble())
                    val steep = hypot(g.x.toDouble(), g.y.toDouble()) * style.relief > style.crossHatchSlope
                    if (steep && map.darkness(q.x.toDouble(), q.y.toDouble(), style) >= style.minDarkness) run += q else flush()
                }
                flush()
            }
        }
        level += interval
    }
    return strokes to cross
}

/**
 * Distance from land for every sample, in grid units, by a two-pass chamfer transform; 0 on land.
 * Its level sets are lines parallel to the coast, which is how [engrave] lays the sea ripples.
 */
fun seaDistance(map: Heightmap): Heightmap {
    val w = map.width
    val h = map.height
    val inf = 1e9f
    val d = FloatArray(w * h) { if (map.data[it] > map.seaLevel) 0f else inf }
    val a = 1f
    val b = 1.4142f
    for (j in 0 until h) for (i in 0 until w) {
        var v = d[j * w + i]
        if (i > 0) v = min(v, d[j * w + i - 1] + a)
        if (j > 0) {
            v = min(v, d[(j - 1) * w + i] + a)
            if (i > 0) v = min(v, d[(j - 1) * w + i - 1] + b)
            if (i < w - 1) v = min(v, d[(j - 1) * w + i + 1] + b)
        }
        d[j * w + i] = v
    }
    for (j in h - 1 downTo 0) for (i in w - 1 downTo 0) {
        var v = d[j * w + i]
        if (i < w - 1) v = min(v, d[j * w + i + 1] + a)
        if (j < h - 1) {
            v = min(v, d[(j + 1) * w + i] + a)
            if (i > 0) v = min(v, d[(j + 1) * w + i - 1] + b)
            if (i < w - 1) v = min(v, d[(j + 1) * w + i + 1] + b)
        }
        d[j * w + i] = v
    }
    return Heightmap(w, h, d, 0.0)
}

/**
 * The whole plate: a heavy coastline at the map's sea level, contour strokes every
 * [EngravingStyle.contourInterval] above it, [hatch]ed slopes, and [EngravingStyle.ripples] lines
 * following the coast out to sea, each fainter and more broken than the last.
 */
fun engrave(map: Heightmap, style: EngravingStyle = EngravingStyle()): Engraving {
    val ink = style.ink
    val coast = map.levels(map.seaLevel).map { polylineFrom(it, closed = true).inked(ink, 1.6) }
    val contours = ArrayList<FLine>()
    if (style.contourInterval > 0) {
        var level = map.seaLevel + style.contourInterval
        while (level < 1.0) {
            contours += map.levels(level).map { polylineFrom(it, closed = true).inked(vec(ink.x, ink.y, ink.z, ink.w * 0.55), 0.45) }
            level += style.contourInterval
        }
    }
    val (hachures, cross) = hatch(map, style)
    val ripples = ArrayList<FLine>()
    if (style.ripples > 0) {
        val dist = seaDistance(map)
        val inside: ScalarField2D = { x, y -> if (x < 0.0 || y < 0.0 || x > map.width - 1.0 || y > map.height - 1.0) 1e9 else dist.at(x, y) }
        val r = Random(style.seed + 17)
        for (k in 1..style.ripples) {
            val iso = k * style.rippleSpacing
            val fade = 1.0 - (k - 1.0) / style.ripples
            for (c in generateIsoContours(inside, 0.0, map.width - 1.0, 0.0, map.height - 1.0, map.width - 1, map.height - 1, iso)) {
                if (c.size < 3) continue
                // outer ripples break into dashes, as a burin lifts off
                val runs = if (k <= 2) listOf(c) else c.chunked(max(4, (14 * fade).toInt())).filterIndexed { i, _ -> r.nextDouble() < 0.35 + 0.65 * fade && (i % 3 != 2 || k < 4) }
                for (run in runs) if (run.size >= 2) ripples += polylineFrom(run).inked(vec(ink.x, ink.y, ink.z, ink.w * (0.35 + 0.55 * fade)), 0.3 + 0.4 * fade)
            }
        }
    }
    return Engraving(coast, contours, hachures, cross, ripples)
}

// land colours from the coast upwards: pale washes, and opaque body colour for HEIGHTENED
private val PALE = listOf(vec(0.80, 0.80, 0.55, 0.55), vec(0.70, 0.78, 0.48, 0.5), vec(0.62, 0.72, 0.44, 0.5), vec(0.76, 0.66, 0.44, 0.5), vec(0.70, 0.55, 0.40, 0.5), vec(0.88, 0.84, 0.76, 0.6))
private val RICH = listOf(vec(0.62, 0.70, 0.30, 0.95), vec(0.42, 0.58, 0.24, 0.95), vec(0.32, 0.48, 0.22, 0.95), vec(0.62, 0.46, 0.22, 0.95), vec(0.72, 0.56, 0.24, 0.95), vec(0.86, 0.70, 0.30, 0.95))
private val PAPER = vec(0.93, 0.89, 0.79, 1.0)

/**
 * The colouring styles of a hand-coloured atlas: [LIMNED] puts colour only along the coast,
 * [FULL_WASH] floods land in pale bands by height and the sea in blue, [HEIGHTENED] uses opaque,
 * saturated body colour with gold on the high ground.
 */
enum class WashStyle { LIMNED, FULL_WASH, HEIGHTENED }

/**
 * Colour to lay *under* an [engrave]d plate: a paper sheet with tooth, then [style]'s colour. The
 * land fills are the closed level sets at [bands] heights, painted low to high; [unevenness] wobbles
 * every edge and shifts every fill's colour a little, so it looks brushed rather than printed.
 */
fun wash(map: Heightmap, style: WashStyle = WashStyle.FULL_WASH, bands: Int = 6, unevenness: Double = 1.0, seed: Long = 3): List<FLine> {
    val r = Random(seed)
    val out = ArrayList<FLine>()
    val w = map.width - 1.0
    val h = map.height - 1.0
    fun fill(c: Vector4f, f: FLine) = f.apply { filled = true; stroked = false; color = c }
    fun jitter(c: Vector4f, a: Double = 0.05) = vec(
        (c.x + (r.nextDouble() - 0.5) * a * unevenness).coerceIn(0.0, 1.0),
        (c.y + (r.nextDouble() - 0.5) * a * unevenness).coerceIn(0.0, 1.0),
        (c.z + (r.nextDouble() - 0.5) * a * unevenness).coerceIn(0.0, 1.0), c.w,
    )
    fun wobble(pts: List<Vec2>, amount: Double): FLine {
        val phase = r.nextDouble(0.0, 50.0)
        return polylineFrom(pts.map { p ->
            vec(p.x + ClassicPerlin2D.noise(p.x * 0.11 + phase, p.y * 0.11) * amount * unevenness,
                p.y + ClassicPerlin2D.noise(p.x * 0.11, p.y * 0.11 + phase) * amount * unevenness)
        }, closed = true)
    }
    out += paper(map, unevenness, seed)
    val coast = map.levels(map.seaLevel)
    when (style) {
        WashStyle.LIMNED -> {
            // a band of green inside the coast and of blue outside it, nothing more
            for (c in coast) out += wobble(c, 0.9).apply { color = jitter(vec(0.38, 0.62, 0.72, 0.55)); thickness = 7.0 }
            for (c in coast) out += wobble(c, 0.6).apply { color = jitter(vec(0.52, 0.66, 0.33, 0.6)); thickness = 3.0 }
        }
        WashStyle.FULL_WASH, WashStyle.HEIGHTENED -> {
            val heightened = style == WashStyle.HEIGHTENED
            val sea = if (heightened) vec(0.20, 0.42, 0.55, 0.9) else vec(0.56, 0.72, 0.76, 0.55)
            out += fill(jitter(sea), wobble(listOf(vec(-2.0, -2.0), vec(w + 2, -2.0), vec(w + 2, h + 2), vec(-2.0, h + 2)), 0.0))
            val palette = if (heightened) RICH else PALE
            for (b in 0 until bands) {
                val level = map.seaLevel + (1.0 - map.seaLevel) * b / bands
                val c = palette[(b * palette.size / bands).coerceIn(0, palette.size - 1)]
                for (ring in if (b == 0) coast else map.levels(level)) out += fill(jitter(c), wobble(ring, 0.5 + 0.3 * b))
            }
        }
    }
    return out
}

/**
 * A sheet of laid paper the size of [map] with a small margin, and its tooth: specks of darker and
 * lighter paper, [tooth] scaling how many. Lay it first; [wash] already includes one.
 */
fun paper(map: Heightmap, tooth: Double = 1.0, seed: Long = 3): List<FLine> {
    val r = Random(seed)
    val w = map.width - 1.0
    val h = map.height - 1.0
    val out = ArrayList<FLine>()
    fun fill(c: Vector4f, f: FLine) = f.apply { filled = true; stroked = false; color = c }
    out += fill(vec(0.93, 0.89, 0.79, 1.0), FLine().apply { moveTo(-4.0, -4.0); lineTo(w + 4, -4.0); lineTo(w + 4, h + 4); lineTo(-4.0, h + 4); lineTo(-4.0, -4.0) })
    repeat((map.width * map.height / 40 * tooth).toInt()) {
        val x = r.nextDouble(-4.0, w + 4)
        val y = r.nextDouble(-4.0, h + 4)
        val s = r.nextDouble(0.15, 0.6)
        val tone = if (r.nextBoolean()) vec(0.62, 0.55, 0.42, 0.12) else vec(1.0, 0.98, 0.92, 0.35)
        out += fill(tone, FLine().apply { moveTo(x, y); lineTo(x + s, y + s * 0.3); lineTo(x + s * 0.2, y + s); lineTo(x, y) })
    }
    return out
}

/**
 * [text] in a Hershey font, each letter set slightly off its line and turned a little, like hand
 * lettering on a plate. [size] is the capital height; [wander] scales the disorder (0 is a straight
 * line).
 */
fun atlasLabel(text: String, x: Double, y: Double, size: Double = 10.0, font: String = "timesi", wander: Double = 1.0, seed: Long = 5, ink: Vector4f = vec(0.16, 0.12, 0.09, 1.0)): FLine {
    val f = HersheyFont.load(font)
    val r = Random(seed)
    val out = FLine()
    var pen = x
    for (ch in text) {
        // the Hershey hyphen is a minus, 26 units wide with an 18-unit bar; a lettered hyphen is short
        val advance = if (ch == '-') size * 0.4 else f.advance(ch, size)
        if (ch == ' ') { pen += advance; continue }
        // Hershey lays a glyph out from its left bearing, so (0, 0) here is the pen and the glyph's
        // own advance is where the next one starts; the jitter turns it about its middle.
        val glyph = if (ch == '-') null else f.text(ch.toString(), size, Vec3(0f, 0f, 0f))
        val dy = (r.nextDouble() - 0.5) * size * 0.12 * wander
        val a = (r.nextDouble() - 0.5) * 0.12 * wander
        val ca = cos(a)
        val sa = sin(a)
        val cx = advance / 2
        fun put(px: Double, py: Double) = Vec3((pen + cx + (px - cx) * ca - py * sa).toFloat(), (y + dy + (px - cx) * sa + py * ca).toFloat(), 0f)
        if (glyph == null) {
            out.moveTo(put(advance * 0.2, 0.0)).lineTo(put(advance * 0.8, 0.0))
        } else for (n in glyph.nodes) {
            val p = n.to
            val q = put(p.x.toDouble(), p.y.toDouble())
            when (n) {
                is FLine.MoveTo -> out.moveTo(q)
                is FLine.Close -> out.close()
                else -> out.lineTo(q)
            }
        }
        pen += advance
    }
    return out.apply { color = ink; thickness = 0.8 }
}

/**
 * The opaque colour [style] gives the ground at ([x], [y]), lit by [light] as [darkness] reads it,
 * for a shaded 3D view of the same terrain: [WashStyle.LIMNED] is paper on land, the full wash's
 * pale bands are laid over paper, and the heightened colours are used as they are. The sea is one
 * blue. [colour] blends from plain paper (0) to the full style (1), the engraved↔coloured slider.
 */
fun terrainColour(map: Heightmap, x: Double, y: Double, style: WashStyle = WashStyle.FULL_WASH, colour: Double = 1.0, engraving: EngravingStyle = EngravingStyle()): Vector4f {
    val h = map.at(x, y)
    val base: Vector4f = if (h <= map.seaLevel) {
        when (style) {
            WashStyle.HEIGHTENED -> vec(0.20, 0.42, 0.55, 1.0)
            else -> vec(0.70, 0.80, 0.80, 1.0)
        }
    } else {
        val t = ((h - map.seaLevel) / (1.0 - map.seaLevel)).coerceIn(0.0, 0.999)
        val band = (t * PALE.size).toInt()
        when (style) {
            WashStyle.LIMNED -> PAPER
            WashStyle.FULL_WASH -> PALE[band].let { c -> vec(PAPER.x + (c.x - PAPER.x) * c.w, PAPER.y + (c.y - PAPER.y) * c.w, PAPER.z + (c.z - PAPER.z) * c.w, 1.0) }
            WashStyle.HEIGHTENED -> RICH[band]
        }
    }
    val k = colour.coerceIn(0.0, 1.0)
    val shade = 1.0 - 0.45 * map.darkness(x, y, engraving).coerceIn(0.0, 1.0)
    return vec(
        (PAPER.x + (base.x - PAPER.x) * k) * shade,
        (PAPER.y + (base.y - PAPER.y) * k) * shade,
        (PAPER.z + (base.z - PAPER.z) * k) * shade,
        1.0,
    )
}

/**
 * [lines] lifted onto the terrain in 3D: a point (x, y) of the plate goes to
 * (x, height × [zScale] + [lift], y), so x and y stay the plate's and the height is up (+y). Points
 * below the sea sit at sea level. Colour and thickness are kept.
 *
 * Every segment is first cut into pieces no longer than [maxStep] samples, and each piece end is
 * lifted on its own. Lifting only a stroke's own vertices left long hachures and ripples as straight
 * chords between two points on the surface, and wherever the ground between them rose (any convex
 * slope, any ridge) the chord ran inside the terrain and the depth test hid it: strokes came out in
 * fragments, worst on the near slopes.
 */
fun drape(lines: List<FLine>, map: Heightmap, zScale: Double = 40.0, lift: Double = 0.25, maxStep: Double = 0.25): List<FLine> =
    lines.map { line ->
        densified(line, maxStep).transform { p ->
            val h = meshHeight(map, p.x.toDouble(), p.y.toDouble())
            Vec3(p.x, ((h - map.seaLevel) * zScale + lift).toFloat(), p.y)
        }
    }

/**
 * The height of the terrain mesh at ([x], [y]): one vertex per sample, each held at least at sea
 * level, and two flat triangles per cell split along the (i + 1, j)–(i, j + 1) diagonal, the way the
 * 3D boxes build it. Bilinear [Heightmap.at] bows away from those flat triangles by up to a quarter of
 * a cell's twist, which on steep ground is more than a stroke's lift, and a stroke there sinks.
 */
fun meshHeight(map: Heightmap, x: Double, y: Double): Double {
    val i = x.toInt().coerceIn(0, map.width - 2)
    val j = y.toInt().coerceIn(0, map.height - 2)
    val fx = (x - i).coerceIn(0.0, 1.0)
    val fy = (y - j).coerceIn(0.0, 1.0)
    fun h(a: Int, b: Int) = max(map[a, b], map.seaLevel)
    return if (fx + fy <= 1.0) h(i, j) + fx * (h(i + 1, j) - h(i, j)) + fy * (h(i, j + 1) - h(i, j))
    else h(i + 1, j + 1) + (1 - fx) * (h(i, j + 1) - h(i + 1, j + 1)) + (1 - fy) * (h(i + 1, j) - h(i + 1, j + 1))
}

/** [line] as straight pieces no longer than [maxStep]; cubics are flattened, attributes kept. */
internal fun densified(line: FLine, maxStep: Double): FLine {
    val out = FLine()
    out.properties.putAll(line.properties)
    var start = Vec3()
    var pen = Vec3()
    fun pieces(a: Vec3, b: Vec3) = max(1, kotlin.math.ceil(a.distance(b) / maxStep).toInt())
    line.nodes.forEach { node ->
        val before = out.nodes.size
        when (node) {
            is FLine.MoveTo -> { pen = Vec3(node.to); start = Vec3(pen); out.moveTo(pen) }
            is FLine.LineTo -> {
                val n = pieces(pen, node.to)
                for (k in 1..n) out.lineTo(Vec3(pen).lerp(node.to, k.toFloat() / n))
                pen = Vec3(node.to)
            }
            is FLine.CubicTo -> {
                val n = pieces(pen, node.c1) + pieces(node.c1, node.c2) + pieces(node.c2, node.to)
                val p0 = Vec3(pen)
                for (k in 1..n) {
                    val t = k.toFloat() / n
                    val u = 1 - t
                    out.lineTo(Vec3(
                        u * u * u * p0.x + 3 * u * u * t * node.c1.x + 3 * u * t * t * node.c2.x + t * t * t * node.to.x,
                        u * u * u * p0.y + 3 * u * u * t * node.c1.y + 3 * u * t * t * node.c2.y + t * t * t * node.to.y,
                        u * u * u * p0.z + 3 * u * u * t * node.c1.z + 3 * u * t * t * node.c2.z + t * t * t * node.to.z,
                    ))
                }
                pen = Vec3(node.to)
            }
            is FLine.Close -> {
                val n = pieces(pen, start)
                for (k in 1..n) out.lineTo(Vec3(pen).lerp(start, k.toFloat() / n))
                pen = Vec3(start)
            }
        }
        for (k in before until out.nodes.size) out.nodes[k].properties.putAll(node.properties)
    }
    return out
}

/**
 * Copies of [lines] with their opacity multiplied by [amount] (`0..1`). Fading a [wash] in over
 * [paper] while the engraving fades a little is the engraved↔coloured slider.
 */
fun faded(lines: List<FLine>, amount: Double): List<FLine> {
    val a = amount.coerceIn(0.0, 1.0)
    return lines.map { l -> l.transform { it }.also { c -> val col = l.color; c.color = vec(col.x, col.y, col.z, col.w * a) } }
}
