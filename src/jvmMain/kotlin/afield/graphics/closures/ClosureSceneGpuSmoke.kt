package afield.graphics.closures

import afield.document.graph.Box
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.util.GpuProbe
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.util.gpuProbe
import afield.math.linalg.vec
import kotlin.system.exitProcess

/*
FIELD_TEST
id: four.closures.gpu
requiresDisplay: true
runner: jvm-main
entrypoint: afield.graphics.closures.ClosureSceneGpuSmoke
tags: [smoke, four, gpu, compute, probe, closures]
timeoutSec: 240
expect:
  exitCode: 0
  stdoutContains:
    - "closure scenes gpu PASSED"
*/
/**
 * Closure scenes on a real GPU: a ray that passes more drawings than `<name>_along` has room for still
 * meets the nearest one, and a scene that outgrows its buffer keeps drawing.
 */
object ClosureSceneGpuSmoke {
    private const val HEAD = """#version 460
#extension GL_EXT_buffer_reference : require
#extension GL_EXT_scalar_block_layout : require
layout(local_size_x = 64) in;
layout(buffer_reference, scalar) buffer Answers { float v[]; };
layout(push_constant, scalar) uniform Push { Answers answers; } pc;
"""

    private fun stage(probe: GpuProbe, renderer: Renderer, box: Box, name: String, main: String) = probe.stage(
        name, "$HEAD${closuresIncludeSource(box, name)}\nvoid main() { uint n = gl_GlobalInvocationID.x; $main }",
    ) { ssboResolver = { closuresBufferFor(box, it.name) { renderer } } }

    /** Forty balls in a row along x, the furthest first: a ray from the left meets the last one drawn. */
    private fun crowdedRay(renderer: Renderer, pump: () -> Unit): Int = gpuProbe(renderer, "closures-ray", pump = pump) { probe ->
        val box = Box("closures-ray")
        val scene = box.closures3DHere("row")
        box.drawInto(scene) {
            for (i in 40 downTo 1) {
                val at = vec(i, 0, 0)
                draw({ p -> length(p - at) - 0.2 }, flat(vec(1, 1, 1)), within = ball(at, 0.2))
            }
        }
        val out = probe.fixture("out", 64)
        stage(
            probe, renderer, box, "row", """
            int found[32]; int which; int whole;
            vec3 from = vec3(-float(n) * 0.1, 0.0, 0.0);
            int count = row_along(from, vec3(1.0, 0.0, 0.0), 0.0, found);
            pc.answers.v[n] = row_nearest(from, found, count, which) - row_nearest(from, whole) + float(which != whole);
            """,
        ).dispatch(1) { bind("answers") { out } }
        probe.settle(out)
        probe.atMost("distance missed by a ray that meets 40 drawings", probe.read(out).max(), 1e-4, buffer = "out")
        probe.verdict("closures: a crowded ray")
    }

    /** A scene made with room for one disc is given a hundred, and then asked for again with more room. */
    private fun outgrown(renderer: Renderer, pump: () -> Unit): Int = gpuProbe(renderer, "closures-grow", pump = pump) { probe ->
        val box = Box("closures-grow")
        var discs = 1
        fun draw(scene: Closures2D) = box.drawInto(scene) {
            repeat(discs) { i ->
                val at = vec(i, 0)
                draw({ p -> length(p - at) - 0.25 }, flat(vec(1, 1, 1)), within = ball(at, 0.25))
            }
        }
        draw(box.closures2DHere("discs", capacity = 100))
        val out = probe.fixture("out", 128)
        fun ask() = stage(
            probe, renderer, box, "discs",
            "int which; pc.answers.v[n] = n < 64 ? float(discs_count()) : discs_nearest(vec2(99.0, 1.0), which);",
        ).dispatch(2) { bind("answers") { out } }
        fun answer(what: String, count: Int, distance: Double) {
            try {
                probe.settleUntil(out, seconds = 6.0, readyLabel = what) { probe.read(out)[0] == count.toFloat() }
                probe.atMost("$what: error in the distance", kotlin.math.abs(probe.read(out)[64] - distance), 1e-3, buffer = "out")
            } catch (e: Throwable) {
                probe.fail("$what: ${e.message?.lines()?.first()}")
            }
        }
        ask()
        probe.settle(out)
        answer("one disc", 1, kotlin.math.sqrt(99.0 * 99.0 + 1) - 0.25)
        discs = 100
        answer("a hundred discs in a buffer for one", 100, 0.75)
        draw(box.closures2DHere("discs", capacity = 65536))
        ask()
        answer("a hundred discs after asking for more room", 100, 0.75)
        probe.verdict("closures: outgrowing the buffer")
    }

    /** The four ways through a flat list at 4096 points, against a look at every drawing, with and without balls. */
    private fun everyWay(renderer: Renderer, pump: () -> Unit): Int = gpuProbe(renderer, "closures-walk", pump = pump) { probe ->
        val box = Box("closures-walk")
        val random = kotlin.random.Random(5)
        box.drawInto(box.closures2DHere("s")) {
            repeat(700) { i ->
                val at = vec(random.nextDouble() * 4 - 2, random.nextDouble() * 4 - 2)
                val r = if (i % 50 == 0) 1.0 else 0.05
                draw({ p -> length(p - at) - r }, flat(vec(1, 1, 1)), within = if (i % 70 == 3) null else ball(at, r))
            }
        }
        val out = probe.fixture("out", 4096)
        stage(
            probe, renderer, box, "s", """
            vec2 p = (vec2(n % 64, n / 64) / 64.0 - 0.5) * 6.0;
            float margin = float(n % 5) * 0.11, wrong = 0.0;
            ivec2 at;
            int i = s_first(p, margin, at);
            for (int j = 0; j < s_count(); j++) if (s_ball(j, p) <= margin) { if (i != j) wrong++; i = s_next(p, margin, at); }
            if (i != -1) wrong++;
            i = s_last(p, margin, at);
            for (int j = s_count() - 1; j >= 0; j--) if (s_ball(j, p) <= margin) { if (i != j) wrong++; i = s_previous(p, margin, at); }
            if (i != -1) wrong++;
            float least = 1e18;
            for (int j = 0; j < s_count(); j++) least = min(least, s_shape(j, p));
            if (abs(s_nearest(p, i) - least) > 1e-5) wrong++;
            pc.answers.v[n] = wrong;
            """,
        ).dispatch(64) { bind("answers") { out } }
        probe.settle(out)
        probe.atMost("points where a walk differs from a look at every drawing", probe.read(out).count { it != 0f }, 0, buffer = "out")
        probe.verdict("closures: first, next, last, previous, nearest")
    }

    /** Run all three and exit with 0 when they pass. */
    @JvmStatic
    fun main(args: Array<String>) {
        Options.enableVR = false
        Options.vsync = false
        val window = Window("Closure scenes")
        val renderer = Renderer(window)
        val pump = { window.pollEvents(); renderer.render() }
        val failures = crowdedRay(renderer, pump) + everyWay(renderer, pump) + outgrown(renderer, pump)
        println("closure scenes gpu ${if (failures == 0) "PASSED" else "FAILED ($failures)"}")
        exitProcess(if (failures == 0) 0 else 1)
    }
}
