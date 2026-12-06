/*
light passes: Corsica's slope light, cast shadows, ambient occlusion and their product, side by side.
*/
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(270).smoothed(1)

// twice the true steepness, a sun 25 degrees up in the north-west
val relief = Relief(map, ReliefStyle(sunAzimuth = 315.0, sunAltitude = 25.0, zScale = map.trueZScale(2.0)))

val picture = besides(
    relief.image(ReliefLayer.LAMBERT),
    relief.image(ReliefLayer.SHADOWS),
    relief.image(ReliefLayer.AMBIENT_OCCLUSION),
    relief.image(ReliefLayer.LIGHT),
)
showImage(picture.pixels, picture.width, picture.height, "relief")
