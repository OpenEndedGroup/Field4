import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(150)
val plate = engrave(map, EngravingStyle(contourInterval = 0.12, ripples = 5)).all()
val colours = wash(map, WashStyle.HEIGHTENED)

// 0 is the bare engraving, 1 the full colour with the engraving printed lighter over it
fun draw(colour: Double) {
    val picture = paper(map) + faded(colours, colour) + faded(plate, 1.0 - 0.45 * colour)
    lines(picture, channel = "plate", w = 360.0, h = 700.0, fitToSize = true)
}

slider("engraved ↔ coloured", min = 0.0, max = 1.0, initialValue = 0.5) { draw(it) }
draw(0.5)
