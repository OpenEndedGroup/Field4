// a sun with rays, over three hills, in a frame
val frame = fline { rect(0.0, 0.0, 640.0, 420.0) }
val sun = FLine().circle(430.0, 150.0, 48.0)
val halo = FLine().circle(430.0, 150.0, 105.0)
val rays = 16 { i ->
    val a = 2 * PI * (i + 0.3) / 16
    fline {
        moveTo(430 + 48 * cos(a), 150 + 48 * sin(a))
        lineTo(430 + 800 * cos(a), 150 + 800 * sin(a))
    }
}
fun hill(k: Int, x: Double) = 250 + 55 * k + (42 - 8 * k) * sin(x / (120 - 22 * k) + 2.1 * k)
val hills = 3 { k -> hobbySplineFrom(23 { i -> vec(30.0 * i - 10, hill(k, 30.0 * i - 10)) }) }

val drawing = ([frame, sun, halo] + rays + hills).arrangement()

// where a face is picks its glass, and colouring picks one of four shades, so neighbours always differ
val sky = vec(0.13, 0.33, 0.68, 1.0)
val gold = vec(0.98, 0.70, 0.16, 1.0)
val ember = vec(0.86, 0.30, 0.14, 1.0)
val greens = [vec(0.36, 0.60, 0.42, 1.0), vec(0.13, 0.46, 0.38, 1.0), vec(0.10, 0.26, 0.30, 1.0)]
fun glass(face: LineArrangement.Face): Vec4 {
    val p = face.inside
    val below = (0..2).count { k -> p.y > hill(k, p.x.toDouble()) }
    return if (below > 0) greens[below - 1]
    else if (face.winding[1] != 0) gold else if (face.winding[2] != 0) ember else sky
}

val shade = drawing.colouring(4)
val panes =
    drawing.faces.map { face ->
        face.outline.apply {
            filled = true
            stroked = false
            val light = 0.72 + 0.16 * shade[face.index]
            color = glass(face) * vec(light, light, light, 1.0)
        }
    }
val lead =
    drawing.edges
        .filter { it.divides }
        .map { edge ->
            edge.path.apply {
                thickness = 3.5
                color = vec(0.05, 0.05, 0.07, 1.0)
            }
        }

println(drawing)
lines(panes + lead, w = 720.0, h = 480.0, fitToSize = true)
