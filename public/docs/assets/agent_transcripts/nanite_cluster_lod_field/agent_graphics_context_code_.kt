import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false
Options.profiling = false
// Present without waiting for vertical blank, so the frame rate shows what the GPU is doing.
Options.vsync = false

once.renderer {
    window = Window("Field", false, Rect(0.0, 0.0, 1920.0, 1080.0))
    Renderer(window)
}

println("agent graphics renderer ready")
start(renderer::run)
