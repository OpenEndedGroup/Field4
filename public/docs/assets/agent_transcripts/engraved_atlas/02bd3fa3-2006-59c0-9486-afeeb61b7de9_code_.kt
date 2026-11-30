import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(180)
val plate = engrave(map, EngravingStyle(contourInterval = 0.12, crossHatchSlope = 1.2))

// the high ground in the middle of the island: hachures in ink, cross-hatching in red so it can be
// told apart; the light comes from the top left
val window = Rect(70.0, 150.0, 60.0, 60.0)
val red = vec(0.7, 0.15, 0.1, 1.0)
showPlaneGrid(
    "${plate.hachures.size} hachures down the fall line" to paper(map) + plate.contours + plate.hachures,
    "${plate.crossHatches.size} cross-hatches on the steepest slopes" to
        paper(map) + plate.hachures + plate.crossHatches.map { it.copy().also { c -> c.color = red } },
    columns = 2,
    cellWidth = 420,
    window = window,
)
