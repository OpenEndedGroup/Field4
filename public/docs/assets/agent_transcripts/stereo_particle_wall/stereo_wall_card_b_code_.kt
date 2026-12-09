/*
Card B, the RTX PRO 6000 at 03:00, which drives no display: a renderer that never presents,
published as `cardB`. Under X a card that drives no screen cannot present, so it makes no window
surface (`presents = false`) and draws only what is added to it, here the right eye. Its window is
a hidden handle and shows nothing.
*/
import afield.app.protocol.Rect
import afield.graphics.vulkan.device.GpuChoice
import org.lwjgl.glfw.GLFW

prop<Renderer>(cardB)

once.cardB {
    val handle = Window("card B", initialDimensions = Rect(0.0, 0.0, 640.0, 360.0))
    GLFW.glfwHideWindow(handle.windowHandle)
    Renderer(handle, gpu = GpuChoice.parse("f25a823e-0282-1145-7381-9eefb3fd4fa3"), presents = false)
}

println("card B: ${cardB.physicalDevice.describe()}")
start(cardB::run)
