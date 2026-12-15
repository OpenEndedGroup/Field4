package afield.graphics.render

import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.NVViewportSwizzle.*
import org.lwjgl.vulkan.VkPipelineViewportStateCreateInfo
import org.lwjgl.vulkan.VkPipelineViewportSwizzleStateCreateInfoNV
import org.lwjgl.vulkan.VkViewportSwizzleNV

enum class ClipComponent(internal val vk: Int) {
    X(VK_VIEWPORT_COORDINATE_SWIZZLE_POSITIVE_X_NV),
    Y(VK_VIEWPORT_COORDINATE_SWIZZLE_POSITIVE_Y_NV),
    Z(VK_VIEWPORT_COORDINATE_SWIZZLE_POSITIVE_Z_NV),
    W(VK_VIEWPORT_COORDINATE_SWIZZLE_POSITIVE_W_NV),
    NEGATIVE_X(VK_VIEWPORT_COORDINATE_SWIZZLE_NEGATIVE_X_NV),
    NEGATIVE_Y(VK_VIEWPORT_COORDINATE_SWIZZLE_NEGATIVE_Y_NV),
    NEGATIVE_Z(VK_VIEWPORT_COORDINATE_SWIZZLE_NEGATIVE_Z_NV),
    NEGATIVE_W(VK_VIEWPORT_COORDINATE_SWIZZLE_NEGATIVE_W_NV),
}

/** Each destination clip coordinate selects one signed source coordinate before clipping. */
data class ViewportSwizzle(
    val x: ClipComponent = ClipComponent.X,
    val y: ClipComponent = ClipComponent.Y,
    val z: ClipComponent = ClipComponent.Z,
    val w: ClipComponent = ClipComponent.W,
)

internal fun VkPipelineViewportStateCreateInfo.attachSwizzles(parameters: Parameters, stack: MemoryStack) {
    val swizzles = parameters.viewportSwizzles
    if (swizzles.isEmpty()) return
    require(parameters.renderer.device.supportsViewportSwizzle) {
        "'${parameters.name}' needs VK_NV_viewport_swizzle and VK_NV_viewport_array2"
    }
    require(swizzles.size == viewportCount()) {
        "'${parameters.name}' needs one clip swizzle per viewport"
    }

    val maps = VkViewportSwizzleNV.calloc(swizzles.size, stack)
    swizzles.forEachIndexed { i, map ->
        maps[i].x(map.x.vk).y(map.y.vk).z(map.z.vk).w(map.w.vk)
    }
    val state = VkPipelineViewportSwizzleStateCreateInfoNV.calloc(stack)
        .sType(VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_SWIZZLE_STATE_CREATE_INFO_NV)
        .pViewportSwizzles(maps)
    pNext(state.address())
}
