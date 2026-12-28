/*
Paints the window. Open the fragment property: it asks for the strokes near each pixel, the top one first,
and stops when nothing underneath could still be seen.
*/
val module = moduleHere {
    depthTest = false
    depthWrite = false
    blend = false
}
val sheet = fullscreenTriangle(module)
module += "sheet" to sheet
renderer += "painting" to module

loop {
    if (renderer.frameCounter % 30 == 0L) markdown("scene", "$painting")
}
