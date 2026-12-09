@file:afield.runtime.completion.CompletionCategory("Graphics")
/**
 * A render-to-texture's image as a plain buffer of pixels: what a [afield.cuda.GpuLink] can carry
 * from one GPU to another (it copies buffers, not images), and what a shader on the other side reads
 * by index.
 *
 * ```kotlin
 * val rightPixels = toA.mirror("rightEye", pixelBytes(width, height))
 * cardB.renderList += "rightEye" to rightEye
 * cardB.renderList += "rightEye pixels" to rightEye.packPixels { rightPixels.a }
 * ```
 *
 * Each pixel is one `uint`, 10 bits each of red, green and blue holding sRGB-encoded values (and two
 * bits of alpha, always set), so a 16-bit float eye keeps 1024 levels where the eye sees them, in the
 * same four bytes a pixel an 8-bit image takes. A fragment shader reading it back:
 *
 * ```glsl
 * layout(std430, buffer_reference) buffer Pixels { uint px[]; };
 * vec3 unpack(uint px) { return vec3(px & 1023u, (px >> 10) & 1023u, (px >> 20) & 1023u) / 1023.0; }
 * ```
 *
 * The values are display (sRGB-encoded) values: write them straight to a 10-bit unorm swapchain, and
 * decode them first for an sRGB one, which encodes what it is given.
 */

package afield.graphics.vulkan.targets

import afield.graphics.render.ComputeMesh
import afield.graphics.render.ComputeModule
import afield.graphics.render.parameters
import afield.graphics.render.pointer
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.Target
import afield.graphics.vulkan.buffers.VulkanBuffer
import afield.math.linalg.Rectanglef
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK13.*
import org.lwjgl.vulkan.VkMemoryBarrier

/** The bytes [packPixels] writes for a [width] x [height] image: four a pixel. */
fun pixelBytes(width: Int, height: Int): Long = width.toLong() * height * 4

/**
 * A device-local buffer of [width] x [height] packed pixels on [renderer], for [packPixels] to write
 * and a shader to read through its device address.
 */
fun pixelBuffer(renderer: Renderer, width: Int, height: Int): VulkanBuffer = VulkanBuffer(
    renderer, pixelBytes(width, height),
    VK_BUFFER_USAGE_STORAGE_BUFFER_BIT or VK_BUFFER_USAGE_TRANSFER_SRC_BIT or VK_BUFFER_USAGE_TRANSFER_DST_BIT or
        VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT,
    VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT, needsDeviceAddress = true
)

/**
 * A pass that packs this target's image into the buffer [into] returns, as 10:10:10:2 sRGB-encoded
 * pixels, row by row from the top. Add it to the same renderer's list right after the target
 * (`renderer.renderList += "eye pixels" to eye.packPixels { buffer }`), so that it runs once the
 * image is drawn. [into] is asked every frame, so it can hand out a different buffer each time (one
 * of a ring, say), and may be asked more than once a frame: choose by frame number, never count in it.
 * The buffer needs [pixelBytes] for the target's size; a mirror of a [afield.cuda.GpuLink] will do.
 */
fun RenderToTexture.packPixels(into: () -> VulkanBuffer): Target {
    val w = parameters.width
    val h = parameters.height
    val module = ComputeModule(parameters(renderer) {
        name = "pack pixels (${w}x$h)"
        compute = PACK_PIXELS
        textures("image" to this@packPixels)
    }).pointer()
    ComputeMesh(renderer).apply {
        x = (w + 15) / 16; y = (h + 15) / 16; z = 1
        push.bind("pixels") { into() }
        push.bind("width") { w }
        push.bind("height") { h }
        module.current.meshes["pack"] = this
    }
    val bounds = Rectanglef(0f, 0f, 0f, 0f)
    return Target { command, _ ->
        module.render(command, bounds)
        // The pixels are read by later passes and frames, and copied by CUDA from this queue's work.
        MemoryStack.stackPush().use { s ->
            val written = VkMemoryBarrier.calloc(1, s).`sType$Default`()
                .srcAccessMask(VK_ACCESS_SHADER_WRITE_BIT)
                .dstAccessMask(VK_ACCESS_SHADER_READ_BIT or VK_ACCESS_SHADER_WRITE_BIT or VK_ACCESS_TRANSFER_READ_BIT)
            vkCmdPipelineBarrier(command.vkCommandBuffer, VK_PIPELINE_STAGE_COMPUTE_SHADER_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, 0, written, null, null)
        }
    }
}

private const val PACK_PIXELS = """#version 460
#extension GL_EXT_buffer_reference : require
layout(local_size_x = 16, local_size_y = 16) in;
layout(std430, buffer_reference) buffer Pixels { uint px[]; };
layout(push_constant) uniform P { Pixels pixels; uint width; uint height; } pc;
layout(set = 0, binding = 0) uniform sampler2D image;
vec3 srgbEncode(vec3 c) {
    c = clamp(c, 0.0, 1.0);
    return mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(0.0031308, c));
}
void main() {
    uvec2 q = gl_GlobalInvocationID.xy;
    if (q.x >= pc.width || q.y >= pc.height) return;
    uvec3 u = uvec3(round(srgbEncode(texelFetch(image, ivec2(q), 0).rgb) * 1023.0));
    pc.pixels.px[q.y * pc.width + q.x] = u.r | (u.g << 10) | (u.b << 20) | (3u << 30);
}
"""
