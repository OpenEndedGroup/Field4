// The controls; each push constant reads its variable every frame.
var spacing = 32.0
var strokeWidth = 3.0
var lightAngle = 2.6
var gamma = 1.0

slider("stroke spacing", min = 4.0, max = 80.0, step = 1.0, initialValue = spacing) { spacing = it }
slider("stroke width (px)", min = 0.5, max = 8.0, step = 0.1, initialValue = strokeWidth) { strokeWidth = it }
slider("light angle", min = 0.0, max = 2 * PI, step = 0.01, initialValue = lightAngle) { lightAngle = it }
slider("tone curve", min = 0.3, max = 3.0, step = 0.05, initialValue = gamma) { gamma = it }

var module = moduleHere()
var m = Mesh()
module += "torus" to m
renderer += "hatching" to module

val camera = Camera()
camera.at = vec(0.0, 1.1, 1.7)
camera.target = vec(0.0, 0.0, 0.0)
m.p = camera.p
m.m = camera.m
m.spacing = { spacing.toFloat() }
m.strokeWidth = { strokeWidth.toFloat() }
m.lightAngle = { lightAngle.toFloat() }
m.gamma = { gamma.toFloat() }

// A torus, u around the ring and v around the tube.
val nu = 128
val nv = 64
val ring = 0.75
val tube = 0.32
m.set((nu + 1) * (nv + 1), nu * nv * 2) {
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
        }
    }
    for (i in 0 until nu) {
        for (j in 0 until nv) {
            val a = i * (nv + 1) + j
            val b = a + nv + 1
            tri.add(a, b, a + 1)
            tri.add(b, b + 1, a + 1)
        }
    }
}

// Keyboard control over the camera, read from the renderer window (R resets it).
var kc by keyCamera(camera = camera)
