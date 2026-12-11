import afield.geometry.solid.manifold.*

// A five-pointed vase that twists a quarter turn and flares to over twice its width in 16 mm,
// printed as one spiral. The slider sets the overhang angle; the path is re-threaded each time.
val layerHeight = 0.4
val star =
    (0 until 10).map { i ->
        val r = if (i % 2 == 0) 9.0 else 5.0
        val a = i * PI / 5.0
        r * cos(a) to r * sin(a)
    }
val vase =
    Section.ofDoublePolygon(star)
        .offset(1.5, JoinType.ROUND, circularSegments = 16)
        .extruded(16.0, slices = 64, twistDegrees = 90.0, scaleTop = 2.2)

val redraw = { degrees: Double ->
    val limit = overhangLimitForAngle(layerHeight, degrees)
    val stack = vase.supportFreeLayers(layerHeight, overhangLimit = limit)
    val path = stack.toolpath(spiral = true)
    val jumps = stack.toolpathJumps(spiral = true)
    val drawnPath = fline {
        path.nodes.forEachIndexed { i, n ->
            if (i == 0) moveTo(n.to.x, n.to.z, -n.to.y) else lineTo(n.to.x, n.to.z, -n.to.y)
        }
        thickness = 1.2
        color = vec(1.0, 0.68, 0.3, 1.0)
    }
    val ghost =
        stack.layers
            .filterIndexed { i, _ -> i % 4 == 0 }
            .flatMap { layer ->
                layer.sliced.map { ring ->
                    fline {
                        ring.forEachIndexed { i, p ->
                            if (i == 0) moveTo(p.first, layer.z, -p.second) else lineTo(p.first, layer.z, -p.second)
                        }
                        lineTo(ring[0].first, layer.z, -ring[0].second)
                        color = vec(0.62, 0.72, 0.85, 0.35)
                    }
                }
            }
    three(name = "vase-path", width = 820, height = 460) {
        lines(ghost + drawnPath)
        camera(yaw = 20.0, pitch = 24.0)
        title(
            "${degrees.f0}° from vertical: one toolpath, ${jumps.size} moves between loops, the longest ${(jumps.maxOrNull() ?: 0.0).f2} mm",
        )
        caption(
            "orange: the trimmed spiral · faint blue: the vase as designed · worst overhang ${stack.maxOverhang.f3} of ${limit.f3} mm",
        )
    }
}

slider("overhang angle", min = 5.0, max = 70.0, step = 1.0, initialValue = 30.0) { redraw(it) }
redraw(30.0)
