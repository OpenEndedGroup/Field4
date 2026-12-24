import org.lwjgl.vulkan.VK10.*

val count = 500_000
val cloud = mojoBuffer("thomas", count * 4)

val module = moduleHere {
    primitiveType = points
    depthTest = false
    blend = true
    srcColor = VK_BLEND_FACTOR_SRC_ALPHA
    dstColor = VK_BLEND_FACTOR_ONE
}
val m = Mesh()
module += m named "cloud"
renderer += module

val positions = defaultBuffer {
    perFrame = true
    size = count.vec4s
}.buffer

var turn = 0.0
m.positions = { positions }
m.turn = { turn }
m.aspect = { window.width / window.height.toDouble() }
m.resize(count)

loop {
    turn += 0.004
    positions.write { put(cloud.asFloatBuffer()) }
}
