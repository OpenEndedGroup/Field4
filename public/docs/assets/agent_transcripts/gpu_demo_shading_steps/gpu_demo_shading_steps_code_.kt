// The controls; each push constant reads its variable every frame.
var step = 0.0
var bumps = 1.0

slider("step: all, or 1 to 6", min = 0.0, max = 6.0, step = 1.0, initialValue = step) { step = it }
slider("bump height", min = 0.0, max = 3.0, step = 0.05, initialValue = bumps) { bumps = it }

var module = moduleHere()
var m = Mesh()
module += "tori" to m
renderer += "shading steps" to module

val camera = Camera()
camera.at = vec(0.0, 0.0, 4.0)
camera.target = vec(0.0, 0.0, 0.0)
m.p = camera.p
m.m = camera.m
m.eye = { Vec4(camera.at.x.f, camera.at.y.f, camera.at.z.f, 1f) }
m.step = { step.toFloat() }
m.bumps = { bumps.toFloat() }

// Six coarse tori, coarse so that steps 2 and 3 show their triangles, each tipped towards the
// camera. Copy `k` is step `k`; the vertex shader places it.
val nu = 32
val nv = 16
val ring = 0.75
val tube = 0.32
val tip = 1.0
val perTorus = (nu + 1) * (nv + 1)
m.set(perTorus * 6, nu * nv * 2 * 6) {
    for (k in 1..6) {
        for (i in 0..nu) {
            for (j in 0..nv) {
                val u = 2 * PI * i / nu
                val v = 2 * PI * j / nv
                val nx = cos(v) * cos(u)
                val ny = sin(v)
                val nz = cos(v) * sin(u)
                val x = ring * cos(u) + tube * nx
                val y = tube * ny
                val z = ring * sin(u) + tube * nz
                // Tip the ring about x, so it is seen from above at an angle.
                pos.add(x, y * cos(tip) - z * sin(tip), y * sin(tip) + z * cos(tip))
                nor.add(nx, ny * cos(tip) - nz * sin(tip), ny * sin(tip) + nz * cos(tip))
                uv.add(i / nu.toDouble(), j / nv.toDouble())
                which.add(k.toDouble())
            }
        }
    }
    for (k in 0 until 6) {
        for (i in 0 until nu) {
            for (j in 0 until nv) {
                val a = k * perTorus + i * (nv + 1) + j
                val b = a + nv + 1
                tri.add(a, b, a + 1)
                tri.add(b, b + 1, a + 1)
            }
        }
    }
}

// Keyboard control over the camera, read from the renderer window (R resets it).
var kc by keyCamera(camera = camera)
