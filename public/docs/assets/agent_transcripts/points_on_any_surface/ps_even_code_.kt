import afield.geometry.solid.manifold.Solid

// A marched blob: slivers wherever the surface grazes a corner of the grid.
val field = sdfSmoothUnion(sdfSphere(0.6), sdfSphere(0.4, center = vec(0.6, 0.25, 0.0)), 0.25)
val blob = marchingCubes(field, boundsAround(vec(0.2, 0.05, 0.0), radius = 1.0), 28)

// A Boolean: long needles across the flat faces, and a fan of them round every cut.
val drilled = Solid.cube(1.4, 1.0, 0.6, center = true) - Solid.cylinder(2.0, 0.25, segments = 64, center = true)
val part = (drilled + Solid.sphere(0.45, segments = 64).translated(0.7, 0.1, 0.2)).toTriMesh()

val evenBlob = blob.remesh(0.08)
val evenPart = part.remesh(0.08)

for ((name, before, after) in [Triple("blob", blob, evenBlob), Triple("part", part, evenPart)]) {
    println(
        "$name: smallest angle %.2f° -> %.1f°, moved by at most %.4f, watertight ${after.isWatertight()}, χ ${before.topology().eulerCharacteristic} -> ${after.topology().eulerCharacteristic}"
            .format(before.quality().minAngleDegrees, after.quality().minAngleDegrees, maxDeviation(before, after)),
    )
}

// Every edge is drawn, also the flat ones the viewer's own wireframe leaves out.
three(height = 500) {
    columns(2)
    val meshes = [
        "marched — ${blob.triangleCount} triangles" to blob,
        "remesh(0.08) — ${evenBlob.triangleCount} triangles" to evenBlob,
        "Boolean — ${part.triangleCount} triangles" to part,
        "remesh(0.08) — ${evenPart.triangleCount} triangles" to evenPart,
    ]
    for ((i, titled) in meshes.withIndex()) {
        val (title, mesh) = titled
        panel(title = title, camera = ThreeCameraSpec(yawDegrees = -25.0, pitchDegrees = 20.0))
        mesh(mesh, wireframe = false, flatShading = true)
        lines(mesh.toFLines(MeshLines.EDGES).onEach { it.color = vec(0.05, 0.07, 0.1, 1.0) }, id = "edges$i", panel = i)
    }
}

// Try this: a larger spacing, or creaseAngleDegrees = 180.0, which lets every edge round off.
