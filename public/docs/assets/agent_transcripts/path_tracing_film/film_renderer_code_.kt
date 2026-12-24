import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false
once.renderer {
    window = Window("Field · a room lit by a film", false, Rect(0.0, 0.0, 640.0, 400.0))
    Renderer(window)
}
start(renderer::run)
