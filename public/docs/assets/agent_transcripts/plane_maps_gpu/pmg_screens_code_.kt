val module = moduleHere {
    depthTest = false
    depthWrite = false
    blend = false
}
module += "sheet" to fullscreenTriangle(module)

// This takes the place of "the painting" and "the drawing"; run those again to have them back.
renderer.renderList.modules.remove("lines")
renderer += "picture" to module
