package afield.examples.four

import afield.geometry.conformal.MeshMap
import afield.geometry.conformal.PinnedMesh
import afield.geometry.conformal.PlanarMesh
import afield.geometry.conformal.harmonicMap
import afield.geometry.conformal.teichmullerMap
import afield.geometry.marbling.Comb
import afield.geometry.marbling.Drop
import afield.geometry.marbling.MarblingSequence
import afield.geometry.marbling.RingTine
import afield.geometry.marbling.Stylus
import afield.geometry.marbling.Swirl
import afield.geometry.marbling.Wave
import afield.geometry.marbling.marbling
import afield.geometry.marbling.wavyComb
import afield.geometry.path.MapPoint
import afield.geometry.path.PlaneMap
import afield.geometry.spatial.DensityTransport
import afield.geometry.spatial.LpFanMap
import afield.geometry.spatial.LpPolygon
import afield.geometry.spatial.transportDensity
import afield.graphics.closures.*
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.util.gpuProbe
import afield.math.linalg.Complexd
import afield.math.linalg.vec
import afield.media.image.Affine2D
import afield.media.image.Homography
import afield.media.image.Img
import afield.media.image.imgFromFile
import afield.media.image.resize
import afield.media.image.toLinear
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random
import kotlin.system.exitProcess

/*
FIELD_TEST
id: four.plane-map.smoke
requiresDisplay: true
runner: jvm-main
entrypoint: afield.examples.four.PlaneMapGpuSmoke
tags: [smoke, four, gpu, compute, maps, closures]
timeoutSec: 300
expect:
  exitCode: 0
  stdoutContains:
    - "plane maps on the GPU PASSED"
*/
/**
 * That the GLSL of [ShaderMap] goes where its map goes, on a real GPU.
 *
 * Each of [mapCases] is packed as [mapHere] packs it and run in a compute shader at 65,536 points. Every answer, with the
 * slope that goes with it, is read back and compared with the same map in Kotlin's doubles.
 */
object PlaneMapGpuSmoke {
    private const val POINTS = 65536
    private const val OUT = 7

    @JvmStatic
    fun main(args: Array<String>) {
        Options.enableVR = false
        val window = Window("Plane maps")
        val renderer = Renderer(window)
        var failures = 0
        try {
            for (case in mapCases() + portraits() + sheets()) failures += check(renderer, window, case)
        } finally {
            renderer.cleanup()
            window.cleanup()
        }
        println(if (failures == 0) "plane maps on the GPU PASSED" else "plane maps on the GPU FAILED ($failures)")
        exitProcess(if (failures == 0) 0 else 1)
    }

    private fun check(renderer: Renderer, window: Window, case: MapCase): Int =
        gpuProbe(renderer, "plane-map", pump = { window.pollEvents(); renderer.render() }) { probe ->
            // a buffer that starts too small for most of them, so it has to grow
            val scene = ShaderMap("m", null, 16, 57) { case.map }
            scene.pack(case.map)
            val random = Random(5)
            val points = FloatArray(2 * POINTS) { (case.from + random.nextDouble() * case.size).toFloat() }
            val input = probe.fixture("points", points.size)
            val output = probe.fixture("moved", OUT * POINTS)
            probe.upload(input, points)
            val uploaded = AtomicBoolean(false)
            probe.stage("pull", """
                |#version 450
                |#extension GL_EXT_buffer_reference : require
                |${scene.glsl()}
                |layout(local_size_x = 64) in;
                |layout(std430, buffer_reference, buffer_reference_align = 4) buffer Floats { float v[]; };
                |layout(push_constant) uniform Push { Floats points; Floats moved; } pc;
                |void main() {
                |    int i = int(gl_GlobalInvocationID.x);
                |    vec2 p = vec2(pc.points.v[2 * i], pc.points.v[2 * i + 1]);
                |    mat2 d = mat2(1.0);
                |    bool found = m_pull(p, d);
                |    float[$OUT] o = float[$OUT](found ? 1.0 : 0.0, p.x, p.y, d[0].x, d[0].y, d[1].x, d[1].y);
                |    for (int j = 0; j < $OUT; j++) pc.moved.v[$OUT * i + j] = found || j == 0 ? o[j] : 0.0;
                |}
                |""".trimMargin()) {
                ssboResolver = { asked ->
                    if (asked.name != "maps_m") null else scene.bufferFor(renderer).also { uploaded.set(true) }
                }
            }.dispatch(groups = POINTS / 64) {
                bind("points") { input }
                bind("moved") { output }
            }
            probe.settle(output)
            check(uploaded.get()) { "the shader never asked for the map's buffer" }
            if (case.before.isNotEmpty()) {
                // other maps first, a frame or two each, so that each image has held several of them
                for ((i, map) in (case.before + case.map).withIndex()) {
                    scene.use { map }
                    repeat(1 + i % 2) { renderer.render() }
                }
                repeat(6) { renderer.render() }
                probe.settle(output)
            }
            val got = probe.read(output)
            var worst = 0.0
            var worstDistance = 0.0
            var slope = 0.0
            var none = 0
            var differ = 0
            val back = case.map.reversed()
            for (i in 0 until POINTS) {
                val x = points[2 * i].toDouble()
                val y = points[2 * i + 1].toDouble()
                val finds = back.finds(x, y)
                if (!finds) none++
                if (finds != (got[OUT * i] == 1f)) {
                    differ++
                    continue
                }
                if (!finds) continue
                val here = case.compare(back, x, y, DoubleArray(6) { got[OUT * i + 1 + it].toDouble() })
                worst = max(worst, here.ulps)
                if (here.stretch < 10) worstDistance = max(worstDistance, here.distance)
                slope = max(slope, here.slope)
            }
            println("| ${case.name} | ${scene.steps} | %.1f | %.1e | %.1e | $none | $differ |".format(worst, worstDistance, slope))
            // An error of one part in 2^24 at each step, stretched as much as the map stretches there.
            probe.atMost("${case.name}: worst error in ulps", worst, 40 + 8 * scene.steps)
            probe.atMost("${case.name}: worst slope error", slope, 2e-2)
            probe.atMost("${case.name}: points that disagree on whether anything is there", differ, POINTS / 400)
            val failed = probe.verdict(case.name) { if ("FAIL" in it) println(it) }
            failed
        }
}

/**
 * Maps a shader can run, over the square from 0 to [size], with the numbers a page would use.
 *
 * @property before maps that the same buffer holds first, for a few frames, before [map] takes their place.
 */
internal class MapCase(val name: String, val map: PlaneMap, val size: Double, val from: Double = 0.0, val before: List<PlaneMap> = emptyList()) {
    /** How far an answer in 32-bit floats is from the one in doubles: see [compare]. */
    class Error(val ulps: Double, val distance: Double, val slope: Double, val stretch: Double)

    /**
     * Compare [got], a place and the two columns of its slope, with where [way], which is [map] or [map] backwards, takes ([x], [y]).
     *
     * An error in p of one part in 2^24 is stretched as much as the map stretches there. Beside an edge of a mesh rounding may choose
     * the triangle on the other side, which has a slope of its own, and beside a fold a place of its own. So where the two answers are
     * far apart, the places three roundings away are asked as well, and the nearest answer counts.
     */
    fun compare(way: PlaneMap, x: Double, y: Double, got: DoubleArray): Error {
        fun at(x: Double, y: Double): Error? {
            val a = MapPoint(x, y, 1.0, 0.0).also { way.push(it) }
            val b = MapPoint(x, y, 0.0, 1.0).also { way.push(it) }
            if (!(a.x.isFinite() && a.y.isFinite())) return null
            val stretch = max(1.0, max(hypot(a.dx, a.dy), hypot(b.dx, b.dy)))
            val size = max(abs(from) + this.size, max(abs(a.x), abs(a.y)))
            val off = hypot(got[0] - a.x, got[1] - a.y)
            val slopes = doubleArrayOf(a.dx, a.dy, b.dx, b.dy)
            return Error(off / (size * stretch) * (1 shl 24), off / this.size, (0..3).maxOf { abs(got[2 + it] - slopes[it]) } / (stretch * stretch), stretch)
        }
        val here = at(x, y)!!
        if (!onMesh || (here.ulps < 10 && here.slope < 1e-2)) return here
        val h = 3 * (abs(from) + size) / (1 shl 24)
        return (listOf(here) + (0..7).mapNotNull { at(x + h * cos(it * PI / 4), y + h * sin(it * PI / 4)) }).minBy { it.ulps / 10 + it.slope / 1e-2 }
    }

    private val onMesh = "mesh" in name
}

/** Whether anything is at ([x], [y]). */
internal fun PlaneMap.finds(x: Double, y: Double) = MapPoint(x, y).let { push(it); it.x.isFinite() && it.y.isFinite() }

internal fun mapCases(): List<MapCase> {
    val table = Homography(doubleArrayOf(0.9, 0.2, 14.0, -0.05, 0.7, 30.0, 0.0002, 0.0011, 1.0))
    val droste = drosteBack(1.0, 0.7)
    val square = gpuComplexMap(inverse = { it.sqrt() }) { z -> z * z }
    val ripple = gpuMap(inverse = { p -> vec(p.x, p.y - 8 * sin(p.x / 20)) }) { p -> vec(p.x, p.y + 8 * sin(p.x / 20)) }
    val picture = picture()
    val bath = marbling(400, 400) {
        sprinkle(60, radius = 18, colors = listOf(vec(0.1, 0.2, 0.4, 1.0), vec(0.8, 0.2, 0.1, 1.0)), seed = 4)
        thereAndBack(vec(90, 0), spacing = 44)
        comb(vec(0, 26), spacing = 14)
        swirl(200, 145, angle = 2.2, radius = 80)
    }
    return listOf(
        MapCase("Affine2D", Affine2D(1.1, 0.3, -0.4, 0.8, 20.0, -7.0), 400.0),
        MapCase("Homography", table, 400.0),
        MapCase("Drop", Drop(vec(190, 210), 60.0, vec(0.2, 0.4, 0.6, 1.0)), 400.0),
        MapCase("Comb, one tine", Comb(vec(20, 50), through = vec(180, 0)), 400.0),
        MapCase("Comb", Comb(vec(12, 40), spacing = 24.0, through = vec(5, 3)), 400.0),
        MapCase("Wave", Wave(vec(14, 5), 90.0, 0.3), 400.0),
        MapCase("wavyComb", wavyComb(Comb(vec(0, 60), 40.0), sway = 9.0, length = 120.0), 400.0),
        MapCase("Swirl", Swirl(vec(200, 180), 3.0, 80.0), 400.0),
        MapCase("RingTine", RingTine(vec(200, 200), 90.0, 70.0), 400.0),
        MapCase("Stylus", Stylus(List(20) { vec(40 + it * 16, 200 + 90 * sin(it / 3.0)) }), 400.0),
        MapCase("gpuMap, a ripple", ripple, 400.0),
        MapCase("gpuComplexMap, z * z", square, 4.0, -2.0),
        MapCase("Droste", droste.reversed(), 2.0, -1.0),
        MapCase("a lens with an edge", lens(), 3.0, -1.5),
        MapCase("LpFanMap", LpFanMap(LpPolygon(listOf(vec(-1, -1), vec(1.2, -0.8), vec(0.9, 1), vec(-0.7, 1.1)))), 3.0, -1.5),
        MapCase("a picture", picture, 400.0),
        MapCase("a picture, half-way", picture.partWay(0.5), 400.0),
        MapCase("a picture, reversed", picture.reversed(), 400.0),
        MapCase("comb, a picture, table", Comb(vec(12, 40), 24.0) then picture then table, 400.0),
        MapCase("comb, swirl, table", Comb(vec(12, 40), 24.0) then Swirl(vec(200, 180), 3.0, 80.0) then table, 400.0),
        MapCase("the last, reversed", (Comb(vec(12, 40), 24.0) then Swirl(vec(200, 180), 3.0, 80.0) then table).reversed(), 400.0),
        MapCase("ripple, then a drop", ripple then Drop(vec(190, 210), 60.0), 400.0),
        MapCase("a mesh", harmonicSheet(), 400.0),
        MapCase("a mesh, reversed", harmonicSheet().reversed(), 400.0),
        MapCase("a folded mesh", foldedSheet(), 400.0),
        MapCase("comb, a mesh, table", Comb(vec(12, 40), 24.0) then harmonicSheet() then table, 400.0),
        MapCase("a bath of ${bath.steps.size} steps", MarblingSequence(bath.steps), 400.0),
    )
}

/** Whole photographs, whose grids are too long for the interpreter that runs [mapCases] in a unit test. */
private fun portraits(): List<MapCase> {
    val girl = transportDensity(imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").toLinear().resize(384, 452), toWidth = 400.0, toHeight = 400.0)
    return listOf(
        MapCase("a photograph", girl, 400.0),
        MapCase("a photograph, half-way", girl.partWay(0.5), 400.0),
        MapCase("a photograph, reversed", girl.reversed(), 400.0),
    )
}

/** A square of 360 inside the 400, with its edge held and one place inside it moved. */
private fun harmonicSheet(): MeshMap {
    val mesh = PlanarMesh.grid(9, x0 = 20.0, y0 = 15.0, size = 360.0)
    return harmonicMap(mesh, mesh.boundaryIdentity() + (mesh.nearest(140.0, 180.0) to doubleArrayOf(210.0, 240.0)))
}

/** The same with one vertex pulled across its neighbours, so that three places land on the same one. */
private fun foldedSheet(): MeshMap {
    val mesh = PlanarMesh.grid(8, x0 = 20.0, y0 = 15.0, size = 360.0)
    val pulled = mesh.nearest(150.0, 200.0)
    return MeshMap(mesh, mesh.x.copyOf().also { it[pulled] += 130.0 }, mesh.y.copyOf().also { it[pulled] += 20.0 })
}

/** Meshes of a useful size, too long for the interpreter as well. */
private fun sheets(): List<MapCase> {
    val card = PlanarMesh.outline(doubleArrayOf(20.0, 380.0, 380.0, 20.0), doubleArrayOf(20.0, 20.0, 380.0, 380.0), 8.0)
    val held = card.near(60.0, 60.0, 20.0) + card.near(340.0, 60.0, 20.0)
    val pulled = card.near(200.0, 330.0, 20.0)
    val bent = PinnedMesh(card, held + pulled).rigid(
        held.associateWith { doubleArrayOf(card.x[it], card.y[it]) } + pulled.associateWith { doubleArrayOf(card.x[it] + 70, card.y[it] - 30) }, rounds = 50,
    )
    // the picture in imaging_examples.md
    val unit = PlanarMesh.grid(60)
    fun move(x: Double, y: Double, toX: Double, toY: Double) = unit.nearest(x, y) to doubleArrayOf(toX, toY)
    val smile = teichmullerMap(
        unit, unit.boundaryIdentity() + mapOf(move(0.17, 0.555, 0.16, 0.535), move(0.33, 0.60, 0.355, 0.562), move(0.69, 0.62, 0.69, 0.70)),
    )
    val fine = PlanarMesh.grid(200, size = 400.0)
    val portrait = picture()
    val waves = MeshMap(
        fine, DoubleArray(fine.vertexCount) { fine.x[it] + 9 * sin(fine.y[it] / 17) }, DoubleArray(fine.vertexCount) { fine.y[it] + 7 * sin(fine.x[it] / 13) },
    )
    return listOf(
        MapCase("a bent mesh of ${card.triangleCount} triangles", bent, 400.0),
        MapCase("a bent mesh, reversed", bent.reversed(), 400.0),
        MapCase("a smile, a mesh of ${unit.triangleCount} triangles", smile, 1.0),
        MapCase("the smile's mesh, reversed", smile.reversed(), 1.0),
        MapCase("a mesh of ${fine.triangleCount} triangles", waves, 400.0),
        MapCase(
            "a mesh, after others and a picture", foldedSheet() then harmonicSheet() then portrait, 400.0,
            before = listOf(bent, harmonicSheet() then bent, portrait, portrait then bent, bent then portrait, waves, portrait then harmonicSheet()),
        ),
    )
}

/** A portrait-like picture, smooth but for one hard edge: 48 by 40 pixels made into 380 by 390. */
private fun picture(): DensityTransport = transportDensity(
    Img.generate(48, 40) { x, y -> (0.3 + sin(x / 7.0) * sin(y / 9.0) * 0.25 + if (hypot(x - 30.0, y - 16.0) < 9) 0.8 else 0.0).toFloat() },
    fromWidth = 400.0, fromHeight = 380.0, toWidth = 380.0, toHeight = 390.0,
)

/** Where on the painting each place in the picture inside itself comes from. */
internal fun drosteBack(turns: Double, zoom: Double): PlaneMap {
    val lean = Complexd(1.0, turns * ln(0.25) / (2 * PI))
    return gpuComplexMap { z ->
        val p = (z.ln() * lean).exp() * zoom
        val size = max(abs(p.re), abs(p.im))
        p / exp(floor(ln(size) / ln(0.25)) * ln(0.25))
    }
}

/** A dome seen from above: nothing beyond a distance of 1 comes from anywhere, because `sqrt` of a negative is not a number. */
private fun lens(): PlaneMap =
    gpuMap(inverse = { p -> p / sqrt(1 - dot(p, p)) }) { p -> p / sqrt(1 + dot(p, p)) }
