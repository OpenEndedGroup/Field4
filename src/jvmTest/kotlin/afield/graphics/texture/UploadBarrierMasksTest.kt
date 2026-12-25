package afield.graphics.texture

import org.lwjgl.vulkan.VK10.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Uploaded textures are sampled by vertex and compute shaders too, so their barriers must cover every stage. */
class UploadBarrierMasksTest {

    @Test
    fun anUploadIsVisibleToEveryShaderStage() {
        for (from in listOf(VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL)) {
            val masks = uploadBarrierMasks(from, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL)
            assertEquals(VK_PIPELINE_STAGE_TRANSFER_BIT, masks.srcStage)
            assertEquals(VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, masks.dstStage)
            assertEquals(VK_ACCESS_SHADER_READ_BIT, masks.dstAccess)
        }
    }

    @Test
    fun theNextUploadWaitsForEveryShaderStage() {
        val masks = uploadBarrierMasks(VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL)
        assertEquals(UploadBarrierMasks(VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_ACCESS_SHADER_READ_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_ACCESS_TRANSFER_WRITE_BIT), masks)
    }

    @Test
    fun aLayoutNoUploadUsesIsRefused() {
        assertFailsWith<IllegalStateException> { uploadBarrierMasks(VK_IMAGE_LAYOUT_UNDEFINED, VK_IMAGE_LAYOUT_GENERAL) }
    }
}
