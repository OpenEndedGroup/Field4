/*
shaded relief: Corsica in colour under the full light, then with the engraving printed over it.
*/
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(200).smoothed(2)
val relief = Relief(map, ReliefStyle(sunAltitude = 30.0, zScale = map.trueZScale(2.0)))

// the engraving at half strength, so the light still carries the shape
val plate = faded(engrave(map, EngravingStyle(ripples = 4)).all(), 0.6)

val picture = besides(
    relief.image(ReliefLayer.SHADED, pixelsPerSample = 1.5),
    relief.image(ReliefLayer.SHADED, pixelsPerSample = 1.5, lines = plate),
)
showImage(picture.pixels, picture.width, picture.height, "relief")
