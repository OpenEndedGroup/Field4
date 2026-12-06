/*
relief block: Corsica as a solid block under the renderer, its top textured with the shaded relief
(slope light, cast shadows, ambient occlusion and the hypsometric colours) at twice its true
steepness. Drag in the window to orbit, scroll to zoom; "turn" spins it on its own, and the sun
sliders re-light the texture. Needs the renderer box as its parent.
*/
import afield.geometry.terrain.*
import afield.graphics.vulkan.util.Camera
import afield.graphics.vulkan.util.OrbitControls

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(270).smoothed(1)
val zScale = map.trueZScale(2.0)

// the shaded relief, two texels a sample, into a buffer the texture re-reads when it changes
var relief = Relief(map, ReliefStyle(sunAzimuth = 315.0, sunAltitude = 30.0, zScale = zScale))
var picture = relief.image(ReliefLayer.SHADED, pixelsPerSample = 2.0)
val texels = picture.rgba()
val stream = StreamingTexture(texels, picture.width, picture.height)
// bound by name to the fragment shader's `sampler2D reliefTexture`
prop<LoadedTexture>(reliefTexture) = stream
stream.transferNow()

// the block: surface, walls and floor, 30 units below the sea
val block = map.reliefBlock(zScale, base = 30.0)
var m = Mesh()
var module = moduleHere()
module += "block" to m
renderer += "relief block" to module

m.set(block.vertexCount, block.triangleCount) {
    for (k in 0 until block.vertexCount) pos.add(block.x(k), block.y(k), block.z(k))
    for (t in 0 until block.triangleCount) tri.add(
        block.indices[3 * t],
        block.indices[3 * t + 1],
        block.indices[3 * t + 2],
    )
}

// looking at the island from the south-east, north away from the eye
val camera = Camera()
camera.at = vec(250, 160, 400)
camera.target = vec(0, -20, 0)
// the block is hundreds of units across: a near plane of 10 keeps the depth buffer fine enough
// that the sea does not fight the floor below it
camera.p.zNear = 10.0
camera.p.zFar = 4000.0
m.p = camera.p
m.m = camera.m
val size = vec(map.width - 1.0, map.height - 1.0)
m.size = { size }
m.base = { 30.0f }
val controls = OrbitControls(camera = camera)

var turn = 0.0
var dirty = false
// re-light: shadows and slope light only, the ambient occlusion is kept
fun relight(azimuth: Double, altitude: Double) {
    relief = relief.withSun(azimuth, altitude)
    relief.image(ReliefLayer.SHADED, pixelsPerSample = 2.0).rgba(texels)
    dirty = true
}

var azimuth = 315.0
var altitude = 30.0
controlGroup("Relief block") {
    slider("sun azimuth", min = 0.0, max = 360.0, initialValue = azimuth) {
        azimuth = it
        relight(azimuth, altitude)
    }
    slider("sun altitude", min = 3.0, max = 80.0, initialValue = altitude) {
        altitude = it
        relight(azimuth, altitude)
    }
    slider("turn (degrees a frame)", min = 0.0, max = 1.0, initialValue = turn) { turn = it }
}

loop {
    if (dirty) {
        dirty = false
        stream.uploadNow()
    }
    if (turn > 0.0) camera.rotateAroundTarget(Math.toRadians(turn), vec(0, 1, 0))
}
