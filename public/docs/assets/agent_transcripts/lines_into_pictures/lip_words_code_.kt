import afield.ai.learning.pen.HersheyFont
import afield.media.image.*

val girl =
    transportDensity(imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").toLinear().resize(384, 452))

// A page set solid in an engraver's alphabet, where every letter is a few strokes of a pen.
val font = HersheyFont.load("futural")
val words = "SHE TURNS AND LOOKS AT YOU AND THE LIGHT IS ON HER CHEEK "
val size = 6.0
val lines =
    (0 until 76).map { k ->
        val from = (k * 17) % words.length
        font.text(words.repeat(4).substring(from, from + 120), size = size, at = vec(1, 5 + k * 6, 0))
    }

val drawn = lines.inkThrough(girl, width = 0.62, tolerance = 0.1)
for (line in drawn) line.color = vec(1.0, 0.94, 0.84, 1.0)
val sheet = fline {
    rect(0.0, 0.0, 384.0, 452.0)
    filled = true
    stroked = false
    color = vec(0.04, 0.04, 0.06, 1.0)
}
showPlane([sheet] + drawn, window = Rect(0.0, 0.0, 384.0, 452.0), width = 760, height = 895, padding = 0.0)
