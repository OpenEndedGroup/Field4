import afield.geometry.terrain.*

// a made-up island: ridged noise, an edge falloff to drown the border, and a few passes of slope-limited
// smoothing; change the seed, the ridging or the sea level and run again
val island = Heightmap.procedural(seed = 11, size = 220, ridged = 0.6)
val plate = engrave(island, EngravingStyle(hatchSpacing = 2.6, relief = 30.0, ripples = 9, rippleSpacing = 2.0))
val name = [atlasLabel("Insula", 4.0, 12.0, size = 9.0), atlasLabel("Incognita", 4.0, 25.0, size = 9.0, seed = 6)]

showPlaneGrid(
    "engraved" to paper(island) + plate.all() + name,
    "heightened" to wash(island, WashStyle.HEIGHTENED) + plate.all() + name,
    columns = 2,
    cellWidth = 440,
)
