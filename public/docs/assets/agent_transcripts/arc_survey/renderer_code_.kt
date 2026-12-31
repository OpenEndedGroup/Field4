import afield.graphics.vulkan.util.Options

// Launch this box first. The child draws directly into the native window.
prop<Window>(window)
prop<Renderer>(renderer)
Options.enableVR = false
Options.enableHDR = false
Options.profiling = false
Options.validate = true
once.renderer {
    window = Window("Arc Survey", initialDimensions = Rect(90.0, 90.0, 990.0, 810.0))
    Renderer(window)
}
println(renderer.physicalDevice.driverInfo)
check(renderer.device.enableMeshShading && renderer.physicalDevice.driverInfo.contains("(experimental direct mesh)")) {
    "Choose the experimental task + mesh driver."
}
println(renderer.device.meshShaderLimits.toString())
start(renderer::run)
