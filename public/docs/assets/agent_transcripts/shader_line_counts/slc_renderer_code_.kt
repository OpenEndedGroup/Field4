import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false

once.renderer {
    window = Window("Field", initialDimensions = Rect(760.0, 80.0, 960.0, 540.0))
    Renderer(window)
}
start(renderer::run)
