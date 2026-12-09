val module = moduleHere {
    primitiveType = points
}
renderer += "population particles draw" to module

// The same particles twice, coloured by the two slots; the buffers come from the compute box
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
copy("top tenth", { colorBuffer }, 0.5f)
