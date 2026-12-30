package afield.graphics.paint

import afield.document.graph.Box
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.util.gpuProbe
import afield.math.linalg.Vec4
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.random.Random
import kotlin.system.exitProcess

/*
FIELD_TEST
id: four.pigments.gpu
requiresDisplay: true
runner: jvm-main
entrypoint: afield.graphics.paint.ShaderPigmentsGpuSmoke
tags: [smoke, four, gpu, compute, probe, paint]
timeoutSec: 240
expect:
  exitCode: 0
  stdoutContains:
    - "pigments on the GPU PASSED"
*/
/**
 * `#include "pigments/<name>"` on a real GPU against the paint engine and against Kotlin: 65,536 random layers in each of four palettes of
 * twelve pigments, one after another in the same shader.
 */
object ShaderPigmentsGpuSmoke {
    private const val POINTS = 65536
    private const val COUNT = 12

    @JvmStatic
    fun main(args: Array<String>) {
        Options.enableVR = false
        val window = Window("Pigments")
        val renderer = Renderer(window)
        val failures = try {
            check(renderer, window)
        } finally {
            renderer.cleanup()
            window.cleanup()
        }
        println(if (failures == 0) "pigments on the GPU PASSED" else "pigments on the GPU FAILED ($failures)")
        exitProcess(if (failures == 0) 0 else 1)
    }

    private fun check(renderer: Renderer, window: Window): Int =
        gpuProbe(renderer, "pigments", pump = { window.pollEvents(); renderer.render() }) { probe ->
            val box = Box("pigments")
            val random = Random(8)
            var case = PigmentCases.mixtures(POINTS, COUNT, random)
            val palette = box.pigmentsHere("paint") { case.pigments }
            val inputs = probe.fixture("inputs", POINTS * (COUNT + 3))
            val output = probe.fixture("light", POINTS * 6)
            probe.upload(inputs, case.inputs)
            probe.stage(
                "layers", """
                |#version 450
                |#extension GL_EXT_buffer_reference : require
                |${pigmentsIncludeSource(box, "paint")}
                |layout(local_size_x = 64) in;
                |layout(std430, buffer_reference, buffer_reference_align = 4) buffer Floats { float v[]; };
                |layout(push_constant) uniform Push { Floats inputs; Floats light; } pc;
                |void main() {
                |    int i = int(gl_GlobalInvocationID.x);
                |    int at = i * ($COUNT + 3);
                |    float a[$COUNT];
                |    for (int j = 0; j < $COUNT; j++) a[j] = pc.inputs.v[at + j];
                |    vec3 ground = vec3(pc.inputs.v[at + $COUNT], pc.inputs.v[at + $COUNT + 1], pc.inputs.v[at + $COUNT + 2]);
                |    vec3 right = paint_over(a, ground);
                |    vec3 wrong = paint_layer(paint_optics(a) * vec4(vec3(0.5), 1.0), ground); // as if light crossed the layer once
                |    for (int c = 0; c < 3; c++) { pc.light.v[6 * i + c] = right[c]; pc.light.v[6 * i + 3 + c] = wrong[c]; }
                |}
                |""".trimMargin(),
            ) { ssboResolver = { pigmentsBufferFor(box, it.name) { renderer } } }.dispatch(groups = POINTS / 64) {
                bind("inputs") { inputs }
                bind("light") { output }
            }
            for (n in 1..4) {
                if (n > 1) {
                    case = PigmentCases.mixtures(POINTS, COUNT, random)
                    probe.upload(inputs, case.inputs)
                    // Run loop ticks are what make a palette ask its block again, and there are none in this process.
                    box.pigmentsHere("paint") { case.pigments }
                    repeat(6) { renderer.render() }
                }
                probe.settle(output)
                val got = probe.read(output)
                val gpu = FloatArray(3 * POINTS) { got[it / 3 * 6 + it % 3] }
                val wrong = FloatArray(3 * POINTS) { got[it / 3 * 6 + 3 + it % 3] }
                val engine = PaintNative.legacy.kmLayers(case.optics, case.grounds)
                fun apart(a: FloatArray, b: FloatArray) = a.indices.maxOf { abs(a[it] - b[it]) }
                val kotlin = case.worst(gpu) { ks, ground -> layer(ks, ground) }
                println("palette $n: GPU against engine %.1e, against Kotlin %.1e, half the absorption against engine %.2f".format(apart(gpu, engine), kotlin, apart(wrong, engine)))
                probe.atMost("palette $n: GPU against engine", apart(gpu, engine), 5e-5)
                probe.atMost("palette $n: GPU against Kotlin", kotlin, 5e-6)
                probe.atLeast("palette $n: a wrong formula against the engine", apart(wrong, engine), 0.1)
            }
            probe.exactly("compiles for four palettes", palette.compiles, 1)
            probe.verdict("pigments")
        }
}

/** Random layers of paint: what each is made of, for a shader, and its optics and ground, for the engine and Kotlin. */
internal class PigmentCases(val pigments: List<WaterPigment>, val inputs: FloatArray, val optics: FloatArray, val grounds: FloatArray) {
    /** The furthest that any channel of [got] is from what [calculate] says of its optics and ground. */
    fun worst(got: FloatArray, calculate: (DoubleArray, DoubleArray) -> DoubleArray): Double {
        var worst = 0.0
        for (i in 0 until optics.size / 4) {
            val light = calculate(DoubleArray(4) { optics[4 * i + it].toDouble() }, DoubleArray(3) { grounds[3 * i + it].toDouble() })
            for (c in 0..2) worst = max(worst, abs(light[c] - got[3 * i + c]).let { if (it.isNaN()) Double.POSITIVE_INFINITY else it })
        }
        return worst
    }

    companion object {
        /** From a thousandth of a µg/mm² to thirty. */
        private fun Random.amount() = 10.0.pow(nextDouble(-3.0, 1.5))

        private fun Random.pigment(i: Int) = WaterPigment.of(
            "made-up $i", Vec4(nextFloat(), nextFloat(), nextFloat(), 1f), strength = 10.0.pow(nextDouble(-0.5, 0.8)), opacity = 10.0.pow(nextDouble(-2.5, 0.5)),
        )

        /** [n] layers with up to [count] pigments, the first seven of them [Watercolors], over random linear grounds. */
        fun mixtures(n: Int, count: Int, random: Random): PigmentCases {
            val pigments = (Watercolors.names.map { Watercolors[it] } + List(count) { random.pigment(it) }).take(count).shuffled(random)
            val inputs = FloatArray(n * (count + 3))
            val optics = FloatArray(4 * n)
            val grounds = FloatArray(3 * n)
            for (i in 0 until n) {
                val share = random.nextDouble()
                val ks = DoubleArray(4)
                for (j in 0 until count) {
                    val amount = if (random.nextDouble() < share) random.amount().toFloat() else 0f
                    inputs[i * (count + 3) + j] = amount
                    for (c in 0..2) ks[c] += pigments[j].k[c] * amount
                    ks[3] += pigments[j].s * amount
                }
                for (c in 0..3) optics[4 * i + c] = ks[c].toFloat()
                for (c in 0..2) {
                    grounds[3 * i + c] = random.nextFloat()
                    inputs[i * (count + 3) + count + c] = grounds[3 * i + c]
                }
            }
            return PigmentCases(pigments, inputs, optics, grounds)
        }
    }
}
