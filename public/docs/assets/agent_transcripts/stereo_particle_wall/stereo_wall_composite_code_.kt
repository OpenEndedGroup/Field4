/*
The composite, in card A's window: both eyes of one simulation step, left above right.

Card B's eye reaches card A a few frames after card A drew its own eye of the same step, so card A
keeps its last six eyes, packed like card B's, and shows the one of the frame card B's eye is
stamped with (`toA.stampSeenByB`, set up in `link`). The shader is this box's `fragment` property.
*/
// Card A's eyes of its last six frames, by the frame the link gives each.
val ring = List(6) { pixelBuffer(cardA, eyeWidth, eyeHeight) }
cardA.renderList += "leftEye pixels" to leftEye.packPixels { ring[(toB.framesA % ring.size).toInt()] }

val composite = moduleHere(parameters(cardA) { depthTest = false })
cardA += "composite" to composite

val m = Mesh(cardA, composite)
// Card A's eye of the frame card B's eye shows, and card B's eye as it arrived.
m.left = { ring[(toA.stampSeenByB % ring.size).toInt()] }
m.right = { rightPixels.b }
m.width = { eyeWidth }
m.height = { eyeHeight }
// The pixels are sRGB-encoded: a 10-bit swapchain takes them as they are, an sRGB one decoded.
m.decode = { if (cardA.swapChain.tenBit) 0 else 1 }
// Three vertices, no index buffer: one triangle over the window.
m.set(3, 0) {}
composite += m named "wall"
