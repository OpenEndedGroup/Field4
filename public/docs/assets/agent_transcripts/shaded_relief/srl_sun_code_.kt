/*
sun slider: move the sun's azimuth and altitude on a half-resolution copy; ambient occlusion is kept.
*/
import afield.geometry.terrain.*

// the mountains of the north-west at zoom 11, about 57 m a sample: a window of the island small
// enough to light again as fast as a slider moves
val map =
    Heightmap.terrariumArea(zoom = 11, west = 8.55, south = 42.15, east = 9.10, north = 42.62)
        .withSeaLevel(0.5)
        .floored(-20.0)
        .normalized()
var relief = Relief(map, ReliefStyle(zScale = map.trueZScale(3.0), aoRadius = 60.0))
var azimuth = 315.0
var altitude = 30.0

// recompute the sun-dependent passes and show the result
fun draw() {
    relief = relief.withSun(azimuth, altitude)
    val picture = relief.image(ReliefLayer.SHADED, pixelsPerSample = 1.0)
    showImage(picture.pixels, picture.width, picture.height, "relief")
}

controlGroup("Sun") {
    slider("azimuth (degrees from north)", min = 0.0, max = 360.0, initialValue = azimuth) {
        azimuth = it
        draw()
    }
    slider("altitude (degrees)", min = 3.0, max = 80.0, initialValue = altitude) {
        altitude = it
        draw()
    }
}
draw()
