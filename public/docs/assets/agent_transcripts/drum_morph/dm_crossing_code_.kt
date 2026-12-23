import afield.audio.modal.*

// Cross the ovals with the corners held at v = 0.12. Mode k of each drum is mode k of the one before.
val family = DrumFamily(-0.3..0.3, -0.3..0.3, uSamples = 13, vSamples = 13) { u, v -> PolarShape.of(u, v) }
val path = family.path(-0.3, 0.3, v0 = 0.12, steps = 121)
fun across(u: Double) = 1667 * u + 500
fun up(pitch: Double) = -300 * ln(pitch) / ln(2.0)

// Eight modes in grey, with the sixth in orange and the seventh in blue.
val orange = vec(1.0, 0.65, 0.25, 1.0)
val blue = vec(0.4, 0.7, 1.0, 1.0)
val out = ArrayList<FLine>()
for (k in 0 until 8) {
    out +=
        fline {
            path.forEachIndexed { i, p ->
                if (i == 0) moveTo(across(p.u), up(p.ratios()[k])) else lineTo(across(p.u), up(p.ratios()[k]))
            }
        }
            .apply {
                color = if (k == 5) orange else if (k == 6) blue else vec(0.55, 0.55, 0.55, 1.0)
                thickness = if (k == 5 || k == 6) 3.0 else 1.5
            }
}

// White rings are full solves of drums that lie between the family's samples.
for (i in 0 until 12) {
    val u = -0.275 + 0.05 * i
    family.exact(u, 0.12).lambda.take(8).forEach { l ->
        out +=
            fline { circle(across(u), up(sqrt(l / family.referenceLambda)), 4.0) }.apply { color = vec(1, 1, 1, 0.9) }
    }
}

// The two modes on five of those drums: the picture stays with the line.
for ((row, k) in [5, 6].withIndex()) for (i in 0..4) {
    val p = path[i * 30]
    fun FLine.place() = copy().apply { transform { v -> v.mul(75f).add(i * 250f, 130f + row * 225f, 0f) } }
    out += p.modes.modeMesh(k, 12).map { it.place() }
    out +=
        p.modes.nodalLines(k).place().apply {
            color = if (k == 5) orange else blue
            thickness = 2.0
        }
}
lines(out, w = 600.0, h = 520.0, fitToSize = true)
