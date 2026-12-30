val dragon = named("dragon")
if (dragon.logoLines.isEmpty()) dragon.logo.run(dragon.code!!)

// One FLine of 1,025 points, cut into overlapping strands.
val curve = dragon.logoLines.first()
val points = curve.nodes.map { it.to }
lines(
    points.windowed(40, 8).mapIndexed { i, run ->
        fline {
            run.forEachIndexed { k, p -> if (k == 0) moveTo(p) else lineTo(p) }
            color = vec(1.0, 0.3 + i / 200.0, 0.2, 0.35)
            thickness = 1.0 + 4.0 * i / 124.0
        }
    },
    w = 400.0,
    h = 300.0,
    fitToSize = true,
    sizePanel = true,
    framing = LinesFraming.fixed(-75.0, -150.0, 312.0, 234.0),
)
