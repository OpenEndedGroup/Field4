import afield.geometry.terrain.*

val island = Heightmap.procedural(seed = 11, size = 160, ridged = 0.6)
var style = EngravingStyle(ripples = 6, rippleSpacing = 2.0)

// redraw the plate whenever a slider moves
fun draw() {
    val plate = engrave(island, style)
    lines(paper(island) + plate.all(), channel = "plate", w = 520.0, h = 520.0, fitToSize = true)
}

controlGroup("Engraving") {
    slider("hatch spacing", min = 0.8, max = 4.0, initialValue = style.hatchSpacing) {
        style = style.copy(hatchSpacing = it)
        draw()
    }
    slider("relief", min = 5.0, max = 60.0, initialValue = style.relief) {
        style = style.copy(relief = it)
        draw()
    }
    slider("light angle (degrees)", min = 0.0, max = 360.0, initialValue = 225.0) {
        val a = Math.toRadians(it)
        style = style.copy(light = vec(Math.cos(a), Math.sin(a)))
        draw()
    }
}
draw()
