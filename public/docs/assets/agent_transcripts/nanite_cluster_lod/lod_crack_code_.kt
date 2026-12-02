// A strip of the torus cut in two halves along a seam, each half simplified to a quarter on its own.
val (pos, idx) = ClusterLod.torus(48, 24)
val half = idx.size / 2
val left = idx.copyOfRange(0, half)
val right = idx.copyOfRange(half, idx.size)

// Unrolled (u, v) grid coordinates of a vertex, for drawing the mesh flat.
fun uv(v: Int) = vec((v / 24) * 20.0, (v % 24) * 20.0)

fun wire(tris: IntArray, color: Vec4, dx: Double) = fline {
    for (t in 0 until tris.size / 3) {
        val a = uv(tris[3 * t])
        val b = uv(tris[3 * t + 1])
        val c = uv(tris[3 * t + 2])
        // skip the triangles that wrap round the torus
        if (a.distance(b) > 100 || b.distance(c) > 100 || a.distance(c) > 100) continue
        moveTo(a.x + dx, a.y)
        lineTo(b.x + dx, b.y)
        lineTo(c.x + dx, c.y)
        lineTo(a.x + dx, a.y)
    }
    this.color = color
    thickness = 1.0
}

// each half simplified to a quarter of its indices, freely and then with its border locked
val target = left.size / 4 / 3 * 3
val freeL = ClusterLod.simplify(pos, left, target, lockBorder = false).first
val freeR = ClusterLod.simplify(pos, right, target, lockBorder = false).first
val lockL = ClusterLod.simplify(pos, left, target, lockBorder = true).first
val lockR = ClusterLod.simplify(pos, right, target, lockBorder = true).first
val orange = vec(0.95, 0.55, 0.2, 1.0)
val blue = vec(0.3, 0.65, 1.0, 1.0)

// Edges used by only one triangle of the two halves together: on a closed torus, every one is a crack.
fun crackEdges(a: IntArray, b: IntArray): List<Pair<Int, Int>> {
    val count = HashMap<Pair<Int, Int>, Int>()
    val all = a + b
    for (t in 0 until all.size / 3) for (e in 0 until 3) {
        val p = all[3 * t + e]
        val q = all[3 * t + (e + 1) % 3]
        count.merge(minOf(p, q) to maxOf(p, q), 1, Int::plus)
    }
    return count.filterValues { it != 2 }.keys.toList()
}

fun red(edges: List<Pair<Int, Int>>, dx: Double) = fline {
    for ((p, q) in edges) {
        val a = uv(p)
        val b = uv(q)
        if (a.distance(b) > 100) continue
        moveTo(a.x + dx, a.y)
        lineTo(b.x + dx, b.y)
    }
    color = vec(1.0, 0.15, 0.2, 1.0)
    thickness = 4.0
}

val freeCracks = crackEdges(freeL, freeR)
val lockCracks = crackEdges(lockL, lockR)
lines(
    [
        wire(freeL, orange, 0.0),
        wire(freeR, blue, 0.0),
        red(freeCracks, 0.0),
        wire(lockL, orange, 1080.0),
        wire(lockR, blue, 1080.0),
        red(lockCracks, 1080.0),
    ],
    channel = "seams",
    w = 2060.0,
    h = 470.0,
    fitToSize = true,
)

println("simplified separately: ${freeCracks.size} cracked edges")
println("with locked borders:   ${lockCracks.size} cracked edges")
