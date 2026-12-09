/*
Trails: each particle's ring, drawn as LINES into both eyes. One shader (this box's `vertex` and
`fragment`), a module on each card: card A's draws from its own particles and rings into the left
eye, card B's from its copies into the right. Edit the shader and reload (`alt-r`): both reload.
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
        primitiveType = lines
        +leftEye
        additive()
    },
)
val right = moduleHere(
    parameters(cardB) {
        primitiveType = lines
        +rightEye
        additive()
    },
)
leftEye += "trails" to left
rightEye += "trails" to right

val n = particleCount
val l = Mesh(cardA, left)
l.particles = { particles.a }
l.history = { historyA }
l.eyeSign = { -1f }
left += l named "trails"

val r = Mesh(cardB, right)
r.particles = { particles.b }
r.history = { historyB }
r.eyeSign = { 1f }
right += r named "trails"

for (m in [l, r]) {
    m.brightness = { lineBrightness }
    m.aspect = { eyeWidth / eyeHeight.toFloat() }
    m.halfIpd = { ipd / 2 }
    m.count = { n }
    m.every = { historyEvery }
    // Two vertices a segment, historyLength segments a particle, no index buffer.
    m.set(n * historyLength * 2, 0) {}
}
