import afield.geometry.leaper.plotterSvg
import afield.geometry.terrain.*

val island = Heightmap.procedural(seed = 11, size = 220, ridged = 0.6)
val plate = engrave(island, EngravingStyle(hatchSpacing = 2.6, relief = 30.0, ripples = 9, rippleSpacing = 2.0))

// strokes only, fitted to an A4 sheet: one <path> per stroke for a pen plotter
val name = [atlasLabel("Insula", 4.0, 12.0, size = 9.0), atlasLabel("Incognita", 4.0, 25.0, size = 9.0, seed = 6)]
val svg = plotterSvg(plate.all() + name)
val file = java.io.File(System.getProperty("java.io.tmpdir"), "insula_incognita.svg")
file.writeText(svg)
print("${svg.lines().count { it.startsWith("<path") }} pen paths, ${svg.length / 1024} KiB -> $file")
