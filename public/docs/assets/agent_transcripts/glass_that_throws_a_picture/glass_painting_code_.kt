import afield.media.image.*
import afield.simulation.optics.*

prop<CausticGlass>(glass)

// a photograph's numbers are for a screen; toLinear() turns them into amounts of light
val painting = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").toLinear()

// a pane 100 mm wide, for a wall 200 mm away
glass = causticGlass(painting, width = 100.0, distance = 200.0, resolution = 384)
println(glass)

// light from a source a fifth of the sun's size, traced through the finished pane
val light = glass.picture(pixels = 420, beam = glass.shine(rays = 4_000_000, spread = 0.1))
showImgGrid(
    "the glass: brighter is thicker" to glass.thickness.normalized(),
    "the light it throws" to (light * 0.35f).toSrgb(),
    cellSide = 420,
)
