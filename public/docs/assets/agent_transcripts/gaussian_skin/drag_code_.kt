/*
Drag the orange handles. Each owns the part of the drawing inside its amber kernel ring, and
the parts between handles blend their moves. Change `width` to make the kernels reach further,
or `weighting` to SkinWeights.INVERSE_DISTANCE to compare Shepard's weights.
*/
val width = 25.0
val weighting = SkinWeights.GAUSSIAN

// A grid and a ring drawn once, as short segments so they can bend between their points.
val drawing = mutableListOf<FLine>()
for (i in 0..6) {
    drawing += fline {
        for (k in 0..40) {
            val p = vec(-60 + 20 * i, -60 + 3 * k, 0)
            if (k == 0) moveTo(p) else lineTo(p)
        }
    }
    drawing += fline {
        for (k in 0..40) {
            val p = vec(-60 + 3 * k, -60 + 20 * i, 0)
            if (k == 0) moveTo(p) else lineTo(p)
        }
    }
}
drawing += fline {
    for (k in 0..96) {
        val a = 2 * PI * k / 96
        val p = vec(40 * cos(a), 40 * sin(a), 0)
        if (k == 0) moveTo(p) else lineTo(p)
    }
}

val bind = [vec(-45, -45, 0), vec(45, -45, 0), vec(-45, 45, 0), vec(45, 45, 0), vec(0, 0, 0)]
val skin = GaussianSkin(bind, width, weighting)
val at = bind.map { vec(it.x, it.y, it.z) }.toMutableList()

fun draw() {
    three(name = "skin", height = 480) {
        val bent = drawing.map { skin.pose(it, at).apply { color = vec(0.55, 0.85, 1.0, 0.9) } }
        val rings = skin.kernels(at).map { it.apply { color = vec(1.0, 0.8, 0.3, 0.5) } }
        lines(bent + rings)
        at.forEachIndexed { i, p ->
            handle("h$i", at = p, label = "h$i", normal = vec(0, 0, 1), color = "#ff8a65") { drag ->
                at[i] = drag.position
                draw()
            }
        }
    }
}
draw()
