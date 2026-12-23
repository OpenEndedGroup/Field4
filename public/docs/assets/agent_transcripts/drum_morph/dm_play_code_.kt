import afield.audio.modal.*

// Drums r = 1 + u cos 2θ + v cos 3θ: u squeezes the circle to an oval, v gives it three corners.
val family = DrumFamily(-0.3..0.3, -0.3..0.3, uSamples = 13, vSamples = 13) { u, v -> PolarShape.of(u, v) }
var pose = family.at(0.0, 0.0)
val drum = ModalDrum(pose, fundamental = 110.0, alpha = 0.9, beta = 0.1, glide = 0.03)

// Launch the box, then drag on the pad to change the shape. On each curve two modes share a pitch.
var target = 0.0 to 0.0
var wander = true
val edge = polygonFLine([-0.3, -0.3, 0.3, -0.3, 0.3, 0.3, -0.3, 0.3]).apply { color = vec(0.45, 0.45, 0.45, 1.0) }
val curves =
    family.crossings(modes = 8).map { c ->
        c.line.apply { color = hsl(c.rank / 7.0, 0.75, 0.62) }
    }
fun pad() {
    val here = fline {
        circle(pose.u, pose.v, 0.012)
    }
        .apply {
            filled = true
            color = vec(1, 1, 1, 1)
        }
    lines(
        curves + edge + here,
        channel = "shape",
        w = 300.0,
        h = 300.0,
        fitToSize = true,
        onDrag = { e ->
            wander = false
            target = e.x.coerceIn(-0.3, 0.3) to e.y.coerceIn(-0.3, 0.3)
        },
    )
}
pad()
controlGroup("controls") {
    button("wander", hoverText = "Let the shape move by itself again.") { down -> if (down) wander = true }
}

// Click the head to strike it there.
fun strike(e: LinesDragEvent) {
    if (e.phase == LinesDragEvent.Phase.START) drum.strike(e.x, e.y, 0.05)
}

val start = AnimationClock.nowSeconds()
var last = start
var nextStrike = start
var nextPicture = start
loop {
    val t = AnimationClock.nowSeconds()
    if (wander) {
        target = 0.27 * sin(0.7 * (t - start)) to 0.27 * sin(1.1 * (t - start))
    }
    // Keep striking, whoever is moving the shape.
    if (t >= nextStrike) {
        drum.strike(0.35, 0.2, 0.05)
        nextStrike = t + 0.5
    }

    // Ease toward the target, however fast the loop runs.
    val ease = 1 - exp(-8 * (t - last))
    last = t
    val u = pose.u + ease * (target.first - pose.u)
    val v = pose.v + ease * (target.second - pose.v)
    if (abs(u - pose.u) + abs(v - pose.v) > 1e-5) {
        pose = family.follow(pose, u, v)
        drum.retune(pose)
    }

    // The head as it moves, slowed 150 times, and a bar per mode: across is pitch, up is loudness.
    val now = drum.ringing
    if (t >= nextPicture && now != null) {
        nextPicture = t + 0.04
        pad()
        val modes = (now.modes as DrumPose).modes
        val pitch = now.modes.ratios()
        val swing = pitch.mapIndexed { k, f -> now.levels[k] * sin(2 * PI * 110 * f * now.frame / 48000 / 150) }
        val height = DoubleArray(modes.mesh.nodeCount) { n -> swing.indices.sumOf { swing[it] * modes.shapes[it][n] } }
        val bars =
            pitch.indices.map { k ->
                fline {
                    moveTo(1.6 + 0.9 * (pitch[k] - 1), 1.3)
                    lineTo(1.6 + 0.9 * (pitch[k] - 1), 1.29 - 1.6 * now.levels[k].coerceAtMost(1.5))
                }
                    .apply {
                        color = hsl(k / 20.0, 0.75, 0.62)
                        thickness = 4.0
                    }
            }
        val head = modes.mesh.displacementMesh(height, levels = 10, peak = 1.5)
        lines(
            head + bars,
            channel = "drum",
            w = 560.0,
            h = 300.0,
            framing = LinesFraming.Fixed(-1.6, -1.6, 6.0, 3.2),
            onDrag = ::strike,
        )
    }
} + audio(drum, gain = 1f)
