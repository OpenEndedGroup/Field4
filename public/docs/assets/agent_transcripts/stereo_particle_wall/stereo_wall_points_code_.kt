/*
Points: a soft sprite per particle, drawn into both eyes after the trails. One shader (this box's
`vertex` and `fragment`), a module on each card, as in `trails`.
*/
import afield.graphics.render.Parameters
import org.lwjgl.vulkan.VK10.*

// Additive, with no depth: the eyes are clouds of light.
fun Parameters.additive() {
    depthTest = false
    blend = true
    srcColor = VK_BLEND_FACTOR_SRC_ALPHA
    dstColor = VK_BLEND_FACTOR_ONE
    colorBlendOp = VK_BLEND_OP_ADD
    srcAlpha = VK_BLEND_FACTOR_ONE
    dstAlpha = VK_BLEND_FACTOR_ONE
    alphaBlendOp = VK_BLEND_OP_ADD
}

val left = moduleHere(
    parameters(cardA) {
        primitiveType = points
        +leftEye
        additive()
    },
)
val right = moduleHere(
    parameters(cardB) {
        primitiveType = points
        +rightEye
        additive()
    },
)
leftEye += "points" to left
rightEye += "points" to right

val l = Mesh(cardA, left)
l.particles = { particles.a }
l.eyeSign = { -1f }
left += l named "points"

val r = Mesh(cardB, right)
r.particles = { particles.b }
r.eyeSign = { 1f }
right += r named "points"

for (m in [l, r]) {
    m.pointSize = { pointSize }
    m.brightness = { pointBrightness }
    m.aspect = { eyeWidth / eyeHeight.toFloat() }
    m.halfIpd = { ipd / 2 }
    m.set(particleCount, 0) {}
}
