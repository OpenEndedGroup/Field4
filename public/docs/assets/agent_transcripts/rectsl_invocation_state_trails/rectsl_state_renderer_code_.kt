import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)
Options.enableHDR = false
Options.profiling = false
Options.maxFrameRate = 60.0
// once: re-running this box keeps the existing window and renderer
once.renderer {
    window = Window("RectSL state trails", initialDimensions = Rect(80.0, 80.0, 800.0, 450.0))
    Renderer(window)
}
println("renderer ready")
start(renderer::run)
