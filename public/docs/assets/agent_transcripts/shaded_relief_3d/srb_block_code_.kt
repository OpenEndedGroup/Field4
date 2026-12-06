/*
relief block: Corsica as a solid block under the renderer, its top textured with the shaded relief
(slope light, cast shadows, ambient occlusion and the hypsometric colours) from the zoom 11 tiles,
about 57 m a sample, at four times its true steepness. Drag in the window to orbit, scroll to
zoom; "turn" spins it on its own, and the sun sliders re-light the texture (a few seconds a move,
worked out off the render loop). Needs the renderer box as its parent.
*/
import afield.geometry.terrain.*
import afield.graphics.vulkan.util.Camera
import afield.graphics.vulkan.util.OrbitControls

// lighting the whole island at zoom 11 takes several seconds, longer on a busy machine
watchdog = 180

val map =
    Heightmap.terrariumArea(zoom = 11, west = 8.50, south = 41.33, east = 9.60, north = 43.05)
        .withSeaLevel(0.5)
        .floored(-20.0)
        .normalized()
val zScale = map.trueZScale(4.0)

// the shaded relief, one texel a sample, into a buffer the texture re-reads when it changes
var relief = Relief(map, ReliefStyle(sunAzimuth = 315.0, sunAltitude = 30.0, zScale = zScale, aoRadius = 60.0))
val picture = relief.image(ReliefLayer.SHADED)
val texels = picture.rgba()
val stream = StreamingTexture(texels, picture.width, picture.height)
// bound by name to the fragment shader's `sampler2D reliefTexture`
prop<LoadedTexture>(reliefTexture) = stream
stream.transferNow()

// the block: surface (every fourth sample each way), walls and floor, 120 units below the sea
val base = 120.0
val block = map.reliefBlock(zScale, base = base, step = 4)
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

// low over the south end, the near wall in front, the mountains in profile; north away from the eye
val camera = Camera()
camera.at = vec(250, 420, 1750)
camera.target = vec(20, -400, 700)
// the block is hundreds of units across: a near plane of 10 keeps the depth buffer fine enough
// that the sea does not fight the floor below it
camera.p.zNear = 20.0
camera.p.zFar = 12000.0
m.p = camera.p
m.m = camera.m
val size = vec(map.width - 1.0, map.height - 1.0)
m.size = { size }
m.base = { base.toFloat() }
val controls = OrbitControls(camera = camera)

var turn = 0.0
var dirty = false
var lighting = false
// re-light on another thread: shadows and slope light only, the ambient occlusion is kept
fun relight(azimuth: Double, altitude: Double) {
    if (lighting) return
    lighting = true
    Thread {
        relief = relief.withSun(azimuth, altitude)
        relief.image(ReliefLayer.SHADED).rgba(texels)
        dirty = true
        lighting = false
    }.start()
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
