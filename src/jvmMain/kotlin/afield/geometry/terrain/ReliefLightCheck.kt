/**
 * Checking [Relief]'s skyline marches against real ray casting. [Relief.shadows] and
 * [Relief.ambientOcclusion] are 2D estimates: a march over the grid toward the sun, and a skyline in
 * [ReliefStyle.aoDirections] directions out to [ReliefStyle.aoRadius]. The same terrain as a
 * triangle mesh ([Heightmap.reliefBlock]) can be handed to Field's GPU path tracer
 * ([afield.graphics.scene.fabricated.PathTracingRenderer]), and [reliefLightIntegrator] swaps the
 * tracer's integrator for one that measures, at every grid sample, what those two passes estimate:
 *
 * - the fraction of the sun's disc that a shadow ray reaches (same azimuth, altitude, angular size);
 * - the fraction of the upper hemisphere, by solid angle, a ray reaches without hitting the terrain —
 *   exactly the quantity `1 − sin(horizon)` averages over azimuth;
 * - the same sky weighted by the cosine to the vertical, the light a flat diffuse surface would get.
 *
 * Primary rays are cast straight down from above each sample, so pixel (i, j) of the traced image is
 * sample (i, j) of the map: an orthographic camera with no projection to undo. [tracedLight] reads
 * the tracer's accumulation back into a [ReliefTracedLight], [compareLight] scores a prediction
 * against it, and [lightDifferenceImage] draws where they disagree. Tests: `ReliefLightCheckTest`.
 */

package afield.geometry.terrain

import afield.ui.visualization.RasterImage
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The sun as a unit vector in [Heightmap.reliefBlock]'s world coordinates (x east, y up, z south),
 * the frame the mesh is built in. [Relief] uses (x east, y south, z up) on the grid; this is the same
 * direction with the axes renamed.
 */
fun Relief.sunInBlockSpace(): DoubleArray {
    val az = Math.toRadians(style.sunAzimuth)
    val alt = Math.toRadians(style.sunAltitude)
    return doubleArrayOf(sin(az) * cos(alt), sin(alt), -cos(az) * cos(alt))
}

/**
 * The path tracer's integrator, [base] (`tracer.integratorSource()`), with its per-pixel path
 * replaced by a light-visibility probe for [relief]'s map built as [Heightmap.reliefBlock] with step 1.
 * Load it with `tracer.reloadIntegrator(source)` on a tracer of exactly the map's size.
 *
 * Each sample of the tracer casts one primary ray straight down at grid point (i, j) from
 * [top] (world y, above the highest vertex), then from the hit one shadow ray toward a uniformly
 * chosen point of the sun's disc, one ray into the upper hemisphere chosen uniformly by solid angle,
 * and one chosen by cosine. Each scores 1 if it escapes. The accumulated mean is written as
 * (sun, sky, cosine sky, 1); a primary miss is (0, 0, 0, 0). Bounces, materials, environment and
 * camera are ignored.
 *
 * @param lift how far above the hit (world units) the secondary rays start, against self-hits.
 */
fun reliefLightIntegrator(base: String, relief: Relief, top: Double, lift: Double = 1e-3): String {
    val call = "vec4 value=tracePath(origin,normalize(direction),sampleGuide,primaryDepth);"
    require(call in base && "void main() {" in base) {
        "This integrator no longer has the tracePath call reliefLightIntegrator replaces; update ReliefLightCheck.kt"
    }
    val s = relief.sunInBlockSpace()
    val r = Math.toRadians(relief.style.sunSize / 2.0)
    fun f(v: Double) = "%.9f".format(java.util.Locale.ROOT, v)
    val probe = """
        |// ---- reliefLightIntegrator: sun and sky visibility per grid sample ----
        |vec4 reliefLight(ivec2 pixel) {
        |    vec3 ro=vec3(float(pixel.x)-${f((relief.map.width - 1) / 2.0)}+0.0013, ${f(top)}, float(pixel.y)-${f((relief.map.height - 1) / 2.0)}+0.0011);
        |    Hit h=intersectScene(ro,vec3(0,-1,0),false);
        |    if (h.triangle<0) return vec4(0);
        |    vec3 p=ro+vec3(0,-h.t+${f(lift)},0);
        |    vec3 sunAxis=normalize(vec3(${f(s[0])},${f(s[1])},${f(s[2])}));
        |    vec2 a=sample2(1u);
        |    float c=1.0-a.x*(1.0-${f(cos(r))}); float sn=sqrt(max(0.0,1.0-c*c)); float ph=2.0*PI*a.y;
        |    vec3 d=basis(sunAxis)*vec3(cos(ph)*sn,sin(ph)*sn,c);
        |    float sun=(d.y>0.0 && intersectScene(p,d,true).triangle<0) ? 1.0 : 0.0;
        |    vec2 b=sample2(2u);
        |    float z=b.x; float zs=sqrt(max(0.0,1.0-z*z)); float pb=2.0*PI*b.y;
        |    float sky=intersectScene(p,vec3(cos(pb)*zs,z,sin(pb)*zs),true).triangle<0 ? 1.0 : 0.0;
        |    vec2 e=sample2(3u);
        |    float zc=sqrt(e.x); float zcs=sqrt(max(0.0,1.0-zc*zc)); float pe=2.0*PI*e.y;
        |    float cosine=intersectScene(p,vec3(cos(pe)*zcs,zc,sin(pe)*zcs),true).triangle<0 ? 1.0 : 0.0;
        |    return vec4(sun,sky,cosine,1.0);
        |}
        |""".trimMargin()
    return base
        .replace("void main() {", probe + "void main() {")
        .replace(call, "vec4 value=reliefLight(pixel); primaryDepth=-1.0; sampleGuide=HistoryPixel(vec4(0),vec4(0,0,0,-1),vec4(0,0,0,-1),vec4(0));")
}

/**
 * What the tracer measured, one value per map sample in `0..1`, row by row like [Heightmap.data].
 *
 * @property sun the fraction of the sun's disc in view: compare with [Relief.shadows].
 * @property sky the fraction of the upper hemisphere in view by solid angle: compare with [Relief.ambientOcclusion].
 * @property cosineSky the same sky weighted by the cosine to the vertical.
 * @property hit whether the primary ray found the terrain at that sample.
 */
class ReliefTracedLight(val width: Int, val height: Int, val sun: FloatArray, val sky: FloatArray, val cosineSky: FloatArray, val hit: BooleanArray)

/**
 * [linear] (`tracer.readLinear()`, RGBA per pixel from a tracer running [reliefLightIntegrator]) as a
 * [ReliefTracedLight] for this relief's map.
 */
fun Relief.tracedLight(linear: FloatArray): ReliefTracedLight {
    val n = map.width * map.height
    require(linear.size == n * 4) { "Expected ${n * 4} floats for a ${map.width} x ${map.height} map, got ${linear.size}" }
    val hit = BooleanArray(n) { linear[it * 4 + 3] > 0.5f }
    fun channel(c: Int) = FloatArray(n) { if (hit[it]) linear[it * 4 + c] / linear[it * 4 + 3] else 0f }
    return ReliefTracedLight(map.width, map.height, channel(0), channel(1), channel(2), hit)
}

/**
 * How closely a predicted light pass agrees with a traced one, over the samples at least [margin]
 * samples in from the edge.
 *
 * @property meanAbsolute the mean of |predicted − traced|.
 * @property within the fraction of samples whose difference is under the tolerance given to [compareLight].
 * @property classAgreement the fraction on the same side of 0.5 in both: lit or shadowed.
 * @property bias the mean of predicted − traced; positive means the prediction is too bright.
 * @property count how many samples were compared.
 */
data class ReliefAgreement(val meanAbsolute: Double, val within: Double, val classAgreement: Double, val bias: Double, val count: Int) {
    override fun toString() =
        "mean |Δ| %.4f, bias %+.4f, %.1f%% within tolerance, %.1f%% same side of 0.5 (%d samples)"
            .format(java.util.Locale.ROOT, meanAbsolute, bias, within * 100, classAgreement * 100, count)
}

/**
 * Score [predicted] against [traced] (both `width × height`, row by row), skipping samples within
 * [margin] of the edge and any [traced] did not hit.
 */
fun compareLight(predicted: FloatArray, traced: FloatArray, width: Int, height: Int, tolerance: Double = 0.1, margin: Int = 0, hit: BooleanArray? = null): ReliefAgreement {
    require(predicted.size == width * height && traced.size == width * height) { "Both passes must be $width x $height" }
    var sum = 0.0; var bias = 0.0; var within = 0; var same = 0; var count = 0
    for (j in margin until height - margin) for (i in margin until width - margin) {
        val k = j * width + i
        if (hit != null && !hit[k]) continue
        val d = predicted[k].toDouble() - traced[k]
        sum += abs(d); bias += d; count++
        if (abs(d) < tolerance) within++
        if ((predicted[k] >= 0.5f) == (traced[k] >= 0.5f)) same++
    }
    val c = count.coerceAtLeast(1).toDouble()
    return ReliefAgreement(sum / c, within / c, same / c, bias / c, count)
}

/**
 * Where [predicted] and [traced] disagree, as a picture: white where they agree, red where the
 * prediction is brighter than the trace, blue where it is darker, full colour at a difference of
 * [full].
 */
fun lightDifferenceImage(predicted: FloatArray, traced: FloatArray, width: Int, height: Int, full: Double = 0.5): RasterImage {
    require(predicted.size == width * height && traced.size == width * height) { "Both passes must be $width x $height" }
    return RasterImage(IntArray(width * height) { k ->
        val d = ((predicted[k] - traced[k]) / full).coerceIn(-1.0, 1.0)
        val keep = 1.0 - sqrt(abs(d))
        fun ch(v: Double) = (v.coerceIn(0.0, 1.0) * 255 + 0.5).toInt()
        val (r, g, b) = if (d >= 0) Triple(1.0, keep * 0.95 + 0.05 * (1 - abs(d)), keep) else Triple(keep, keep * 0.95 + 0.05 * (1 - abs(d)), 1.0)
        (0xFF shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }, width, height)
}

/** [values] (`0..1`, `width × height`, row by row) as a grey picture: white is 1. */
fun greyImage(values: FloatArray, width: Int, height: Int): RasterImage {
    require(values.size == width * height) { "Expected ${width * height} values, got ${values.size}" }
    return RasterImage(IntArray(values.size) { k ->
        val v = (values[k].coerceIn(0f, 1f) * 255 + 0.5f).toInt()
        (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }, width, height)
}
