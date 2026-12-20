// The same torus twice: one spacing everywhere, and a spacing that shrinks where it bends.
val left = sdfTorus(0.65, 0.35, center = vec(-1.1, 0.0, 0.0))
val right = sdfTorus(0.65, 0.35, center = vec(1.1, 0.0, 0.0))
val leftWindow = boundsAround(vec(-1.1, 0.0, 0.0), radius = 1.05)
val rightWindow = boundsAround(vec(1.1, 0.0, 0.0), radius = 1.05)
val uniform = SurfacePoints(left, leftWindow, spacing = { 0.055 })
val bendy = curvatureSpacing(right, hMin = 0.03, hMax = 0.09, sharpness = 4.5)
val adaptive = SurfacePoints(right, rightWindow, spacing = bendy)

// Each step pushes neighbours apart along the surface and projects them back onto it.
for (frame in 0 until 30) {
    uniform.relax(5)
    adaptive.relax(5)
    three(name = "torus_points", height = 400) {
        lines(uniform.dots(size = 0.9))
        lines(adaptive.dots(size = 0.9))
        camera(yaw = 0.0, pitch = 50.0, distance = 3.3)
        background("#06080a")
        helpers(false)
    }
}
println("uniform  " + uniform.summary())
println("adaptive " + adaptive.summary())
