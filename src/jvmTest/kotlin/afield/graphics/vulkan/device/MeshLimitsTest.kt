package afield.graphics.vulkan.device

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertNull

class MeshLimitsTest {
    private val limits = Device.MeshShaderLimits(
        256, 256, 16352, 1, 1024, 1024,
        4194304L, 1024L, List(3) { 4194304L }, List(3) { 1024L },
        List(3) { 1024 }, List(3) { 1024 }, 124, 28640, 8192, 0
    )

    @Test
    fun separateStagesAndProducts() {
        assertNull(limits.gridError(true, 2048, 1, 1))
        assertNull(limits.gridError(false, 32, 32, 1))
        assertContains(limits.gridError(false, 33, 32, 1)!!, "07329")
        assertContains(limits.gridError(true, 4194304, 4194304, 4194304)!!, "07325")
    }

    @Test
    fun zeroDoesNotMaskExcessiveAxis() {
        assertNull(limits.gridError(true, 0, 4194304, 4194304))
        assertContains(limits.gridError(false, 0, 1025, 1)!!, "07327")
        assertContains(limits.gridError(true, 1, 1, -1)!!, "07324")
    }
}
