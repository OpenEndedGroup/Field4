// The controls; each push constant reads its variable every frame.
var shells = 32.0
var furLength = 0.12
var density = 120.0
var gravity = 0.6

slider("shells", min = 1.0, max = 64.0, step = 1.0, initialValue = shells) { shells = it }
slider("fur length", min = 0.0, max = 0.3, step = 0.005, initialValue = furLength) { furLength = it }
slider("strand density", min = 10.0, max = 300.0, step = 1.0, initialValue = density) { density = it }
slider("gravity", min = 0.0, max = 2.0, step = 0.05, initialValue = gravity) { gravity = it }

var module = moduleHere()
var m = Mesh()
module += "fur" to m
renderer += "shell fur" to module

val camera = Camera()
camera.at = vec(0.0, 1.1, 1.7)
camera.target = vec(0.0, 0.0, 0.0)
m.p = camera.p
m.m = camera.m
m.shells = { shells.toFloat() }
m.furLength = { furLength.toFloat() }
m.density = { density.toFloat() }
m.gravity = { gravity.toFloat() }

// A torus, u around the ring and v around the tube, copied 64 times: copy `s` is shell `s`.
val maxShells = 64
val nu = 96
val nv = 48
val ring = 0.75
val tube = 0.32
val perShell = (nu + 1) * (nv + 1)
m.set(perShell * maxShells, nu * nv * 2 * maxShells) {
    for (s in 0 until maxShells) {
        for (i in 0..nu) {
            for (j in 0..nv) {
                val u = 2 * PI * i / nu
                val v = 2 * PI * j / nv
                val nx = cos(v) * cos(u)
                val ny = sin(v)
                val nz = cos(v) * sin(u)
                pos.add(ring * cos(u) + tube * nx, tube * ny, ring * sin(u) + tube * nz)
                nor.add(nx, ny, nz)
                uv.add(i / nu.toDouble(), j / nv.toDouble())
                shell.add(s.toDouble())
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
}

// Keyboard control over the camera, read from the renderer window (R resets it).
var kc by keyCamera(camera = camera)
