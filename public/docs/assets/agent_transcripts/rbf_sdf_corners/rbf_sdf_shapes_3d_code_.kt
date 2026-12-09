// a cube, a union of two boxes, and a union of two cubes, one turned, each sampled on the same
// coarse 10 x 10 x 10 grid
fun box(x: Double, y: Double, z: Double, c: Vec3, e: Vec3): Double {
    val qx = abs(x - c.x) - e.x
    val qy = abs(y - c.y) - e.y
    val qz = abs(z - c.z) - e.z
    return sqrt(max(qx, 0.0).pow(2) + max(qy, 0.0).pow(2) + max(qz, 0.0).pow(2)) + min(max(qx, max(qy, qz)), 0.0)
}
fun cube(x: Double, y: Double, z: Double) = box(x, y, z, vec(0.03, 0.04, -0.02), vec(0.55, 0.55, 0.55))
fun twoBoxes(x: Double, y: Double, z: Double) = min(
    box(x, y, z, vec(-0.13, -0.21, 0.02), vec(0.62, 0.34, 0.43)),
    box(x, y, z, vec(0.21, 0.17, -0.05), vec(0.31, 0.6, 0.36)),
)
// the turned cube is built with Field's own SDF helpers: a box at the origin, rotated about z, moved
val turn = PI / 7
val turned =
    sdfBox(vec(0.72, 0.72, 0.72))
        .rotated(Quat(0f, 0f, sin(turn / 2).f, cos(turn / 2).f))
        .translated(vec(0.24, 0.2, 0.12))
fun twoCubes(x: Double, y: Double, z: Double) =
    min(box(x, y, z, vec(-0.2, -0.16, -0.08), vec(0.4, 0.4, 0.4)), turned(vec(x, y, z)).toDouble())

val n = 10
val bounds = boundsAround(vec(0, 0, 0), 1.0)
// marching cubes straight on the samples
fun marched(sdf: (Double, Double, Double) -> Double) =
    marchingCubes({ p -> sdf(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()).toFloat() }, bounds, n, n, n)
// the RBF reconstruction from the same samples, polygonized on a grid four times finer
fun rebuilt(sdf: (Double, Double, Double) -> Double): TriMesh {
    val field = rbfSdfReconstruction3D(sdf, extent = 1.0, n = n)
    return marchingCubes(
        { p -> field(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()).toFloat() },
        bounds,
        4 * n,
        4 * n,
        4 * n,
    )
}

showMeshGrid(
    "cube: marching cubes, 10³ samples" to marched(::cube),
    "cube: RBF from the same samples" to rebuilt(::cube),
    "two boxes: marching cubes" to marched(::twoBoxes),
    "two boxes: RBF from the same samples" to rebuilt(::twoBoxes),
    "two cubes, one turned: marching cubes" to marched(::twoCubes),
    "two cubes: RBF from the same samples" to rebuilt(::twoCubes),
    columns = 2,
    cellWidth = 340,
    view = MeshView(yawDegrees = 38.0, pitchDegrees = 30.0, wireframe = false),
    facts = false,
)
