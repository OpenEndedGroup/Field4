package afield.graphics.vulkan.buffers

import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.device.CommandBuffer
import afield.graphics.vulkan.util.AutoDisposer
import afield.graphics.vulkan.util.vkCheck
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.EXTExternalMemoryHost.VK_EXTERNAL_MEMORY_HANDLE_TYPE_HOST_ALLOCATION_BIT_EXT
import org.lwjgl.vulkan.EXTExternalMemoryHost.nvkGetMemoryHostPointerPropertiesEXT
import org.lwjgl.vulkan.VK13.*
import org.lwjgl.vulkan.VkBufferCreateInfo
import org.lwjgl.vulkan.VkBufferDeviceAddressInfo
import org.lwjgl.vulkan.VkExternalMemoryBufferCreateInfo
import org.lwjgl.vulkan.VkImportMemoryHostPointerInfoEXT
import org.lwjgl.vulkan.VkMemoryAllocateFlagsInfo
import org.lwjgl.vulkan.VkMemoryAllocateInfo
import org.lwjgl.vulkan.VkMemoryHostPointerPropertiesEXT
import org.lwjgl.vulkan.VkMemoryRequirements

/**
 * Memory something else allocated, as a Vulkan buffer: [HostMemoryBuffer] imports a range of this process's own pages,
 * so a shader reads and writes them where they are.
 */

/**
 * The [bytes] of host memory at [address] as a buffer on [renderer]'s device, through
 * `VK_EXT_external_memory_host`. Nothing is copied: the CPU, this buffer, and any other API that has
 * wrapped the same pages (Mojo's Metal context, for one) see each other's writes.
 *
 * [address] and [bytes] must both be multiples of the device's `minImportedHostPointerAlignment`
 * (16 KiB on Apple silicon). [canImport] says whether the device can do this at all; Field enables the extension on
 * macOS only, where memory is unified. The memory has to outlive the buffer, [close] included, which
 * waits for the frames in flight.
 */
class HostMemoryBuffer(val renderer: Renderer, val address: Long, val bytes: Long) : HasBuffer, AutoCloseable {

    private val buffer: Long
    private val memory: Long
    private val deviceAddress: Long
    private val disposer: AutoDisposer.Token

    init {
        val device = renderer.device
        check(canImport(renderer)) { "This Vulkan device cannot import host memory (VK_EXT_external_memory_host)" }
        val alignment = device.minImportedHostPointerAlignment
        require(address != 0L && address % alignment == 0L && bytes > 0 && bytes % alignment == 0L) {
            "Host memory for Vulkan must start on, and fill, whole $alignment-byte pages: 0x${address.toString(16)}, $bytes bytes"
        }
        MemoryStack.stackPush().use { stack ->
            val vk = device.vkDevice
            val handleType = VK_EXTERNAL_MEMORY_HANDLE_TYPE_HOST_ALLOCATION_BIT_EXT
            val out = stack.mallocLong(1)
            val external = VkExternalMemoryBufferCreateInfo.calloc(stack).`sType$Default`().handleTypes(handleType)
            vkCheck(vkCreateBuffer(vk, VkBufferCreateInfo.calloc(stack).`sType$Default`().pNext(external.address())
                .size(bytes).usage(USAGE).sharingMode(VK_SHARING_MODE_EXCLUSIVE), null, out), "vkCreateBuffer(host memory)")
            val made = out[0]
            var allocated = 0L
            try {
                val pointer = VkMemoryHostPointerPropertiesEXT.calloc(stack).`sType$Default`()
                vkCheck(nvkGetMemoryHostPointerPropertiesEXT(vk, handleType, address, pointer.address()), "vkGetMemoryHostPointerPropertiesEXT")
                val requirements = VkMemoryRequirements.calloc(stack)
                vkGetBufferMemoryRequirements(vk, made, requirements)
                val flags = VkMemoryAllocateFlagsInfo.calloc(stack).`sType$Default`().flags(VK_MEMORY_ALLOCATE_DEVICE_ADDRESS_BIT)
                val import = VkImportMemoryHostPointerInfoEXT.calloc(stack).`sType$Default`().pNext(flags.address())
                    .handleType(handleType).pHostPointer(address)
                vkCheck(vkAllocateMemory(vk, VkMemoryAllocateInfo.calloc(stack).`sType$Default`().pNext(import.address())
                    .allocationSize(bytes).memoryTypeIndex(memoryType(requirements.memoryTypeBits() and pointer.memoryTypeBits())), null, out),
                    "vkAllocateMemory(host memory)")
                allocated = out[0]
                vkCheck(vkBindBufferMemory(vk, made, allocated, 0), "vkBindBufferMemory(host memory)")
            } catch (t: Throwable) {
                vkDestroyBuffer(vk, made, null)
                if (allocated != 0L) vkFreeMemory(vk, allocated, null)
                throw t
            }
            buffer = made
            memory = allocated
            deviceAddress = vkGetBufferDeviceAddress(vk, VkBufferDeviceAddressInfo.calloc(stack).`sType$Default`().buffer(made))
            disposer = AutoDisposer.register(this, "HostMemoryBuffer(size=$bytes)", owner = device) {
                vkDestroyBuffer(vk, made, null)
                vkFreeMemory(vk, allocated, null)
            }
        }
    }

    // Coherent, so a CPU write needs no flush: the driver offers such a type for every import measured.
    private fun memoryType(bits: Int): Int {
        val types = renderer.physicalDevice.vkMemoryProperties
        val allowed = (0 until types.memoryTypeCount()).filter { bits and (1 shl it) != 0 }
        return allowed.firstOrNull { types.memoryTypes(it).propertyFlags() and VK_MEMORY_PROPERTY_HOST_COHERENT_BIT != 0 }
            ?: error("no coherent Vulkan memory type can hold imported host memory: bits=0x${bits.toString(16)}")
    }

    override fun getBuffer(): Long = buffer

    override fun getGPUAddress(cmd: CommandBuffer): Long = deviceAddress

    /** Release the buffer once the frames now in flight have finished. The memory itself is its owner's. */
    override fun close() {
        if (!disposer.disable()) return
        val vk = renderer.device.vkDevice
        renderer.cleanup.add {
            vkDestroyBuffer(vk, buffer, null)
            vkFreeMemory(vk, memory, null)
        }
    }

    companion object {
        private const val USAGE = VK_BUFFER_USAGE_STORAGE_BUFFER_BIT or VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT or
            VK_BUFFER_USAGE_VERTEX_BUFFER_BIT or VK_BUFFER_USAGE_INDEX_BUFFER_BIT or
            VK_BUFFER_USAGE_TRANSFER_SRC_BIT or VK_BUFFER_USAGE_TRANSFER_DST_BIT

        /** Whether [renderer]'s device can import host memory. */
        fun canImport(renderer: Renderer): Boolean =
            renderer.device.supportsExternalMemoryHost && renderer.device.minImportedHostPointerAlignment > 0
    }
}
