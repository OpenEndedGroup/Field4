// A grid and a ring drawn once, as short segments so they can bend between their points.
val drawing = mutableListOf<FLine>()
for (i in 0..8) {
    drawing += fline {
        for (k in 0..40) {
            val p = vec(40 + 30 * i, 40 + 6 * k, 0)
            if (k == 0) moveTo(p) else lineTo(p)
        }
    }
    drawing += fline {
        for (k in 0..40) {
            val p = vec(40 + 6 * k, 40 + 30 * i, 0)
            if (k == 0) moveTo(p) else lineTo(p)
        }
    }
}
drawing += fline {
    for (k in 0..96) {
        val a = 2 * PI * k / 96
        val p = vec(160 + 70 * cos(a), 160 + 70 * sin(a), 0)
        if (k == 0) moveTo(p) else lineTo(p)
    }
}

// Four handles: two held still, one dragged up and right, one turned a quarter.
val handles = [vec(70, 70, 0), vec(250, 70, 0), vec(70, 250, 0), vec(250, 250, 0)]
val poses = [
    HandlePose(handles[0]),
    HandlePose(handles[1]),
    HandlePose(vec(120, 210, 0)),
    HandlePose.turned(vec(270, 290, 0), turn = PI / 2),
]

fun panel(skin: GaussianSkin, dx: Double, ink: Vec4): List<FLine> {
    val shift = { p: Vec3 -> vec(p.x + dx, p.y, p.z) }
    val bent = drawing.map { skin.pose(it, poses).transform(shift).apply { color = ink } }
    val rings = skin.kernels(poses.map { it.to }).map { it.transform(shift).apply { color = vec(1.0, 0.8, 0.3, 0.5) } }
    val dots = poses.map {
        fline {
            moveTo(shift(it.to))
            pointed = true
            pointSize = 7.0
            color = vec(1.0, 0.5, 0.25, 1.0)
        }
    }
    return bent + rings + dots
}

val gaussian = GaussianSkin(handles, 60.0)
val shepard = GaussianSkin(handles, 60.0, SkinWeights.INVERSE_DISTANCE)
lines(
    panel(gaussian, 0.0, vec(0.55, 0.85, 1.0, 0.9)) + panel(shepard, 330.0, vec(0.8, 0.7, 1.0, 0.9)),
    w = 660.0,
    h = 340.0,
    fitToSize = true,
)
