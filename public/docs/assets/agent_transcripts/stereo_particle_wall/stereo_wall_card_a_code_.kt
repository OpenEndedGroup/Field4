/*
Card A, the RTX PRO 6000 at 01:00, which drives the wall: a window covering the wall's whole X
screen, and a renderer for it, published as `cardA`. Card A simulates, draws the left eye and shows
both eyes.

The wall is four 3204x4096 outputs in a row, which X makes one screen, `:0.1`. The window opens
there whatever display Field started on, so Field's editor stays on the control monitor, and it is
taken out of the window manager, which would otherwise fit it to one monitor. NVIDIA flips it
straight to the outputs.
*/
import afield.app.protocol.Rect
import afield.graphics.vulkan.device.GpuChoice
import afield.graphics.vulkan.util.bypassWindowManager
import afield.graphics.vulkan.util.useX11Display

prop<Window>(wall)
prop<Renderer>(cardA)

// Native windows from here on open on the wall's X screen.
useX11Display(":0.1")

once.cardA {
    /*
    A workaround for some NVIDIA craziness: the first window a Field process opens on the wall's
    screen never reaches the outputs (the driver never flips it; why is not yet known), and the next
    one does. So draw a few frames into a throwaway window first, close it, then open the real one.
    */
    val warmUp = Window("wall warm-up", initialDimensions = Rect(0.0, 0.0, eyeWidth.toDouble(), 2.0 * eyeHeight))
    warmUp.bypassWindowManager(0, 0, eyeWidth, 2 * eyeHeight)
    warmUp.tenBit = true
    val warmRenderer = Renderer(warmUp, gpu = GpuChoice.parse("ec064e23-504c-3a44-d6ea-30be2f7af951"))
    repeat(5) {
        warmUp.pollEvents()
        warmRenderer.render()
    }
    warmRenderer.cleanup()
    warmUp.cleanup()

    // Both eyes, over-under.
    wall = Window("wall", initialDimensions = Rect(0.0, 0.0, eyeWidth.toDouble(), 2.0 * eyeHeight))
    wall.bypassWindowManager(0, 0, eyeWidth, 2 * eyeHeight)
    // A 10-bit swapchain, which the wall's screen offers when X runs it at depth 30.
    wall.tenBit = true
    Renderer(wall, gpu = GpuChoice.parse("ec064e23-504c-3a44-d6ea-30be2f7af951"))
}

println(
    "card A: ${cardA.physicalDevice.describe()}, ${wall.width}x${wall.height}, " +
        if (cardA.swapChain.tenBit) "10-bit" else "8-bit",
)
start(cardA::run)
