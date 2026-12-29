import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)
Options.enableHDR = false
Options.profiling = false
// once: re-running this box keeps the window and renderer it already has
once.renderer {
    window = Window("Light a drawing", initialDimensions = Rect(80.0, 80.0, 900.0, 600.0))
    Renderer(window)
}
// the frame loop runs as this box's coroutine; stopping the box stops rendering
start(renderer::run)
