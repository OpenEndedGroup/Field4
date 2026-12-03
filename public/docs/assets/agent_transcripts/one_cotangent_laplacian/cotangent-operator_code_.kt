val lumpAmplitude = 0.08f
val noiseAmplitude = 0.025f
val smoothingPasses = 20

val sphere = icosphereMesh(4, 1.0)
val lumpy = sphere.positions.copyOf()
for (v in 0 until sphere.vertexCount) {
    val bump = 1f + lumpAmplitude * kotlin.math.sin(9f * sphere.x(v)) * kotlin.math.cos(7f * sphere.y(v))
    for (d in 0..2) lumpy[3 * v + d] *= bump
}
val ball = TriMesh(lumpy, sphere.indices.copyOf()).withVertexNormals()
val rough = ball.positions.copyOf()
for (i in rough.indices) rough[i] += noiseAmplitude * kotlin.math.sin(37f * i)
val noisy = TriMesh(rough, ball.indices.copyOf()).withVertexNormals()

val topo = ball.topology()
val weights = topo.cotangentWeights()
val mass = ball.barycentricVertexAreas()
val laplacian = topo.cotangentLaplacianMatrix(weights)

// L sends a constant to zero, so every row sums to zero; the mass adds up to the surface area.
val rowSums = DoubleArray(ball.vertexCount)
for (col in 0 until laplacian.numCols) {
    for (entry in laplacian.col_idx[col] until laplacian.col_idx[col + 1]) {
        val row = laplacian.nz_rows[entry]
        rowSums[row] += laplacian.nz_values[entry]
    }
}
val totalMass = mass.sum()
val area = ball.surfaceArea()
val largestRowSum = rowSums.maxOf { kotlin.math.abs(it) }
markdown(
    "readout",
    "${topo.edgeCount} edge weights, ${weights.count { it < 0 }} negative (obtuse pairs) · " +
        "sum of mass ${totalMass.f5}, surface area ${area.f5} · max |L·1| ${"%.2e".format(largestRowSum)}",
)

val smoothed = noisy.taubinSmooth(smoothingPasses, cotangent = true)
three(height = 340) {
    columns(2)
    panel(title = "lumpy sphere with fine noise")
    mesh(noisy, wireframe = false)
    panel(title = "taubinSmooth($smoothingPasses, cotangent = true)")
    mesh(smoothed, wireframe = false)
}
