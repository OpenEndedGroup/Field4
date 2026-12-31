package afield.graphics.vulkan.device

/**
 * The GPU Field renders on: [PhysicalDevice.createPhysicalDevice] picks one, by a [GpuChoice] or by the default rule, and the object records its properties, features, memory types, queue families, extensions and driver identity.
 *
 * [GpuChoice] is how a renderer names its card on a machine with more than one: by position, by UUID, or by name.
 */

import org.lwjgl.PointerBuffer
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.*
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.vkCheck

/**
 * Which GPU a [afield.graphics.vulkan.Renderer] opens, on a machine with more than one.
 *
 * Two identical cards report the same [PhysicalDevice.deviceName], so a name cannot tell them apart:
 * that is what [Index] and [Uuid] are for. An explicit choice that matches no device, or a [Uuid] or
 * [Name] that matches more than one, refuses to start the renderer and lists what there is, rather
 * than falling back to the first card and putting two renderers on one GPU without saying so.
 *
 * ```kotlin
 * val left = Renderer(Window("left"), gpu = GpuChoice.Index(0))
 * val right = Renderer(Window("right"), gpu = GpuChoice.Index(1))
 * ```
 */
sealed interface GpuChoice {
    /** Whether [device] is the one this choice names. */
    fun matches(device: PhysicalDevice): Boolean

    /**
     * The device's position in the loader's enumeration, counting every device the loader lists
     * (including ones Field cannot render on), so it agrees with `vulkaninfo --summary`'s `GPU<n>`
     * under the same loader and drivers. The order is the loader's and normally stable between runs
     * on one machine, but it is not promised; [Uuid] is.
     */
    data class Index(val index: Int) : GpuChoice {
        override fun matches(device: PhysicalDevice) = device.enumerationIndex == index
        override fun toString() = "#$index"
    }

    /**
     * The device's `deviceUUID`, as 32 hex digits with or without dashes and with or without the
     * `GPU-` prefix that `nvidia-smi -L` prints. Two drivers for one GPU can report the same UUID
     * (two MoltenVK installs do), which makes the choice ambiguous; use [Index] there.
     */
    data class Uuid(val uuid: String) : GpuChoice {
        private val digits = normalize(uuid)
        init { require(digits.length == 32) { "A device UUID has 32 hex digits; '$uuid' has ${digits.length}" } }
        override fun matches(device: PhysicalDevice) = device.deviceUuid.isNotEmpty() && normalize(device.deviceUuid) == digits
        override fun toString() = "uuid ${uuid}"
        private companion object {
            fun normalize(text: String) = text.trim().removePrefix("GPU-").removePrefix("gpu-").replace("-", "").lowercase()
        }
    }

    /** The exact name the device reports. Ambiguous on a machine with two of the same card. */
    data class Name(val name: String) : GpuChoice {
        override fun matches(device: PhysicalDevice) = device.deviceName == name
        override fun toString() = "'$name'"
    }

    companion object {
        /**
         * Read a choice from text, as `AFIELD_VULKAN_GPU` gives it: digits are an [Index], 32 hex
         * digits (dashes and a `GPU-` prefix allowed) are a [Uuid], `name:` forces a [Name], and
         * anything else is a [Name].
         */
        fun parse(text: String): GpuChoice {
            val t = text.trim()
            return when {
                t.startsWith("name:") -> Name(t.removePrefix("name:"))
                t.isNotEmpty() && t.all { it.isDigit() } -> Index(t.toInt())
                Regex("""(?i)(gpu-)?[0-9a-f-]+""").matches(t) &&
                    t.removePrefix("GPU-").removePrefix("gpu-").replace("-", "").length == 32 -> Uuid(t)
                else -> Name(t)
            }
        }
    }
}

class PhysicalDevice private constructor(
    vkPhysicalDevice: VkPhysicalDevice,
    /** This device's position in the loader's enumeration, which [GpuChoice.Index] matches. */
    val enumerationIndex: Int
) {
    private var vkDeviceExtensions: VkExtensionProperties.Buffer

    /** The device's memory heaps and types, as an allocator reads them to choose a memory type. */
    var vkMemoryProperties: VkPhysicalDeviceMemoryProperties

    /** The raw `VkPhysicalDevice` handle, for the LWJGL calls Field has no wrapper for. */
    var vkPhysicalDevice: VkPhysicalDevice

    /** The Vulkan 1.0 core feature set. Later feature structs are queried where they are needed. */
    var vkPhysicalDeviceFeatures: VkPhysicalDeviceFeatures

    /** Limits, device name, API version and driver version, queried once at construction. */
    var vkPhysicalDeviceProperties: VkPhysicalDeviceProperties

    /**
     * One entry per queue family, carrying its capability flags, queue count and timestamp-valid
     * bits. This is the list [Queue.GraphicsQueue], [Queue.ComputeQueue] and [Queue.PresentQueue]
     * search for a family to take a queue from.
     */
    var vkQueueFamilyProps: VkQueueFamilyProperties.Buffer

    /** `VkDriverId` of the ICD behind this device, e.g. [VK12.VK_DRIVER_ID_MOLTENVK]; 0 if unknown. */
    var driverId: Int = 0
        private set

    /**
     * The driver's own name for itself, which is what Field prints for the device it picked. Empty
     * on a device reporting less than Vulkan 1.2, where the driver properties are not queried at all.
     */
    var driverName: String = ""
        private set

    /** The driver's version string, in whatever form it chooses. Empty on the same devices [driverName] is. */
    var driverInfo: String = ""
        private set

    /**
     * The device's `deviceUUID` as dashed lowercase hex, the form `vulkaninfo` prints; [GpuChoice.Uuid]
     * matches it. On NVIDIA it is the UUID CUDA reports, which `nvidia-smi -L` shows with a `GPU-`
     * prefix. Empty on a device reporting less than Vulkan 1.1.
     */
    var deviceUuid: String = ""
        private set

    /**
     * Where the card sits on the PCI bus, `domain:bus:device.function` in hex as `nvidia-smi` and
     * `lspci` print it, which is how to tell which physical card (and so which outputs) an index or
     * UUID is. Null when the driver does not offer `VK_EXT_pci_bus_info`, as on macOS.
     */
    var pciAddress: String? = null
        private set

    /** [driverId] is MoltenVK's. Nothing in Field reads this; the driver choice is made on [driverId] itself. */
    val isMoltenVK: Boolean get() = driverId == VK12.VK_DRIVER_ID_MOLTENVK

    /** [driverId] is Mesa's KosmicKrisp. [Device] checks this before enabling the direct mesh experiment. */
    val isKosmicKrisp: Boolean get() = driverId == VK12.VK_DRIVER_ID_MESA_KOSMICKRISP

    init {
        MemoryStack.stackPush().use { stack ->
            this.vkPhysicalDevice = vkPhysicalDevice
            val intBuffer = stack.mallocInt(1)

            // Get device properties
            vkPhysicalDeviceProperties = VkPhysicalDeviceProperties.calloc()
            VK10.vkGetPhysicalDeviceProperties(vkPhysicalDevice, vkPhysicalDeviceProperties)

            // Get device extensions
            vkCheck(
                VK10.vkEnumerateDeviceExtensionProperties(vkPhysicalDevice, null as String?, intBuffer, null),
                "Failed to get number of device extension properties"
            )
            vkDeviceExtensions = VkExtensionProperties.calloc(intBuffer[0])
            vkCheck(
                VK10.vkEnumerateDeviceExtensionProperties(
                    vkPhysicalDevice,
                    null as String?,
                    intBuffer,
                    vkDeviceExtensions
                ),
                "Failed to get extension properties"
            )

            // Identity: UUID (1.1), driver (1.2), PCI address (extension), in one chained query.
            val api = vkPhysicalDeviceProperties.apiVersion()
            if (api >= VK11.VK_API_VERSION_1_1) {
                val props2 = VkPhysicalDeviceProperties2.calloc(stack).`sType$Default`()
                val id = VkPhysicalDeviceIDProperties.calloc(stack).`sType$Default`()
                val driver = if (api >= VK12.VK_API_VERSION_1_2) VkPhysicalDeviceDriverProperties.calloc(stack).`sType$Default`() else null
                val pci = if (hasDeviceExtension(EXTPciBusInfo.VK_EXT_PCI_BUS_INFO_EXTENSION_NAME))
                    VkPhysicalDevicePCIBusInfoPropertiesEXT.calloc(stack).`sType$Default`() else null
                var next = 0L
                pci?.let { it.pNext(next); next = it.address() }
                driver?.let { it.pNext(next); next = it.address() }
                id.pNext(next); next = id.address()
                VK11.vkGetPhysicalDeviceProperties2(vkPhysicalDevice, props2.pNext(next))
                deviceUuid = formatUuid((0 until VK11.VK_UUID_SIZE).map { id.deviceUUID(it) })
                driver?.let {
                    driverId = it.driverID()
                    driverName = it.driverNameString()
                    driverInfo = it.driverInfoString()
                }
                pciAddress = pci?.let {
                    "%04x:%02x:%02x.%x".format(it.pciDomain(), it.pciBus(), it.pciDevice(), it.pciFunction())
                }
            }

            // Get Queue family properties
            VK10.vkGetPhysicalDeviceQueueFamilyProperties(vkPhysicalDevice, intBuffer, null)
            vkQueueFamilyProps = VkQueueFamilyProperties.calloc(intBuffer[0])
            VK10.vkGetPhysicalDeviceQueueFamilyProperties(vkPhysicalDevice, intBuffer, vkQueueFamilyProps)

            vkPhysicalDeviceFeatures = VkPhysicalDeviceFeatures.calloc()
            VK10.vkGetPhysicalDeviceFeatures(vkPhysicalDevice, vkPhysicalDeviceFeatures)


            // Get Memory information and properties
            vkMemoryProperties = VkPhysicalDeviceMemoryProperties.calloc()
            VK10.vkGetPhysicalDeviceMemoryProperties(vkPhysicalDevice, vkMemoryProperties)
        }
    }

    /**
     * Free the five native property structs. Called for every enumerated device that is not
     * selected, as well as for the selected one when its renderer tears down.
     */
    fun cleanup() {
        vkMemoryProperties.free()
        vkPhysicalDeviceFeatures.free()
        vkQueueFamilyProps.free()
        vkDeviceExtensions.free()
        vkPhysicalDeviceProperties.free()
    }

    /**
     * The name the device reports for itself, which is also what [Options.preferredDevice] is
     * matched against when choosing between several GPUs.
     */
    val deviceName: String
        get() = vkPhysicalDeviceProperties.deviceNameString()

    private fun hasGraphicsQueueFamily(): Boolean {
        var result = false
        val numQueueFamilies = vkQueueFamilyProps.capacity()
        for (i in 0 until numQueueFamilies) {
            val familyProps = vkQueueFamilyProps[i]
            if ((familyProps.queueFlags() and VK10.VK_QUEUE_GRAPHICS_BIT) != 0) {
                result = true
                break
            }
        }
        return result
    }

    private fun hasKHRSwapChainExtension(): Boolean {
        var result = false
        val numExtensions = vkDeviceExtensions.capacity()
        for (i in 0 until numExtensions) {
            val extensionName = vkDeviceExtensions[i].extensionNameString()
            if (KHRSwapchain.VK_KHR_SWAPCHAIN_EXTENSION_NAME == extensionName) {
                result = true
                break
            }
        }
        return result
    }

    /**
     * One line naming this device as a [GpuChoice] can: index, name, driver, UUID and, where the
     * driver offers it, PCI address. Used in Field's startup line and in a refused choice's list.
     */
    fun describe(): String = buildString {
        append("#$enumerationIndex $deviceName")
        if (driverName.isNotEmpty()) append(", driver $driverName ($driverInfo)")
        if (deviceUuid.isNotEmpty()) append(", uuid $deviceUuid")
        pciAddress?.let { append(", pci $it") }
    }

    companion object {
        /**
         * Every device the loader lists on [instance], in enumeration order. The caller owns them and
         * calls [cleanup] on each; for opening one, [createPhysicalDevice] is the call.
         */
        fun enumerate(instance: Instance): List<PhysicalDevice> = MemoryStack.stackPush().use { stack ->
            val pPhysicalDevices = getPhysicalDevices(instance, stack)
            (0 until pPhysicalDevices.capacity()).map { i ->
                PhysicalDevice(VkPhysicalDevice(pPhysicalDevices[i], instance.vkInstance), i)
            }
        }

        /**
         * Open the device a renderer will use. In order: the device OpenXR names when VR is on, then
         * [choice], then [prefferredDeviceName] (the older, forgiving name match of
         * [Options.preferredDevice]), then the default — on macOS the device of the requested driver,
         * elsewhere the first that can render to a window.
         *
         * Unlike the name match, [choice] is strict: no match, or more than one, throws with every
         * enumerated device listed, because a silent fallback is two renderers on one card.
         */
        fun createPhysicalDevice(instance: Instance, prefferredDeviceName: String?, choice: GpuChoice? = null): PhysicalDevice {
            val xrPreferredPhys = if (Options.enableVR) Instance.peekOpenXRBootstrapPhys()
                ?: Instance.getOpenXRRuntimePhysicalDevice(instance.vkInstance) else null
            val all = enumerate(instance)
            if (all.isEmpty()) throw RuntimeException("No physical devices found")

            val usable = all.filter { it.hasGraphicsQueueFamily() && it.hasKHRSwapChainExtension() }
            all.filter { it !in usable }.forEach { println("ERROR: Device ${it.describe()} does not support required extensions") }
            fun listing() = all.joinToString("\n") { "  " + it.describe() + if (it in usable) "" else "  (cannot render to a window)" }

            val selected: PhysicalDevice = run {
                usable.firstOrNull { xrPreferredPhys != null && it.vkPhysicalDevice.address() == xrPreferredPhys }?.let { xr ->
                    println("INFO: Using XR-selected physical device ${xr.describe()}")
                    if (choice != null && !choice.matches(xr)) println("WARNING: GPU choice $choice ignored: OpenXR runs on ${xr.describe()}")
                    return@run xr
                }
                if (xrPreferredPhys != null) {
                    println("ERROR: OpenXR-selected physical device not available or lacks required graphics/swapchain support")
                }
                if (choice != null) {
                    val matched = all.filter { choice.matches(it) }
                    return@run when {
                        matched.isEmpty() -> null
                        matched.size > 1 -> null
                        matched[0] !in usable -> null
                        else -> matched[0]
                    } ?: run {
                        val why = when {
                            matched.isEmpty() -> "matches no device"
                            matched.size > 1 -> "matches ${matched.size} devices; choose by index"
                            else -> "names a device that cannot render to a window"
                        }
                        // The listing reads each device's properties, so build it before freeing them.
                        val message = "GPU choice $choice $why. Vulkan devices here:\n${listing()}"
                        all.forEach { it.cleanup() }
                        throw IllegalStateException(message)
                    }
                }
                usable.firstOrNull { prefferredDeviceName != null && it.deviceName == prefferredDeviceName }?.let { return@run it }
                // No choice: on macOS take the requested driver's device if the loader offered more
                // than one driver, else the first one.
                if (usable.isEmpty()) {
                    all.forEach { it.cleanup() }
                    throw RuntimeException("No suitable physical devices found")
                }
                val wantedDriver = if (Options.isMac) Options.resolvedMacVulkanDriver.driverId else 0
                val pick = usable.firstOrNull { it.driverId == wantedDriver } ?: usable[0]
                if (wantedDriver != 0 && pick.driverId != wantedDriver) {
                    println("WARNING: requested Vulkan driver ${Options.resolvedMacVulkanDriver.name.lowercase()} was not enumerated; " +
                        "using ${pick.driverName.ifEmpty { "driver ${pick.driverId}" }}")
                }
                pick
            }
            println("INFO: Vulkan device ${selected.describe()}")
            if (usable.size > 1 || all.size > 1) println("INFO: Vulkan devices here (choose with AFIELD_VULKAN_GPU or Renderer(gpu = ...)):\n${listing()}")
            all.filter { it !== selected }.forEach { it.cleanup() }
            return selected
        }

        /** 16 UUID bytes as `8-4-4-4-12` lowercase hex, the form `vulkaninfo` prints. */
        internal fun formatUuid(bytes: List<Byte>): String {
            val hex = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
            return listOf(hex.substring(0, 8), hex.substring(8, 12), hex.substring(12, 16), hex.substring(16, 20), hex.substring(20)).joinToString("-")
        }

        protected fun getPhysicalDevices(instance: Instance, stack: MemoryStack): PointerBuffer {
            val pPhysicalDevices: PointerBuffer
            // Get number of physical devices
            val intBuffer = stack.mallocInt(1)
            vkCheck(
                VK10.vkEnumeratePhysicalDevices(instance.vkInstance, intBuffer, null),
                "Failed to get number of physical devices"
            )
            val numDevices = intBuffer[0]
            println("Detected $numDevices physical device(s)")

            // Populate physical devices list pointer
            pPhysicalDevices = stack.mallocPointer(numDevices)
            vkCheck(
                VK10.vkEnumeratePhysicalDevices(instance.vkInstance, intBuffer, pPhysicalDevices),
                "Failed to get physical devices"
            )
            return pPhysicalDevices
        }
    }

    /**
     * Whether the device enumerated `name` among its extensions. This asks what the device offers,
     * not what Field enabled; [Device.enabledExtensions] is the second question.
     */
    fun hasDeviceExtension(name: String): Boolean {
        val count = vkDeviceExtensions.capacity()
        for (i in 0 until count) {
            if (vkDeviceExtensions[i].extensionNameString() == name) return true
        }
        return false
    }

    /**
     * True unless `profilingEnabled` and the device has no `VK_KHR_performance_query`, printing
     * what is missing either way. A missing `VK_EXT_host_query_reset` is reported as a warning and
     * does not fail the check. Nothing in Field calls this; [Device.performanceQueryEnabled] is the
     * answer the renderer actually reads.
     */
    fun requireExtensionsIfProfiling(profilingEnabled: Boolean): Boolean {
        if (!profilingEnabled) return true
        // swapchain already required by your code
        val perfOK = hasDeviceExtension(KHRPerformanceQuery.VK_KHR_PERFORMANCE_QUERY_EXTENSION_NAME)
        val hostResetOK = hasDeviceExtension(EXTHostQueryReset.VK_EXT_HOST_QUERY_RESET_EXTENSION_NAME) // optional
        if (!perfOK) {
            println("ERROR: Profiling requested, but device '${deviceName}' lacks VK_KHR_performance_query")
            return false
        }
        // Host query reset is optional; just report:
        if (!hostResetOK) {
            println("WARN: No VK_EXT_host_query_reset; will use cmd-side resets or avoid reuse.")
        }
        return true
    }


}
