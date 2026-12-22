import afield.graphics.scene.fabricated.*

// The docs' field of pillars, built with the Crosslight Hull.
val bundle = StandardRendererDocsHarness.crosslightBundle()
val hull = bundle.crosslightShadows!!
val scene = bundle.scene

fun sun(azimuthDegrees: Double, elevationDegrees: Double) {
    val az = Math.toRadians(azimuthDegrees)
    val el = Math.toRadians(elevationDegrees)
    scene.lightDirection.set(
        Vector3f((-cos(el) * sin(az)).toFloat(), (-sin(el)).toFloat(), (-cos(el) * cos(az)).toFloat()).normalize(),
    )
}
var azimuth = 30.0
var elevation = 25.0
sun(azimuth, elevation)

slider("Sun azimuth (degrees)", min = -180.0, max = 180.0, initialValue = azimuth) {
    azimuth = it
    sun(azimuth, elevation)
}
slider("Sun elevation (degrees)", min = 3.0, max = 85.0, initialValue = elevation) {
    elevation = it
    sun(azimuth, elevation)
}
slider("Warp knee s (m)", min = 0.0, max = 60.0, initialValue = scene.crosslightKnee.toDouble()) {
    scene.crosslightKnee = it.toFloat()
}
slider("Debug view (0 off, 1 faces, 2 atlas)", min = 0.0, max = 2.0, initialValue = 2.0) {
    hull.debugView = Math.round(it).toInt()
}
checkbox("Crosslight Hull (off: plain shadow map)", initialValue = true) { scene.crosslight = it }
hull.debugView = 2
println(hull.describe())
