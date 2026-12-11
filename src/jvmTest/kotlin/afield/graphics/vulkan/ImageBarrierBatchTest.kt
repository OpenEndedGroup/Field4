package afield.graphics.vulkan

import afield.graphics.texture.ImageBarrierBatch
import afield.graphics.vulkan.device.BarrierBatchState
import afield.graphics.vulkan.device.CommandBuffer
import afield.graphics.vulkan.targets.FrameCadencedPingPongRenderToTexture
import afield.graphics.vulkan.targets.PingPongRenderToTexture
import afield.graphics.vulkan.targets.RenderToTexture
import afield.graphics.vulkan.targets.rendersAsBasePass
import org.lwjgl.vulkan.VK10.VK_IMAGE_ASPECT_COLOR_BIT
import org.lwjgl.vulkan.VK10.VK_IMAGE_ASPECT_DEPTH_BIT
import org.lwjgl.vulkan.VK10.VK_IMAGE_ASPECT_STENCIL_BIT
import org.lwjgl.vulkan.VK10.VK_QUEUE_FAMILY_IGNORED
import org.lwjgl.vulkan.VK10.VK_REMAINING_ARRAY_LAYERS
import org.lwjgl.vulkan.VK10.VK_REMAINING_MIP_LEVELS
import kotlin.test.*

/** When an image barrier batch must split, and which passes may carry their transitions. No GPU needed. */
class ImageBarrierBatchTest {
    private fun pending(image: Long, aspect: Int, mip: Int, mips: Int, layer: Int, layers: Int) =
        ImageBarrierBatch.Pending(image, 0L, 0L, 0L, 0L, 0, 0, aspect, mip, mips, layer, layers, VK_QUEUE_FAMILY_IGNORED, VK_QUEUE_FAMILY_IGNORED)

    @Test fun `overlap needs a shared aspect, mip and layer`() {
        val p = pending(1L, VK_IMAGE_ASPECT_COLOR_BIT, 2, 3, 0, 1) // mips 2..4, layer 0
        assertTrue(p.overlaps(VK_IMAGE_ASPECT_COLOR_BIT, 4, 1, 0, 1))
        assertFalse(p.overlaps(VK_IMAGE_ASPECT_COLOR_BIT, 5, 1, 0, 1), "mip 5 is past the end")
        assertFalse(p.overlaps(VK_IMAGE_ASPECT_COLOR_BIT, 0, 2, 0, 1), "mips 0..1 end where it begins")
        assertFalse(p.overlaps(VK_IMAGE_ASPECT_COLOR_BIT, 2, 1, 1, 1), "another layer")
        assertFalse(p.overlaps(VK_IMAGE_ASPECT_DEPTH_BIT, 2, 1, 0, 1), "another aspect")
    }

    @Test fun `remaining levels and layers reach to the end of the image`() {
        val all = pending(1L, VK_IMAGE_ASPECT_COLOR_BIT, 0, VK_REMAINING_MIP_LEVELS, 0, VK_REMAINING_ARRAY_LAYERS)
        assertTrue(all.overlaps(VK_IMAGE_ASPECT_COLOR_BIT, 11, 1, 63, 1))
        val tail = pending(1L, VK_IMAGE_ASPECT_COLOR_BIT, 3, 1, 0, 1)
        assertTrue(tail.overlaps(VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_REMAINING_MIP_LEVELS, 0, 1))
        assertFalse(tail.overlaps(VK_IMAGE_ASPECT_COLOR_BIT, 4, VK_REMAINING_MIP_LEVELS, 0, 1))
    }

    @Test fun `depth and stencil share a split when either aspect overlaps`() {
        val ds = pending(1L, VK_IMAGE_ASPECT_DEPTH_BIT or VK_IMAGE_ASPECT_STENCIL_BIT, 0, 1, 0, 1)
        assertTrue(ds.overlaps(VK_IMAGE_ASPECT_STENCIL_BIT, 0, 1, 0, 1))
    }

    @Test fun `a batch splits only on a second transition of the same subresource of the same image`() {
        val batch = listOf(
            pending(1L, VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1),
            pending(2L, VK_IMAGE_ASPECT_DEPTH_BIT, 0, 1, 0, 1),
        )
        assertTrue(ImageBarrierBatch.needsSplit(batch, 1L, VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1))
        assertFalse(ImageBarrierBatch.needsSplit(batch, 1L, VK_IMAGE_ASPECT_COLOR_BIT, 1, 1, 0, 1), "another mip of image 1")
        assertFalse(ImageBarrierBatch.needsSplit(batch, 3L, VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1), "another image")
        assertTrue(ImageBarrierBatch.needsSplit(batch, 2L, VK_IMAGE_ASPECT_DEPTH_BIT, 0, VK_REMAINING_MIP_LEVELS, 0, 1))
        assertFalse(ImageBarrierBatch.needsSplit(emptyList(), 1L, VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1))
    }

    @Test fun `a carry grant is taken once, and only by its own command buffer`() {
        BarrierBatchState.grantCarry(7L)
        assertFalse(BarrierBatchState.takeCarryGrant(8L), "another command buffer")
        assertFalse(BarrierBatchState.takeCarryGrant(7L), "taking any grant consumes it, so a nested pass cannot inherit it")
        BarrierBatchState.grantCarry(7L)
        assertTrue(BarrierBatchState.takeCarryGrant(7L))
        assertFalse(BarrierBatchState.takeCarryGrant(7L))
        BarrierBatchState.grantCarry(7L)
        BarrierBatchState.revokeCarry()
        assertFalse(BarrierBatchState.takeCarryGrant(7L))
    }

    @Test fun `a carried batch is flushed by the next command on its buffer, not on another`() {
        var flushed = 0
        BarrierBatchState.carry(5L) { flushed++ }
        BarrierBatchState.flushCarried(6L)
        assertEquals(0, flushed)
        assertTrue(BarrierBatchState.isCarried(5L))
        BarrierBatchState.beforeCommand(5L, "test")
        assertEquals(1, flushed)
        BarrierBatchState.flushCarried(5L)
        assertEquals(1, flushed, "flushed at most once")
    }

    /** Never constructed; only its class is asked about. */
    private class OwnRender(renderer: Renderer) : RenderToTexture(renderer) {
        override fun render(command: CommandBuffer, index: Int) {}
    }

    @Test fun `only a pass that renders through the base render is granted the carry`() {
        assertTrue(rendersAsBasePass.get(RenderToTexture::class.java))
        assertTrue(rendersAsBasePass.get(PingPongRenderToTexture::class.java))
        assertTrue(rendersAsBasePass.get(FrameCadencedPingPongRenderToTexture::class.java))
        assertFalse(rendersAsBasePass.get(OwnRender::class.java), "an override may record raw commands after its transitions")
    }
}
