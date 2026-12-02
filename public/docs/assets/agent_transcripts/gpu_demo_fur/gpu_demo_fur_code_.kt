// The controls; each push constant reads its variable every frame.
var shells = 24.0
var furLength = 0.12
var density = 120.0
var gravity = 0.6
var fins = 2.0

slider("shells", min = 1.0, max = 64.0, step = 1.0, initialValue = shells) { shells = it }
slider("fur length", min = 0.0, max = 0.3, step = 0.005, initialValue = furLength) { furLength = it }
slider("strand density", min = 10.0, max = 300.0, step = 1.0, initialValue = density) { density = it }
slider("gravity", min = 0.0, max = 2.0, step = 0.05, initialValue = gravity) { gravity = it }
slider("fins: none, all, right half", min = 0.0, max = 2.0, step = 1.0, initialValue = fins) { fins = it }

var module = moduleHere()
var m = Mesh()
module += "fur" to m
renderer += "shell fur" to module

val camera = Camera()
camera.at = vec(0.0, 1.1, 1.7)
camera.target = vec(0.0, 0.0, 0.0)
m.p = camera.p
m.m = camera.m
// The vertex shader needs to know where we are, to show fins only along the silhouette.
m.eye = { Vec4(camera.at.x.f, camera.at.y.f, camera.at.z.f, 1f) }
m.shells = { shells.toFloat() }
m.furLength = { furLength.toFloat() }
m.density = { density.toFloat() }
m.gravity = { gravity.toFloat() }
m.fins = { fins.toFloat() }

// A torus, u around the ring and v around the tube, copied 64 times: copy `s` is shell `s`.
// After the shells come the fins: a quad standing up on every edge of the grid, shell -1.
val maxShells = 64
val nu = 96
val nv = 48
val ring = 0.75
val tube = 0.32
val perShell = (nu + 1) * (nv + 1)
val edges = nu * (nv + 1) + (nu + 1) * nv
fun point(i: Int, j: Int): Pair<Vec3, Vec3> {
    val u = 2 * PI * i / nu
    val v = 2 * PI * j / nv
    val n = vec(cos(v) * cos(u), sin(v), cos(v) * sin(u))
    return vec(ring * cos(u) + tube * n.x, tube * n.y, ring * sin(u) + tube * n.z) to n
}
m.set(perShell * maxShells + edges * 4, nu * nv * 2 * maxShells + edges * 2) {
    for (s in 0 until maxShells) {
        for (i in 0..nu) {
            for (j in 0..nv) {
                val (at, n) = point(i, j)
                pos.add(at.x, at.y, at.z)
                nor.add(n.x, n.y, n.z)
                uv.add(i / nu.toDouble(), j / nv.toDouble())
                shell.add(s.toDouble())
                fin.add(0.0, 0.0)
            }
        }
    }
    for (s in 0 until maxShells) {
        for (i in 0 until nu) {
            for (j in 0 until nv) {
                val a = s * perShell + i * (nv + 1) + j
                val b = a + nv + 1
                tri.add(a, b, a + 1)
                tri.add(b, b + 1, a + 1)
            }
        }
    }
    // One fin from grid point (i0, j0) to (i1, j1); `from` and `to` are its ends in uv units
    // along the edge, so strands are spaced as they are on the shells.
    var next = perShell * maxShells
    fun addFin(i0: Int, j0: Int, i1: Int, j1: Int, from: Double, to: Double) {
        for ((i, j, t) in listOf(Triple(i0, j0, from), Triple(i1, j1, to))) {
            val (at, n) = point(i, j)
            for (up in 0..1) {
                pos.add(at.x, at.y, at.z)
                nor.add(n.x, n.y, n.z)
                uv.add(i / nu.toDouble(), j / nv.toDouble())
                shell.add(-1.0)
                fin.add(t, up.toDouble())
            }
        }
        tri.add(next, next + 2, next + 1)
        tri.add(next + 2, next + 3, next + 1)
        next += 4
    }
    for (i in 0 until nu) for (j in 0..nv) addFin(i, j, i + 1, j, i / nu.toDouble(), (i + 1) / nu.toDouble())
    for (i in 0..nu) for (j in 0 until nv) addFin(i, j, i, j + 1, j * 0.5 / nv, (j + 1) * 0.5 / nv)
}

// Keyboard control over the camera, read from the renderer window (R resets it).
var kc by keyCamera(camera = camera)
