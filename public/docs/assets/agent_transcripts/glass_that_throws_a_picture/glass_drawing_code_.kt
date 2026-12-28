import afield.media.image.*
import afield.simulation.optics.*

// any lines will do: here a ten-petalled rose in a ring
fun polar(radius: (Double) -> Double) =
    FLine().also { line ->
        for (i in 0..1440) {
            val a = i * PI / 360
            val x = 256 + radius(a) * cos(a)
            val y = 256 + radius(a) * sin(a)
            if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
    }
val rose = polar { 190 * cos(2.5 * it) }
val ring = polar { 225.0 }

val drawing = Img.zeros(512, 512).drawFLines([rose, ring], color = Vec4(1f, 1f, 1f, 1f), thickness = 12.0)
val pane = causticGlass(drawing, resolution = 512)
println(pane)

val light = pane.picture(pixels = 420, beam = pane.shine(rays = 4_000_000, spread = 0.1))
showImgGrid(
    "the glass" to pane.thickness.normalized(),
    "the light it throws" to (light * 0.12f).toSrgb(),
    cellSide = 420,
)
