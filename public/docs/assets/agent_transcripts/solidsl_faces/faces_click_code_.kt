import afield.lang.solidsl.*

/*
Click any face. The panel says which piece of the expression made it and which numbers shape it,
and the flower moves there. Then drag the sliders: every face keeps its name, so the flower stays on it.
*/
var width = 3.4
var hole = 0.5
var post = 1.2
// the chosen face, and where on it the flower is: along it and up it from its middle
var chosen = "Union/1/Translate/Cylinder#wall"
var spot = vec(0, 0)

val shades = ["#c38d9e", "#41b3a3", "#85cdca", "#7fb069", "#8d8dda", "#6a9fb5", "#d36582"].map {
    hexColor(it).let { c -> floatArrayOf(c.x, c.y, c.z) }
}

// six petals round the origin, as one closed curve
val flower = fline {
    for (i in 0..180) {
        val a = 2 * PI * i / 180
        val r = 0.22 + 0.09 * cos(6 * a)
        if (i == 0) moveTo(r, 0) else lineTo(r * cos(a), r * sin(a))
    }
    color = vec(1, 1, 1, 1)
    thickness = 3.0
}

fun draw() {
    val part =
        (cuboid(width, 2, 0.6) - cylinder(2, hole).at(width / 2 - 1, 0, 0)) +
            cylinder(post, 0.5).at(-width / 2 + 0.9, 0, 0.3 + post / 2)
    val faces = part.faces()
    val labelled = part.faceMesh()
    three(name = "faces", width = 760, height = 480) {
        for ((face, piece) in labelled.pieces()) {
            val here = face.address == chosen
            mesh(
                piece,
                id = face.address,
                wireframe = false,
                hoverColor = vec(1, 1, 1, 1),
                material = ThreeSurfaceMaterial(
                    color = if (here) [0.95f, 0.65f, 0.12f] else shades[faces.idOf(face) % shades.size],
                ),
                onClick = { hit ->
                    chosen = hit.id
                    spot = faces.frameOf(face).orThrow().locate(hit.position)
                    draw()
                },
            )
        }
        val face = faces[chosen]
        lines(faces.frameOf(face).orThrow().draw(flower.transform { it + vec(spot.x, spot.y, 0) }, lift = 0.01))
        val numbers = part.numericSlots().filter { it.path.startsWith(face.leaf + ".") }
        markdown(
            "**${face.side}** of `${face.leaf}`\n\n" +
                numbers.joinToString("\n") { "- ${it.path.substringAfterLast('.')} = %.2f".format(it.value) },
            corner = "top-left",
        )
        camera(yaw = 58.0, pitch = 32.0, upAxis = ThreeUpAxis.Z)
        fitTo(vec(-2.3, -1, -0.3), vec(2.3, 1, 1.8))
        background("#1b1e24")
    }
}

draw()
controlGroup("the solid") {
    slider("width", 2.4, 5.0, 0.01, width) {
        width = it
        draw()
    }
    slider("hole radius", 0.2, 0.8, 0.01, hole) {
        hole = it
        draw()
    }
    slider("post height", 0.4, 2.0, 0.01, post) {
        post = it
        draw()
    }
}
displayOpen("the solid")
