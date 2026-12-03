package afield.examples.four

import afield.graphics.render.ComputeModule
import afield.graphics.render.Module
import afield.graphics.render.Parameters
import afield.graphics.render.parameters
import afield.graphics.render.pointer
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.device.DeviceClosedException
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/*
FIELD_TEST
id: four.shader-update.teardown-race
requiresDisplay: true
runner: jvm-main
entrypoint: afield.examples.four.ShaderUpdateTeardownRaceSmoke
tags: [smoke, four, gpu, shaders, lifecycle]
timeoutSec: 180
expect:
  exitCode: 0
  stdoutContains:
    - "shader update teardown race PASSED"
  stdoutNotContains:
    - "VUID-"
    - "Validation Error"
  stderrNotContains:
    - "VUID-"
    - "Validation Error"
*/
/**
 * A Renderer torn down while other threads are rebuilding pipelines on its device.
 *
 * Shader hot reload and `stack.auto` slot updates build their new pipeline (shader modules, then
 * `vkCreate*Pipelines`) on `Runloop.miscPool`, while teardown runs on the main runloop. Before
 * `DeviceLifetime`, nothing ordered the two: a build that began before teardown called
 * `vkCreateShaderModule` on the freed `VkDevice`, and the validation layer aborted the JVM in
 * `vvl::GetDeviceFromKey` (crash report `java-2026-12-01-041605.ips`, thread `afield-misc-2`).
 *
 * Here two threads rebuild a graphics and a compute module in a loop, and the main thread calls
 * `Renderer.cleanup()` in the middle. Each builder must stop with [DeviceClosedException], the
 * process must survive, and an update built before teardown and never installed must have been
 * destroyed by the teardown (its claim fails, and the validation layer reports no leaked object).
 */
object ShaderUpdateTeardownRaceSmoke {
    private val VERTEX = """
        #version 450
        layout(location = 0) in vec3 pos;
        void main() { gl_Position = vec4(pos, 1.0); }
    """.trimIndent()

    private val FRAGMENT = """
        #version 450
        layout(location = 0) out vec4 outColor;
        void main() { outColor = vec4(1.0, 0.5, 0.25, 1.0); }
    """.trimIndent()

    private val COMPUTE = """
        #version 450
        layout(local_size_x = 64) in;
        shared float scratch[64];
        void main() { scratch[gl_LocalInvocationID.x] = float(gl_GlobalInvocationID.x); }
    """.trimIndent()

    /** Builds per thread before teardown starts, so both are mid-loop when it does. */
    private const val WARM_BUILDS = 20

    @JvmStatic
    fun main(args: Array<String>) {
        Options.doVulkanSDK()
        Options.enableVR = false
        Options.validate = true
        val window = Window("Shader update teardown race")
        val renderer = Renderer(window)
        println("validation active: ${renderer.instance.validationActive}")

        val graphics = Module(parameters(renderer) {
            name = "teardown-race-graphics"
            vertex = VERTEX
            fragment = FRAGMENT
        }).pointer()
        val compute = ComputeModule(Parameters(renderer = renderer, compute = COMPUTE, name = "teardown-race-compute")).pointer()
        check(graphics.current.valid) { "the graphics module did not build" }
        check(compute.current.valid) { "the compute module did not build" }
        renderer += "teardown-race-graphics" to graphics
        repeat(4) {
            window.pollEvents()
            renderer.render()
        }

        // Built now, never installed or discarded: teardown has to destroy it.
        val orphan = graphics.current.buildPipelineUpdate(graphics.current.vi, graphics.current.fi)

        class Builder(val label: String, val rebuild: () -> Unit) {
            val built = AtomicInteger()
            @Volatile var ending: Throwable? = null
            val thread = thread(name = "afield-misc-race-$label") {
                try {
                    while (true) {
                        rebuild()
                        built.incrementAndGet()
                    }
                } catch (t: Throwable) {
                    ending = t
                }
            }
        }

        val builders = listOf(
            Builder("graphics") {
                val m = graphics.current
                m.destroyUnusedPipelineUpdate(m.buildPipelineUpdate(m.vi, m.fi))
            },
            Builder("compute") {
                val m = compute.current
                m.destroyUnusedPipelineUpdate(m.buildPipelineUpdate(m.ci))
            },
        )

        val deadline = System.nanoTime() + 60_000_000_000L
        while (builders.any { it.built.get() < WARM_BUILDS && it.thread.isAlive } && System.nanoTime() < deadline) {
            Thread.sleep(5)
        }
        builders.forEach { b ->
            check(b.thread.isAlive && b.built.get() >= WARM_BUILDS) {
                "${b.label} builder did not get going: built=${b.built.get()} ending=${b.ending}"
            }
        }
        val before = builders.map { it.built.get() }
        try {
            renderer.cleanup()
        } finally {
            builders.forEach { it.thread.join(30_000) }
            window.cleanup()
        }
        println("builds before teardown began: ${builders.map { it.label }.zip(before)}")

        builders.forEach { b ->
            check(!b.thread.isAlive) { "${b.label} builder is still running after teardown" }
            val ending = b.ending
            check(ending is DeviceClosedException) { "${b.label} builder ended with $ending, not DeviceClosedException" }
            println("${b.label}: ${b.built.get()} builds, then refused: ${ending.message}")
        }
        check(orphan.held?.claim() == false) { "teardown left the uninstalled update for someone to claim" }
        println("uninstalled update destroyed by teardown")

        println("shader update teardown race PASSED")
        exitProcess(0)
    }
}
