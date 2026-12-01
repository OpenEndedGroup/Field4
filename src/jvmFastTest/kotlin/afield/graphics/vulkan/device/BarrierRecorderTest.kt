package afield.graphics.vulkan.device

import afield.graphics.vulkan.device.BarrierRecorder.Entry
import org.lwjgl.vulkan.VK13.*
import kotlin.test.*

class BarrierRecorderTest {
    private fun buffer(call: Int, res: Long, cmd: Long = 1L, src: Long = VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT, dst: Long = VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT) =
        Entry(0, cmd, call, "site$call", "buffer", res, src, VK_ACCESS_2_SHADER_WRITE_BIT, dst, VK_ACCESS_2_SHADER_READ_BIT)

    private fun work(call: Int, cmd: Long = 1L) = Entry(0, cmd, call, "dispatch", "work")

    /** Two calls with no work between them are one derived call; work between them keeps them apart. */
    @Test
    fun batchesAcrossCallsWithoutWork() {
        val r = BarrierRecorder.analyze(listOf(buffer(1, 10), buffer(2, 11), work(2), buffer(3, 10)))
        assertEquals(3, r.issuedCalls)
        assertEquals(2, r.derivedCalls)
        assertEquals(3, r.derivedEntries)
    }

    /** The same dependency twice in one batch is issued once. */
    @Test
    fun dropsDuplicatesInABatch() {
        val r = BarrierRecorder.analyze(listOf(buffer(1, 10), buffer(2, 10)))
        assertEquals(1, r.derivedCalls)
        assertEquals(1, r.derivedEntries)
    }

    /** Each command buffer is its own stream; a barrier in one never batches with another's. */
    @Test
    fun commandBuffersAreSeparate() {
        val r = BarrierRecorder.analyze(listOf(buffer(1, 10, cmd = 1), buffer(2, 10, cmd = 2)))
        assertEquals(2, r.derivedCalls)
    }

    @Test
    fun allCommandsIsBroad() {
        val r = BarrierRecorder.analyze(listOf(buffer(1, 10, dst = VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT), buffer(2, 11)))
        assertEquals(1, r.broadEntries)
        assertEquals(mapOf("site1" to 1), r.broadBySite)
    }
}
