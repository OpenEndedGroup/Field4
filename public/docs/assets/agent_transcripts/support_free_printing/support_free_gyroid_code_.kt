import afield.geometry.solid.manifold.*

// A gyroid sheet about 0.8 mm thick, filling a 24 mm block. Drag the slider to change how far
// each 0.5 mm layer may step out past the one below; the trimmed stack is redrawn each time.
val layerHeight = 0.5
val s = 2.0 * PI / 12.0
val gyroid =
    Solid.levelSet(boundsOf(vec(-13.0, -13.0, 0.0), vec(13.0, 13.0, 16.0)), edgeLength = 0.4) { x, y, z ->
        val g = sin(s * x) * cos(s * y) + sin(s * y) * cos(s * z) + sin(s * z) * cos(s * x)
        min(0.3 - abs(g), min(min(12.0 - abs(x), 12.0 - abs(y)), min(z - 0.3, 15.7 - z)))
    }

// Three's y axis is up, so a layer at height z is drawn at y = z. Rings are thinned to points
// at least 0.35 mm apart for drawing only; the trim and its numbers use the full slices.
val drawn = { rings: List<List<Pair<Double, Double>>>, z: Double, dx: Double, rgba: Vec4 ->
    rings.map { ring ->
        val kept = ArrayList<Pair<Double, Double>>()
        for (p in ring) {
            val last = kept.lastOrNull()
            if (last == null || hypot(p.first - last.first, p.second - last.second) >= 0.35) kept += p
        }
        fline {
            kept.forEachIndexed { i, p ->
                if (i == 0) moveTo(p.first + dx, z, -p.second) else lineTo(p.first + dx, z, -p.second)
            }
            lineTo(kept[0].first + dx, z, -kept[0].second)
            color = rgba
            thickness = 1.0
        }
    }
}

val redraw = { degrees: Double ->
    val limit = overhangLimitForAngle(layerHeight, degrees)
    val stack = gyroid.supportFreeLayers(layerHeight, overhangLimit = limit, minFeature = 0.1)
    // Every other layer is drawn, which is enough to read the shape.
    val shown = stack.layers.filterIndexed { i, _ -> i % 2 == 0 }
    val before = shown.flatMap { drawn(it.sliced, it.z, -14.0, vec(0.62, 0.72, 0.85, 0.55)) }
    val after = shown.flatMap { drawn(it.trimmed, it.z, 14.0, vec(1.0, 0.68, 0.3, 0.95)) }
    three(name = "support-free", width = 820, height = 440) {
        lines(before + after)
        camera(yaw = 0.0, pitch = 28.0)
        title("${degrees.f0}° from vertical = ${limit.f3} mm per ${layerHeight} mm layer")
        caption(
            "left: as designed, worst overhang ${stack.maxSlicedOverhang.f2} mm · " +
                "right: trimmed, worst ${stack.maxOverhang.f3} mm, ${(stack.keptFraction * 100).f1}% of the area kept",
        )
    }
    println(
        "${degrees.f0}°: limit ${limit.f3} mm, measured worst ${stack.maxOverhang.f3} mm, " +
            "layers over the limit ${stack.layers.count { it.overhang > limit + 1e-9 }} of ${stack.layers.size}",
    )
}

slider("overhang angle", min = 5.0, max = 70.0, step = 1.0, initialValue = 30.0) { redraw(it) }
redraw(30.0)
