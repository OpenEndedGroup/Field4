package afield.graphics.render

import org.lwjgl.vulkan.EXTExtendedDynamicState3.VK_DYNAMIC_STATE_DEPTH_CLAMP_ENABLE_EXT
import org.lwjgl.vulkan.VK13.*
import kotlin.test.Test
import kotlin.test.assertEquals

class PipelineDrawStateTest {
    @Test
    fun onlyVertexPipelinesSetPrimitiveTopology() {
        for (extended in listOf(false, true)) for (extended3 in listOf(false, true)) {
            val shared = buildList {
                add(VK_DYNAMIC_STATE_DEPTH_TEST_ENABLE)
                if (extended) {
                    add(VK_DYNAMIC_STATE_CULL_MODE)
                    add(VK_DYNAMIC_STATE_FRONT_FACE)
                }
                if (extended3) add(VK_DYNAMIC_STATE_DEPTH_CLAMP_ENABLE_EXT)
            }
            fun states(vertex: Boolean) = buildList<Int> {
                forEachDrawState(vertex, extended, extended3) { add(it) }
            }
            assertEquals(shared, states(false))
            assertEquals(if (extended) shared.toSet() + VK_DYNAMIC_STATE_PRIMITIVE_TOPOLOGY else shared.toSet(),
                states(true).toSet())
        }
    }
}
