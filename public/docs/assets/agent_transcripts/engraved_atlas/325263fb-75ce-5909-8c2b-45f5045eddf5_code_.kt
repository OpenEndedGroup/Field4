import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(120)
val plate = engrave(map, EngravingStyle(contourInterval = 0.12, ripples = 5)).all()

// the same plate over three washes, each with the paper's tooth showing through
val styles = [WashStyle.LIMNED, WashStyle.FULL_WASH, WashStyle.HEIGHTENED]
showPlaneGrid(
    *styles.map { s -> s.name.lowercase().replace('_', ' ') to wash(map, s, unevenness = 1.0) + plate }.toTypedArray(),
    columns = 3,
    cellWidth = 300,
)
