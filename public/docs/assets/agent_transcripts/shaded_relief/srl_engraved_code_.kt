/*
shaded relief: Corsica in colour at full zoom 11 resolution, then with the engraving printed over it.
*/
import afield.geometry.terrain.*

/*
Corsica at zoom 11: every terrain tile over the island (98 of them, cached after the first run),
cropped to it, about 57 m a sample. The tiles store the sea as 0 m, so the coast is put just
above it; then the sea is made shallow and the heights put in 0..1
*/
val map =
    Heightmap.terrariumArea(zoom = 11, west = 8.50, south = 41.33, east = 9.60, north = 43.05)
        .withSeaLevel(0.5)
        .floored(-20.0)
        .normalized()
val relief = Relief(map, ReliefStyle(sunAltitude = 30.0, zScale = map.trueZScale(3.0), aoRadius = 60.0))
val shaded = relief.image(ReliefLayer.SHADED)

// the engraving wants a coarse map for its strokes; its lines are scaled up onto the fine one
val coarse = map.resized(270).smoothed(2)
val plate = faded(engrave(coarse, EngravingStyle(ripples = 4)).all(), 0.6)
val engraved = overlay(shaded, plate, scale = (map.width - 1.0) / (coarse.width - 1.0))

val picture = besides(shaded, engraved)
// about twice the panel's width: the full picture is thousands of pixels across
val shown = picture.scaledTo(1200)
showImage(shown.pixels, shown.width, shown.height, "relief")
