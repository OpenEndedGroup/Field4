import afield.geometry.path.*

propUpDown<List<Vec3>>(leafShape)
val blade = leafShape

// Change the way a leaf sits on the strip. t goes along it, v goes across.
fun grow(lobe: CurveLobe, pairs: Int, sweep: Double, spread: Double): List<FLine> = buildList {
    for (i in 0 until pairs) {
        val root = (i + 0.5) / pairs
        val tip = root + sweep * (1 - root)
        for (side in listOf(-1, 1)) {
            add(
                fline {
                    blade.forEachIndexed { j, p ->
                        val t = root + p.x * (tip - root) + p.z / pairs
                        val v = side * p.y * spread
                        val q = lobe.point(t.coerceIn(0.0, 1.0), v.coerceIn(-1.0, 1.0))
                        if (j == 0) moveTo(q) else lineTo(q)
                    }
                    close()
                    filled = true
                    color = vec(1, 0.72, 0.4, 0.62)
                },
            )
        }
    }
}

propUpDown<Plant>(plant) = Plant(::grow)
