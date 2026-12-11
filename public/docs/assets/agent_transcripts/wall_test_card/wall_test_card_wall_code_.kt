/*
The wall: one window covering the wall's whole X screen, and a renderer on the card that drives
it, the RTX PRO 6000 at 01:00. Boxes beneath this one draw on the wall through `renderer`.

The wall is four 3204x4096 outputs in a row, which X makes one screen, `:0.1`, 12816x4096 (the
layout is in /etc/X11/xorg.conf; never change it while X runs). The window opens there whatever
display Field started on, so Field's editor stays on the control monitor, and it is taken out of
the window manager, which would otherwise fit it to one monitor. NVIDIA flips it straight to the
outputs.

Launch this box first. Stop it to close the window.
*/
import afield.app.protocol.Rect
import afield.graphics.vulkan.device.GpuChoice
import afield.graphics.vulkan.util.bypassWindowManager
import afield.graphics.vulkan.util.useX11Display

prop<Window>(window)
prop<Renderer>(renderer)

// Native windows from here on open on the wall's X screen.
useX11Display(":0.1")

once.renderer {
    /*
    A workaround for some NVIDIA craziness: the first window a Field process opens on the wall's
    screen never reaches the outputs (the driver never flips it; why is not yet known), and the next
    one does. So draw a few frames into a throwaway window first, close it, then open the real one.
    */
    val warmUp = Window("wall warm-up", initialDimensions = Rect(0.0, 0.0, 12816.0, 4096.0))
    warmUp.bypassWindowManager(0, 0, 12816, 4096)
    warmUp.tenBit = true
    val warmRenderer = Renderer(warmUp, gpu = GpuChoice.parse("ec064e23-504c-3a44-d6ea-30be2f7af951"))
    repeat(5) {
        warmUp.pollEvents()
        warmRenderer.render()
    }
    warmRenderer.cleanup()
    warmUp.cleanup()

    window = Window("wall", initialDimensions = Rect(0.0, 0.0, 12816.0, 4096.0))
    // Out of the window manager, at exactly the wall's geometry, before the renderer sizes its swapchain.
    window.bypassWindowManager(0, 0, 12816, 4096)
    // A 10-bit swapchain, which the wall's screen offers when X runs it at depth 30.
    window.tenBit = true
    Renderer(window, gpu = GpuChoice.parse("ec064e23-504c-3a44-d6ea-30be2f7af951"))
}

println(
    "wall: ${renderer.physicalDevice.describe()}, ${window.width}x${window.height}, " +
        if (renderer.swapChain.tenBit) "10-bit" else "8-bit (the wall's X screen is not at depth 30)",
)
start(renderer::run)
