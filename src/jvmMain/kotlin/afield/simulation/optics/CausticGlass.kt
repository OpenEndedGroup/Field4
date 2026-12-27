@file:afield.runtime.completion.CompletionCategory("Simulation")

package afield.simulation.optics

import afield.geometry.mesh.TriMesh
import afield.geometry.mesh.reliefMesh
import afield.geometry.mesh.saveStl
import afield.geometry.spatial.Density
import afield.geometry.spatial.DensityTransport
import afield.geometry.spatial.parallelRows
import afield.geometry.spatial.transportDensity
import afield.math.linalg.Vec3
import afield.media.image.Img
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * A pane of clear glass that throws a picture.
 *
 * One face is flat and the other rises and falls in broad, smooth slopes: roughly 8 to 14 mm of
 * relief on a pane 100 mm wide with the wall 200 mm away, and more for a nearer wall. Light goes in through the flat face, and the slopes
 * bend it so that on a wall at the right distance it gathers into a chosen picture: bright where the
 * glass has steered a lot of light, dark where it has steered it away. Nothing is absorbed, so the
 * picture is made of all the light that fell on the pane except the 8% or so its two faces reflect. Swimming pools do this by accident; designing
 * the surface is known as *caustic design*. [causticGlass] makes one.
 *
 * #### Frame and units
 *
 * Millimetres, though any unit works as long as every length uses it. The pane is centred on the z axis with +x right and +y up. The flat
 * face is the plane `z = 0`, the light travels toward −z, the rippled face is at `z = −`(thickness), and the wall is the
 * plane `z = −`[distance]. Someone standing on the light's side sees the picture the right way round.
 *
 * #### Method
 *
 * 1. [transportDensity] says where on the wall the light from each place on the pane should go.
 * 2. Snell's law gives the one surface slope that sends it there, from the light's direction inside
 *    the glass and the direction it must leave in.
 * 3. Those slopes are integrated into heights by least squares, and since a height changes where the
 *    ray starts from, steps 2 and 3 repeat.
 * 4. No surface has exactly the slopes asked for: bending is not quite proportional to slope, so they
 *    do not quite fit together. The landing points are therefore slightly off, smoothly, and the
 *    picture asked of step 1 is changed by just as much the other way. [refinements] counts these rounds.
 */
class CausticGlass internal constructor(
    /** The closed pane, wound outward, ready for [saveStl], a renderer or [traceLight]. */
    val mesh: TriMesh,
    /** Thickness of the glass at each point of the grid, row 0 at the top. */
    val thickness: Img,
    /** Width of the pane. */
    val width: Double,
    /** Height of the pane. */
    val height: Double,
    /** From the flat face to the wall the picture is in focus on. */
    val distance: Double,
    /** Refractive index the glass was designed for. */
    val index: Double,
    /** The light it was designed for. */
    val light: LightSource,
    /** Width of the picture on the wall. */
    val pictureWidth: Double,
    /** Height of the picture on the wall. */
    val pictureHeight: Double,
    /** Where the centre of the picture is on the wall, across. */
    val pictureX: Double,
    /** Where the centre of the picture is on the wall, up. */
    val pictureY: Double,
    /** Brightness the picture should have on the wall, 1 being the light that falls on the pane. */
    val target: Img,
    /** The transport map behind the last round. */
    val transport: DensityTransport,
    /**
     * How far the picture is from [target] by the design's own reckoning, before each round of
     * correction and after the last: the root-mean-square relative error in brightness. It covers only
     * what the correction can see; [shine] is the independent check.
     */
    val refinements: List<Double>,
) {
    private val rippled = 2 * (thickness.width - 1) * (thickness.height - 1)
    private val sides = 4 * (thickness.width - 1 + thickness.height - 1)

    /** Whether triangle [t] of the [mesh] belongs to one of the four narrow sides of the pane. */
    fun isEdge(t: Int): Boolean = t in rippled until rippled + sides

    /** How deep the ripples are: the thickest place less the thinnest. */
    val relief: Double = (thickness.max() - thickness.min()).toDouble()

    /** The steepest slope anywhere on the rippled face, in degrees. */
    val steepest: Double = run {
        var s = 0.0
        val dx = width / (thickness.width - 1)
        val dy = height / (thickness.height - 1)
        for (j in 0 until thickness.height - 1) for (i in 0 until thickness.width - 1) {
            val a = thickness.at(i, j).toDouble()
            val u = (thickness.at(i + 1, j) - a) / dx
            val v = (thickness.at(i, j + 1) - a) / dy
            s = max(s, u * u + v * v)
        }
        atan(sqrt(s)) * 180 / PI
    }

    /**
     * Shines the light through the finished [mesh], ray by ray, with [traceLight]. The pane is traced as
     * the flat triangles it is made of; nothing from the design is reused.
     *
     * Light that leans or spreads meets the narrow sides of the pane from inside, reflects off them and
     * draws bright streaks across the picture. A real pane has its edges painted black to stop that,
     * and so does this one unless [blackEdges] is false.
     */
    fun shine(
        rays: Int = 2_000_000,
        spread: Double = 0.0,
        light: LightSource = this.light,
        index: Double = this.index,
        reflection: Boolean = true,
        blackEdges: Boolean = true,
    ): LightBeam = traceLight(mesh, light, index, rays, spread, reflection, black = if (blackEdges) ::isEdge else null)

    /**
     * What a wall at [distance] shows, traced through the finished mesh. [margin] is how much wall to
     * show around the picture, as a fraction of its width.
     */
    fun picture(
        distance: Double = this.distance,
        pixels: Int = 256,
        margin: Double = 0.0,
        beam: LightBeam = shine(),
    ): Img = beam.onWall(
        distance, pictureWidth * (1 + 2 * margin), pictureHeight + 2 * margin * pictureWidth, pixels, pictureX, pictureY,
    )

    /** Writes the pane as a binary STL, in millimetres. */
    fun saveStl(file: File) = mesh.saveStl(file)

    /** The numbers someone making it would want. */
    override fun toString(): String =
        "CausticGlass(%.4g x %.4g, %.3g to %.3g thick, relief %.3g, steepest %.1f°, wall at %.4g, picture %.4g x %.4g, %d triangles)"
            .format(width, height, thickness.min(), thickness.max(), relief, steepest, distance, pictureWidth, pictureHeight, mesh.triangleCount)
}

/**
 * Designs a pane of glass that throws [picture] on a wall.
 *
 * ```kotlin
 * val glass = causticGlass(imgFromFile("face.jpg"))   // 100 mm wide, for a wall 200 mm away
 * glass.picture()                                      // the light on the wall, traced through the mesh
 * glass.saveStl(file("face.stl"))
 * ```
 *
 * [picture] is brightness, by its luma, and the wall cannot show less than the [black] floor. A
 * photograph's numbers are gamma-encoded: pass `photo.toLinear()` to have the light match what the
 * photograph shows on a screen.
 *
 * @param width width of the pane in millimetres; its height follows from the picture's shape.
 * @param distance from the flat face to the wall. Further away the ripples get shallower, and the size
 *   of the light source blurs the picture more: the sun blurs it by about 1/108 of the distance.
 * @param index refractive index: 1.49 for acrylic, 1.52 for window glass.
 * @param thickness of the pane at its thinnest.
 * @param resolution points across the pane. The picture is resized to match.
 * @param light the light it is for.
 * @param pictureWidth width of the picture on the wall. By default as wide as the pane's own patch of
 *   light would be if it were flat.
 * @param black how much even light is left in the picture, as a fraction of its mean.
 * @param refinements how many times to correct for the bending not being proportional to the slope.
 */
fun causticGlass(
    picture: Img,
    width: Double = 100.0,
    distance: Double = 200.0,
    index: Double = 1.49,
    thickness: Double = 5.0,
    resolution: Int = 256,
    light: LightSource = LightSource.Parallel(),
    pictureWidth: Double? = null,
    black: Double = 0.05,
    refinements: Int = 3,
): CausticGlass {
    require(resolution >= 8) { "resolution must be at least 8, got $resolution" }
    require(width > 0 && thickness > 0) { "the pane needs a positive width and thickness" }
    require(distance > thickness) { "the wall is inside the glass: distance $distance, thickness $thickness" }
    require(index > 1.0) { "glass must have an index above 1 to bend light, got $index" }
    require(refinements >= 0) { "refinements must not be negative" }
    val rows = max(8, Math.round(resolution.toDouble() * picture.height / picture.width).toInt())
    return CausticDesign(
        picture, width, width * picture.height / picture.width, distance, index, thickness, resolution, rows, light, pictureWidth, black,
    ).run(refinements)
}

/**
 * The working of [causticGlass]. Internally `u` runs right, `v` down and `w` along the light, so the
 * rows of every grid match the rows of the picture; only the finished mesh is in the world's frame.
 */
private class CausticDesign(
    picture: Img,
    private val width: Double,
    private val height: Double,
    private val distance: Double,
    private val index: Double,
    private val thin: Double,
    private val n: Int,
    private val m: Int,
    private val light: LightSource,
    pictureWidth: Double?,
    black: Double,
) {
    private val du = width / (n - 1)
    private val dv = height / (m - 1)
    private val wanted = Density.of(picture, black).let { it.resampled(minOf(n, it.w), minOf(m, it.h)) }
    private val heights = DoubleArray(n * m) { thin }

    private val spread = if (light is LightSource.Point) (light.z + distance) / light.z else 1.0
    private val wallW = pictureWidth ?: (width * spread)
    private val wallH = wallW * height / width
    private val wallU: Double
    private val wallV: Double

    init {
        require(wallW > 0) { "pictureWidth must be positive" }
        // the picture is centred where the middle of a flat pane would send its light
        val r = DoubleArray(6)
        inside(0.0, 0.0, thin, r)
        wallU = land(0.0, 0.0, thin, r, 0.0, 0.0)[0]
        wallV = land(0.0, 0.0, thin, r, 0.0, 0.0)[1]
    }

    /**
     * The ray inside the glass that reaches (u, v, w): its unit direction to `out[0..2]`, and where it
     * came in through the flat face to `out[3..4]`.
     */
    private fun inside(u: Double, v: Double, w: Double, out: DoubleArray) {
        when (light) {
            is LightSource.Parallel -> {
                val tu = tan(light.right * PI / 180)
                val tv = -tan(light.up * PI / 180)
                val l = sqrt(tu * tu + tv * tv + 1)
                out[0] = tu / l / index
                out[1] = tv / l / index
            }
            is LightSource.Point -> {
                // Snell at the flat face, in the plane through the lamp and the point: find where it enters
                val ru = u - light.x
                val rv = v + light.y
                val r = sqrt(ru * ru + rv * rv)
                var a = r * light.z / (light.z + w / index)
                repeat(6) {
                    val la = sqrt(a * a + light.z * light.z)
                    val lb = sqrt((r - a) * (r - a) + w * w)
                    val f = a / la - index * (r - a) / lb
                    val d = light.z * light.z / (la * la * la) + index * w * w / (lb * lb * lb)
                    a -= f / d
                }
                val s = a / sqrt(a * a + light.z * light.z) / index
                out[0] = if (r > 0) s * ru / r else 0.0
                out[1] = if (r > 0) s * rv / r else 0.0
            }
        }
        out[2] = sqrt(1 - out[0] * out[0] - out[1] * out[1])
        out[3] = u - w * out[0] / out[2]
        out[4] = v - w * out[1] / out[2]
    }

    /** Slopes that send the ray [i] at (u, v, w) to (pu, pv) on the wall. */
    private fun slopes(u: Double, v: Double, w: Double, i: DoubleArray, pu: Double, pv: Double, out: DoubleArray) {
        var ou = pu - u
        var ov = pv - v
        var ow = distance - w
        val l = sqrt(ou * ou + ov * ov + ow * ow)
        ou /= l; ov /= l; ow /= l
        val nw = index * i[2] - ow
        // glass can turn light by no more than the angle whose cosine is 1/index
        require(nw > 0 && index * (i[0] * ou + i[1] * ov + i[2] * ow) > 1) {
            "the light would have to turn too sharply to reach the picture. Move the wall further away " +
                "(distance = $distance), or make pictureWidth closer to the pane's width."
        }
        out[0] = -(index * i[0] - ou) / nw
        out[1] = -(index * i[1] - ov) / nw
    }

    /** Where the ray [i] leaving (u, v, w) through a surface with slopes (su, sv) meets the wall. */
    private fun land(u: Double, v: Double, w: Double, i: DoubleArray, su: Double, sv: Double): DoubleArray {
        val l = sqrt(su * su + sv * sv + 1)
        val nu = -su / l
        val nv = -sv / l
        val nw = 1 / l
        val c = i[0] * nu + i[1] * nv + i[2] * nw
        val k = 1 - index * index * (1 - c * c)
        if (k < 0) return doubleArrayOf(Double.NaN, Double.NaN)
        val q = sqrt(k) - index * c
        val ou = index * i[0] + q * nu
        val ov = index * i[1] + q * nv
        val ow = index * i[2] + q * nw
        val t = (distance - w) / ow
        return doubleArrayOf(u + ou * t, v + ov * t)
    }

    /** How brightly each part of a flat pane is lit, for a lamp that is not at infinity. */
    private fun arriving(): Img? {
        val lamp = light as? LightSource.Point ?: return null
        fun entry(u: Double, v: Double): DoubleArray = DoubleArray(6).also { inside(u, v, thin, it) }
        return Img(n, m, 1, FloatArray(n * m) {
            val u = ((it % n) + 0.5) * width / n - width / 2
            val v = ((it / n) + 0.5) * height / m - height / 2
            val e = entry(u, v)
            val h = width * 1e-4
            val a = entry(u + h, v)
            val b = entry(u, v + h)
            val stretch = ((a[3] - e[3]) * (b[4] - e[4]) - (a[4] - e[4]) * (b[3] - e[3])) / (h * h)
            val ru = e[3] - lamp.x
            val rv = e[4] + lamp.y
            val r2 = (ru * ru + rv * rv) / (lamp.z * lamp.z) + 1
            (stretch / (r2 * sqrt(r2))).toFloat()
        })
    }

    fun run(rounds: Int): CausticGlass {
        val from = arriving()
        val errors = ArrayList<Double>()
        var ask = wanted.v
        var map = transport(ask, from, null)
        repeat(3) { shape(map) }
        for (round in 0 until rounds) {
            val next = corrected(map, landingError(map))
            errors.add(mismatch(ask, next))
            ask = next
            map = transport(ask, from, map)
            repeat(2) { shape(map) }
        }
        errors.add(mismatch(ask, corrected(map, landingError(map))))

        val unit = width * height / (wallW * wallH) * (from?.data?.average() ?: 1.0)
        val target = Img(wanted.w, wanted.h, 1, FloatArray(wanted.v.size) { (wanted.v[it] * unit).toFloat() })
        return CausticGlass(
            mesh(), Img(n, m, 1, FloatArray(n * m) { heights[it].toFloat() }), width, height, distance, index, light,
            wallW, wallH, wallU, -wallV, target, map, errors,
        )
    }

    /** Root-mean-square relative error of the brightness on the wall, before asking for [next]. */
    private fun mismatch(ask: DoubleArray, next: DoubleArray): Double =
        sqrt(ask.indices.sumOf { (ask[it] / next[it] - 1) * (ask[it] / next[it] - 1) } / ask.size)

    private fun transport(ask: DoubleArray, from: Img?, near: DensityTransport?) = transportDensity(
        Img(wanted.w, wanted.h, 1, FloatArray(ask.size) { ask[it].toFloat() }), from,
        floor = 1e-6, fromWidth = width, fromHeight = height, toWidth = wallW, toHeight = wallH, near = near,
    )

    /** One round of steps 2 and 3: the slopes the map asks for, and the heights that best have them. */
    private fun shape(map: DensityTransport) {
        val across = DoubleArray(n * m) // slope from (i, j) to (i+1, j)
        val down = DoubleArray(n * m) // slope from (i, j) to (i, j+1)
        parallelRows(m) { j ->
            val at = DoubleArray(2)
            val work = DoubleArray(5)
            val ray = DoubleArray(6)
            val s = DoubleArray(2)
            for (kind in 0..1) for (i in 0 until n) {
                if (if (kind == 0) i == n - 1 else j == m - 1) continue
                val k = j * n + i
                val pu = (if (kind == 0) i + 0.5 else i.toDouble()) * du
                val pv = (if (kind == 0) j.toDouble() else j + 0.5) * dv
                if (i == 0) { at[0] = pu * wallW / width; at[1] = pv * wallH / height }
                map.toTarget(pu, pv, at, work)
                val w = (heights[k] + heights[if (kind == 0) k + 1 else k + n]) / 2
                val u = pu - width / 2
                val v = pv - height / 2
                inside(u, v, w, ray)
                slopes(u, v, w, ray, at[0] - wallW / 2 + wallU, at[1] - wallH / 2 + wallV, s)
                if (kind == 0) across[k] = s[0] else down[k] = s[1]
            }
        }
        integrate(across, down)
        wantAcross = across
        wantDown = down
    }

    private var wantAcross = DoubleArray(0)
    private var wantDown = DoubleArray(0)

    /**
     * Heights whose differences along the grid are closest to the given slopes: a Poisson equation on
     * the grid's edges. Cosines are its exact solutions, so it is solved in one go in that basis.
     */
    private fun integrate(across: DoubleArray, down: DoubleArray) {
        val r = DoubleArray(n * m)
        for (j in 0 until m) for (i in 0 until n) {
            val k = j * n + i
            if (i < n - 1) r[k] += across[k] / du
            if (i > 0) r[k] -= across[k - 1] / du
            if (j < m - 1) r[k] += down[k] / dv
            if (j > 0) r[k] -= down[k - n] / dv
        }
        val cu = cosines(n)
        val cv = cosines(m)
        val spectrum = separable(r, cu, cv, forward = true)
        for (q in 0 until m) for (p in 0 until n) {
            val a = 2 * sin(PI * p / (2 * n)) / du
            val b = 2 * sin(PI * q / (2 * m)) / dv
            spectrum[q * n + p] = if (p == 0 && q == 0) 0.0 else -spectrum[q * n + p] / (a * a + b * b)
        }
        val h = separable(spectrum, cu, cv, forward = false)
        val lift = thin - h.min()
        for (k in h.indices) heights[k] = h[k] + lift
    }

    /** Orthonormal cosines: row `p` of the result is the `p`-th one, sampled at `size` points. */
    private fun cosines(size: Int) = Array(size) { p ->
        val a = sqrt((if (p == 0) 1.0 else 2.0) / size)
        DoubleArray(size) { a * cos(PI * p * (it + 0.5) / size) }
    }

    /** The cosine transform of a grid ([forward]) or its inverse, one direction and then the other. */
    private fun separable(x: DoubleArray, cu: Array<DoubleArray>, cv: Array<DoubleArray>, forward: Boolean): DoubleArray {
        val half = DoubleArray(n * m)
        parallelRows(m) { j ->
            for (p in 0 until n) {
                var s = 0.0
                if (forward) {
                    val c = cu[p]
                    for (i in 0 until n) s += c[i] * x[j * n + i]
                    half[j * n + p] = s
                } else {
                    val v = x[j * n + p]
                    val c = cu[p]
                    for (i in 0 until n) half[j * n + i] += v * c[i]
                }
            }
        }
        val out = DoubleArray(n * m)
        parallelRows(m) { j ->
            for (q in 0 until m) {
                val c = if (forward) cv[j][q] else cv[q][j]
                for (i in 0 until n) out[j * n + i] += c * half[q * n + i]
            }
        }
        return out
    }

    /**
     * How far, on the wall, the light through the middle of each cell lands from where the map wants it.
     * It is the difference between landing with the slopes the surface has and with the slopes asked for,
     * averaged over the cell alike, so what is left is only what could not be integrated. Pairs (u, v).
     */
    private fun landingError(map: DensityTransport): DoubleArray {
        val out = DoubleArray((n - 1) * (m - 1) * 2)
        parallelRows(m - 1) { j ->
            val ray = DoubleArray(6)
            for (i in 0 until n - 1) {
                val k = j * n + i
                val u = (i + 0.5) * du - width / 2
                val v = (j + 0.5) * dv - height / 2
                val w = (heights[k] + heights[k + 1] + heights[k + n] + heights[k + n + 1]) / 4
                inside(u, v, w, ray)
                val has = land(
                    u, v, w, ray,
                    (heights[k + 1] - heights[k] + heights[k + n + 1] - heights[k + n]) / (2 * du),
                    (heights[k + n] - heights[k] + heights[k + n + 1] - heights[k + 1]) / (2 * dv),
                )
                val wants = land(
                    u, v, w, ray, (wantAcross[k] + wantAcross[k + n]) / 2, (wantDown[k] + wantDown[k + 1]) / 2,
                )
                val o = (j * (n - 1) + i) * 2
                out[o] = has[0] - wants[0]
                out[o + 1] = has[1] - wants[1]
            }
        }
        return out
    }

    /**
     * The picture to ask for so that the wanted one arrives. Light meant for `y` lands at
     * `L(y) = y + e(y)`, so asking for `wanted(L(y)) · det ∇L(y)` puts `wanted` on the wall.
     */
    private fun corrected(map: DensityTransport, shift: DoubleArray): DoubleArray {
        val w = wanted.w
        val h = wanted.h
        val hu = wallW / w
        val hv = wallH / h
        val land = DoubleArray(w * h * 2)
        parallelRows(h) { j ->
            val s = DoubleArray(5)
            for (i in 0 until w) {
                map.toSource((i + 0.5) * hu, (j + 0.5) * hv, s)
                val gu = (s[0] / du - 0.5).coerceIn(0.0, n - 2.0)
                val gv = (s[1] / dv - 0.5).coerceIn(0.0, m - 2.0)
                val a = gu.toInt().coerceAtMost(n - 3)
                val b = gv.toInt().coerceAtMost(m - 3)
                val tu = gu - a
                val tv = gv - b
                for (c in 0..1) {
                    fun e(x: Int, y: Int) = shift[(y * (n - 1) + x) * 2 + c]
                    val base = if (c == 0) (i + 0.5) * hu else (j + 0.5) * hv
                    land[(j * w + i) * 2 + c] = base +
                        (e(a, b) * (1 - tu) + e(a + 1, b) * tu) * (1 - tv) + (e(a, b + 1) * (1 - tu) + e(a + 1, b + 1) * tu) * tv
                }
            }
        }
        val out = DoubleArray(w * h)
        parallelRows(h) { j ->
            for (i in 0 until w) {
                val i0 = max(0, i - 1)
                val i1 = minOf(w - 1, i + 1)
                val j0 = max(0, j - 1)
                val j1 = minOf(h - 1, j + 1)
                fun d(c: Int, p: Int, q: Int, span: Double) = (land[p * 2 + c] - land[q * 2 + c]) / span
                val uu = d(0, j * w + i1, j * w + i0, (i1 - i0) * hu)
                val vu = d(1, j * w + i1, j * w + i0, (i1 - i0) * hu)
                val uv = d(0, j1 * w + i, j0 * w + i, (j1 - j0) * hv)
                val vv = d(1, j1 * w + i, j0 * w + i, (j1 - j0) * hv)
                out[j * w + i] = wanted.bilinear(land[(j * w + i) * 2] / wallW, land[(j * w + i) * 2 + 1] / wallH) *
                    max(0.1, uu * vv - uv * vu)
            }
        }
        return out
    }

    /** The closed pane, turned from the relief's frame (up is +y) to face −z. */
    private fun mesh(): TriMesh {
        // the relief's z runs up the pane, so its rows run the other way from the picture's
        val flat = reliefMesh(n - 1, m - 1, width, height, baseY = 0.0) { x, z ->
            val i = Math.round((x / width + 0.5) * (n - 1)).toInt().coerceIn(0, n - 1)
            val j = Math.round((0.5 - z / height) * (m - 1)).toInt().coerceIn(0, m - 1)
            heights[j * n + i].toFloat()
        }
        // reliefMesh fans its base from the middle. Those slivers all overlap in a bounding-volume
        // tree, and every ray crosses this face, so it is laid in strips between the two sides instead.
        val nx = n - 1
        val nz = m - 1
        val rim = 2 * (nx + nz)
        val kept = flat.indices.size - 3 * rim // walls and fan alternate, three triangles a rim point
        val indices = IntArray(flat.indices.size - 3 * rim + 3 * (2 * (nz - 2) + 2 * (nx + 1)))
        val centre = flat.vertexCount - 1
        var k = 0
        for (t in flat.indices.indices step 3) {
            if ((0..2).none { flat.indices[t + it] == centre }) {
                for (c in 0..2) indices[k++] = flat.indices[t + c]
            }
        }
        check(k == kept)
        fun left(j: Int) = n * m + j
        fun right(j: Int) = n * m + nz + nx + (nz - j)
        fun near(i: Int) = if (i == 0) left(0) else n * m + 2 * nz + nx + (nx - i)
        fun far(i: Int) = n * m + nz + i
        fun triangle(a: Int, b: Int, c: Int) { indices[k++] = a; indices[k++] = b; indices[k++] = c }
        for (j in 1 until nz - 1) {
            triangle(left(j), right(j), right(j + 1))
            triangle(left(j), right(j + 1), left(j + 1))
        }
        for (i in 0 until nx) {
            triangle(near(i), near(i + 1), if (i < nx / 2) left(1) else right(1))
            triangle(if (i < nx / 2) left(nz - 1) else right(nz - 1), far(i + 1), far(i))
        }
        triangle(left(1), near(nx / 2), right(1))
        triangle(left(nz - 1), right(nz - 1), far(nx / 2))
        check(k == indices.size)

        val p = flat.positions
        return TriMesh(FloatArray(p.size - 3) {
            when (it % 3) {
                0 -> p[it]
                1 -> p[it + 1]
                else -> -p[it - 1]
            }
        }, indices)
    }
}
