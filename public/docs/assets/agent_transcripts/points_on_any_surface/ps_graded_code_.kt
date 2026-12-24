// A body with thin limbs: a coarse mesh would do for the middle, but not for the tips.
var field = sdfSphere(0.55)
for (i in 0 until 6) {
    val a = i * TAU / 6
    val tip = vec(1.1 * cos(a), 0.25 * sin(3 * a), 1.1 * sin(a))
    field = sdfSmoothUnion(field, sdfCapsule(vec(0, 0, 0), tip, 0.09), 0.18)
}
val rough = marchingCubes(field, boundsAround(radius = 1.3), 70)

// The same spacing drives the triangles and, on the mesh itself, a set of points.
val spacing = rough.curvatureSpacing(hMin = 0.03, hMax = 0.11, sharpness = 3.0)
val graded = rough.remesh(spacing)
val points = SurfacePoints(rough, spacing).relax(150)

println("${rough.triangleCount} -> ${graded.triangleCount} triangles; ${graded.quality()}")
println("moved by at most %.4f".format(maxDeviation(rough, graded)))
println(points.summary())

three(height = 360) {
    columns(2)
    val view = ThreeCameraSpec(yawDegrees = 20.0, pitchDegrees = 45.0)
    panel(title = "remesh(curvatureSpacing) — ${graded.triangleCount} triangles", camera = view)
    mesh(graded)
    panel(title = "SurfacePoints(mesh, spacing) — ${points.count} points", camera = view)
    lines(points.dots(size = 0.9), id = "points")
}
