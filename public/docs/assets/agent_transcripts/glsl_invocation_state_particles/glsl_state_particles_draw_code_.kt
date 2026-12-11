val module = moduleHere {
    primitiveType = points
}
renderer += "glsl state particles draw" to module

// The same particles twice, coloured this frame and as kept; the buffers come from the compute box
// above, which published them with `prop`.
fun copy(name: String, colors: () -> FrameBufferGroup, offset: Float): Mesh {
    val m = Mesh()
    module += name to m
    m.particles = { particleBuffer }
    m.colors = colors
    m.aspectRatio = { window.width / window.height.toFloat() }
    m.pointSize = { 2f }
    m.offset = { offset }
    // One vertex per particle and no index buffer.
    m.set(particleCount, 0) {}
    return m
}
copy("speed", { speedBuffer }, -0.5f)
copy("kept", { colorBuffer }, 0.5f)
