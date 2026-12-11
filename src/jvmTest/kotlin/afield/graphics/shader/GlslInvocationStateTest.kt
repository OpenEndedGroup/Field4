package afield.graphics.shader

import afield.document.graph.Box
import afield.graphics.vulkan.util.INVOCATION_STATE_BUFFER_NAMES
import afield.graphics.vulkan.util.glslStateNames
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Plain GLSL reaches a box's `stateHere` block through `#include "fieldState"` and
 * `fieldStateGet(name)` / `fieldStateSet(name, v)`. These pin how the names are found and handed
 * registers from the same allocation StackSL's words use, and that each stage compiles with shaderc.
 */
class GlslInvocationStateTest {

    private val bodies = mapOf(
        ShaderKind.COMPUTE_SHADER to """
            #version 450
            layout(local_size_x = 64) in;
            layout(std430, set = 0, binding = 0) buffer Out { vec4 colors[]; };
            #include "fieldState"
            void main() {
                vec4 t = fieldStateGet(trail);
                fieldStateSet(trail, t + vec4(1.0));
                colors[gl_GlobalInvocationID.x] = t;
            }
        """,
        ShaderKind.VERTEX_SHADER to """
            #version 450
            layout(location = 0) out vec4 color;
            #include "fieldState"
            void main() {
                vec4 v = fieldStateGet(speed);
                fieldStateSet(speed, v * 0.9 + vec4(0.1));
                color = v;
                gl_Position = vec4(0.0, 0.0, 0.0, 1.0);
            }
        """,
        ShaderKind.FRAGMENT_SHADER to """
            #version 450
            layout(location = 0) out vec4 outColor;
            #include "fieldState"
            void main() {
                vec4 glow = fieldStateGet(glow);
                vec4 hits = fieldStateGet(hits);
                fieldStateSet(glow, mix(glow, vec4(gl_FragCoord.x), 0.1));
                fieldStateSet(hits, hits + vec4(1.0));
                outColor = glow + hits;
            }
        """,
        ShaderKind.MESH_SHADER to """
            #version 460
            #extension GL_EXT_mesh_shader : require
            layout(local_size_x = 1) in;
            layout(triangles, max_vertices = 3, max_primitives = 1) out;
            #include "fieldState"
            void main() {
                vec4 a = fieldStateGet(phase);
                fieldStateSet(phase, a + vec4(0.01));
                SetMeshOutputsEXT(3, 1);
                gl_MeshVerticesEXT[0].gl_Position = a;
                gl_MeshVerticesEXT[1].gl_Position = vec4(1.0);
                gl_MeshVerticesEXT[2].gl_Position = vec4(0.0);
                gl_PrimitiveTriangleIndicesEXT[0] = uvec3(0, 1, 2);
            }
        """
    ).mapValues { it.value.trimIndent() }

    private fun property(kind: ShaderKind) = when (kind) {
        ShaderKind.COMPUTE_SHADER -> "compute"
        ShaderKind.VERTEX_SHADER -> "vertex"
        ShaderKind.MESH_SHADER -> "mesh"
        else -> "fragment"
    }

    @Test
    fun `names are found in uses, not in the include's own defines`() {
        assertEquals(
            setOf("a", "b"),
            glslStateNames("#define fieldStateGet(name) x\n// fieldStateGet(c)\n/* fieldStateSet(d, v) */\nvec4 p = fieldStateGet(a); fieldStateSet( b, p); fieldStateGet(a);")
        )
    }

    @Test
    fun `each stage compiles with shaderc against the real include`() {
        val box = Box("glsl-state-stages")
        val state = box.stateHere(capacity = 4096, registers = 8)
        for ((kind, source) in bodies) {
            val glsl = preprocess(box, source, kind)
            val introspection = Introspection(
                glsl, kind, sourceName = "glsl-state-$kind",
                includeResolver = shaderIncludeResolverFor(box, property(kind))
            )
            assertTrue(introspection.valid, "the $kind did not compile:\n$glsl")
            assertEquals(INVOCATION_STATE_BUFFER_NAMES, introspection.ssbo.map { it.name }.filter { it in INVOCATION_STATE_BUFFER_NAMES }.toSet())
        }
        // Five names across four stages, each its own register, keyed by stage like a stack.auto slot.
        val map = state.registerMap()
        assertEquals(setOf("glsl.compute#trail", "glsl.vertex#speed", "glsl.fragment#glow", "glsl.fragment#hits", "glsl.mesh#phase"), map.keys)
        assertEquals(5, map.values.toSet().size)
    }

    @Test
    fun `a stage keeps its registers across compiles and gives back the names it drops`() {
        val box = Box("glsl-state-keep")
        val state = box.stateHere(capacity = 64, registers = 4)
        val fragment = bodies.getValue(ShaderKind.FRAGMENT_SHADER)
        preprocess(box, fragment, ShaderKind.FRAGMENT_SHADER)
        val before = state.registerMap()
        preprocess(box, fragment, ShaderKind.FRAGMENT_SHADER)
        assertEquals(before, state.registerMap())
        preprocess(box, fragment.replace("fieldStateGet(hits)", "vec4(0.0)").replace("fieldStateSet(hits, hits + vec4(1.0));", ""), ShaderKind.FRAGMENT_SHADER)
        assertEquals(mapOf("glsl.fragment#glow" to before.getValue("glsl.fragment#glow")), state.registerMap())
    }

    @Test
    fun `GLSL and StackSL share one block's registers, and exhaustion names both`() {
        val box = Box("glsl-state-shared")
        val state = box.stateHere(capacity = 64, registers = 2)
        state.register("program", "n")
        preprocess(box, bodies.getValue(ShaderKind.COMPUTE_SHADER), ShaderKind.COMPUTE_SHADER)
        val error = assertFailsWith<IllegalStateException> {
            preprocess(box, bodies.getValue(ShaderKind.FRAGMENT_SHADER), ShaderKind.FRAGMENT_SHADER)
        }
        assertTrue("stack.auto.program n" in error.message!! && "the compute shader trail" in error.message!!, error.message)
        assertTrue("glsl.fragment#glow" !in state.registerMap(), "a refused stage keeps nothing")
    }

    @Test
    fun `the include without stateHere says what to call`() {
        val box = Box("glsl-state-missing")
        // shaderc reports the include's refusal as a compile error, with the message as written.
        val error = assertFailsWith<Throwable> {
            shaderIncludeResolverFor(box, "fragment").let {
                Introspection(bodies.getValue(ShaderKind.FRAGMENT_SHADER), ShaderKind.FRAGMENT_SHADER, includeResolver = it)
            }
        }
        assertTrue("stateHere" in error.message!!, error.message)
    }
}
