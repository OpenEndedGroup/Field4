package afield.graphics.closures

import afield.document.graph.Box
import afield.graphics.render.computeMemoryBarrier
import afield.graphics.render.computeTask
import afield.graphics.vulkan.buffers.VulkanBuffer
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.util.gpuProbe
import afield.lang.solidsl.at
import afield.lang.solidsl.smoothUnion
import afield.lang.solidsl.sphere
import afield.lang.solidsl.turned
import afield.math.linalg.Vec2
import afield.math.linalg.Vec3
import afield.math.linalg.times
import afield.math.linalg.vec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.system.exitProcess

/**
 * What a closure scene costs with 1,000, 4,000 and 16,000 drawings, with its index and without. Not a
 * test: the times belong to the machine that ran it. `dev_docs/CLOSURES_ON_THE_GPU.md` records a run and
 * says how to read it.
 *
 * Each scene is drawn into a 1000 × 625 buffer by a compute shader, twice:
 * once by the loop over every drawing that a scene's functions used to be, and once by the functions
 * the include has now. A third and a fourth run count how many balls and boxes a pixel looked at and how
 * many shapes it called, and the pictures are compared.
 *
 * Run with `run-jvm-main afield.graphics.closures.ClosureSceneBench`; `--arg cpu` leaves the GPU out.
 */
object ClosureSceneBench {
    private const val WIDE = 1000
    private const val HIGH = 625
    private const val MOST = 64
    private const val HEAD = """#version 460
#extension GL_EXT_buffer_reference : require
#extension GL_EXT_scalar_block_layout : require
layout(local_size_x = 8, local_size_y = 8) in;
layout(buffer_reference, scalar) buffer Pixels { float v[]; };
layout(push_constant, scalar) uniform Push { Pixels pixels; } pc;
int balls = 0, shapes = 0;
"""

    private fun petal(centre: Vec2, angle: Double, long: Double, wide: Double): (GVec2) -> GFloat {
        val radius = (long * long + wide * wide) / (4 * wide)
        return { p ->
            val q = rotate(p - centre, -angle) - vec(long / 2, 0)
            max(length(q - vec(0, radius - wide / 2)), length(q + vec(0, radius - wide / 2))) - radius
        }
    }

    private fun petalColour(centre: Vec2, long: Double, tip: Vec3): (GVec2) -> GVec3 = { p ->
        tip * (0.12 + 0.9 * smoothstep(0, long, length(p - centre)))
    }

    /** The meadow of closures_on_the_gpu.md with [plants] plants, 41 drawings each. With [stems] bounded, every drawing has a ball. */
    internal fun meadow(plants: Int, seconds: Double, stems: Boolean): DrawList<GVec2>.() -> Unit = {
        val palette = listOf(vec(1.0, 0.16, 0.10), vec(1.0, 0.42, 0.12), vec(0.95, 0.12, 0.38), vec(1.0, 0.72, 0.45))
        for (i in 0 until plants) {
            val near = (i + 1.0) / plants
            val across = ((i * 0.618034) % 1.0) * 3.6 - 1.8
            val sway = 0.05 * near * sin(seconds + across * 2)
            val head = vec(across + sway, 0.62 - 1.15 * near + 0.22 * sin(i * 2.4))
            val size = 0.07 + 0.25 * near * near
            val below = if (stems) ball(vec(head.x.toDouble(), head.y - 0.5), 0.53) else null
            draw(
                { p ->
                    val stem = abs(p.x - head.x + (p.y - head.y) * (p.y - head.y) * sway) - 0.012 * near + max(p.y - head.y, 0)
                    if (stems) max(stem, head.y - 1 - p.y) else stem
                },
                flat(vec(0.02, 0.16, 0.10) * (0.4 + near).toFloat()), within = below,
            )
            for (ring in listOf(1.0, 0.68, 0.40)) for (k in 0 until 13) {
                val angle = 2 * PI * (k + ring) / 13 + i + sway * 3
                val long = size * ring
                val tip = Vec3(palette[i % palette.size]) * ((0.25 + 0.75 * near) * (1.25 - 0.4 * ring)).toFloat()
                draw(petal(head, angle, long, long * 0.3), petalColour(head, long, tip), within = ball(head, long))
            }
            draw({ p -> length(p - head) - size * 0.13 }, flat(vec(1.0, 0.75, 0.15) * near.toFloat()), within = ball(head, size * 0.13))
        }
    }

    /** [n] small discs all over the picture, in no order: what a list of brush strokes is like. */
    internal fun confetti(n: Int): DrawList<GVec2>.() -> Unit = {
        val random = Random(3)
        repeat(n) {
            val at = vec(random.nextDouble() * 3.6 - 1.8, random.nextDouble() * 2.2 - 1.1)
            val r = 1.2 / sqrt(n.toDouble()) * (0.5 + random.nextDouble())
            val c = vec(random.nextDouble(), random.nextDouble(), random.nextDouble())
            draw({ p -> length(p - at) - r }, flat(c), within = ball(at, r))
        }
    }

    /** [n] pebbles, each two spheres run together, lying about on the ground. */
    internal fun pebbles(n: Int): DrawList<GVec3>.() -> Unit = {
        val random = Random(7)
        repeat(n) {
            val r = 2.4 / sqrt(n.toDouble()) * (0.4 + random.nextDouble() * 0.6)
            val at = vec(random.nextDouble() * 6 - 3, random.nextDouble() * 6 - 3, r * 0.6 + random.nextDouble() * 0.3)
            val c = vec(0.3 + 0.6 * random.nextDouble(), 0.3 + 0.3 * random.nextDouble(), 0.3)
            draw(smoothUnion(sphere(r), sphere(r * 0.7).at(r, 0, 0), r * 0.5).turned(0, 0, 360 * random.nextDouble()).at(at), flat(c))
        }
    }

    /** What the include's functions used to be: a look at every drawing. */
    private fun walked(vec: String, centre: String, room: Int) = """
float s_walk_found($vec p, int found[$room], int count, out int which) {
    float best = 1.0E18;
    which = -1;
    for (int j = 0; j < count; j++) {
        int i = found[j];
        if (s_ball(i, p) > best) continue;
        float d = s_shape(i, p) * s_head(i, 5);
        if (d < best) { best = d; which = i; }
    }
    return best;
}
float s_walk($vec p, out int which) {
    float best = 1.0E18;
    which = -1;
    for (int i = 0; i < s_count(); i++) {
        if (s_ball(i, p) > best) continue;
        float d = s_shape(i, p) * s_head(i, 5);
        if (d < best) { best = d; which = i; }
    }
    return best;
}
int s_walk_along($vec from, $vec ray, float margin, out int found[$room]) {
    int n = 0;
    for (int i = 0; i < s_count() && n < $room; i++) {
        float r = s_head(i, 9);
        $vec c = $vec($centre) - from;
        if (r < 0.0 || length(c - ray * max(dot(c, ray), 0.0)) < r + margin) found[n++] = i;
    }
    return n;
}
"""

    private const val PAINT = """
vec3 picture(vec2 uv) {
    vec2 p = (uv * 2.0 - 1.0) * vec2(1.6, 1.0);
    vec3 c = mix(vec3(0.004, 0.012, 0.03), vec3(0.10, 0.05, 0.13), smoothstep(-0.6, 1.1, p.y));
    LOOP {
        float d = s_shape(i, p);
        c *= 1.0 - 0.4 * exp(-60.0 * max(d, 0.0));
        c = mix(c, s_shade(i, p), smoothstep(1.0, -1.0, d * 312.5));
    }
    return 1.0 - exp(-1.4 * c);
}
"""

    private const val PAINT_DOWN = """
vec3 picture(vec2 uv) {
    vec2 p = (uv * 2.0 - 1.0) * vec2(1.6, 1.0);
    vec3 c = vec3(0.0);
    float seen = 1.0;
    ivec2 at;
    for (int i = s_last(p, 0.05, at); i >= 0 && seen > 0.001; i = s_previous(p, 0.05, at)) {
        float d = s_shape(i, p), cover = smoothstep(1.0, -1.0, d * 312.5);
        c += seen * cover * s_shade(i, p);
        seen *= (1.0 - cover) * (1.0 - 0.4 * exp(-60.0 * max(d, 0.0)));
    }
    c += seen * mix(vec3(0.004, 0.012, 0.03), vec3(0.10, 0.05, 0.13), smoothstep(-0.6, 1.1, p.y));
    return 1.0 - exp(-1.4 * c);
}
"""

    private const val MARCH = """
vec3 picture(vec2 uv) {
    vec2 s = (uv * 2.0 - 1.0) * vec2(1.6, 1.0);
    vec3 eye = vec3(0.0, -4.5, 1.8), forward = normalize(vec3(0.0, 0.0, 0.1) - eye);
    vec3 right = normalize(cross(forward, vec3(0.0, 0.0, 1.0)));
    vec3 ray = normalize(forward * 2.0 + right * s.x + cross(right, forward) * s.y);
    float ground = ray.z < 0.0 ? -eye.z / ray.z : 20.0, t = 1.0;
    int which = -1;
    bool hit = false;
    BEFORE
    for (int n = 0; n < 600 && t < ground; n++) {
        float d = NEAREST;
        if (d < 0.0004 * t) { hit = true; break; }
        t += d;
    }
    if (!hit) return ray.z < 0.0 ? vec3(0.1) : vec3(0.02, 0.04, 0.08);
    vec3 p = eye + ray * t;
    vec2 k = vec2(1.0, -1.0) * 6e-4;
    vec3 n = normalize(k.xyy * s_shape(which, p + k.xyy) + k.yyx * s_shape(which, p + k.yyx) +
        k.yxy * s_shape(which, p + k.yxy) + k.xxx * s_shape(which, p + k.xxx));
    return s_shade(which, p) * (0.2 + 0.8 * max(dot(n, normalize(vec3(-0.5, -0.5, 0.8))), 0.0));
}
"""
    private val ways2 = listOf(
        "every drawing" to PAINT.replace("LOOP", "for (int i = 0; i < s_count(); i++) if (s_ball(i, p) <= 0.05)"),
        "first, next" to PAINT.replace("LOOP", "ivec2 at; for (int i = s_first(p, 0.05, at); i >= 0; i = s_next(p, 0.05, at))"),
        "last, previous, until covered" to PAINT_DOWN,
    )
    private const val ALONG = "int found[s_room]; int count = s_along(eye, ray, 0.0, found);"
    private fun walking(most: Int) = MARCH.replace("BEFORE", "int found[$most]; int count = s_walk_along(eye, ray, 0.0, found);")
        .replace("NEAREST", "s_walk_found(eye + ray * t, found, count, which)")
    private val ways3 = listOf(
        "every drawing" to MARCH.replace("BEFORE", "").replace("NEAREST", "s_walk(eye + ray * t, which)"),
        "every drawing, a list for each ray" to walking(256),
        "every drawing, 32 for each ray" to walking(32),
        "nearest" to MARCH.replace("BEFORE", "").replace("NEAREST", "s_nearest(eye + ray * t, which)"),
        "along, nearest" to MARCH.replace("BEFORE", ALONG).replace("NEAREST", "s_nearest(eye + ray * t, found, count, which)"),
    )

    /** One picture: its GPU time, how many balls and shapes a pixel looks at, and its colours. */
    private class Drawn(val ms: Double, val balls: Double, val shapes: Double, val colours: FloatArray)

    private fun draw(renderer: Renderer, pump: () -> Unit, box: Box, scene: ClosureScene<*>, way: String): Drawn {
        val centre = (0 until scene.dimensions).joinToString(", ") { "s_head(i, ${6 + it})" }
        val include = closuresIncludeSource(box, "s") + walked("vec${scene.dimensions}", centre, if ("[256]" in way) 256 else 32)
        val counted = include
            .replace(Regex("""(float s_ball\(int i, vec\d p\) \{)"""), "$1 balls++;")
            .replace(Regex("""(float s_box\(int at, vec\d p\) \{)"""), "$1 balls++;")
            .replace(Regex("""(vec\d [bc] = vec\d\([^;]*\) - from;)"""), "$1 balls++;")
            .replace(Regex("""(float s_shape\(int i, vec\d p\) \{)"""), "$1 shapes++;")
        check(counted != include)
        fun main(out: String) = """
void main() {
    uvec2 at = gl_GlobalInvocationID.xy;
    if (at.x >= $WIDE || at.y >= $HIGH) return;
    vec3 c = clamp(picture((vec2(at) + 0.5) / vec2($WIDE.0, $HIGH.0)), 0.0, 1.0);
    uint n = at.y * $WIDE + at.x;
    $out
}
"""
        val pixels = WIDE * HIGH
        fun run(text: String, time: Boolean): Pair<FloatArray, Double> = gpuProbe(renderer, "closures-bench", pump = pump) { probe ->
            val out = probe.fixture("pixels", pixels * 2)
            val stage = probe.stage("closures", text) { ssboResolver = { closuresBufferFor(box, it.name) { renderer } } }
            val meshes = List(if (time) MOST else 1) { n ->
                stage.mesh((WIDE + 7) / 8, (HIGH + 7) / 8, label = "draw$n") { bind("pixels") { out } }.also {
                    stage.module += "draw$n" to it
                    stage.module += "draw$n.barrier" to computeTask { _, cmd, _ -> computeMemoryBarrier(cmd, null as VulkanBuffer?) }
                }
            }
            fun times(k: Int) = meshes.forEachIndexed { n, m -> m.x = if (n < k) (WIDE + 7) / 8 else 0 }
            times(1)
            probe.settle(out, seconds = 60.0)
            val answer = probe.read(out)
            answer to if (time) seconds(renderer, pump, ::times) else Double.NaN
        }
        val colour = "pc.pixels.v[n] = dot(floor(c * 255.0 + 0.5), vec3(65536.0, 256.0, 1.0)); pc.pixels.v[n + $pixels] = 0.0;"
        val (colours, ms) = run(HEAD + include + way + main(colour), true)
        val (counts, _) = run(HEAD + counted + way + main("float k = c.x * 1e-9; pc.pixels.v[n] = float(balls) + k; pc.pixels.v[n + $pixels] = float(shapes);"), false)
        fun mean(from: Int) = (from until from + pixels).sumOf { counts[it].toDouble() } / pixels
        return Drawn(ms, mean(0), mean(pixels), colours.copyOf(pixels))
    }

    /**
     * Milliseconds for one drawing of the picture: frames that draw it 2k times against frames that draw it k
     * times, with k large enough that the frame waits for the GPU. This driver's timestamps read zero inside a
     * compute pass (see GEZIRA_GPU_TIMING.md). The records stay as they are meanwhile, so no CPU time is in it.
     */
    private fun seconds(renderer: Renderer, pump: () -> Unit, times: (Int) -> Unit): Double {
        repeat(2 * renderer.numImages) { pump() } // every image's buffer holds the scene before they stop being written
        val producers = LinkedHashMap(renderer.geometryProducers)
        renderer.geometryProducers.clear()
        fun frames(k: Int, n: Int): Double {
            times(k)
            repeat(4) { pump() }
            val from = System.nanoTime()
            repeat(n) { pump() }
            return ((System.nanoTime() - from) / 1e6 / n).also { println("  > x$k: %.2f ms a frame".format(it)) }
        }
        val once = frames(1, 3)
        if (once > 100) return once.also { renderer.geometryProducers.putAll(producers) } // far more than the frame around it
        var k = 1
        while (k < MOST / 2 && frames(k, 3) < 40) k *= 2
        val answers = List(5) { (frames(2 * k, 4) - frames(k, 4)) / k }.sorted()
        times(1)
        renderer.geometryProducers.putAll(producers)
        return answers[2]
    }

    /** The largest difference in any channel, in steps of 1/255, and how many pixels differ by more than one step. */
    private fun differ(a: FloatArray, b: FloatArray): Pair<Int, Int> {
        var worst = 0
        var many = 0
        for (n in a.indices) {
            val x = a[n].toInt()
            val y = b[n].toInt()
            val d = maxOf(abs((x shr 16) - (y shr 16)), abs((x shr 8 and 255) - (y shr 8 and 255)), abs((x and 255) - (y and 255)))
            worst = max(worst, d)
            if (d > 1) many++
        }
        return worst to many
    }

    private fun save(name: String, colours: FloatArray) {
        val image = java.awt.image.BufferedImage(WIDE, HIGH, java.awt.image.BufferedImage.TYPE_INT_RGB)
        for (y in 0 until HIGH) for (x in 0 until WIDE) image.setRGB(x, HIGH - 1 - y, colours[y * WIDE + x].toInt())
        val to = java.io.File("build/closures-bench").also { it.mkdirs() }.resolve("$name.png")
        javax.imageio.ImageIO.write(image, "png", to)
    }

    private class Case(val name: String, val dimensions: Int, val fill: (ClosureScene<*>, Box, Boolean) -> Unit)

    @Suppress("UNCHECKED_CAST")
    private fun cases() = listOf(1000, 4000, 16000).flatMap { n ->
        fun flat(name: String, what: DrawList<GVec2>.() -> Unit) = Case("$name $n", 2) { s, b, still -> b.drawInto(s as Closures2D, still = still, block = what) }
        listOf(
            flat("meadow", meadow(n / 41, 1.0, stems = false)),
            flat("meadow with bounded stems", meadow(n / 41, 1.0, stems = true)),
            flat("confetti", confetti(n)),
            Case("pebbles $n", 3) { s, b, still -> b.drawInto(s as Closures3D, still = still, block = pebbles(n)) },
        )
    }

    private fun sceneOf(case: Case, still: Boolean = false): Pair<Box, ClosureScene<*>> {
        val box = Box("closures-bench")
        val scene = if (case.dimensions == 2) box.closures2DHere("s", capacity = 8_000_000) else box.closures3DHere("s", capacity = 8_000_000)
        case.fill(scene, box, still)
        return box to scene
    }

    /**
     * How long a frame takes to pack: with one thread and with several, turn about so that both meet the same
     * machine, then the index alone and a scene where nothing moved. Medians of 40 after 40 to warm up.
     */
    private fun packing(case: Case): String {
        fun median(times: List<Double>) = times.drop(40).sorted()[20]
        fun time(f: () -> Unit): Double { val from = System.nanoTime(); f(); return (System.nanoTime() - from) / 1e6 }
        val (_, scene) = sceneOf(case)
        val shared = ClosureScene.shared
        val one = ArrayList<Double>()
        val several = List(80) {
            ClosureScene.shared = Int.MAX_VALUE
            one += time { scene.pack() }
            ClosureScene.shared = shared
            time { scene.pack() }
        }
        val packed = scene.pack()
        val balls = FloatArray(scene.drawings * 4)
        for (i in 0 until scene.drawings) packed.copyInto(balls, i * 4, 1 + i * ClosureScene.HEADER + 6, 1 + i * ClosureScene.HEADER + 10)
        val index = List(80) { time { ClosureIndex(case.dimensions, balls) } }
        val (_, still) = sceneOf(case, still = true)
        val again = List(80) { time { still.pack() } }
        return "%-34s %6d drawings %8d floats   one thread %6.2f ms, several %6.2f, of which index %5.2f; still %5.2f".format(
            case.name, scene.drawings, scene.floats, median(one), median(several), median(index), median(again),
        )
    }

    /** Time every case and print the table. */
    @JvmStatic
    fun main(args: Array<String>) {
        val lines = ArrayList<String>()
        fun say(s: String) { lines += s; println("  > $s") }
        val only = args.firstOrNull { it.startsWith("only=") }?.removePrefix("only=")
        val cases = cases().filter { only == null || Regex(only).containsMatchIn(it.name) }
        for (case in cases) say(packing(case))
        if ("cpu" !in args) {
            Options.enableVR = false
            Options.vsync = false
            val window = Window("Closure scenes bench")
            val renderer = Renderer(window)
            val pump = { window.pollEvents(); renderer.render() }
            for (case in cases) {
                val (box, scene) = sceneOf(case)
                val ways = if (case.dimensions == 2) ways2 else ways3
                val drawn = ways.map { (way, glsl) -> way to draw(renderer, pump, box, scene, glsl) }
                say("${case.name}: ${scene.drawings} drawings, ${scene.floats} floats")
                for ((way, d) in drawn) {
                    val (worst, many) = differ(drawn[if ("ray" in way || "along" in way) 1 else 0].second.colours, d.colours)
                    say("    %-36s %8.2f ms   %9.1f looks %7.1f shapes a pixel   differs by at most %d/255, by more than 1 in %d pixels".format(way, d.ms, d.balls, d.shapes, worst, many))
                }
                for ((way, d) in drawn) save("${case.name}-$way".replace(Regex("\\W+"), "-"), d.colours)
            }
        }
        println("closure scenes bench")
        lines.forEach { println("  | $it") }
        println("closure scenes bench done")
        exitProcess(0)
    }
}
