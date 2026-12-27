@file:afield.runtime.completion.CompletionCategory("Simulation")

package afield.simulation.optics

import afield.geometry.mesh.MeshBvh
import afield.geometry.mesh.TriMesh
import afield.geometry.path.FLine
import afield.math.linalg.Vec2
import afield.math.linalg.Vec3
import afield.media.image.Img
import java.util.concurrent.atomic.DoubleAdder
import java.util.stream.IntStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * A light shining roughly along −z: [Parallel] sunlight or a [Point] lamp. [CausticGlass] is designed
 * for one and [traceLight] shines one through any closed mesh.
 */
sealed class LightSource {
    /**
     * Light from very far away. [right] and [up] are the angles in degrees by which the beam leans
     * toward +x and +y as it travels along −z.
     */
    data class Parallel(val right: Double = 0.0, val up: Double = 0.0) : LightSource()

    /** A small lamp at ([x], [y], [z]), on the +z side of what it lights. */
    data class Point(val z: Double, val x: Double = 0.0, val y: Double = 0.0) : LightSource() {
        init {
            require(z > 0.0) { "the lamp must be in front of the glass: z must be positive, got $z" }
        }
    }
}

/**
 * Light that has been through something: one ray per sample, each with the power it still carries.
 * Made by [traceLight]. Any wall can be put in the way afterwards with [onWall], so moving a wall
 * through the light costs nothing but the counting.
 *
 * All powers are fractions of what was sent out. What was sent is accounted for exactly:
 * [through] + [reflected] + [absorbed] + [trapped] + [missed] = 1.
 */
class LightBeam internal constructor(
    /** Six numbers a ray: where it left the object, then its unit direction. */
    val rays: FloatArray,
    /** What each ray carries, as a fraction of all the light sent. */
    val power: FloatArray,
    /** Area of the rectangle the light was sent through. */
    val area: Double,
    /** Light that came out of the object. */
    val through: Double,
    /** Light turned back at the surfaces it met (Fresnel reflection). */
    val reflected: Double,
    /** Light that met a black part of the object and stopped there. */
    val absorbed: Double,
    /** Light still bouncing around inside after the bounce limit. */
    val trapped: Double,
    /** Light that never touched the object; it is left out of [rays]. */
    val missed: Double,
) {
    /** Number of rays that came through. */
    val size: Int get() = power.size

    /**
     * What a wall facing the light at `z = −`[distance] looks like: a [width] × [height] window of it,
     * centred at ([x], [y]), as seen by someone on the light's side with +y up. A value of 1 is as bright as the wall
     * would be if the light fell on it directly.
     */
    fun onWall(
        distance: Double,
        width: Double,
        height: Double = width,
        pixels: Int = 256,
        x: Double = 0.0,
        y: Double = 0.0,
    ): Img {
        require(width > 0 && height > 0 && pixels > 0) { "the window needs a positive size" }
        val rows = max(1, Math.round(pixels * height / width).toInt())
        val sum = DoubleArray(pixels * rows)
        eachLanding(distance) { px, py, k ->
            val i = floor((px - x + width / 2) / width * pixels).toInt()
            val j = floor((y + height / 2 - py) / height * rows).toInt()
            if (i in 0 until pixels && j in 0 until rows) sum[j * pixels + i] += power[k].toDouble()
        }
        val scale = area / (width / pixels * height / rows)
        return Img(pixels, rows, 1, FloatArray(sum.size) { (sum[it] * scale).toFloat() })
    }

    /** The share of all the light sent that lands inside a window of the wall at `z = −`[distance]. */
    fun landing(distance: Double, width: Double, height: Double = width, x: Double = 0.0, y: Double = 0.0): Double {
        var s = 0.0
        eachLanding(distance) { px, py, k ->
            if (abs(px - x) <= width / 2 && abs(py - y) <= height / 2) s += power[k]
        }
        return s
    }

    /** Where the light is centred on the wall at `z = −`[distance]. */
    fun centre(distance: Double): Vec2 {
        var sx = 0.0
        var sy = 0.0
        var m = 0.0
        eachLanding(distance) { px, py, k -> sx += px * power[k]; sy += py * power[k]; m += power[k] }
        return Vec2((sx / m).toFloat(), (sy / m).toFloat())
    }

    /** The root-mean-square distance of the light from its [centre], on the wall at `z = −`[distance]. */
    fun spotRadius(distance: Double): Double {
        val c = centre(distance)
        var s = 0.0
        var m = 0.0
        eachLanding(distance) { px, py, k ->
            s += ((px - c.x) * (px - c.x) + (py - c.y) * (py - c.y)) * power[k]
            m += power[k]
        }
        return sqrt(s / m)
    }

    /** About [count] of the rays as lines, from where they leave the object to the wall at `z = −`[distance]. */
    fun toFLines(distance: Double, count: Int = 400): List<FLine> {
        // golden-ratio steps, so that a few hundred rays out of rows of thousands do not fall into columns
        val picks = if (count >= size) (0 until size).toList()
        else (0 until count).mapTo(LinkedHashSet()) { ((it * 0.6180339887498949) % 1.0 * size).toInt() }.toList()
        return picks.filter { rays[it * 6 + 5] < 0 }.map {
            val o = it * 6
            val t = (distance + rays[o + 2]) / -rays[o + 5]
            FLine().moveTo(Vec3(rays[o], rays[o + 1], rays[o + 2]))
                .lineTo(Vec3((rays[o] + rays[o + 3] * t).toFloat(), (rays[o + 1] + rays[o + 4] * t).toFloat(), -distance.toFloat()))
        }
    }

    private inline fun eachLanding(distance: Double, body: (Double, Double, Int) -> Unit) {
        for (k in 0 until size) {
            val o = k * 6
            val dz = rays[o + 5]
            if (dz >= 0f) continue
            val t = (distance + rays[o + 2]) / -dz
            if (t < 0) continue
            body(rays[o] + rays[o + 3] * t, rays[o + 1] + rays[o + 4] * t, k)
        }
    }

    /** The ray count and where the light went. */
    override fun toString(): String =
        "LightBeam($size rays, through %.4f, reflected %.4f, absorbed %.4f, trapped %.4f, missed %.4f)"
            .format(through, reflected, absorbed, trapped, missed)
}

/**
 * Shines [light] through a closed, outward-wound [mesh] of refractive [index] and returns what comes out.
 *
 * [rays] rays are spread evenly over the mesh's bounding rectangle, on the plane of its nearest point
 * to the light. Each is followed triangle by triangle: at every surface it bends by Snell's law about
 * that triangle's own flat normal, loses the Fresnel share that reflects, and carries on until it
 * leaves for good. Light past the critical angle reflects and stays inside. Partial reflections are
 * counted in [LightBeam.reflected] and not followed.
 *
 * Nothing here knows what the mesh is for, so it is a fair check of anything designed by formula: a
 * lens from a prescription, a [CausticGlass], a scanned pebble. For one ray at one flat boundary, in 2D
 * and with the angles to draw, use [Refraction].
 *
 * @param spread the angle across the light source as seen from the glass, in degrees. The sun is
 *   0.53; 0 is an ideal point.
 * @param reflection whether surfaces lose their Fresnel reflection; `false` is glass with a perfect
 *   anti-reflection coating.
 * @param black which triangles, by index, are painted black: light that meets one stops.
 */
fun traceLight(
    mesh: TriMesh,
    light: LightSource = LightSource.Parallel(),
    index: Double = 1.49,
    rays: Int = 1_000_000,
    spread: Double = 0.0,
    reflection: Boolean = true,
    maxBounces: Int = 16,
    seed: Long = 1,
    black: ((Int) -> Boolean)? = null,
): LightBeam {
    require(index >= 1.0) { "index must be at least 1, got $index" }
    require(rays > 0) { "rays must be positive" }
    var x0 = Double.MAX_VALUE
    var x1 = -Double.MAX_VALUE
    var y0 = Double.MAX_VALUE
    var y1 = -Double.MAX_VALUE
    var z1 = -Double.MAX_VALUE
    for (v in 0 until mesh.vertexCount) {
        x0 = min(x0, mesh.x(v).toDouble()); x1 = max(x1, mesh.x(v).toDouble())
        y0 = min(y0, mesh.y(v).toDouble()); y1 = max(y1, mesh.y(v).toDouble())
        z1 = max(z1, mesh.z(v).toDouble())
    }
    val bvh = MeshBvh(mesh)
    val scale = max(x1 - x0, y1 - y0)
    val tiny = scale * 1e-6
    val columns = max(1, sqrt(rays * (x1 - x0) / (y1 - y0)).toInt())
    val rows = max(1, rays / columns)
    val out = Array<FloatArray?>(rows) { null }
    val sent = DoubleAdder()
    val back = DoubleAdder()
    val stuck = DoubleAdder()
    val past = DoubleAdder()
    val soaked = DoubleAdder()

    IntStream.range(0, rows).parallel().forEach { row ->
        val rnd = java.util.SplittableRandom(seed * 1_000_003 + row)
        val found = FloatArray(columns * 7)
        var n = 0
        for (column in 0 until columns) {
            // one jittered ray in each cell of an even grid
            var px = x0 + (x1 - x0) * (column + rnd.nextDouble()) / columns
            var py = y0 + (y1 - y0) * (row + rnd.nextDouble()) / rows
            var pz = z1 + scale * 0.01
            var dx: Double
            var dy: Double
            var dz: Double
            var w = 1.0
            when (light) {
                is LightSource.Parallel -> {
                    dx = tan(light.right * PI / 180)
                    dy = tan(light.up * PI / 180)
                    dz = -1.0
                }
                is LightSource.Point -> {
                    dx = px - light.x
                    dy = py - light.y
                    dz = z1 - light.z
                    require(dz < 0) { "the lamp is inside or behind the mesh" }
                    // brightness on the plane falls with the square of the distance and with the slant
                    val r2 = (dx * dx + dy * dy) / (dz * dz) + 1
                    w = 1 / (r2 * sqrt(r2))
                }
            }
            var l = sqrt(dx * dx + dy * dy + dz * dz)
            dx /= l; dy /= l; dz /= l
            if (spread > 0) {
                val r = tan(spread / 2 * PI / 180) * sqrt(rnd.nextDouble())
                val a = 2 * PI * rnd.nextDouble()
                dx += r * cos(a); dy += r * sin(a)
                l = sqrt(dx * dx + dy * dy + dz * dz)
                dx /= l; dy /= l; dz /= l
            }
            // step back along the ray so it starts clear of the mesh and still crosses (px, py, z1)
            val back0 = scale * 0.01 / dz
            px += dx * back0
            py += dy * back0
            sent.add(w)

            var inside = false
            var touched = false
            var bounce = 0
            while (true) {
                val hit = bvh.raycast(
                    Vec3(px.toFloat(), py.toFloat(), pz.toFloat()), Vec3(dx.toFloat(), dy.toFloat(), dz.toFloat()),
                    minDistance = if (touched) tiny else 0.0,
                )
                if (hit == null) {
                    if (!touched) { past.add(w); break }
                    if (inside) { stuck.add(w); break }
                    val o = n * 7
                    found[o] = px.toFloat(); found[o + 1] = py.toFloat(); found[o + 2] = pz.toFloat()
                    found[o + 3] = dx.toFloat(); found[o + 4] = dy.toFloat(); found[o + 5] = dz.toFloat()
                    found[o + 6] = w.toFloat()
                    n++
                    break
                }
                if (bounce++ >= maxBounces) { stuck.add(w); break }
                touched = true
                if (black != null && black(hit.triangle)) { soaked.add(w); break }
                px += dx * hit.distance; py += dy * hit.distance; pz += dz * hit.distance
                // the triangle's own normal, in double precision, turned to face the ray
                val p = mesh.positions
                val a = mesh.ia(hit.triangle) * 3
                val b = mesh.ib(hit.triangle) * 3
                val c = mesh.ic(hit.triangle) * 3
                val ux = p[b].toDouble() - p[a]; val uy = p[b + 1].toDouble() - p[a + 1]; val uz = p[b + 2].toDouble() - p[a + 2]
                val vx = p[c].toDouble() - p[a]; val vy = p[c + 1].toDouble() - p[a + 1]; val vz = p[c + 2].toDouble() - p[a + 2]
                var nx = uy * vz - uz * vy
                var ny = uz * vx - ux * vz
                var nz = ux * vy - uy * vx
                l = sqrt(nx * nx + ny * ny + nz * nz)
                nx /= l; ny /= l; nz /= l
                val along = dx * nx + dy * ny + dz * nz
                inside = along > 0 // leaving: the ray and the outward normal agree
                if (!inside) { nx = -nx; ny = -ny; nz = -nz }
                val ci = abs(along)
                // Snell: the part of the ray along the surface grows by the ratio of the indices
                val eta = if (inside) index else 1 / index
                val tx = (dx - ci * nx) * eta
                val ty = (dy - ci * ny) * eta
                val tz = (dz - ci * nz) * eta
                val s2 = tx * tx + ty * ty + tz * tz
                if (s2 >= 1) {
                    dx -= 2 * ci * nx; dy -= 2 * ci * ny; dz -= 2 * ci * nz
                    inside = true
                    continue
                }
                val ct = sqrt(1 - s2)
                if (reflection) {
                    val n1 = if (inside) index else 1.0
                    val n2 = if (inside) 1.0 else index
                    val rs = (n1 * ci - n2 * ct) / (n1 * ci + n2 * ct)
                    val rp = (n1 * ct - n2 * ci) / (n1 * ct + n2 * ci)
                    val r = (rs * rs + rp * rp) / 2
                    back.add(w * r)
                    w *= 1 - r
                }
                dx = tx + ct * nx; dy = ty + ct * ny; dz = tz + ct * nz
                l = sqrt(dx * dx + dy * dy + dz * dz)
                dx /= l; dy /= l; dz /= l
                inside = !inside
            }
        }
        out[row] = found.copyOf(n * 7)
    }
    val total = sent.sum()
    val count = out.sumOf { it!!.size / 7 }
    val r = FloatArray(count * 6)
    val w = FloatArray(count)
    var k = 0
    var through = 0.0
    for (row in out) for (o in 0 until row!!.size step 7) {
        System.arraycopy(row, o, r, k * 6, 6)
        through += row[o + 6]
        w[k++] = (row[o + 6] / total).toFloat()
    }
    // A point lamp sends less to the corners of the rectangle than to its middle. Brightness 1 on a
    // wall means "as bright as the light falling square on the glass", hence the mean weight here.
    val area = (x1 - x0) * (y1 - y0) * total / (columns.toDouble() * rows)
    return LightBeam(r, w, area, through / total, back.sum() / total, soaked.sum() / total, stuck.sum() / total, past.sum() / total)
}
