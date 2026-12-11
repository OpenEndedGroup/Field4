package afield.graphics.vulkan.device

import afield.graphics.vulkan.util.Window
import org.lwjgl.glfw.GLFW
import org.lwjgl.glfw.GLFWNativeX11
import org.lwjgl.glfw.GLFWVulkan
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.*
import org.lwjgl.vulkan.KHRDisplay.*

/**
 * The Vulkan presentation surface a swapchain draws into: a GLFW window's, or a display's own.
 *
 * [Surface] asks GLFW to create the surface for a window handle on the instance behind a
 * [PhysicalDevice], and `cleanup` destroys it. For a [Window] with a [DirectDisplay] it instead
 * opens a display wired to that physical device and presents to one of its planes directly, past the
 * window system (`VK_KHR_display`). [DirectDisplay.list] says what displays a device has.
 */

/**
 * Which display a window presents to directly, and in which mode. Each GPU lists only the
 * displays connected to its own outputs, so a renderer on card B can only ever open card B's.
 *
 * [display] picks one of them: null for the first, digits for its index in [list], anything else
 * for the first whose name contains it (ignoring case). [width] and [height], when not 0, pick the
 * mode with exactly that resolution; otherwise the largest. [refreshHz], when not 0, picks the
 * closest refresh rate among those; otherwise the highest.
 *
 * Under X11 the display is leased from the X server (`VK_EXT_acquire_xlib_display`), which the
 * server only does for an output it is not using for the desktop (`xrandr --output DP-6 --off`).
 * There [display] names the RandR output (`DP-6`, as `xrandr` prints it): NVIDIA lists no displays
 * through `VK_KHR_display` while X runs, so the display is found from its output instead. A card
 * the X server does not drive at all (X confined to another GPU) lists its own displays, and they
 * need no lease: that is how NVIDIA drives ordinary monitors directly, since under X it leases only
 * headsets; with no window system on those
 * outputs at all (a text console) nothing needs acquiring. NVIDIA Mosaic, set up in the driver, makes
 * several outputs of one card one display, which is how a 12k-wide eye is a single swapchain.
 */
data class DirectDisplay(val display: String? = null, val width: Int = 0, val height: Int = 0, val refreshHz: Double = 0.0) {

    /** One display a physical device reports, with the modes it offers. */
    data class Info(val index: Int, val name: String, val handle: Long, val physicalWidth: Int, val physicalHeight: Int, val modes: List<Mode>) {
        override fun toString() = "#$index '$name' ${physicalWidth}x$physicalHeight, modes " +
            modes.joinToString(", ") { "${it.width}x${it.height}@${"%.2f".format(it.refreshHz)}" }
    }

    /** A display mode: resolution and refresh rate. */
    data class Mode(val handle: Long, val width: Int, val height: Int, val refreshHz: Double)

    /** The display and mode on [device] this choice names, or an exception listing what there is. */
    fun resolve(device: PhysicalDevice): Pair<Info, Mode> {
        val all = list(device)
        fun listing() = if (all.isEmpty()) "  (none: no display is wired to this GPU, or the instance lacks VK_KHR_display)"
            else all.joinToString("\n") { "  $it" }
        val info = when {
            display == null -> all.firstOrNull()
            display.all { it.isDigit() } -> all.getOrNull(display.toInt())
            else -> all.firstOrNull { it.name.contains(display, ignoreCase = true) }
        } ?: throw IllegalStateException("Direct display ${display ?: "(first)"} not found on ${device.describe()}. Displays there:\n${listing()}")
        return info to chooseMode(info)
    }

    /** The mode of [info] that [width], [height] and [refreshHz] pick. */
    fun chooseMode(info: Info): Mode {
        val sized = info.modes.filter { (width == 0 || it.width == width) && (height == 0 || it.height == height) }
        if (sized.isEmpty()) throw IllegalStateException("Display '${info.name}' has no ${width}x$height mode. It offers:\n  $info")
        val largest = sized.maxOf { it.width.toLong() * it.height }
        val candidates = if (width == 0 && height == 0) sized.filter { it.width.toLong() * it.height == largest } else sized
        return if (refreshHz > 0) candidates.minBy { kotlin.math.abs(it.refreshHz - refreshHz) } else candidates.maxBy { it.refreshHz }
    }

    companion object {
        /**
         * Every display [device] reports and its modes. Empty unless the instance enabled
         * `VK_KHR_display`, which a renderer does when one of its windows has a [DirectDisplay].
         */
        fun list(device: PhysicalDevice): List<Info> = MemoryStack.stackPush().use { s ->
            val pd = device.vkPhysicalDevice
            if (pd.capabilities.vkGetPhysicalDeviceDisplayPropertiesKHR == 0L) return emptyList()
            val n = s.mallocInt(1)
            vkGetPhysicalDeviceDisplayPropertiesKHR(pd, n, null)
            val props = VkDisplayPropertiesKHR.calloc(n[0], s)
            vkGetPhysicalDeviceDisplayPropertiesKHR(pd, n, props)
            (0 until props.capacity()).map { i ->
                val p = props[i]
                Info(i, org.lwjgl.system.MemoryUtil.memGetAddress(p.address() + VkDisplayPropertiesKHR.DISPLAYNAME).let { if (it == 0L) "display $i" else org.lwjgl.system.MemoryUtil.memUTF8(it) }, p.display(), p.physicalResolution().width(), p.physicalResolution().height(),
                    modesOf(device, p.display()))
            }
        }

        /** The modes the display [handle] on [device] offers. */
        fun modesOf(device: PhysicalDevice, handle: Long): List<Mode> = MemoryStack.stackPush().use { s ->
            val pd = device.vkPhysicalDevice
            val m = s.mallocInt(1)
            vkGetDisplayModePropertiesKHR(pd, handle, m, null)
            val modes = VkDisplayModePropertiesKHR.calloc(m[0], s)
            vkGetDisplayModePropertiesKHR(pd, handle, m, modes)
            (0 until modes.capacity()).map { j ->
                val mp = modes[j]
                Mode(mp.displayMode(), mp.parameters().visibleRegion().width(), mp.parameters().visibleRegion().height(), mp.parameters().refreshRate() / 1000.0)
            }
        }
    }
}

class Surface private constructor(private val physicalDevice: PhysicalDevice) {
    var vkSurface: Long = 0

    /** The display this surface presents to and the mode it opened, when it is a direct-display surface. */
    var display: Pair<DirectDisplay.Info, DirectDisplay.Mode>? = null
        private set
    private var acquired = false

    /** A surface for the GLFW window [windowHandle]. */
    constructor(physicalDevice: PhysicalDevice, windowHandle: Long) : this(physicalDevice) {
        vkSurface = glfwSurface(windowHandle)
    }

    /** [window]'s surface: its [Window.directDisplay] if it has one, else the GLFW window's own. */
    constructor(physicalDevice: PhysicalDevice, window: Window) : this(physicalDevice) {
        val choice = window.directDisplay
        if (choice == null) {
            vkSurface = glfwSurface(window.windowHandle)
            return
        }
        val named = choice.display?.takeIf { it.isNotEmpty() && !it.all { c -> c.isDigit() } }
        // Under X, a display on a card X drives is leased from X, found by its RandR name. A card X
        // does not drive lists its displays itself and they need no lease.
        val viaX = if (named != null && isX11() && xDrivesThisGpu()) acquireRandROutput(named) else null
        val (info, mode) = viaX?.let { it to choice.chooseMode(it) }
            ?: choice.resolve(physicalDevice).also { acquire(it.first) }
        vkSurface = createDisplaySurface(info, mode)
        display = info to mode
        window.adoptDisplaySize(mode.width, mode.height, kotlin.math.round(mode.refreshHz).toInt())
        println("INFO: direct display '${info.name}' ${mode.width}x${mode.height}@${"%.2f".format(mode.refreshHz)} on ${physicalDevice.describe()}")
    }

    private fun glfwSurface(windowHandle: Long): Long = MemoryStack.stackPush().use { stack ->
        val pSurface = stack.mallocLong(1)
        GLFWVulkan.glfwCreateWindowSurface(physicalDevice.vkPhysicalDevice.instance, windowHandle, null, pSurface)
        pSurface[0]
    }

    private fun isX11() = runCatching { GLFW.glfwGetPlatform() == GLFW.GLFW_PLATFORM_X11 }.getOrDefault(false)

    // Whether the X server drives this GPU: only then can the GPU present to an X window, and only
    // then does X own its outputs. With X on another card (`AutoAddGPU` off), it owns none of them.
    private fun xDrivesThisGpu(): Boolean = runCatching {
        val pd = physicalDevice.vkPhysicalDevice
        val props = physicalDevice.vkQueueFamilyProps
        val family = (0 until props.capacity()).first { (props[it].queueFlags() and VK10.VK_QUEUE_GRAPHICS_BIT) != 0 }
        GLFWVulkan.glfwGetPhysicalDevicePresentationSupport(pd.instance, pd, family)
    }.getOrDefault(true)

    // Under X the display behind a RandR output, leased from the X server. The output has to be off
    // the desktop; an output wired to another GPU has no display on this one.
    private fun acquireRandROutput(name: String): DirectDisplay.Info? = MemoryStack.stackPush().use { s ->
        val pd = physicalDevice.vkPhysicalDevice
        check(pd.capabilities.vkGetRandROutputDisplayEXT != 0L) {
            "Running under X11, but the instance has no VK_EXT_acquire_xlib_display to find output '$name'"
        }
        val dpy = GLFWNativeX11.glfwGetX11Display()
        val output = XRandROutputs.find(dpy, name) ?: throw IllegalStateException(
            "X has no output named '$name'. It has: ${XRandROutputs.names(dpy).joinToString(", ")}")
        val out = s.mallocLong(1)
        afield.graphics.vulkan.util.vkCheck(EXTAcquireXlibDisplay.vkGetRandROutputDisplayEXT(pd, dpy, output, out), "vkGetRandROutputDisplayEXT($name)")
        val handle = out[0]
        if (handle == 0L) return null // not this GPU's output: look in its own list instead
        val rc = EXTAcquireXlibDisplay.vkAcquireXlibDisplayEXT(pd, dpy, handle)
        check(rc == VK10.VK_SUCCESS) {
            "The X server would not lease output '$name' (vkAcquireXlibDisplayEXT returned $rc). It leases only an output it " +
                "is not using for the desktop: xrandr --output $name --off"
        }
        acquired = true
        DirectDisplay.Info(-1, name, handle, 0, 0, DirectDisplay.modesOf(physicalDevice, handle))
    }

    // Under X11 the server owns every output it knows; lease this one. With no window system on the
    // output there is no owner and nothing to acquire.
    private fun acquire(info: DirectDisplay.Info) {
        val pd = physicalDevice.vkPhysicalDevice
        if (!isX11()) return
        if (!xDrivesThisGpu()) {
            println("INFO: X does not drive ${physicalDevice.describe()}, so '${info.name}' needs no lease")
            return
        }
        check(pd.capabilities.vkAcquireXlibDisplayEXT != 0L) {
            "Running under X11, but the instance has no VK_EXT_acquire_xlib_display to lease '${info.name}' from the X server"
        }
        val rc = EXTAcquireXlibDisplay.vkAcquireXlibDisplayEXT(pd, GLFWNativeX11.glfwGetX11Display(), info.handle)
        check(rc == VK10.VK_SUCCESS) {
            "The X server would not lease display '${info.name}' (vkAcquireXlibDisplayEXT returned $rc). It leases only an output " +
                "it is not using for the desktop: disable that output in the X configuration (or nvidia-settings), " +
                "or run with no window system on it."
        }
        acquired = true
    }

    private fun createDisplaySurface(info: DirectDisplay.Info, mode: DirectDisplay.Mode): Long = MemoryStack.stackPush().use { s ->
        val pd = physicalDevice.vkPhysicalDevice
        val n = s.mallocInt(1)
        vkGetPhysicalDeviceDisplayPlanePropertiesKHR(pd, n, null)
        val planes = VkDisplayPlanePropertiesKHR.calloc(n[0], s)
        vkGetPhysicalDeviceDisplayPlanePropertiesKHR(pd, n, planes)
        // The first plane that can show this display and is not showing another.
        val plane = (0 until planes.capacity()).firstOrNull { i ->
            val current = planes[i].currentDisplay()
            if (current != 0L && current != info.handle) return@firstOrNull false
            val c = s.mallocInt(1)
            vkGetDisplayPlaneSupportedDisplaysKHR(pd, i, c, null)
            val supported = s.mallocLong(c[0])
            vkGetDisplayPlaneSupportedDisplaysKHR(pd, i, c, supported)
            (0 until supported.capacity()).any { supported[it] == info.handle }
        } ?: throw IllegalStateException("No free display plane can show '${info.name}' on ${physicalDevice.describe()}")
        val caps = VkDisplayPlaneCapabilitiesKHR.calloc(s)
        vkGetDisplayPlaneCapabilitiesKHR(pd, mode.handle, plane, caps)
        val alpha = listOf(VK_DISPLAY_PLANE_ALPHA_OPAQUE_BIT_KHR, VK_DISPLAY_PLANE_ALPHA_GLOBAL_BIT_KHR,
            VK_DISPLAY_PLANE_ALPHA_PER_PIXEL_BIT_KHR, VK_DISPLAY_PLANE_ALPHA_PER_PIXEL_PREMULTIPLIED_BIT_KHR)
            .firstOrNull { (caps.supportedAlpha() and it) != 0 } ?: VK_DISPLAY_PLANE_ALPHA_OPAQUE_BIT_KHR
        val ci = VkDisplaySurfaceCreateInfoKHR.calloc(s).`sType$Default`()
            .displayMode(mode.handle)
            .planeIndex(plane)
            .planeStackIndex(planes[plane].currentStackIndex())
            .transform(KHRSurface.VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR)
            .globalAlpha(1f)
            .alphaMode(alpha)
        ci.imageExtent().set(mode.width, mode.height)
        val out = s.mallocLong(1)
        afield.graphics.vulkan.util.vkCheck(vkCreateDisplayPlaneSurfaceKHR(pd.instance, ci, null, out), "vkCreateDisplayPlaneSurfaceKHR(${info.name})")
        out[0]
    }

    companion object {
        /**
         * No surface: for a renderer that never presents ([afield.graphics.vulkan.Renderer.presents]
         * false), whose swapchain then allocates its own images. A GPU that drives no display (under
         * X, one the X server does not use) can still render, simulate and share buffers this way.
         */
        fun none(physicalDevice: PhysicalDevice): Surface = Surface(physicalDevice)
    }

    fun cleanup() {
        if (vkSurface != 0L) KHRSurface.vkDestroySurfaceKHR(physicalDevice.vkPhysicalDevice.instance, vkSurface, null)
        val d = display
        if (acquired && d != null) runCatching { EXTDirectModeDisplay.vkReleaseDisplayEXT(physicalDevice.vkPhysicalDevice, d.first.handle) }
    }
}

/**
 * The X server's RandR outputs, by name, over FFM (`libXrandr`): what `xrandr` lists, so that a
 * direct display can be named the way `xrandr` names it.
 */
internal object XRandROutputs {
    private val linker = java.lang.foreign.Linker.nativeLinker()
    private val x11 by lazy { java.lang.foreign.SymbolLookup.libraryLookup("libX11.so.6", java.lang.foreign.Arena.global()) }
    private val xrandr by lazy { java.lang.foreign.SymbolLookup.libraryLookup("libXrandr.so.2", java.lang.foreign.Arena.global()) }
    private fun h(lib: java.lang.foreign.SymbolLookup, name: String, d: java.lang.foreign.FunctionDescriptor) =
        linker.downcallHandle(lib.find(name).orElseThrow { UnsatisfiedLinkError("no $name") }, d)
    private val L = java.lang.foreign.ValueLayout.JAVA_LONG
    private val A = java.lang.foreign.ValueLayout.ADDRESS
    private val rootWindow by lazy { h(x11, "XDefaultRootWindow", java.lang.foreign.FunctionDescriptor.of(L, A)) }
    private val screenResources by lazy { h(xrandr, "XRRGetScreenResourcesCurrent", java.lang.foreign.FunctionDescriptor.of(A, A, L)) }
    private val outputInfo by lazy { h(xrandr, "XRRGetOutputInfo", java.lang.foreign.FunctionDescriptor.of(A, A, A, L)) }
    private val freeOutputInfo by lazy { h(xrandr, "XRRFreeOutputInfo", java.lang.foreign.FunctionDescriptor.ofVoid(A)) }
    private val freeScreenResources by lazy { h(xrandr, "XRRFreeScreenResources", java.lang.foreign.FunctionDescriptor.ofVoid(A)) }

    /** Every output's XID and name. */
    fun all(display: Long): List<Pair<Long, String>> {
        val dpy = java.lang.foreign.MemorySegment.ofAddress(display)
        val root = rootWindow.invokeExact(dpy) as Long
        // XRRScreenResources: timestamp, configTimestamp, int ncrtc, RRCrtc *crtcs, int noutput, RROutput *outputs, ...
        val res = (screenResources.invokeExact(dpy, root) as java.lang.foreign.MemorySegment).reinterpret(64)
        try {
            val n = res.get(java.lang.foreign.ValueLayout.JAVA_INT, 32)
            val outputs = res.get(A, 40).reinterpret(8L * n)
            return (0 until n).map { i ->
                val xid = outputs.getAtIndex(L, i.toLong())
                // XRROutputInfo: timestamp, RRCrtc crtc, char *name, int nameLen, ...
                val info = (outputInfo.invokeExact(dpy, res, xid) as java.lang.foreign.MemorySegment).reinterpret(32)
                try {
                    val len = info.get(java.lang.foreign.ValueLayout.JAVA_INT, 24)
                    xid to String(info.get(A, 16).reinterpret(len.toLong()).toArray(java.lang.foreign.ValueLayout.JAVA_BYTE))
                } finally { freeOutputInfo.invokeExact(info) }
            }
        } finally { freeScreenResources.invokeExact(res) }
    }

    fun find(display: Long, name: String): Long? = all(display).firstOrNull { it.second == name }?.first
    fun names(display: Long): List<String> = all(display).map { it.second }
}
