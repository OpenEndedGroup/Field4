package afield.examples.four

import afield.graphics.render.*
import afield.graphics.scene.*
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.buffers.*
import afield.graphics.vulkan.targets.RenderToTexture
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import afield.math.linalg.*
import org.lwjgl.vulkan.VK10.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.system.exitProcess

/*
FIELD_TEST
id: four.mesh.direct
requiresDisplay: true
runner: jvm-main
entrypoint: afield.examples.four.DirectMeshSmoke
tags: [smoke, four, gpu, mesh]
timeoutSec: 180
expect:
  exitCode: 0
  stdoutContains:
    - "DirectMeshSmoke finished"
  stdoutNotContains:
    - "VUID-"
    - "Validation Error"
  stderrNotContains:
    - "VUID-"
    - "Validation Error"
*/
object DirectMeshSmoke {
    @JvmStatic fun main(args: Array<String>) {
        Options.enableVR = false
        Options.validate = true
        val window = Window("Task and mesh readback")
        val renderer = Renderer(window)
        try {
            if (System.getenv("MESA_KK_DIRECT_MESH") == "1" ||
                Options.macVulkanDriver == Options.MacVulkanDriver.KOSMICKRISPMESH) {
                check(renderer.device.directMeshOnly && renderer.device.enableMeshShading) {
                    "Expected the experimental KosmicKrisp ICD with task and mesh features"
                }
            }
            if (renderer.device.enableMeshShading) exercise(renderer, window)
            else {
                println("Skipping task and mesh readback on ${renderer.physicalDevice.deviceName}")
            }
        } finally { renderer.cleanup(); window.cleanup() }
        println("DirectMeshSmoke finished")
        exitProcess(0)
    }

    private fun exercise(renderer: Renderer, window: Window) {
        val target = RenderToTexture(renderer) {
            width = 64; height = 64; useDepth = false
            format = VK_FORMAT_R32G32B32A32_SFLOAT
            clearColor = Vector4f(0f, 0f, 0f, 0f)
        }
        renderer.renderList.preTargets["mesh"] = target
        val module = MeshModule(parameters(renderer) {
            task = """
                #version 460
                #extension GL_EXT_mesh_shader : require
                layout(local_size_x=32) in;
                layout(set=0, binding=0, std430) readonly buffer Settings { vec4 counts; };
                layout(push_constant) uniform Params { vec2 origin; };
                struct Batch { vec2 base; uint row; };
                taskPayloadSharedEXT Batch batch;
                void main() {
                    uint row = gl_WorkGroupID.x;
                    if (counts[row] == 0) EmitMeshTasksEXT(0, 1, 1);
                    if (gl_LocalInvocationIndex == 0) {
                        batch.base = origin + vec2(0, 20 * row);
                        batch.row = row;
                    }
                    EmitMeshTasksEXT(uint(counts[row]), 1, 1);
                }
            """.trimIndent()
            mesh = """
                #version 460
                #extension GL_EXT_mesh_shader : require
                layout(local_size_x=3) in;
                layout(triangles, max_vertices=3, max_primitives=1) out;
                layout(location=0) out vec4 tint[];
                struct Batch { vec2 base; uint row; };
                taskPayloadSharedEXT Batch batch;
                void main() {
                    uint i = gl_LocalInvocationIndex;
                    SetMeshOutputsEXT(3, 1);
                    vec2 p = batch.base + vec2(20 * gl_WorkGroupID.x, 0);
                    p += vec2(i == 1 ? 12.5 : 0, i == 2 ? 12.5 : 0);
                    gl_MeshVerticesEXT[i].gl_Position = vec4(p / 32.0 - 1, 0, 1);
                    tint[i] = vec4(float(batch.row + 1) / 4, float(gl_WorkGroupID.x + 1) / 4, i == 1 ? 1 : 0, 1);
                    if (i == 0) gl_PrimitiveTriangleIndicesEXT[0] = uvec3(0, 1, 2);
                }
            """.trimIndent()
            fragment = """
                #version 460
                layout(location=0) in vec4 tint;
                layout(location=0) out vec4 color;
                void main() { color = tint; }
            """.trimIndent()
            +target
            depthTest = false; depthWrite = false
            srcAlpha = VK_BLEND_FACTOR_ONE
            ssboResolver = { it }
        }).pointer()
        check(module.current.valid)
        // Live edits can fail after shader modules are allocated. Check
        // partial construction without depending on driver-specific errors.
        var rejected = false
        val failed = MeshModule(module.current.parameters.copy(
            ssboResolver = { error("test resolver failure") },
            errorHandler = { _, cause -> rejected = cause?.message == "test resolver failure" }
        ))
        check(rejected && !failed.valid && failed.tsm == 0L && failed.msm == 0L && failed.fsm == 0L)
        failed.cleanup()
        val work = MeshMesh(renderer, module)
        module += "draw" to work
        target += "draw" to module
        work.x = 3
        work.initializePushConstantsFromModule(module)
        val settings = module.current.liveUniformStructures.values.single()
        fun frame() { window.pollEvents(); renderer.render() }
        fun verify(offset: Int, a: Int, b: Int, c: Int) {
            settings["counts"] = Vector4f(a.toFloat(), b.toFloat(), c.toFloat(), 0f)
            work.push.setPushConstant("origin", Vector2f(offset.toFloat(), 4f)) { error("origin") }
            repeat(4) { frame() }
            val result = target.readPixelsAsync()
            val deadline = System.nanoTime() + 15_000_000_000L
            while (!result.isDone && System.nanoTime() < deadline) frame()
            check(result.isDone) { "Readback timeout" }
            val pixels = ByteBuffer.wrap(result.get()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            val counts = intArrayOf(a, b, c)
            var covered = 0
            for (y in 0..63) for (x in 0..63) {
                val p = (y * 64 + x) * 4
                // RenderToTexture uses a negative-height Vulkan viewport.
                val px = x - offset
                val py = 63 - y - 4
                val row = py / 20
                val col = px / 20
                val inside = px >= 0 && py >= 0 && row in counts.indices &&
                    col < counts[row] && px % 20 + py % 20 < 12
                fun expect(channel: Int, expected: Float) {
                    val actual = pixels[p + channel]
                    check(abs(actual - expected) < 0.002f) {
                        "Pixel ($x,$y), channel $channel expected $expected, got $actual for ${counts.toList()}"
                    }
                }
                expect(0, if (inside) (row + 1) / 4f else 0f)
                expect(1, if (inside) (col + 1) / 4f else 0f)
                expect(2, if (inside) (px % 20 + 0.5f) / 12.5f else 0f)
                expect(3, if (inside) 1f else 0f)
                if (inside) covered++
            }
            check(covered == counts.sum() * 78) { "$covered pixels for ${counts.toList()}" }
            println("Direct mesh ${counts.toList()} covered $covered pixels")
        }
        verify(3, 1, 1, 1)
        verify(7, 0, 1, 3)
        verify(4, 0, 0, 0)
    }
}
