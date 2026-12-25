import afield.geometry.marbling.*
import afield.media.image.*

// a sheet of marbled paper, and a table top made of planks, both drawn flat
val sheet = marbling(400, 290, paper = hexColor("#f6ecd9")) {
    sprinkle(130, radius = 19, colors = [hexColor("#16324f"), hexColor("#c8402f"), hexColor("#e9b63a")], seed = 4)
    thereAndBack(vec(90, 0), spacing = 44)
    comb(vec(0, 26), spacing = 14)
    swirl(200, 145, angle = 2.2, radius = 80)
}
val paper = sheet.lines().map { it + vec(100, 75) }
val planks =
    (0 until 10).flatMap { k ->
        val wood = fline {
            rect(k * 60, 0, 60, 440)
            filled = true
            stroked = false
            color = [hexColor("#6b4226"), hexColor("#7d5030"), hexColor("#74492b")][(k * 7) % 3]
        }
        // the grain is straight lines pulled round a knot
        val knot = Swirl(vec(k * 60 + 30, 60 + (k * 137) % 320), angle = 1.4, radius = 26.0)
        [wood] +
            (1..7).map { g ->
                knot(
                    fline {
                        moveTo(k * 60 + g * 7.5, 0)
                        lineTo(k * 60 + g * 7.5, 440)
                        color = vec(0.16, 0.08, 0.03, 0.55)
                        thickness = 0.7
                    },
                )
            }
    }

fun draw(tilt: Double) {
    // the four corners of the table top, and where they go on the screen
    val far = 230 * tilt
    val table = findHomography(
        [vec(0, 0), vec(600, 0), vec(600, 440), vec(0, 440)],
        [vec(20 + far, 20 + far * 0.35), vec(700 - far, 20 + far * 0.35), vec(700, 460), vec(20, 460)],
    )
    showPlane(
        (planks + paper).through(table),
        window = Rect(0.0, 0.0, 720.0, 480.0),
        width = 720,
        height = 480,
        padding = 0.0,
    )
}

controlGroup("table") { slider("tilt", min = 0.0, max = 1.0, initialValue = 0.6) { draw(it) } }
draw(0.6)
