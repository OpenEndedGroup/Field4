// a dark line 1.6 px sideways per row: steeper than any seam can follow
val w = 160
val h = 100
val line =
    Img.generate(w, h) { x, y ->
        val centre = 6.0 + 148.0 * y / (h - 1)
        val ink = 1.0 - (abs(x - centre) - 1.0).coerceIn(0.0, 1.0)
        (0.85 - 0.7 * ink).toFloat()
    }

// per row, the darkness-weighted centre of the line, then RMS from the best straight fit
fun straightness(img: Img): Double {
    val centres =
        (0 until img.height).map { y ->
            val dark = (0 until img.width).map { x -> (0.6 - img.at(x, y)).coerceAtLeast(0.0) }
            dark.indices.sumOf { (it + 0.5) * dark[it] } / dark.sum()
        }
    val ys = centres.indices.map { it.toDouble() }
    val my = ys.average()
    val mc = centres.average()
    val slope = ys.indices.sumOf { (ys[it] - my) * (centres[it] - mc) } / ys.sumOf { (it - my) * (it - my) }
    return sqrt(
        ys.indices.sumOf {
            val e = centres[it] - mc - slope * (ys[it] - my)
            e * e
        } / ys.size,
    )
}

val carved = line.seamCarve(120).image
val cut = line.calligraphicCut(120).image
showImgGrid("original" to line, "seam carved" to carved, "calligraphic" to cut, columns = 3, cellSide = 220)
println("RMS px from straight: seam carved ${straightness(carved).f3}, calligraphic ${straightness(cut).f3}")
