package afield.examples.four

import afield.geometry.path.FLine
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.util.GpuProbe
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import afield.simulation.pde.WalkOnSpheres
import afield.simulation.pde.WosBoundary
import org.yaml.snakeyaml.Yaml
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.system.exitProcess

/*
FIELD_TEST
id: four.walk-on-spheres.gpu
requiresDisplay: true
runner: jvm-main
entrypoint: afield.examples.four.WalkOnSpheresGpuSmoke
tags: [smoke, four, gpu, compute, pde, walk-on-spheres]
timeoutSec: 240
expect:
  exitCode: 0
  stdoutContains:
    - "walk on spheres GPU check passed"
    - "negative control detected"
*/

/**
 * The GPU Walk on Spheres of `walk_on_spheres_gpu.yaml`, checked against the CPU reference
 * [WalkOnSpheres] and against closed-form solutions.
 *
 * The walk is not re-typed here: the transcript's `wos_solve` fragment shader is read from the YAML
 * and its `hash`, `random01`, `closest` and `walk` functions are compiled unchanged into a compute
 * shader over a 128 x 128 grid of the square [-1, 1]², accumulating (sum, sumSq, -, count) per pixel
 * as the fragment shader does. Its boundary is the same std430 layout the transcript's box uploads
 * (a header, then (ax, ay, bx, by), (va, vb, -, -) per segment), written from FLines through
 * [WosBoundary.pieces] / [WosBoundary.fromLines]. The shader's stopping shell and step cap are read
 * out of its source too, so the CPU reference runs the same estimator.
 *
 * Four cases: harmonic data `x² - y² + x/2` on a circle (GPU against CPU and the exact value); the
 * transcript's own boundary, square walls plus a hot and a cold disk (GPU against CPU); the walls alone
 * (GPU against CPU, and the Fourier series reported); and a negative control, the walls with the top
 * held at 1.1, which must disagree with the CPU solve of the correct walls.
 *
 * The tolerance is not chosen: each probe point compares the difference of two Monte Carlo means with
 * their combined standard error, `sqrt(s²_gpu/N_gpu + s²_cpu/N_cpu)`, each `s` measured from the walks
 * themselves, at the z for a family-wise false alarm rate of 1e-3 over all probes (Bonferroni). Against
 * the exact value it adds the epsilon-shell bias bound `epsilon · max|∇u|`.
 */
object WalkOnSpheresGpuSmoke {
    private const val SIZE = 128
    private const val WALKS_PER_FRAME = 32
    private const val TARGET_WALKS = 4096
    private const val CPU_WALKS = 20000
    private const val FAMILY_ALARM = 1e-3
    private const val MAX_SEGMENTS = 1024

    private val transcript = File("dev_docs/agents/transcripts/walk_on_spheres_gpu.yaml")

    @JvmStatic
    fun main(args: Array<String>) {
        Options.enableVR = false
        val window = Window("Walk on Spheres GPU")
        val renderer = Renderer(window)
        var failed: Int
        try {
            val pump = { window.pollEvents(); renderer.render() }
            failed = GpuProbe(renderer, "walk-on-spheres", pump).use { probe -> run(probe) }
        } finally {
            renderer.cleanup()
            window.cleanup()
        }
        exitProcess(failed)
    }

    /** The `wos_solve` fragment shader, as the transcript has it. */
    @Suppress("UNCHECKED_CAST")
    private fun transcriptFragment(): String {
        require(transcript.exists()) { "run from the repository root: ${transcript.absolutePath} is missing" }
        val doc = Yaml().load<Map<String, Any?>>(transcript.readText())
        val ops = doc["operations"] as List<Map<String, Any?>>
        val create = ops.mapNotNull { it["create"] as Map<String, Any?>? }.single { it["box"] == "wos_solve" }
        return (create["properties"] as Map<String, Any?>)["fragment"] as String
    }

    private class Case(
        val name: String,
        val boundary: WosBoundary,
        /** The boundary the GPU is given; the same as [boundary] except in the negative control. */
        val uploaded: WosBoundary,
        val probes: List<Pair<Double, Double>>,
        val exact: ((Double, Double) -> Double)? = null,
        /** max |∇u| over the domain, for the epsilon-shell bias bound against [exact]. */
        val gradientBound: Double = 0.0,
        val gateExact: Boolean = false,
        val inside: (Double, Double) -> Boolean = { _, _ -> true },
        val negative: Boolean = false,
    )

    private fun ring(cx: Double, cy: Double, r: Double) = FLine().also { f ->
        for (k in 0..64) {
            val a = 2 * PI * k / 64
            if (k == 0) f.moveTo(cx + r * cos(a), cy + r * sin(a)) else f.lineTo(cx + r * cos(a), cy + r * sin(a))
        }
    }

    private fun walls(top: Double) = listOf(
        FLine().moveTo(-1.0, 1.0).lineTo(1.0, 1.0) to top,
        FLine().moveTo(-1.0, -1.0).lineTo(1.0, -1.0) to -1.0,
        FLine().moveTo(-1.0, -1.0).lineTo(-1.0, 1.0) to 0.0,
        FLine().moveTo(1.0, -1.0).lineTo(1.0, 1.0) to 0.0,
    )

    /** Top held at 1 and bottom at -1 on [-1, 1]², sides at 0, as a Fourier series. */
    private fun squareSeries(x: Double, y: Double): Double {
        fun top(x: Double, y: Double): Double {
            var s = 0.0
            var n = 1
            while (n < 200) {
                val k = n * PI / 2
                // sinh(k(y+1))/sinh(2k) written to stay finite for large k
                s += 4 / (n * PI) * sin(k * (x + 1)) * exp(k * (y - 1)) * (1 - exp(-2 * k * (y + 1))) / (1 - exp(-4 * k))
                n += 2
            }
            return s
        }
        return top(x, y) - top(x, -y)
    }

    private fun centre(p: Int) = (p + 0.5) / SIZE * 2 - 1
    private fun pixel(v: Double) = ((v + 1) / 2 * SIZE).toInt().coerceIn(0, SIZE - 1)

    private fun run(probe: GpuProbe): Int {
        val fragment = transcriptFragment()
        val functions = fragment.substring(fragment.indexOf("uint hash("), fragment.indexOf("void main()"))
        val epsilon = Regex("""if \(c\.x < ([0-9.eE+-]+)\) return c\.y;""").find(functions)?.groupValues?.get(1)?.toDouble()
            ?: error("the transcript's walk no longer has its `if (c.x < eps) return c.y;` shell")
        val maxSteps = Regex("""for \(int i = 0; i < (\d+); i\+\+\) \{\s*vec2 c = closest""").find(functions)?.groupValues?.get(1)?.toInt()
            ?: error("the transcript's walk no longer has its step loop")
        println("transcript walk: epsilon=$epsilon maxSteps=$maxSteps")

        val shader = """
            #version 450
            #extension GL_EXT_buffer_reference : require
            layout(local_size_x = 8, local_size_y = 8) in;
            layout(std430, buffer_reference) buffer BoundaryRef { vec4 header; vec4 segments[]; };
            layout(std430, buffer_reference) buffer Vec4s { vec4 v[]; };
            layout(push_constant) uniform Push {
                BoundaryRef bnd;
                Vec4s sums;
                int frame;
                int walks;
            } pc;
            // the transcript's functions read the storage buffer `boundary`
            #define boundary pc.bnd

            $functions

            void main() {
                ivec2 px = ivec2(gl_GlobalInvocationID.xy);
                if (px.x >= $SIZE || px.y >= $SIZE) return;
                vec2 p = (vec2(px) + 0.5) / float($SIZE) * 2.0 - 1.0;
                uint seed = hash(uint(px.x) + 4099u * uint(px.y)) ^ hash(uint(pc.frame) * 747796405u + 1u);
                float sum = 0.0;
                float sumSq = 0.0;
                for (int w = 0; w < pc.walks; w++) {
                    float u = walk(p, seed);
                    sum += u;
                    sumSq += u * u;
                }
                uint i = uint(px.y * $SIZE + px.x);
                vec4 previous = pc.sums.v[i];
                // the probe's sentinel prefill (and a never-written value) counts as nothing yet
                if (previous.w < 0.0 || any(isnan(previous)) || any(isinf(previous))) previous = vec4(0.0);
                pc.sums.v[i] = previous + vec4(sum, sumSq, 0.0, float(pc.walks));
            }
        """.trimIndent()

        val diskR = 0.95
        val harmonic = { x: Double, y: Double -> x * x - y * y + 0.5 * x }
        val squareProbes = listOf(0.0 to 0.0, 0.5 to 0.5, -0.5 to 0.5, 0.3 to -0.6, -0.7 to -0.2, 0.0 to 0.85)
        val transcriptBoundary = { top: Double ->
            WosBoundary.pieces(walls(top) + listOf(ring(0.35, -0.2, 0.28) to 1.0, ring(-0.45, 0.4, 0.15) to -1.0))
        }
        val cases = listOf(
            Case(
                "disk-harmonic",
                WosBoundary.fromLines(listOf(ring(0.0, 0.0, diskR)), 0.02f, harmonic),
                WosBoundary.fromLines(listOf(ring(0.0, 0.0, diskR)), 0.02f, harmonic),
                listOf(0.0 to 0.0, 0.3 to 0.2, -0.5 to 0.4, 0.6 to -0.3, -0.2 to -0.7, 0.75 to 0.4),
                exact = harmonic,
                // |∇u| = |(2x + 1/2, -2y)| is largest on the rim: at most 2R + 1/2
                gradientBound = 2 * diskR + 0.5,
                gateExact = true,
                inside = { x, y -> x * x + y * y < diskR * diskR },
            ),
            Case(
                "transcript-default", transcriptBoundary(1.0), transcriptBoundary(1.0),
                listOf(-0.15 to -0.45, 0.0 to 0.5, 0.7 to 0.6, -0.7 to -0.6, 0.35 to 0.25, -0.45 to 0.0),
                inside = { x, y ->
                    (x - 0.35) * (x - 0.35) + (y + 0.2) * (y + 0.2) > 0.28 * 0.28 &&
                        (x + 0.45) * (x + 0.45) + (y - 0.4) * (y - 0.4) > 0.15 * 0.15
                },
            ),
            Case("square-walls", WosBoundary.pieces(walls(1.0)), WosBoundary.pieces(walls(1.0)), squareProbes, exact = ::squareSeries),
            Case("negative-top-1.1", WosBoundary.pieces(walls(1.0)), WosBoundary.pieces(walls(1.1)), squareProbes, negative = true),
        )

        val totalProbes = cases.filter { !it.negative }.sumOf { it.probes.size * (if (it.gateExact) 2 else 1) }
        val z = normalQuantile(1 - FAMILY_ALARM / (2 * totalProbes))
        println("family-wise alarm $FAMILY_ALARM over $totalProbes gated comparisons: z = ${"%.3f".format(z)}")

        var frame = 0
        var walks = WALKS_PER_FRAME
        val stage = probe.stage("walk on spheres", shader)
        val outputs = cases.map { c ->
            check(c.uploaded.size <= MAX_SEGMENTS) { "${c.name}: ${c.uploaded.size} segments" }
            val data = FloatArray(4 + 8 * c.uploaded.size)
            data[0] = c.uploaded.size.toFloat()
            var n = 0
            c.uploaded.forEachSegment { ax, ay, bx, by, va, vb ->
                val o = 4 + 8 * n++
                data[o] = ax.toFloat(); data[o + 1] = ay.toFloat(); data[o + 2] = bx.toFloat(); data[o + 3] = by.toFloat()
                data[o + 4] = va.toFloat(); data[o + 5] = vb.toFloat()
            }
            val boundary = probe.fixture("${c.name}.boundary", data.size)
            probe.upload(boundary, data)
            val sums = probe.fixture("${c.name}.sums", SIZE * SIZE * 4)
            stage.dispatch(groups = SIZE / 8, groupsY = SIZE / 8, label = c.name) {
                bind("bnd") { boundary }
                bind("sums") { sums }
                bind("frame") { frame++ }
                bind("walks") { walks }
            }
            sums
        }

        // Accumulate until every pixel of every case has TARGET_WALKS walks, then stop adding.
        val started = System.nanoTime()
        probe.settleUntil(*outputs.toTypedArray(), seconds = 120.0, readyLabel = "$TARGET_WALKS walks in every pixel") {
            probe.idle()
            val done = outputs.all { o -> probe.read(o).let { a -> (0 until SIZE * SIZE).minOf { a[it * 4 + 3] } } >= TARGET_WALKS }
            if (done) walks = 0
            done
        }
        probe.pumpFrames(2)
        probe.idle()
        println("GPU accumulation took ${"%.1f".format((System.nanoTime() - started) / 1e9)} s")

        val outDir = File("build/walk-on-spheres-gpu-smoke").also { it.mkdirs() }
        var negativeDetected = false
        for ((c, o) in cases.zip(outputs)) {
            val a = probe.read(o)
            probe.allFinite("${c.name} sums", a, buffer = c.name)
            writeImage(File(outDir, "${c.name}.png"), a, c.inside)
            val cpu = WalkOnSpheres(c.boundary, epsilon = epsilon, maxSteps = maxSteps)
            var maxErr = 0.0
            var sumErr = 0.0
            var maxZ = 0.0
            var minWalks = Double.MAX_VALUE
            var maxExactErr = 0.0
            var sumExactErr = 0.0
            for ((k, pt) in c.probes.withIndex()) {
                val px = pixel(pt.first)
                val py = pixel(pt.second)
                val x = centre(px)
                val y = centre(py)
                val i = (py * SIZE + px) * 4
                val n = a[i + 3].toDouble()
                minWalks = minOf(minWalks, n)
                val gMean = a[i] / n
                val gVar = max(a[i + 1] / n - gMean * gMean, 0.0)
                val (cMean, cVar) = cpuMoments(cpu, x, y, CPU_WALKS, Random(1000L + k))
                val se = sqrt(gVar / n + cVar / CPU_WALKS)
                val diff = abs(gMean - cMean)
                maxErr = max(maxErr, diff)
                sumErr += diff
                val zHere = if (se > 0) diff / se else if (diff > 0) Double.POSITIVE_INFINITY else 0.0
                maxZ = max(maxZ, zHere)
                var exactNote = ""
                c.exact?.let { u ->
                    val e = abs(gMean - u(x, y))
                    maxExactErr = max(maxExactErr, e)
                    sumExactErr += e
                    val allowed = z * sqrt(gVar / n) + epsilon * c.gradientBound
                    exactNote = " exact=${"%.4f".format(u(x, y))} |gpu-exact|=${"%.4f".format(e)}" +
                        if (c.gateExact) " allowed=${"%.4f".format(allowed)}" else " (reported)"
                    if (c.gateExact && e > allowed) probe.fail("${c.name} at ($x, $y): GPU ${"%.4f".format(gMean)} vs exact ${"%.4f".format(u(x, y))}, allowed $allowed")
                }
                println(
                    "${c.name} (${"%.4f".format(x)}, ${"%.4f".format(y)}): gpu=${"%.4f".format(gMean)} (N=${n.toInt()}, s=${"%.3f".format(sqrt(gVar))}) " +
                        "cpu=${"%.4f".format(cMean)} (N=$CPU_WALKS) |diff|=${"%.4f".format(diff)} se=${"%.4f".format(se)} z=${"%.2f".format(zHere)}$exactNote"
                )
                if (!c.negative && zHere > z) probe.fail("${c.name} at ($x, $y): GPU and CPU differ by $diff, ${"%.2f".format(zHere)} standard errors (limit ${"%.2f".format(z)})")
            }
            val m = c.probes.size
            println(
                "${c.name}: segments=${c.uploaded.size} min walks/pixel=${minWalks.toInt()} max|gpu-cpu|=${"%.4f".format(maxErr)} mean|gpu-cpu|=${"%.4f".format(sumErr / m)} max z=${"%.2f".format(maxZ)}" +
                    (if (c.exact != null) " max|gpu-exact|=${"%.4f".format(maxExactErr)} mean|gpu-exact|=${"%.4f".format(sumExactErr / m)}" else "")
            )
            if (c.negative) {
                negativeDetected = maxZ > z
                if (negativeDetected) println("negative control detected: top held at 1.1 disagrees with the reference by max z=${"%.2f".format(maxZ)} > ${"%.2f".format(z)}")
                else probe.fail("negative control missed: a top wall at 1.1 passed as 1.0 (max z ${"%.2f".format(maxZ)})")
            }
        }
        println("readback images in ${outDir.absolutePath}")

        val verdict = probe.verdict("walk on spheres")
        if (verdict == 0 && negativeDetected) println("walk on spheres GPU check passed: ${cases.size - 1} cases agree with the CPU reference at z <= ${"%.2f".format(z)}")
        return verdict
    }

    /** Mean and variance of [walks] CPU walks from (x, y). */
    private fun cpuMoments(wos: WalkOnSpheres, x: Double, y: Double, walks: Int, random: Random): Pair<Double, Double> {
        var s = 0.0
        var s2 = 0.0
        repeat(walks) {
            val u = wos.walk(x, y, random)
            s += u
            s2 += u * u
        }
        val mean = s / walks
        return mean to max(s2 / walks - mean * mean, 0.0)
    }

    /** sum / count per pixel, blue (-1) through white to red (+1), black outside the domain; +y up. */
    private fun writeImage(file: File, a: FloatArray, inside: (Double, Double) -> Boolean) {
        val img = BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB)
        for (py in 0 until SIZE) for (px in 0 until SIZE) {
            val i = (py * SIZE + px) * 4
            val rgb = if (!inside(centre(px), centre(py)) || a[i + 3] <= 0f) 0 else {
                val u = (a[i] / a[i + 3]).coerceIn(-1f, 1f)
                val (r, g, b) = if (u < 0) Triple(0.97f + (0.13f - 0.97f) * -u, 0.97f + (0.35f - 0.97f) * -u, 0.97f + (0.75f - 0.97f) * -u)
                else Triple(0.97f + (0.80f - 0.97f) * u, 0.97f + (0.20f - 0.97f) * u, 0.97f + (0.15f - 0.97f) * u)
                ((r * 255).toInt() shl 16) or ((g * 255).toInt() shl 8) or (b * 255).toInt()
            }
            img.setRGB(px, SIZE - 1 - py, rgb)
        }
        ImageIO.write(img, "png", file)
    }

    /** Standard normal quantile, by bisection on the upper tail. */
    private fun normalQuantile(p: Double): Double {
        var lo = 0.0
        var hi = 10.0
        repeat(100) {
            val mid = (lo + hi) / 2
            if (1 - 0.5 * erfc(mid / sqrt(2.0)) < p) lo = mid else hi = mid
        }
        return (lo + hi) / 2
    }

    /** Complementary error function (Numerical Recipes erfcc, relative error under 1.2e-7). */
    private fun erfc(x: Double): Double {
        val t = 1 / (1 + 0.5 * abs(x))
        val r = t * exp(
            -x * x - 1.26551223 + t * (1.00002368 + t * (0.37409196 + t * (0.09678418 + t * (-0.18628806 +
                t * (0.27886807 + t * (-1.13520398 + t * (1.48851547 + t * (-0.82215223 + t * 0.17087277))))))))
        )
        return if (x >= 0) r else 2 - r
    }
}
