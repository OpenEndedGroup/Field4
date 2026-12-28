import afield.lang.solidsl.*
import afield.lang.solidsl.study.*

/*
---- how far a ray may step -----------------------------------------------------------
One ray per pixel, coloured by how many steps it took: purple for a few, yellow for 80 or
more. White is where the steps were too long and the ray went past the first surface.
*/
val width = 480
val height = 360
val view = SolidView(yawDegrees = 25.0, pitchDegrees = 30.0, distance = 1.25)

// a drilled plate with one twisted ribbon standing on it
fun part(twist: Double): SolidExpr {
    val plate = cuboid(2.6, 1.8, 0.3) - cylinder(1.0, 0.3).at(0.7, 0.3, 0.0)
    val ribbon = Profile.rect(0.9, 0.06).extruded(1.4, twistDegrees = twist).at(-0.6, 0.0, 0.1)
    return plate + ribbon
}

val rules = ["each part's own slope", "one scale, from the steepest part", "0.4 of the field", "the whole field"]
var twist = 540.0
var rule = 0
var ready = false

fun show() {
    if (!ready) return
    val solid = part(twist)
    val field = solid.toField3()
    fun scaled(by: Double) = Field3 { x, y, z -> field.at(x, y, z) * by }
    val step = when (rule) {
        0 -> solid.toStepField()
        1 -> scaled(solid.slope().stepScale)
        2 -> scaled(0.4)
        else -> field
    }
    // the truth to compare with: a twentieth of the field at a time, until the ray is inside
    val careful = SolidCpuTracer.march(solid, width, height, view, scaled(0.05), maxSteps = 20_000, near = 0.0)
    val march = SolidCpuTracer.march(solid, width, height, view, step)

    fun surface(m: SolidCpuTracer.March, i: Int) = if (m.distances[i].isNaN()) 1e9 else m.distances[i]
    val missed = BooleanArray(width * height) { surface(march, it) > surface(careful, it) + 0.02 }
    val tired = BooleanArray(width * height) { missed[it] && march.distances[it].isNaN() && march.steps[it] == 160 }
    val passed = BooleanArray(width * height) { missed[it] && !tired[it] }
    val steps = Array(height) { y -> DoubleArray(width) { x -> march.steps[y * width + x].toDouble() } }
    val image = heatmapImage(steps, width = width, vmin = 0.0, vmax = 80.0, smooth = false, flipY = false)
    passed.forEachIndexed { i, past -> if (past) image.pixels[i] = 0xffffffff.toInt() }
    showImage(image.pixels, width, height, "steps")
    println(
        "${rules[rule]}: ${"%.1f".format(march.steps.average())} steps a ray, " +
            "${passed.count { it }} of ${passed.size} rays past a surface, " +
            "${tired.count { it }} out of steps",
    )
}

// when the box is run again each control hands back the value it was left at, so draw after them
controlGroup("March") {
    menu("step", rules) { index, _ ->
        rule = index
        show()
    }
    slider("twist", min = 0.0, max = 900.0, initialValue = 540.0) {
        twist = it
        show()
    }
}
ready = true
show()
