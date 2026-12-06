/*
sun slider: move the sun's azimuth and altitude; ambient occlusion is kept, only the shadows recompute.
*/
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(200).smoothed(1)
var relief = Relief(map, ReliefStyle(zScale = map.trueZScale(2.0)))
var azimuth = 315.0
var altitude = 30.0

// recompute the sun-dependent passes and show the result
fun draw() {
    relief = relief.withSun(azimuth, altitude)
    val picture = relief.image(ReliefLayer.SHADED, pixelsPerSample = 2.0)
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
