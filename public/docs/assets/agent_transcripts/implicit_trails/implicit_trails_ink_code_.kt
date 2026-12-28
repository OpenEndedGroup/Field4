// Each pair of consecutive positions becomes a tapered ribbon segment.
val ink = moduleHere {
    primitiveType = triangles
    depthTest = false
    depthWrite = false
}
val paper = Mesh()
ink += "strokes" to paper
renderer += "ink" to ink
paper.paths = { paths }
paper.aspectRatio = { window.width / window.height.toFloat() }
paper.set(nStrokes * 24 * 6, 0) {}
