/*
atlas layers: the parent of the terrain and the draped plate. It owns the FLineLayers the plate is
drawn into and the Camera both boxes share, publishes them to the boxes beneath it, and uploads
the lines once a frame. Needs the renderer box as its parent.
*/
import afield.graphics.vulkan.util.Camera

prop<FLineLayers>(flineLayers)
prop<Camera>(flineCamera)

once.flineLayers { FLineLayers(renderer, samplesPerCubic = 16) }

// The plate's x and y become the ground plane; height is up (+y). Looking down on the island from
// the south-west, high enough to see over the ridges.
once.flineCamera {
    Camera(renderer).apply {
        at = vec(95, 125, 300)
        target = vec(95, 0, 175)
        up = vec(0, 1, 0)
        /*
        the default near plane (0.001) leaves the depth buffer a couple of units coarse
        out at the island, more than the strokes' lift; a near plane of 1 makes it a
        few thousandths, so a draped stroke wins against the slope it lies on
        */
        p.zNear = 1.0
        p.zFar = 4000.0
    }
}

// WASD/arrows move, E/C rise and fall, R resets, while the renderer window has focus.
var kc by keyCamera(camera = flineCamera)

loop { flineLayers.upload() }
