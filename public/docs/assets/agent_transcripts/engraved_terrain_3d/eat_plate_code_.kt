/*
draped plate: the engraving of the same heightmap, lifted onto the terrain and drawn by the
strokes box into the shared FLineLayers. Needs "atlas layers" as its parent.
*/
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(180)

val plate = engrave(map, EngravingStyle(contourInterval = 0.12, crossHatchSlope = 1.2))
val draped = drape(plate.all(), map, zScale = 40.0)

flineLayers.lines.clear()
flineLayers.lines += draped
print("${draped.size} strokes draped over the terrain")
