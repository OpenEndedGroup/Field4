// A lit sphere and a five-petalled flower, each stippled into 6000 dots, then flown from one to the
// other: on the top row by the exact matching, on the bottom row by BSP-OT.
val size = 360
fun picture(tone: (Double, Double) -> Double) =
    Img.generate(size, size) { x, y -> tone(x / (size / 2.0) - 1, y / (size / 2.0) - 1).toFloat() }

val sphere = picture { x, y ->
    val r2 = (x * x + y * y) / 0.8
    if (r2 < 1) 0.05 + 0.95 * max(0.0, -0.5 * x - 0.6 * y + 0.6 * sqrt(1 - r2)) else 1.0
}
val flower = picture { x, y ->
    val r = sqrt(x * x + y * y)
    val edge = 0.5 + 0.38 * cos(5 * atan2(y, x))
    if (r < edge) 0.1 + 0.8 * r / edge else 1.0
}
val from = sphere.stipple(6000, iterations = 12, invert = true)
val to = flower.stipple(6000, iterations = 12, invert = true)

val exact = matchPointsExact(from, to)
val bsp = matchPoints(from, to)
println("BSP-OT: ${(bsp.squaredCost / 6000).f2} mean squared travel")
println(
    "exact:  ${exact.meanSquaredDistance.f2}, at most ${exact.gap.f6} above the best possible, in ${exact.millis.f0} ms",
)

// Each dot is coloured by where it starts, by angle around the sphere's centre, so a dot that
// crosses its neighbours' paths shows up as a fleck of the wrong colour.
fun hue(p: Vec2) = okhsl(atan2(p.y - size / 2.0, p.x - size / 2.0) * 180 / PI + 360, 0.9, 0.68)
val times = [0.0, 0.2, 0.4, 0.6, 0.8, 1.0]
val width = times.size * size
val pixels = IntArray(width * 2 * size) { 0xff14161c.toInt() }
fun draw(partner: IntArray, left: Int, top: Int, t: Double) {
    for (i in from.indices) {
        val a = from[i]
        val b = to[partner[i]]
        val x = (a.x + (b.x - a.x) * t).toInt()
        val y = (a.y + (b.y - a.y) * t).toInt()
        val c = hue(a)
        val argb =
            (0xff shl 24) or
                ((c.x * 255).toInt().coerceIn(0, 255) shl 16) or
                ((c.y * 255).toInt().coerceIn(0, 255) shl 8) or
                (c.z * 255).toInt().coerceIn(0, 255)
        for (dy in 0..2) for (dx in 0..2) {
            val px = x + dx
            val py = y + dy
            if (px in 0 until size && py in 0 until size) pixels[(top + py) * width + left + px] = argb
        }
    }
}
// the morph left to right, exact matching on the top row, BSP-OT on the bottom
times.forEachIndexed { k, t ->
    draw(exact.targetOfSource, k * size, 0, t)
    draw(bsp.targetOfSource, k * size, size, t)
}
showImage(pixels, width, 2 * size, channel = "morph")

// The certificate as the repair goes: the most each phase's assignment can exceed the optimum,
// relative to its cost. Phase 0 is the BSP-OT start, measured against the final dual bound.
val gaps = listOf((exact.startCost - exact.dualBound) / exact.dualBound) + exact.phases.map { it.gap / it.primal }
showSignals(
    "log₁₀ relative gap" to gaps.map { log10(max(it, 1e-16)) },
    x = gaps.indices.toList(),
    channel = "gap",
    xTitle = "ε phase (0 is the BSP-OT start)",
    height = 220,
)
