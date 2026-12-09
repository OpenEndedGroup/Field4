/**
 * Native windows on a chosen X screen, and windows the window manager leaves alone: what a video
 * wall driven from Field needs under X.
 *
 * A machine with a control monitor and a wall runs one X server with two screens, the control
 * monitor as `:0.0` and the wall as `:0.1`, and Field (with its Electron editor) starts on `:0`.
 * [useX11Display] sends Field's native windows to the wall's screen anyway, before the first one
 * opens; the editor, a separate process, stays where it is. [bypassWindowManager] then takes a
 * window out of the window manager, which would otherwise frame it and fit it to one monitor, and
 * puts it at an exact geometry: one window covering the whole wall, which NVIDIA flips straight to
 * the outputs.
 *
 * ```kotlin
 * useX11Display(":0.1")
 * val window = Window("wall", initialDimensions = Rect(0.0, 0.0, 12816.0, 4096.0))
 * window.bypassWindowManager(0, 0, 12816, 4096)
 * val renderer = Renderer(window)
 * ```
 *
 * Linux with X11 only; elsewhere both do nothing.
 */

package afield.graphics.vulkan.util

import org.lwjgl.glfw.GLFW
import org.lwjgl.glfw.GLFWNativeX11
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.invoke.MethodHandle

private val linux = System.getProperty("os.name").lowercase().contains("linux")
private val linker by lazy { Linker.nativeLinker() }
private val libX11 by lazy { SymbolLookup.libraryLookup("libX11.so.6", Arena.global()) }
private fun x11(name: String, result: java.lang.foreign.MemoryLayout, vararg args: java.lang.foreign.MemoryLayout): MethodHandle =
    linker.downcallHandle(libX11.find(name).orElseThrow { UnsatisfiedLinkError("libX11 has no $name") }, FunctionDescriptor.of(result, *args))

/**
 * Opens Field's native windows on X display [display] (`":0.1"`, the wall's screen) from now on,
 * whatever display Field itself started on. GLFW reads `DISPLAY` when it starts, so this sets it in
 * Field's own process first; if GLFW already started on another display, it starts again there,
 * which it can only do with no native windows open (throws otherwise, naming the display they are
 * on). Returns the display GLFW was on before, or null if it had not started.
 */
fun useX11Display(display: String): String? {
    if (!linux) return null
    val setenv = linker.downcallHandle(linker.defaultLookup().find("setenv").orElseThrow(), FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT))
    Arena.ofConfined().use { a -> setenv.invokeWithArguments(a.allocateFrom("DISPLAY"), a.allocateFrom(display), 1) }
    val started = runCatching { GLFWNativeX11.glfwGetX11Display() }.getOrDefault(0L)
    if (started == 0L) return null
    val on = (x11("XDisplayString", ADDRESS, JAVA_LONG).invokeWithArguments(started) as MemorySegment).reinterpret(256).getString(0)
    if (on != display) {
        val open = openWindowsSnapshot()
        check(open.isEmpty()) { "Field's native windows are open on $on (${open.size}); close them before moving to $display" }
        GLFW.glfwTerminate()
    }
    return on
}

/**
 * Takes this window away from the window manager and puts it at [x], [y], [width] x [height] in
 * its X screen's pixels: it is unmapped, moved out of the window manager's frame onto the root,
 * marked override-redirect and mapped again, and Field holds it at that size from then on (a
 * resize the window manager made on the way, and reported, is undone). The window manager then neither decorates it nor fits
 * it to one monitor, so it can cover a whole multi-output screen exactly. It also takes no keyboard
 * focus from the window manager: control it from Field's editor. Give the window the same size as its
 * `initialDimensions` and do this before making its renderer, so the swapchain is made at that size.
 */
fun Window.bypassWindowManager(x: Int, y: Int, width: Int, height: Int) {
    if (!linux || runCatching { GLFW.glfwGetPlatform() != GLFW.GLFW_PLATFORM_X11 }.getOrDefault(true)) return
    val dpy = MemorySegment.ofAddress(GLFWNativeX11.glfwGetX11Display())
    val win = GLFWNativeX11.glfwGetX11Window(windowHandle)
    val root = x11("XDefaultRootWindow", JAVA_LONG, ADDRESS).invokeWithArguments(dpy) as Long
    val sync = x11("XSync", JAVA_INT, ADDRESS, JAVA_INT)
    Arena.ofConfined().use { arena ->
        val attributes = arena.allocate(112)   // XSetWindowAttributes
        attributes.set(JAVA_INT, 88, 1)        // override_redirect = True
        x11("XUnmapWindow", JAVA_INT, ADDRESS, JAVA_LONG).invokeWithArguments(dpy, win)
        sync.invokeWithArguments(dpy, 0)
        x11("XReparentWindow", JAVA_INT, ADDRESS, JAVA_LONG, JAVA_LONG, JAVA_INT, JAVA_INT).invokeWithArguments(dpy, win, root, 0, 0)
        sync.invokeWithArguments(dpy, 0)
        x11("XChangeWindowAttributes", JAVA_INT, ADDRESS, JAVA_LONG, JAVA_LONG, ADDRESS).invokeWithArguments(dpy, win, 1L shl 9, attributes) // CWOverrideRedirect
        x11("XMapRaised", JAVA_INT, ADDRESS, JAVA_LONG).invokeWithArguments(dpy, win)
        x11("XMoveResizeWindow", JAVA_INT, ADDRESS, JAVA_LONG, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT).invokeWithArguments(dpy, win, x, y, width, height)
        sync.invokeWithArguments(dpy, 0)
    }
    // The window manager may already have resized the window (fitted it to one monitor) and GLFW
    // reported that: take those reports now, then hold the size this window really has.
    GLFW.glfwPollEvents()
    fixSize(width, height)
}
