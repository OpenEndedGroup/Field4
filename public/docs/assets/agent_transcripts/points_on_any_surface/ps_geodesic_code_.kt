// On a unit sphere the distance along the surface from the pole is an angle, so the error can be seen.
val rough = marchingCubes(sdfSphere(1.0), boundsAround(radius = 1.3), 30).weld(1e-6)
val even = rough.remesh(1.2 * rough.meanEdgeLength())

fun errors(mesh: TriMesh): DoubleArray {
    val pole = mesh.nearestVertex(0, 1, 0)
    val top = vec(mesh.position(pole)).normalize()
    val along = mesh.geodesicDistance(pole)
    return DoubleArray(mesh.vertexCount) { v ->
        abs(along[v] - acos(top.dot(vec(mesh.position(v)).normalize()).coerceIn(-1f, 1f)))
    }
}

three(height = 340) {
    columns(2)
    for ((name, mesh) in ["marched" to rough, "remeshed" to even]) {
        val error = errors(mesh)
        val negative = mesh.topology().cotangentWeights().count { it < 0 }
        println(
            "$name: ${mesh.vertexCount} vertices, rms error %.4f, worst %.4f, $negative negative cotangent weights"
                .format(sqrt(error.sumOf { it * it } / error.size), error.max()),
        )
        panel(title = "$name — ${mesh.vertexCount} vertices")
        mesh(mesh.coloredByScalar(error, "magma", low = 0.0, high = 0.05), unlit = true)
    }
}

// Try this: march at 60 instead of 30. The remeshed sphere follows; the stripe on the marched one stays.
