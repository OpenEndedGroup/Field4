import org.lwjgl.vulkan.VK10.*

// One channel per pigment. Overlapping ribbons add their loads.
prop(loads) = RenderToTexture {
    width = 1620
    height = 1080
    format = VK_FORMAT_R16G16B16A16_SFLOAT
    useDepth = false
    clearFirst = true
    clearColor = vec(0, 0, 0, 0)
}
renderer.renderList += "loads" to loads
val dab = moduleHere {
    +loads
    primitiveType = triangles
    depthTest = false
    depthWrite = false
    blend = true
    srcColor = VK_BLEND_FACTOR_ONE
    dstColor = VK_BLEND_FACTOR_ONE
}
val ribbons = Mesh()
dab += "ribbons" to ribbons
loads += "paint" to dab
ribbons.paths = { paths }
ribbons.aspectRatio = { 1.5f }
ribbons.set(nStrokes * 24 * 6, 0) {}

// The pigments in the red, green and blue channels, for the shader in wash. Try Watercolors.viridian. On black the
// black slider in wash needs paints that scatter: Gouaches.turquoise, Gouaches.naplesYellow, Gouaches.rose.
pigmentsHere("paint") { [Watercolors.phthaloBlue, Watercolors.cadmiumYellow, Watercolors.quinacridoneRose] }
