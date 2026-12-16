import afield.graphics.render.color
import afield.graphics.render.thickness
import afield.simulation.pde.*
import kotlin.random.Random

fun ring(cx: Double, cy: Double, r: Double) =
    FLine().also { f ->
        for (k in 0..64) {
            val a = 2 * PI * k / 64
            if (k == 0) f.moveTo(cx + r * cos(a), cy + r * sin(a)) else f.lineTo(cx + r * cos(a), cy + r * sin(a))
        }
    }

// the square from the top of the page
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
val coupled = CoupledWalks(WalkOnSpheres(boundary, epsilon = 0.01))

// one cluster: a 4 x 4 patch of query points, 0.15 apart
val xs = DoubleArray(16) { -0.42 + 0.15 * (it % 4) }
val ys = DoubleArray(16) { -0.62 + 0.15 * (it / 4) }

val s = 200.0
fun at(x: Double, y: Double) = vec(x * s, -y * s)
fun tint(v: Double) =
    if (v > 0.5) vec(0.80, 0.20, 0.15, 1.0) else if (v < -0.5) vec(0.13, 0.35, 0.75, 1.0) else vec(0.5, 0.5, 0.5, 1.0)
fun dot(x: Double, y: Double, r: Double, c: Vec4) = ring(at(x, y).x.d, at(x, y).y.d, r).also {
    it.color = c
    it.filled = true
}

val walls = ArrayList<FLine>()
walls += FLine().moveTo(at(-1.0, 1.0)).lineTo(at(1.0, 1.0)).also { it.color = tint(1.0) }
walls += FLine().moveTo(at(-1.0, -1.0)).lineTo(at(1.0, -1.0)).also { it.color = tint(-1.0) }
walls += FLine().moveTo(at(-1.0, -1.0)).lineTo(at(-1.0, 1.0)).also { it.color = tint(0.0) }
walls += FLine().moveTo(at(1.0, -1.0)).lineTo(at(1.0, 1.0)).also { it.color = tint(0.0) }
walls +=
    ring(0.35 * s, 0.2 * s, 0.28 * s).also {
        it.color = tint(1.0)
        it.filled = true
    }
walls +=
    ring(-0.45 * s, -0.4 * s, 0.15 * s).also {
        it.color = tint(-1.0)
        it.filled = true
    }
walls.forEach { it.thickness = 3.0 }

val palette = [vec(1.0, 0.85, 0.3, 0.9), vec(0.4, 0.9, 0.6, 0.9), vec(0.9, 0.5, 1.0, 0.9), vec(0.4, 0.8, 1.0, 0.9)]
val random = Random(4)
var paths = coupled.trace(xs, ys, random)
var round = 0
var last = System.nanoTime()

// which walk walker i rides on: follow its merges to the one that is still going
fun root(i: Int): Int {
    var p = i
    while (paths[p].mergedInto >= 0) p = paths[p].mergedInto
    return p
}

// One round of all the walks every 0.35 s. A walk that merges ends at a white dot on its partner;
// the dot at the head of each walk still going grows with the number of walkers riding on it.
loop {
    val rounds = paths.maxOf { it.xs.size }
    if (System.nanoTime() - last > 0.35e9) {
        last = System.nanoTime()
        round++
        if (round > rounds + 6) {
            paths = coupled.trace(xs, ys, random)
            round = 0
        }
    }
    val picture = ArrayList<FLine>(walls)
    var going = 0
    for ((i, p) in paths.withIndex()) {
        val k = minOf(round, p.xs.size - 1)
        val line = FLine().moveTo(at(p.xs[0], p.ys[0]))
        for (j in 1..k) line.lineTo(at(p.xs[j], p.ys[j]))
        line.color = palette[i % palette.size]
        line.thickness = 1.5
        picture += line
        val ended = round >= p.xs.size - 1
        if (ended && p.mergedInto >= 0) picture += dot(p.xs[k], p.ys[k], 3.0, vec(1.0, 1.0, 1.0, 1.0))
        else if (ended) picture += dot(p.xs[k], p.ys[k], 6.0, tint(p.value))
        else {
            going++
            // walkers already merged into this one by now
            val riders = paths.indices.count { root(it) == i && paths[it].xs.size - 1 <= round }
            picture += dot(p.xs[k], p.ys[k], 3.0 + 1.5 * riders, palette[i % palette.size])
        }
    }
    for (i in xs.indices) picture += dot(xs[i], ys[i], 2.0, vec(1.0, 1.0, 1.0, 0.6))
    lines(picture, channel = "cluster", w = 420.0, h = 420.0)
    val merged = paths.count { it.mergedInto >= 0 && it.xs.size - 1 <= round }
    markdown("summary", "round $round · 16 walks started · $merged merged · $going still walking")
}
