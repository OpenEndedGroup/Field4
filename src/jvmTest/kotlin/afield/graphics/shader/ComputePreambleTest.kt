package afield.graphics.shader

import afield.data.collections.get
import afield.data.collections.invoke
import afield.data.collections.s
import afield.data.collections.times
import afield.data.graph.main
import afield.document.graph.minusAssign
import afield.document.graph.plusAssign
import afield.document.properties.compareTo
import afield.graphics.render.rangeTo
import afield.graphics.text.layout
import afield.io.osc.main
import afield.math.autodiff.compareTo
import afield.math.autodiff.div
import afield.math.autodiff.minus
import afield.math.autodiff.plus
import afield.math.autodiff.times
import afield.math.control.main
import afield.math.control.params
import afield.math.linalg.invoke
import afield.math.linalg.remAssign
import afield.math.linalg.set
import afield.math.linalg.times
import afield.math.statistics.main
import afield.math.units.div
import afield.math.units.minus
import afield.math.units.plus
import afield.math.units.times
import afield.simulation.automata.main

import afield.graphics.shader.Introspection
import afield.graphics.shader.ShaderKind
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * What `computeModuleHere` puts in a box's preamble for a compute shader's uniform block. It used to be a
 * `ModulePointer` accessor — the graphics module's — so `module.params` did not resolve on the
 * `ComputeModulePointer` a compute box holds.
 */
class ComputePreambleTest {
    @Test
    fun sharedPushNamesAndDifferentBufferLayoutsAcrossStages() {
        val header = """#version 450
#extension GL_EXT_buffer_reference : require
layout(std430, buffer_reference) buffer Trails { vec4 data[]; };
"""
        val push = "layout(push_constant) uniform Params { Network network; Trails trails; uint samples; } pc;"
        val compute = header + """
struct Cell { vec4 pos; vec4 rest; };
layout(std430, buffer_reference) readonly buffer Network { Cell c[]; };
$push
layout(local_size_x=1) in;
void main() { pc.trails.data[pc.samples] = pc.network.c[0].pos; }
"""
        val vertex = header + """
layout(std430, buffer_reference) readonly buffer Network { vec4 p[]; };
$push
void main() { gl_Position = pc.network.p[0] + pc.trails.data[pc.samples]; }
"""
        val recorder = buildComputeInsert(Introspection(compute, ShaderKind.COMPUTE_SHADER)).preambleAfterImports
        val lines = insertForShader(Introspection(vertex, ShaderKind.VERTEX_SHADER),
            Introspection("#version 450\nvoid main() {}", ShaderKind.FRAGMENT_SHADER), args = listOf("()")).preambleAfterImports
        val renamed = "GraphicsNetwork"
        for (source in listOf(recorder + lines, lines + recorder)) {
            val result = normalizePreambleText(source)
            for (name in listOf("network", "trails", "samples")) {
                assertTrue(result.lines().count { "var Structure.$name " in it } == 1, result)
                assertTrue("var ComputeMesh.$name " in result && "var Mesh.$name " in result, result)
            }
            assertTrue(result.lines().count { "class Trails(" in it } == 1, result)
            assertTrue("class Network(" in result && "class $renamed(" in result, result)
            assertTrue("fun HasBuffer.as$renamed(): $renamed =" in result, result)
            assertTrue("asStructure($renamed(), ${renamed}LayoutMembers())" in result, result)
            assertTrue("buffer.as$renamed()" in result, result)
            assertTrue(normalizePreambleText(result) == result, result)
        }
    }

    @Test
    fun aComputeUniformBlockIsReachedFromTheComputeModule() {
        val shader = "#version 450\nlayout(local_size_x = 1) in;\nlayout(std140, set = 0, binding = 0) uniform params { float gain; };\n" +
            "layout(std430, set = 0, binding = 1) buffer outbuf { float values[]; };\nvoid main() { values[0] = gain; }\n"
        val preamble = buildComputeInsert(Introspection(shader, ShaderKind.COMPUTE_SHADER)).preambleAfterImports
        assertTrue("val ComputeModulePointer.params by ComputeMesh.FromUniform()" in preamble, preamble)
        assertFalse("val ModulePointer.params" in preamble, "not the graphics module's accessor")
        assertFalse("var Mesh.params" in preamble, "nor a graphics mesh's push constant")
        assertTrue("var Structure.gain by Structure.FromStructure" in preamble, "its members are still reachable")
    }
    @Test
    fun scalarUintPushSuppliersAcceptIntWithoutRelaxingUniformTypes() {
        val shader = """#version 450
layout(local_size_x = 1) in;
layout(push_constant) uniform Push { uint count; } pc;
layout(std140, set = 0, binding = 0) uniform params { uint limit; };
layout(std430, set = 0, binding = 1) buffer outbuf { uint values[]; };
void main() { values[0] = min(pc.count, limit); }
"""
        val preamble = buildComputeInsert(Introspection(shader, ShaderKind.COMPUTE_SHADER)).preambleAfterImports
        assertTrue("var ComputeMesh.count by ComputeMesh.BoundFromStructure<Any>()" in preamble, preamble)
        assertTrue("var ComputeMeshGroup.count by ComputeMeshGroup.BoundFromStructure<Any>()" in preamble, preamble)
        assertTrue("var Structure.limit by Structure.FromStructure<UInt>()" in preamble, preamble)
    }

}
