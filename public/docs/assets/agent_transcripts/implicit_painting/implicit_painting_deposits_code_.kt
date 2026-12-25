import org.lwjgl.vulkan.VK10.*
import afield.graphics.paint.Watercolors
import afield.graphics.paint.WaterPigment

// One channel per pigment. Overlapping ribbons add their loads.
prop<RenderToTexture>(loads) = RenderToTexture {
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

fun optics(p: WaterPigment) = "vec4(" + p.k.joinToString(",") + "," + p.s + ")"
prop<String>(paints) = """
const vec4 blue = ${optics(Watercolors.phthaloBlue)};
const vec4 gold = ${optics(Watercolors.cadmiumYellow)};
const vec4 rose = ${optics(Watercolors.quinacridoneRose)};
"""
