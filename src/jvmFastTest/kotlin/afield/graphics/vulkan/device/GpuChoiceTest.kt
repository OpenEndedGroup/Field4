package afield.graphics.vulkan.device

import kotlin.test.*

/** How `AFIELD_VULKAN_GPU` text becomes a [GpuChoice], and the UUID form the startup log prints. */
class GpuChoiceTest {
    /** Digits are a position in the loader's list, the number `vulkaninfo --summary` prints as `GPU<n>`. */
    @Test
    fun digitsAreAnIndex() {
        assertEquals(GpuChoice.Index(1), GpuChoice.parse("1"))
        assertEquals(GpuChoice.Index(0), GpuChoice.parse(" 0 "))
    }

    /** A UUID is accepted as `vulkaninfo` prints it, as `nvidia-smi -L` prints it, and without dashes. */
    @Test
    fun uuidFormsAreAUuid() {
        val forms = listOf(
            "0000106b-1b02-0207-0000-000000000000",
            "GPU-0000106b-1b02-0207-0000-000000000000",
            "0000106B1B0202070000000000000000",
        )
        for (form in forms) assertIs<GpuChoice.Uuid>(GpuChoice.parse(form), form)
    }

    /** Anything else is a name, and `name:` makes one of text that would otherwise read as an index. */
    @Test
    fun everythingElseIsAName() {
        assertEquals(GpuChoice.Name("NVIDIA RTX PRO 6000 Blackwell Workstation Edition"),
            GpuChoice.parse("NVIDIA RTX PRO 6000 Blackwell Workstation Edition"))
        assertEquals(GpuChoice.Name("6000"), GpuChoice.parse("name:6000"))
        assertIs<GpuChoice.Name>(GpuChoice.parse("deadbeef"))
    }

    /** A UUID with the wrong number of digits is refused when built, not silently never matched. */
    @Test
    fun shortUuidIsRefused() {
        assertFailsWith<IllegalArgumentException> { GpuChoice.Uuid("0000106b-1b02") }
    }

    /** The 8-4-4-4-12 grouping `vulkaninfo` uses, so a UUID copied from Field's log matches its listing. */
    @Test
    fun uuidIsFormattedLikeVulkaninfo() {
        val bytes = listOf(0x00, 0x00, 0x10, 0x6b, 0x1b, 0x02, 0x02, 0x07, 0, 0, 0, 0, 0, 0, 0, 0xff).map { it.toByte() }
        assertEquals("0000106b-1b02-0207-0000-0000000000ff", PhysicalDevice.formatUuid(bytes))
    }
}
