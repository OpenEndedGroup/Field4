import afield.graphics.render.color
import afield.graphics.render.thickness
import afield.simulation.pde.*
import kotlin.random.Random

// a circle as a closed polyline
fun ring(cx: Double, cy: Double, r: Double) =
    FLine().also { f ->
        for (k in 0..64) {
            val a = 2 * PI * k / 64
            if (k == 0) f.moveTo(cx + r * cos(a), cy + r * sin(a)) else f.lineTo(cx + r * cos(a), cy + r * sin(a))
        }
    }

// The same square as the GPU solve: top +1, bottom -1, sides 0, a hot disk and a cold one.
val boundary = WosBoundary.pieces(
    [
        FLine().moveTo(-1, 1).lineTo(1, 1) to 1.0,
        FLine().moveTo(-1, -1).lineTo(1, -1) to -1.0,
        FLine().moveTo(-1, -1).lineTo(-1, 1) to 0.0,
        FLine().moveTo(1, -1).lineTo(1, 1) to 0.0,
        ring(0.35, -0.2, 0.28) to 1.0,
        ring(-0.45, 0.4, 0.15) to -1.0,
    ],
)
val wos = WalkOnSpheres(boundary, epsilon = 0.01)
val startX = -0.15
val startY = -0.45
val answer = wos.solve(startX, startY, 20000)

// square coordinates to the picture's: 150 px per unit, y up
val s = 150.0
fun at(x: Double, y: Double) = vec(x * s, -y * s)
fun tint(v: Double) =
    if (v > 0.5) vec(0.80, 0.20, 0.15, 1.0) else if (v < -0.5) vec(0.13, 0.35, 0.75, 1.0) else vec(0.5, 0.5, 0.5, 1.0)

val walls = [
    FLine().moveTo(at(-1.0, 1.0)).lineTo(at(1.0, 1.0)).also { it.color = tint(1.0) },
    FLine().moveTo(at(-1.0, -1.0)).lineTo(at(1.0, -1.0)).also { it.color = tint(-1.0) },
    FLine().moveTo(at(-1.0, -1.0)).lineTo(at(-1.0, 1.0)).also { it.color = tint(0.0) },
    FLine().moveTo(at(1.0, -1.0)).lineTo(at(1.0, 1.0)).also { it.color = tint(0.0) },
    ring(0.35 * s, 0.2 * s, 0.28 * s).also {
        it.color = tint(1.0)
        it.filled = true
    },
    ring(-0.45 * s, -0.4 * s, 0.15 * s).also {
        it.color = tint(-1.0)
        it.filled = true
    },
].onEach { it.thickness = 3.0 }

val random = Random(11)
val done = ArrayList<WosTrace>()
var current = wos.trace(startX, startY, random)
var step = 0
var lastStep = System.nanoTime()

fun dot(x: Double, y: Double, r: Double, c: Vec4) = ring(at(x, y).x.d, at(x, y).y.d, r).also {
    it.color = c
    it.filled = true
}

// The first three walks go one jump at a time; then whole walks arrive quickly and the running mean
// settles. After 200 walks it starts again from none.
loop {
    val slow = done.size < 3
    val now = System.nanoTime()
    if (now - lastStep > (if (slow) 0.4e9 else 0.04e9)) {
        lastStep = now
        if (step <= current.steps.size) step++
        else {
            done += current
            if (done.size >= 200) done.clear()
            current = wos.trace(startX, startY, random)
            step = if (done.size < 3) 0 else current.steps.size + 1
        }
    }

    val picture = ArrayList<FLine>(walls)
    // earlier walks, faint: the points they jumped through
    for (w in done.takeLast(40)) {
        val path = FLine().moveTo(at(startX, startY))
        w.steps.drop(1).forEach { path.lineTo(at(it.x, it.y)) }
        path.lineTo(at(w.endX, w.endY))
        path.color = vec(1.0, 1.0, 1.0, 0.15)
        picture += path
        picture += dot(w.endX, w.endY, 2.5, tint(w.value))
    }
    // this walk: each largest empty circle, and the jump to a random point on its rim
    val shown = current.steps.take(step)
    for ((i, c) in shown.withIndex()) {
        picture +=
            ring(c.x * s, -c.y * s, c.r * s).also {
                it.color = vec(1.0, 1.0, 1.0, if (i == shown.size - 1) 0.8 else 0.25)
            }
        val next = current.steps.getOrNull(i + 1)
        val to = if (next != null) at(next.x, next.y) else at(current.endX, current.endY)
        picture +=
            FLine().moveTo(at(c.x, c.y)).lineTo(to).also {
                it.color = vec(1.0, 0.85, 0.3, 1.0)
                it.thickness = 1.5
            }
    }
    val reached = step > current.steps.size
    if (reached) picture += dot(current.endX, current.endY, 6.0, tint(current.value))
    picture += dot(startX, startY, 4.0, vec(1.0, 1.0, 1.0, 1.0))
    lines(picture, channel = "walk", w = 420.0, h = 420.0)

    val n = done.size + (if (reached) 1 else 0)
    val total = done.sumOf { it.value } + (if (reached) current.value else 0.0)
    val mean = if (n > 0) "%.3f".format(total / n) else "–"
    display(
        "mean",
        "<div style='font:14px monospace; white-space:nowrap'>walks finished: $n &nbsp; running mean: $mean &nbsp; " +
            "(20 000 walks: ${"%.3f".format(answer)})</div>",
    )
}