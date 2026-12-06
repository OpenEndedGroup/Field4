/**
 * Shaded relief for a [Heightmap]: the light that makes a map read as land. Three passes, each a
 * grid of numbers in `0..1` the same size as the map, and an image that composes them:
 *
 * - **slope light** ([Relief.lambert]): how squarely each cell faces the sun (Lambert's cosine law);
 * - **cast shadows** ([Relief.shadows]): a march from every cell toward the sun, recording the
 *   steepest horizon it passes; a horizon above the sun is shadow, and a sun of finite size gives a
 *   soft edge where the horizon crosses its disc;
 * - **ambient occlusion** ([Relief.ambientOcclusion]): how much of the sky a cell sees, from the
 *   horizon angle in [ReliefStyle.aoDirections] directions, so valleys and pits darken and ridges stay
 *   bright whatever the sun does.
 *
 * The layers and the "object permanence" idea (hold the map's extent and height scale once, in
 * [MapExtent], so geographic data lands on the right sample) follow Tyler Morgan-Wall's Rayshader,
 * described in "Rayshader 1.0: Exit the Matrix" (tylermw.com, 2026). The code is Field's own.
 * Tests: `ReliefTest`.
 */

package afield.geometry.terrain

import afield.geometry.mesh.TriMesh
import afield.geometry.mesh.reliefMesh
import afield.geometry.path.FLine
import afield.math.linalg.Vec2
import afield.math.linalg.vec
import afield.ui.visualization.RasterImage
import afield.ui.visualization.outputTo
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.Surface
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Where a [Heightmap]'s samples are on the Earth, in Web Mercator (the projection of map tiles):
 * sample (0, 0) is at world pixel ([originX], [originY]) at [zoom], and one sample is [stepX] ×
 * [stepY] world pixels. [metresPerUnit] is how many metres one unit of height is, so a normalised
 * map still knows its true vertical scale ([Heightmap.trueZScale]).
 *
 * [Heightmap.terrarium] makes one; `cropped`, `resized` and `normalized` keep it right.
 */
data class MapExtent(
    val zoom: Int,
    val originX: Double,
    val originY: Double,
    val stepX: Double = 1.0,
    val stepY: Double = 1.0,
    val metresPerUnit: Double = 1.0,
) {
    private val worldSize get() = 256.0 * (1 shl zoom)

    /** The sample (in grid units, fractional) at longitude [lon], latitude [lat], in degrees. */
    fun sampleAt(lon: Double, lat: Double): Vec2 {
        val px = (lon + 180.0) / 360.0 * worldSize
        val phi = Math.toRadians(lat)
        val py = (1.0 - ln(tan(phi) + 1.0 / cos(phi)) / PI) / 2.0 * worldSize
        return vec((px - originX) / stepX, (py - originY) / stepY)
    }

    /** The longitude and latitude (degrees) of grid point ([x], [y]). */
    fun lonLatAt(x: Double, y: Double): Vec2 {
        val px = originX + x * stepX
        val py = originY + y * stepY
        val lon = px / worldSize * 360.0 - 180.0
        val lat = Math.toDegrees(atan(kotlin.math.sinh(PI * (1.0 - 2.0 * py / worldSize))))
        return vec(lon, lat)
    }

    /** Metres of ground across one sample at grid row [y] (Mercator stretches with latitude). */
    fun metresPerSample(y: Double): Double {
        val lat = Math.toRadians(lonLatAt(0.0, y).y.toDouble())
        return 40075016.686 * cos(lat) / worldSize * stepX
    }

    /** The extent of the window that starts at sample ([dx], [dy]). */
    fun shifted(dx: Double, dy: Double) = copy(originX = originX + dx * stepX, originY = originY + dy * stepY)

    /** The extent after resampling, where one new sample is [fx] × [fy] old ones. */
    fun resampled(fx: Double, fy: Double) = copy(stepX = stepX * fx, stepY = stepY * fy)

    /** The same ground with heights measured in units of [metres]. */
    fun withHeightUnit(metres: Double) = copy(metresPerUnit = metres)

    companion object {
        /** The extent of the terrarium tile ([x], [y]) at [zoom]: sample centres sit half a pixel in. */
        fun ofTiles(zoom: Int, x: Int, y: Int) = MapExtent(zoom, x * 256.0 + 0.5, y * 256.0 + 0.5)
    }
}

/**
 * The terrarium elevation (metres, sea level 0) of a box of the Earth, [west] to [east] and [south]
 * to [north] in degrees, at [zoom]: every tile it touches is fetched (and cached, as
 * [Heightmap.terrarium] does) and the result cropped to the box. Zoom 10 is about 113 m a sample at
 * 42° north, zoom 11 about 57 m; each step up is four times the tiles.
 */
fun Heightmap.Companion.terrariumArea(zoom: Int, west: Double, south: Double, east: Double, north: Double): Heightmap {
    val probe = MapExtent(zoom, 0.0, 0.0)
    val nw = probe.sampleAt(west, north)
    val se = probe.sampleAt(east, south)
    val x0 = (nw.x / 256).toInt()
    val y0 = (nw.y / 256).toInt()
    val x1 = (se.x / 256).toInt()
    val y1 = (se.y / 256).toInt()
    return Heightmap.terrarium(zoom, x0, y0, x1 - x0 + 1, y1 - y0 + 1).croppedTo(west, south, east, north)
}

/** The samples of this map inside the box [west]..[east], [south]..[north] (degrees); needs [Heightmap.geo]. */
fun Heightmap.croppedTo(west: Double, south: Double, east: Double, north: Double): Heightmap {
    val a = project(west, north)
    val b = project(east, south)
    val cx = a.x.toInt().coerceIn(0, width - 2)
    val cy = a.y.toInt().coerceIn(0, height - 2)
    return cropped(cx, cy, (b.x.toInt() - cx + 1).coerceIn(2, width - cx), (b.y.toInt() - cy + 1).coerceIn(2, height - cy))
}

/** Grid point of longitude [lon], latitude [lat] (degrees); needs [Heightmap.geo]. */
fun Heightmap.project(lon: Double, lat: Double): Vec2 =
    (geo ?: error("this heightmap has no map extent; load it with Heightmap.terrarium")).sampleAt(lon, lat)

/**
 * Copies of [lines], drawn in longitude (x) and latitude (y) degrees, moved onto this map's grid, so
 * roads, rivers and places line up with the relief, the engraving and [drape] without any further
 * arithmetic. Colour and thickness are kept.
 */
fun Heightmap.projected(lines: List<FLine>): List<FLine> =
    lines.map { l -> l.transform { p -> project(p.x.toDouble(), p.y.toDouble()).let { vec(it.x, it.y, p.z) } } }

/**
 * The height scale at which this map stands at its true proportions, times [exaggeration]: one unit
 * of height in grid units, at the middle row. Needs [geo] (and its height unit, which
 * [Heightmap.terrarium] sets to metres and [Heightmap.normalized] keeps up to date).
 */
fun Heightmap.trueZScale(exaggeration: Double = 1.0): Double {
    val g = geo ?: error("this heightmap has no map extent; load it with Heightmap.terrarium")
    return g.metresPerUnit / g.metresPerSample(height / 2.0) * exaggeration
}

/**
 * The knobs of [Relief].
 *
 * @param sunAzimuth the compass direction the sun shines *from*, in degrees clockwise from north
 *   (up the map); 315 is the cartographer's north-west.
 * @param sunAltitude the sun's height above the horizon, in degrees.
 * @param sunSize the sun's angular diameter in degrees: 0 casts hard shadows, larger softens them.
 * @param zScale grid units per unit of height. A larger number is steeper ground and longer shadows;
 *   [Heightmap.trueZScale] gives the true proportion for real elevation.
 * @param aoDirections how many directions the sky is sampled in for ambient occlusion.
 * @param aoRadius how far (grid units) each of those directions looks for a horizon.
 * @param shadowStrength how dark a cast shadow is, `0..1`.
 * @param aoStrength how much ambient occlusion darkens, `0..1`.
 * @param ambient the light a cell gets with its back to the sun.
 */
data class ReliefStyle(
    val sunAzimuth: Double = 315.0,
    val sunAltitude: Double = 30.0,
    val sunSize: Double = 2.0,
    val zScale: Double = 10.0,
    val aoDirections: Int = 16,
    val aoRadius: Double = 30.0,
    val shadowStrength: Double = 0.75,
    val aoStrength: Double = 0.8,
    val ambient: Double = 0.3,
)

/** What [Relief.image] draws. */
enum class ReliefLayer {
    /** Slope light alone, grey. */
    LAMBERT,

    /** Cast shadows alone, grey: white is lit. */
    SHADOWS,

    /** Ambient occlusion alone, grey: white sees the whole sky. */
    AMBIENT_OCCLUSION,

    /** All three lights multiplied, grey. */
    LIGHT,

    /** The hypsometric colours under the full light, with a warm sun and a cool shade. */
    SHADED,
}

/**
 * Shaded relief of [map] under [style]. The three light passes run lazily, the first time each is
 * asked for, and are kept, so moving only the colour or the strengths costs nothing; a new sun means
 * a new [Relief], but [ambientOcclusion] does not depend on the sun and can be handed over with
 * [withSun].
 *
 * ```kotlin
 * val relief = Relief(map, ReliefStyle(zScale = map.trueZScale(2.0)))
 * showImage(relief.image(ReliefLayer.SHADED))
 * ```
 */
class Relief(val map: Heightmap, val style: ReliefStyle = ReliefStyle(), ao: FloatArray? = null) {
    private val w = map.width
    private val h = map.height
    private val surface = FloatArray(w * h) { (max(map.data[it].toDouble(), map.seaLevel) * style.zScale).toFloat() }
    private val top = surface.max()

    // the unit vector toward the sun, in plate coordinates (x right, y down = south, z up)
    private val az = Math.toRadians(style.sunAzimuth)
    private val alt = Math.toRadians(style.sunAltitude)
    private val sun = doubleArrayOf(sin(az) * cos(alt), -cos(az) * cos(alt), sin(alt))

    private fun s(i: Int, j: Int) = surface[j.coerceIn(0, h - 1) * w + i.coerceIn(0, w - 1)]

    private fun s(x: Double, y: Double): Double {
        if (x < 0 || y < 0 || x > w - 1.0 || y > h - 1.0) return Double.NaN
        val i = min(x.toInt(), w - 2)
        val j = min(y.toInt(), h - 2)
        val u = x - i
        val v = y - j
        return (s(i, j) * (1 - u) + s(i + 1, j) * u) * (1 - v) + (s(i, j + 1) * (1 - u) + s(i + 1, j + 1) * u) * v
    }

    /** Slope light, `0..1`: the cosine between each cell's surface normal and the sun. */
    val lambert: FloatArray by lazy {
        parallelFill(w, h) { k ->
            val i = k % w
            val j = k / w
            val gx = (s(i + 1, j) - s(i - 1, j)) / 2.0
            val gy = (s(i, j + 1) - s(i, j - 1)) / 2.0
            val n = sqrt(gx * gx + gy * gy + 1.0)
            ((-gx * sun[0] - gy * sun[1] + sun[2]) / n).coerceIn(0.0, 1.0).toFloat()
        }
    }

    /**
     * The steepest elevation angle (radians) of the skyline seen from cell ([i], [j]) along the
     * direction ([dx], [dy]) (a unit step), up to [maxDistance] grid units. Stops early once even
     * the highest point of the map could no longer beat the skyline so far or rise above [stopAbove].
     */
    private fun horizon(i: Int, j: Int, dx: Double, dy: Double, maxDistance: Double, stopAbove: Double): Double {
        val h0 = s(i, j)
        var best = -PI / 2
        var bestTan = Double.NEGATIVE_INFINITY
        val stopTan = tan(stopAbove)
        var t = 1.0
        while (t <= maxDistance) {
            val hh = s(i + dx * t, j + dy * t)
            if (hh.isNaN()) break
            val tn = (hh - h0) / t
            if (tn > bestTan) { bestTan = tn; best = atan(tn) }
            if ((top - h0) / t < max(bestTan, stopTan)) break
            t += 1.0
        }
        return best
    }

    /**
     * Cast shadows, `0..1` (1 lit): for each cell the skyline toward the sun, compared with the
     * sun's disc. The march stops when no point of the map could rise above the sun's upper edge.
     */
    val shadows: FloatArray by lazy {
        val dx = sin(az)
        val dy = -cos(az)
        val r = Math.toRadians(style.sunSize / 2.0)
        val far = hypotOf(w, h)
        parallelFill(w, h) { k ->
            val hz = horizon(k % w, k / w, dx, dy, far, alt + r)
            if (r <= 0.0) (if (hz < alt) 1f else 0f)
            else ((alt + r - hz) / (2 * r)).coerceIn(0.0, 1.0).toFloat()
        }
    }

    /**
     * Ambient occlusion, `0..1` (1 sees the whole sky): the sky above the skyline in
     * [ReliefStyle.aoDirections] directions out to [ReliefStyle.aoRadius], averaged as `1 − sin(horizon)`.
     */
    val ambientOcclusion: FloatArray by lazy {
        ao ?: run {
            val n = max(1, style.aoDirections)
            val dirs = Array(n) { d -> (2 * PI * d / n).let { doubleArrayOf(cos(it), sin(it)) } }
            parallelFill(w, h) { k ->
                var sky = 0.0
                for (d in dirs) {
                    val hz = horizon(k % w, k / w, d[0], d[1], style.aoRadius, -PI / 2).coerceAtLeast(0.0)
                    sky += 1.0 - sin(hz)
                }
                (sky / n).toFloat()
            }
        }
    }

    /** The same map under a different sun, keeping this relief's ambient occlusion. */
    fun withSun(azimuth: Double, altitude: Double = style.sunAltitude): Relief =
        Relief(map, style.copy(sunAzimuth = azimuth, sunAltitude = altitude), ambientOcclusion)

    /** The combined light of cell [k], `0..1`. */
    fun light(k: Int): Double {
        val direct = lambert[k] * (1.0 - style.shadowStrength * (1.0 - shadows[k]))
        val sky = 1.0 - style.aoStrength * (1.0 - ambientOcclusion[k])
        return ((style.ambient + (1.0 - style.ambient) * direct) * sky).coerceIn(0.0, 1.0)
    }

    /** The colour (ARGB) of cell [k] in [layer]. */
    fun argb(k: Int, layer: ReliefLayer = ReliefLayer.SHADED): Int = when (layer) {
        ReliefLayer.LAMBERT -> grey(lambert[k].toDouble())
        ReliefLayer.SHADOWS -> grey(shadows[k].toDouble())
        ReliefLayer.AMBIENT_OCCLUSION -> grey(ambientOcclusion[k].toDouble())
        ReliefLayer.LIGHT -> grey(light(k))
        ReliefLayer.SHADED -> shaded(k)
    }

    // hypsometric colour from height, then a warm sun and a cool shade: the Swiss (Imhof) look, where
    // lit slopes turn yellow and shadow turns blue-grey instead of only darker
    private fun shaded(k: Int): Int {
        val hgt = map.data[k].toDouble()
        val base = if (hgt <= map.seaLevel) SEA else {
            val t = ((hgt - map.seaLevel) / max(1e-9, 1.0 - map.seaLevel)).coerceIn(0.0, 1.0)
            ramp(t)
        }
        val l = if (hgt <= map.seaLevel) 0.85 + 0.15 * light(k) else light(k)
        val warm = l * l
        val r = base[0] * (0.18 + 0.95 * l) + 0.10 * warm
        val g = base[1] * (0.20 + 0.92 * l) + 0.07 * warm
        val b = base[2] * (0.32 + 0.75 * l) + 0.02 * warm
        return argb(r, g, b)
    }

    // the combined light per sample, kept so every pixel of an image can interpolate it
    private val lightField: FloatArray by lazy { parallelFill(w, h) { light(it).toFloat() } }

    /**
     * The relief as an image, [pixelsPerSample] pixels to a grid unit, with [lines] (in grid units:
     * an engraving, [projected] geography) drawn over it by Field's own FLine renderer.
     *
     * Every pixel is worked out where it falls: the light passes are interpolated bilinearly
     * between samples, the colour comes from the interpolated height, and the coast is antialiased
     * by how far the pixel is from the height's zero crossing (height above the sea over the
     * slope, in pixels), so land meets sea along a smooth line instead of cell by cell.
     * [perCell] instead colours whole samples and blends the colours, which is how this function
     * worked before 2026-12-06 and gives a stair-stepped coast; it is kept for comparison.
     */
    fun image(layer: ReliefLayer = ReliefLayer.SHADED, pixelsPerSample: Double = 1.0, lines: List<FLine> = emptyList(), perCell: Boolean = false): RasterImage {
        val iw = max(2, (w * pixelsPerSample).roundToInt())
        val ih = max(2, (h * pixelsPerSample).roundToInt())
        val px = IntArray(iw * ih)
        if (perCell) {
            val cells = IntArray(w * h) { argb(it, layer) }
            for (p in px.indices) {
                val x = ((p % iw) + 0.5) / pixelsPerSample - 0.5
                val y = ((p / iw) + 0.5) / pixelsPerSample - 0.5
                px[p] = bilinearArgb(cells, w, h, x, y)
            }
        } else {
            val field = when (layer) {
                ReliefLayer.LAMBERT -> lambert
                ReliefLayer.SHADOWS -> shadows
                ReliefLayer.AMBIENT_OCCLUSION -> ambientOcclusion
                ReliefLayer.LIGHT, ReliefLayer.SHADED -> lightField
            }
            java.util.stream.IntStream.range(0, ih).parallel().forEach { j ->
                val y = (j + 0.5) / pixelsPerSample - 0.5
                for (i in 0 until iw) {
                    val x = (i + 0.5) / pixelsPerSample - 0.5
                    val l = bilinear(field, w, h, x, y)
                    px[j * iw + i] = if (layer == ReliefLayer.SHADED) shadedAt(x, y, l, pixelsPerSample) else grey(l)
                }
            }
        }
        return if (lines.isEmpty()) RasterImage(px, iw, ih) else overlay(RasterImage(px, iw, ih), lines, pixelsPerSample)
    }

    // the colour at grid point (x, y) under light l, with the coast antialiased over one pixel
    private fun shadedAt(x: Double, y: Double, l: Double, pixelsPerSample: Double): Int {
        val hgt = map.at(x, y)
        val g = map.gradient(x, y)
        val slope = max(1e-6, sqrt((g.x * g.x + g.y * g.y).toDouble()))
        val land = (0.5 + (hgt - map.seaLevel) / slope * pixelsPerSample).coerceIn(0.0, 1.0)
        val t = ((hgt - map.seaLevel) / max(1e-9, 1.0 - map.seaLevel)).coerceIn(0.0, 1.0)
        val ground = ramp(t)
        val ls = 0.85 + 0.15 * l
        val warm = l * l
        val r = (ground[0] * (0.18 + 0.95 * l) + 0.10 * warm) * land + SEA[0] * (0.18 + 0.95 * ls) * (1 - land)
        val gg = (ground[1] * (0.20 + 0.92 * l) + 0.07 * warm) * land + SEA[1] * (0.20 + 0.92 * ls) * (1 - land)
        val b = (ground[2] * (0.32 + 0.75 * l) + 0.02 * warm) * land + SEA[2] * (0.32 + 0.75 * ls) * (1 - land)
        return argb(r, gg, b)
    }

    /** Each pass of the last [image]'s inputs computed, timed: `"lambert 3 ms, shadows 40 ms, ..."`. */
    fun timings(): String {
        fun t(name: String, f: () -> Any) = System.nanoTime().let { t0 -> f(); "$name ${(System.nanoTime() - t0) / 1_000_000} ms" }
        return listOf(t("lambert") { lambert }, t("shadows") { shadows }, t("ambient occlusion") { ambientOcclusion }).joinToString(", ")
    }
}

/**
 * [lines] (in grid units) drawn over [image] by Field's FLine renderer (Skia), scaled by [scale]
 * pixels to a grid unit, antialiased. Grid point (x, y) lands on the centre of the pixel that shows
 * that sample.
 */
fun overlay(image: RasterImage, lines: List<FLine>, scale: Double = 1.0): RasterImage {
    val w = image.width
    val h = image.height
    val bytes = ByteArray(w * h * 4)
    for (k in 0 until w * h) {
        val c = image.pixels[k]
        bytes[4 * k] = (c and 255).toByte()
        bytes[4 * k + 1] = ((c shr 8) and 255).toByte()
        bytes[4 * k + 2] = ((c shr 16) and 255).toByte()
        bytes[4 * k + 3] = ((c ushr 24) and 255).toByte()
    }
    val surface = Surface.makeRasterN32Premul(w, h)
    val bitmap = Bitmap()
    try {
        val canvas = surface.canvas
        Image.makeRaster(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.PREMUL), bytes, w * 4).use { canvas.drawImage(it, 0f, 0f) }
        val off = (0.5 * scale).toFloat()
        canvas.save()
        canvas.concat(Matrix33.makeTranslate(off, off).makeConcat(Matrix33.makeScale(scale.toFloat())))
        lines.forEach { outputTo(it, canvas, antiAlias = true) }
        canvas.restore()
        bitmap.allocPixels(ImageInfo.makeN32Premul(w, h))
        check(surface.readPixels(bitmap, 0, 0)) { "Skia declined to read the relief back" }
        return RasterImage(IntArray(w * h) { bitmap.getColor(it % w, it / w) }, w, h)
    } finally {
        runCatching { bitmap.close() }
        runCatching { surface.close() }
    }
}

/**
 * This picture shrunk to [width] pixels wide, keeping its aspect, each new pixel the average of the
 * source pixels under it (a box filter, so fine hachures thin out rather than alias). A picture
 * already no wider than [width] comes back as it is. Shrink a whole-island picture before
 * `showImage`: at zoom 11 it is thousands of pixels across, and an output panel is about 900.
 */
fun RasterImage.scaledTo(width: Int): RasterImage {
    if (width >= this.width) return this
    val height = maxOf(1, (this.height.toLong() * width / this.width).toInt())
    val out = IntArray(width * height)
    for (j in 0 until height) {
        val y0 = j * this.height / height
        val y1 = maxOf(y0 + 1, (j + 1) * this.height / height)
        for (i in 0 until width) {
            val x0 = i * this.width / width
            val x1 = maxOf(x0 + 1, (i + 1) * this.width / width)
            var a = 0L; var r = 0L; var g = 0L; var b = 0L
            for (y in y0 until y1) for (x in x0 until x1) {
                val p = pixels[y * this.width + x]
                a += (p ushr 24) and 255; r += (p shr 16) and 255; g += (p shr 8) and 255; b += p and 255
            }
            val n = (y1 - y0).toLong() * (x1 - x0)
            out[j * width + i] = ((a / n).toInt() shl 24) or ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (b / n).toInt()
        }
    }
    return RasterImage(out, width, height)
}

/**
 * [images] side by side, [gap] pixels apart on [background] (ARGB), tops aligned: one picture for
 * comparing layers.
 */
fun besides(vararg images: RasterImage, gap: Int = 12, background: Int = 0xFFF4EEDF.toInt()): RasterImage {
    val w = images.sumOf { it.width } + gap * (images.size - 1)
    val h = images.maxOf { it.height }
    val out = IntArray(w * h) { background }
    var x0 = 0
    for (im in images) {
        for (j in 0 until im.height) System.arraycopy(im.pixels, j * im.width, out, j * w + x0, im.width)
        x0 += im.width + gap
    }
    return RasterImage(out, w, h)
}

// a w x h grid of floats, rows filled in parallel: every pass here is independent per sample
private inline fun parallelFill(w: Int, h: Int, crossinline f: (Int) -> Float): FloatArray {
    val out = FloatArray(w * h)
    java.util.stream.IntStream.range(0, h).parallel().forEach { j -> for (i in 0 until w) out[j * w + i] = f(j * w + i) }
    return out
}

private fun bilinear(a: FloatArray, w: Int, h: Int, x: Double, y: Double): Double {
    val cx = x.coerceIn(0.0, w - 1.0)
    val cy = y.coerceIn(0.0, h - 1.0)
    val i = min(cx.toInt(), w - 2)
    val j = min(cy.toInt(), h - 2)
    val u = cx - i
    val v = cy - j
    return (a[j * w + i] * (1 - u) + a[j * w + i + 1] * u) * (1 - v) + (a[(j + 1) * w + i] * (1 - u) + a[(j + 1) * w + i + 1] * u) * v
}

private fun hypotOf(w: Int, h: Int) = sqrt((w * w + h * h).toDouble())

private val SEA = doubleArrayOf(0.62, 0.74, 0.80)

// lowland green through olive and tan to pale rock, the hypsometric ramp of a relief map
private val RAMP = arrayOf(
    doubleArrayOf(0.55, 0.70, 0.47),
    doubleArrayOf(0.72, 0.76, 0.52),
    doubleArrayOf(0.84, 0.77, 0.57),
    doubleArrayOf(0.80, 0.68, 0.55),
    doubleArrayOf(0.90, 0.88, 0.85),
)

private fun ramp(t: Double): DoubleArray {
    val f = t * (RAMP.size - 1)
    val i = min(f.toInt(), RAMP.size - 2)
    val u = f - i
    return DoubleArray(3) { RAMP[i][it] * (1 - u) + RAMP[i + 1][it] * u }
}

private fun argb(r: Double, g: Double, b: Double): Int {
    fun ch(v: Double) = (v.coerceIn(0.0, 1.0) * 255 + 0.5).toInt()
    return (255 shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
}

private fun grey(v: Double) = argb(v, v, v)

private fun bilinearArgb(c: IntArray, w: Int, h: Int, x: Double, y: Double): Int {
    val cx = x.coerceIn(0.0, w - 1.0)
    val cy = y.coerceIn(0.0, h - 1.0)
    val i = min(cx.toInt(), w - 2)
    val j = min(cy.toInt(), h - 2)
    val u = cx - i
    val v = cy - j
    fun ch(p: Int, s: Int) = ((p shr s) and 255).toDouble()
    var out = 255 shl 24
    for (s in intArrayOf(16, 8, 0)) {
        val a = ch(c[j * w + i], s) * (1 - u) + ch(c[j * w + i + 1], s) * u
        val b = ch(c[(j + 1) * w + i], s) * (1 - u) + ch(c[(j + 1) * w + i + 1], s) * u
        out = out or ((a * (1 - v) + b * v + 0.5).toInt().coerceIn(0, 255) shl s)
    }
    return out
}

/**
 * This map as a solid block for the 3D view: the surface on top, walls dropped [base] grid units
 * below the sea, and a floor, built by [reliefMesh] so it is watertight. Grid point (x, y) of the
 * plate goes to (x − (width − 1)/2, height × [zScale], y − (height − 1)/2): centred on the origin,
 * height up (+y), north toward −z. The sea is held flat at sea level, which is y = 0.
 * [step] keeps every [step]th sample each way.
 *
 * Texture it with [Relief.image]: a top vertex at world (x, z) samples the image at
 * u = x / (width − 1) + 0.5, v = z / (height − 1) + 0.5.
 */
fun Heightmap.reliefBlock(zScale: Double, base: Double = 6.0, step: Int = 1): TriMesh {
    require(step >= 1 && base > 0.0) { "step must be >= 1 and base > 0, got $step and $base" }
    val w = width - 1.0
    val d = height - 1.0
    return reliefMesh(max(1, (width - 1) / step), max(1, (height - 1) / step), w, d, -base) { x, z ->
        ((max(at(x + w / 2, z + d / 2), seaLevel) - seaLevel) * zScale).toFloat()
    }
}

/**
 * The image as tightly packed RGBA bytes in a direct buffer, ready for a texture
 * (`LoadedTexture.fromRawRGBA`, `StreamingTexture`). Pass [into] (the same size) to refill a
 * buffer a texture already reads from.
 */
fun RasterImage.rgba(into: ByteBuffer? = null): ByteBuffer {
    val buf = into ?: ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder())
    require(buf.capacity() >= width * height * 4) { "the buffer holds ${buf.capacity()} bytes, the image needs ${width * height * 4}" }
    for (k in 0 until width * height) {
        val c = pixels[k]
        buf.put(4 * k, ((c shr 16) and 255).toByte())
        buf.put(4 * k + 1, ((c shr 8) and 255).toByte())
        buf.put(4 * k + 2, (c and 255).toByte())
        buf.put(4 * k + 3, ((c ushr 24) and 255).toByte())
    }
    return buf
}
