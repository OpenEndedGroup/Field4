import afield.lang.solidsl.*

/*
---- folds and repeats in 3D --------------------------------------------------------------
The Menger sponge is a cube minus one repeated cross per level; the Sierpinski tetrahedron is
three folds around one half-size copy per level. Both grow by five nodes a level. The picture
is a slice through each (the sponge at z = 0.8, the tetrahedron at z = 0.05), its field marched at a few distances inside and out.
*/
fun slice(shape: SolidExpr, z: Double, dx: Double): List<FLine> {
    val d = shape.toField3()
    return [-0.04, 0.0, 0.04, 0.1].flatMap { iso ->
        generateIsoContours({ x, y -> d.at(x, y, z) }, -1.2, 1.2, -1.2, 1.2, 300, 300, iso).map { c ->
            fline {
                moveTo(c[0].x * 120 + dx, -c[0].y * 120)
                c.drop(1).forEach { lineTo(it.x * 120 + dx, -it.y * 120) }
                thickness = if (iso == 0.0) 2.0 else 1.0
                color =
                    if (iso < 0) vec(0.95, 0.55, 0.3, 1.0)
                    else if (iso == 0.0) vec(1, 1, 1, 1) else vec(0.4, 0.7, 1.0, 1.0)
            }
        }
    }
}

fun show(level: Int) {
    val menger = mengerSponge(level)
    val sierpinski = sierpinskiTetrahedron(level)
    println(
        "level $level: Menger ${menger.nodeCount()} nodes, Sierpinski ${sierpinski.nodeCount()} nodes " +
            "(as explicit copies: ${sierpinskiTetrahedronNaive(level).nodeCount()})",
    )
    println("  Menger GLSL ${menger.toGlsl()}")
    println("  Sierpinski GLSL ${sierpinski.toGlsl()}")
    lines(
        *(slice(menger, 0.8, 0.0) + slice(sierpinski, 0.05, 330.0)).toTypedArray(),
        w = 700.0,
        h = 330.0,
        fitToSize = true,
    )
}

show(3)
controlGroup("Menger and Sierpinski") {
    slider("level", min = 0.0, max = 5.0, initialValue = 3.0) { show(it.toInt().coerceIn(0, 5)) }
}
