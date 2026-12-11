// Show the running Walk on Spheres estimate from the parent `wos_solve`: sum / count per pixel,
// coloured blue (-1) through white to red (+1) with contour lines every 0.1.
prop<HasImageView>(wosResult) = wosTarget.thisImageView

val module = moduleHere()
val mesh = Mesh()
module += "wosViewMesh" to mesh
renderer += "wosView" to module

// the window's width over its height, so the view keeps the domain square
mesh.shape = { vec(window.width.toDouble() / window.height, 0, 0, 0) }

// one triangle covering the window
mesh.set(3, 1) {
    pos.add(-1, -1, 0, 3, -1, 0, -1, 3, 0)
    tri.add(0, 1, 2)
}
