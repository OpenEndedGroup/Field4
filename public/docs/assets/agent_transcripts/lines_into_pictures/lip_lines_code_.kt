val module = moduleHere {
    depthTest = false
    depthWrite = false
    blend = false
}

// 0 for rows, 1 for rings, 2 for a spiral
var pattern = 2.0
var gap = 3.6
var width = 0.8
var speed = 0.5
controlGroup("lines") {
    slider("pattern", min = 0.0, max = 2.0, step = 1.0, initialValue = pattern) { pattern = it }
    slider("gap", min = 2.0, max = 12.0, initialValue = gap) { gap = it }
    slider("width", min = 0.1, max = 3.0, initialValue = width) { width = it }
    slider("speed", min = 0.0, max = 3.0, initialValue = speed) { speed = it }
}

val sheet = fullscreenTriangle(module)
sheet.view = { shown }
sheet.ruling = { vec(pattern, gap, width, (renderer.frameCounter / 60.0 * speed) % 1.0) }
module += "sheet" to sheet
renderer += "lines" to module
