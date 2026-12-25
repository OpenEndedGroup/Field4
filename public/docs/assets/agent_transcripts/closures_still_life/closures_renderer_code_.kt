import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false
Options.profiling = false

once.renderer {
    window = Window("Field", initialDimensions = Rect(80.0, 80.0, 1200.0, 750.0))
    Renderer(window)
}
start(renderer::run)
