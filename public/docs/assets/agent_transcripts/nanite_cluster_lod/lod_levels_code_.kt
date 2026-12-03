/*
Hack 1: colour by DAG level (front left). Draws the DAG of the box above again, through this box's own fragment shader. It has no
vertex shader of its own: shader properties a box does not set are inherited from the box above.
*/
val view = fromContext<ClusterLodView>()
val module = moduleHere()
renderer += "lod-levels" to module
module += "lod-levels" to view.attach(Mesh(renderer, module), place = vec(-1.5, 0.0, 1.3), scale = 3.0)
