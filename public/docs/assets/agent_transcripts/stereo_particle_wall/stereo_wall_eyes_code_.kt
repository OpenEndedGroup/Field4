/*
The two eyes, a render-to-texture on each card: `leftEye` on card A, `rightEye` on card B, in
16-bit float. The boxes beneath draw into both.

`camera` (this box's property) is the projection both eyes draw through: all 360 degrees around
the viewer across the wall's width, with push-broom stereo. The draw shaders include it with
`#include "eyes.camera"`; after editing it, reload `trails` and `points`.

Card B's eye goes back to card A as packed 10-bit pixels, straight after it is drawn.
*/
import org.lwjgl.vulkan.VK10.*

prop<RenderToTexture>(leftEye)
prop<RenderToTexture>(rightEye)

fun eyeOn(card: Renderer) =
    RenderToTexture(card) {
        width = eyeWidth
        height = eyeHeight
        format = VK_FORMAT_R16G16B16A16_SFLOAT
        useDepth = false
        clearFirst = true
        clearColor = vec(0.0, 0.0, 0.0, 1.0)
    }.apply { setDefaultSampler() }

leftEye = eyeOn(cardA)
rightEye = eyeOn(cardB)
cardA.renderList += "leftEye" to leftEye
cardB.renderList += "rightEye" to rightEye

// Straight after card B draws its eye: into the buffer that carries it to card A.
cardB.renderList += "rightEye pixels" to rightEye.packPixels { rightPixels.a }
