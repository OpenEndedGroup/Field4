package afield.examples.four

import afield.graphics.render.ComputeMesh
import afield.graphics.render.ComputeModule
import afield.graphics.render.Parameters
import afield.graphics.render.pointer
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import afield.lang.mojo.MojoBuffer
import afield.lang.mojo.mojoBuffer
import kotlin.system.exitProcess

/*
FIELD_TEST
id: four.mojo-vulkan-share.smoke
requiresDisplay: true
runner: jvm-main
entrypoint: afield.examples.four.MojoVulkanShareSmoke
tags: [smoke, four, gpu, mojo]
timeoutSec: 120
expect:
  exitCode: 0
  stdoutContains:
    - "mojo buffer share PASSED"
  stdoutNotContains:
    - "VUID-"
    - "Validation Error"
  stderrNotContains:
    - "VUID-"
    - "Validation Error"
*/
/**
 * A [MojoBuffer] handed straight to a compute shader, which needs no Mojo installed. Every frame the CPU
 * fills the buffer with that frame's number while the frame before may still be running; the
 * shader reads all of it several times over and counts, in a second shared buffer, every value that is
 * not the number it was sent with. It does so again after a resize, and with the copy a device that cannot
 * import memory gets.
 */
object MojoVulkanShareSmoke {
    private const val COUNT = 1 shl 20
    private const val FRAMES = 60

    private val shader = """
        #version 460
        #extension GL_EXT_buffer_reference : require
        layout(local_size_x = 64) in;
        layout(std430, buffer_reference) buffer Floats { float v[]; };
        layout(push_constant) uniform Push { Floats values; Floats wrong; int count; float expected; } pc;
        void main() {
            uint i = gl_GlobalInvocationID.x;
            float bad = 0.0;
            for (uint k = 0u; k < 24u; k++) if (pc.values.v[(i * 7u + k * 40961u) % uint(pc.count)] != pc.expected) bad += 1.0;
            pc.wrong.v[i] += bad;
        }
    """.trimIndent()

    private var ComputeMesh.values: () -> MojoBuffer by ComputeMesh.BoundFromStructure()
    private var ComputeMesh.wrong: () -> MojoBuffer by ComputeMesh.BoundFromStructure()
    private var ComputeMesh.count: () -> Int by ComputeMesh.BoundFromStructure()
    private var ComputeMesh.expected: () -> Float by ComputeMesh.BoundFromStructure()

    @JvmStatic
    fun main(args: Array<String>) {
        Options.doVulkanSDK()
        Options.enableVR = false
        Options.validate = true
        val window = Window("Mojo buffer share")
        val renderer = Renderer(window)
        try {
            check(renderer.instance.validationActive) { "This test requires Vulkan validation" }
            val module = ComputeModule(Parameters(renderer = renderer, compute = shader, name = "MojoShare")).pointer()
            val values = mojoBuffer("smoke values", COUNT)
            val wrong = mojoBuffer("smoke wrong", COUNT)
            var expected = 0f
            val pass = ComputeMesh(renderer, module)
            pass.x = COUNT / 64
            pass.values = { values }
            pass.wrong = { wrong }
            pass.count = { values.count }
            pass.expected = { expected }
            module += "pass" to pass
            renderer += "mojo-share" to module

            /** Frames of writing through [write], and how many values the shader found wrong. */
            fun mistakes(write: (Float) -> Unit): Double {
                wrong.segment.fill(0)
                repeat(FRAMES) {
                    expected += 1f
                    write(expected)
                    window.pollEvents()
                    renderer.render()
                }
                return wrong.toFloatArray().sumOf { it.toDouble() }
            }

            val asked = mistakes { n -> values.asFloatBuffer().let { b -> while (b.hasRemaining()) b.put(n) } }
            check(asked == 0.0) { "$asked values were read before or after the frame they belong to" }
            mojoBuffer("smoke values", COUNT / 2)
            val resized = mistakes { n -> values.asFloatBuffer().let { b -> while (b.hasRemaining()) b.put(n) } }
            check(resized == 0.0) { "after a resize, $resized values were wrong" }
            // The same with a view kept from before the first frame, which nothing makes wait: this is
            // what the wait is for. Only reported, as a fast enough GPU could still win the race.
            val kept = values.asFloatBuffer()
            val torn = mistakes { n -> for (i in 0 until kept.capacity()) kept.put(i, n) }
            println("in place: ${values.isSharedWith(renderer)}; driver ${renderer.physicalDevice.driverName}; values wrong without the wait: $torn")
            // Where a device cannot import memory each frame gets a copy, so even that view is safe.
            System.setProperty("afield.mojo.share", "copy")
            val copied = mojoBuffer("smoke copied", COUNT / 2)
            val view = copied.asFloatBuffer()
            pass.values = { copied }
            val behind = mistakes { n -> for (i in 0 until view.capacity()) view.put(i, n) }
            check(!copied.isSharedWith(renderer)) { "the copy was not used" }
            check(behind == 0.0) { "with a copy for each frame, $behind values were wrong" }
            println("mojo buffer share PASSED")
        } catch (t: Throwable) {
            t.printStackTrace()
            renderer.cleanup()
            exitProcess(1)
        }
        renderer.cleanup()
        exitProcess(0)
    }
}
