import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)
Options.enableHDR = false
Options.profiling = false
// The particles move a 60th of a second each frame, so hold the loop to 60 frames a second.
Options.maxFrameRate = 60.0
// once: re-running this box keeps the existing window and renderer
once.renderer {
    window = Window("Population particles", initialDimensions = Rect(80.0, 80.0, 640.0, 320.0))
    Renderer(window)
}
println("renderer ready")
// the frame loop runs as this box's coroutine; stopping the box stops rendering
start(renderer::run)
