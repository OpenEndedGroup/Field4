// The controls; each push constant reads its variable every frame.
var stage = 0.0
var flakeSize = 400.0
var sparkle = 3.0
var coat = 1.0

slider("stage: side by side, base, flakes, clear coat", min = 0.0, max = 3.0, step = 1.0, initialValue = stage) {
    stage = it
}
slider("flakes per tube", min = 20.0, max = 600.0, step = 1.0, initialValue = flakeSize) { flakeSize = it }
slider("flake sparkle", min = 0.0, max = 10.0, step = 0.1, initialValue = sparkle) { sparkle = it }
slider("clear coat", min = 0.0, max = 1.0, step = 0.01, initialValue = coat) { coat = it }

var module = moduleHere()
var m = Mesh()
module += "torus" to m
renderer += "car paint" to module

val camera = Camera()
camera.at = vec(0.0, 1.1, 1.7)
camera.target = vec(0.0, 0.0, 0.0)
m.p = camera.p
m.m = camera.m
// The fragment shader needs to know where we are, for the reflection and the Fresnel term.
m.eye = { Vec4(camera.at.x.f, camera.at.y.f, camera.at.z.f, 1f) }
m.stage = { stage.toFloat() }
m.flakeSize = { flakeSize.toFloat() }
m.sparkle = { sparkle.toFloat() }
m.coat = { coat.toFloat() }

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
