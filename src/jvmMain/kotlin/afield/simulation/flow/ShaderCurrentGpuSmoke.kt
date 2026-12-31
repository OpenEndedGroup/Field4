package afield.simulation.flow

import afield.document.graph.Box
import afield.geometry.path.MapPoint
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.util.GpuProbe
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.util.gpuProbe
import afield.math.linalg.vec
import kotlin.math.abs
import kotlin.random.Random
import kotlin.system.exitProcess

/*
FIELD_TEST
id: four.currents.gpu
requiresDisplay: true
runner: jvm-main
entrypoint: afield.simulation.flow.ShaderCurrentGpuSmoke
tags: [smoke, four, gpu, compute, probe, currents]
timeoutSec: 240
expect:
  exitCode: 0
  stdoutContains:
    - "shader currents gpu PASSED"
*/
/** `#include "currents/<name>"` on a real GPU against Kotlin, at 4096 points, and again after the current has changed under the shader. */
object ShaderCurrentGpuSmoke {
    private const val POINTS = 4096

    private fun source(river: ShaderCurrent) = """#version 460
#extension GL_EXT_buffer_reference : require
#extension GL_EXT_scalar_block_layout : require
layout(local_size_x = 64) in;
layout(buffer_reference, scalar) buffer Answers { float v[]; };
layout(push_constant, scalar) uniform Push { Answers answers; } pc;
${river.glsl()}
void main() {
    uint n = gl_GlobalInvocationID.x;
    vec2 p = vec2(n % 64, n / 64) * vec2(8.0, 6.0) - 20.0;
    vec2 v; mat2 g; float s;
    river_sample(p, v, g, s);
    vec2 later = river_carry(p, 0.02);
    float all[9] = float[9](v.x, v.y, g[0][0], g[1][0], g[0][1], s, river_vorticity(p), later.x, later.y);
    for (int i = 0; i < 9; i++) pc.answers.v[n * 9u + i] = all[i];
}
"""

    private fun tangle(seed: Int, count: Int) = Random(seed).let { r ->
        Current(List(count) { Eddy(r.nextDouble() * 480, r.nextDouble() * 360, 20 + r.nextDouble() * 120, r.nextDouble() * 200 - 100) }, vec(4, -7))
    }

    /** The largest difference from Kotlin in each number, as a fraction of the largest that number gets. */
    private fun worst(current: Current, gpu: FloatArray): Double {
        val step = Carried(current, 0.02, 1)
        val s = CurrentSample()
        val cpu = Array(9) { DoubleArray(POINTS) }
        for (n in 0 until POINTS) {
            val x = (n % 64) * 8.0 - 20
            val y = (n / 64) * 6.0 - 20
            current.sample(x, y, s)
            val p = MapPoint(x, y).also { step.push(it) }
            [s.u, s.v, s.ux, s.uy, s.vx, s.stream, s.vx - s.uy, p.x, p.y].forEachIndexed { i, v -> cpu[i][n] = v }
        }
        return (0 until 9).maxOf { i ->
            (0 until POINTS).maxOf { abs(gpu[it * 9 + i] - cpu[i][it]) } / cpu[i].maxOf { abs(it) }
        }
    }

    /** Run it and exit with 0 when it passes. */
    @JvmStatic
    fun main(args: Array<String>) {
        Options.enableVR = false
        Options.vsync = false
        val window = Window("Shader currents")
        val renderer = Renderer(window)
        val failures = gpuProbe(renderer, "currents", pump = { window.pollEvents(); renderer.render() }) { probe: GpuProbe ->
            val box = Box("currents-gpu")
            var flow = tangle(1, 60)
            val river = box.currentHere("river") { flow }
            val out = probe.fixture("out", POINTS * 9)
            probe.stage("currents", source(river)) {
                ssboResolver = { currentsBufferFor(box, it.name) { renderer } }
            }.dispatch(POINTS / 64) { bind("answers") { out } }
            for ((what, count) in ["60 eddies" to 60, "600 eddies, with no compile" to 600, "one eddy" to 1]) {
                flow = tangle(count, count)
                val now = flow
                // the count changes before the numbers in flight do, so wait for the answers to be this current's
                probe.settleUntil(out, seconds = 8.0, readyLabel = what) { worst(now, probe.read(out)) < 1e-3 }
                val error = worst(now, probe.read(out))
                println("$what: worst difference from Kotlin $error of the largest value")
                probe.atMost("$what: difference from Kotlin", error, 1e-4, buffer = "out")
            }
            probe.verdict("currents: velocity, gradient, stream, vorticity, carry")
        }
        println("shader currents gpu ${if (failures == 0) "PASSED" else "FAILED ($failures)"}")
        exitProcess(if (failures == 0) 0 else 1)
    }
}
