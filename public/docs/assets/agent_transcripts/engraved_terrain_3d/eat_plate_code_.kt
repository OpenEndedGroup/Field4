/*
draped plate: the engraving of the same heightmap, lifted onto the terrain and drawn by the
strokes box into the shared FLineLayers. Needs "atlas layers" as its parent.
*/
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(270).smoothed(2)

// in 3D the shading already shows the light, so hachure every slope that is not flat, the
// shadowed side still heavier, a little closer together than on the flat plate
val plate = engrave(map, EngravingStyle(crossHatchSlope = 1.2, minDarkness = 0.06, hatchSpacing = 1.2))
val draped = drape(plate.all(), map, zScale = 40.0)

flineLayers.lines.clear()
flineLayers.lines += draped
print("${draped.size} strokes draped over the terrain")
