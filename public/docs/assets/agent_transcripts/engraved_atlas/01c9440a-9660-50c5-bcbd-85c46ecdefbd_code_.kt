import afield.geometry.terrain.*

// Corsica from the public Terrain Tiles: two zoom-8 tiles, the sea made shallow so the land gets the
// whole height range, cropped to the island and resampled to 180 samples across
val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(180)

val style = EngravingStyle(contourInterval = 0.12, crossHatchSlope = 1.2)
val plate = engrave(map, style)
val title = atlasLabel("Corsica", 4.0, 40.0, size = 14.0)

showPlaneGrid("${plate.summary()}" to paper(map) + plate.all() + title, columns = 1, cellWidth = 560)
