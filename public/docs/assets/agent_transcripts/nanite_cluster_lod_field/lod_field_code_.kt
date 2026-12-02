/*
A field of 1,024 rocks, each a million triangles: a billion source triangles, drawn with the
cluster cut. One DAG, built once from one rock, is shared by every instance. The task shader runs
per instance and per 32 clusters: it drops instances whose bounding sphere is off screen, makes the
cut for the instance's distance, and frustum-tests each cluster it keeps. "Brute force" sets the
threshold to zero, which draws every visible instance at full detail. The box beneath this
one reads back what was drawn and prints it in the window.
*/
val (rockPos, rockIdx) = ClusterLod.rock(290)
val view = ClusterLodView(ClusterLod.build(rockPos, rockIdx))
val sourceTriangles = rockIdx.size / 3

// 32 x 32 rocks on a jittered grid, each its own size and turn
val side = 32
val rng = kotlin.random.Random(7)
view.instances(
    (0 until side * side).map { k ->
        val x = (k % side - side / 2 + rng.nextDouble(-0.3, 0.3)) * 2.8
        val z = (k / side - side / 2 + rng.nextDouble(-0.3, 0.3)) * 2.8
        ClusterLodView.Instance(vec(x, 0.0, z), scale = 0.6 + rng.nextDouble() * 0.9, turn = rng.nextDouble() * 6.283)
    },
)

val module = meshModuleHere()
renderer += "rock-field" to module
val rocks = view.attach(MeshMesh(renderer, module))
module += "rocks" to rocks

var threshold = 1.0
var bruteForce = false
var fly = true
view.pixels = threshold
controlGroup("Rock field") {
    slider("Error threshold (pixels)", min = 0.25, max = 8.0, initialValue = threshold) {
        threshold = it
        if (!bruteForce) view.pixels = it
    }
    // a threshold of zero keeps every original cluster: full detail everywhere
    checkbox("Brute force: every visible rock at full detail", bruteForce) {
        bruteForce = it
        view.pixels = if (it) 0.0 else threshold
    }
    checkbox("Frustum culling", view.frustumCulling) { view.frustumCulling = it }
    checkbox("Fly", fly) { fly = it }
}
displayOpen("Rock field")

// The camera flies a loop low over the field, once every 16 seconds.
val start = System.nanoTime()
loop {
    if (fly) {
        val a = (System.nanoTime() - start) / 1e9 * 2 * Math.PI / 16
        view.camera.at = vec(30 * Math.sin(a), 2.2 + 1.6 * Math.sin(a * 2), 30 * Math.cos(a))
        view.camera.target = vec(30 * Math.sin(a + 0.35), 0.4, 30 * Math.cos(a + 0.35))
    }
    true
}
