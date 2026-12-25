/*
The shader that draws the room. It includes both scenes and calls their closures: open its fragment
property. The lines printed below say how many times it has been compiled, and how many frames of numbers
have gone to the GPU without one.
*/
val module = moduleHere {
    depthTest = false
    depthWrite = false
    blend = false
}
val picture = fullscreenTriangle(module)
module += "picture" to picture
renderer += "closures-room" to module

// twice a second is plenty for reading
loop {
    if (renderer.frameCounter % 30 == 0L) markdown("scenes", "- $garden\n- $table")
}
