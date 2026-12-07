// How long the pairwise order takes as the mesh grows: a sphere and a torus at three resolutions.
val rows =
    (3..5).joinToString("\n") { sub ->
        val ball = icosphereMesh(subdivisions = sub, radius = 100.0)
        val ring = torusMesh(4 shl sub, 2 shl sub, 160.0, 40.0)
        val scene = vectorScene {
            mesh(ball)
            mesh(ring)
        }
        val faces = scene.project(yaw = 0.3, pitch = -0.6)
        val t0 = System.nanoTime()
        val (_, breaks) = VectorScene.pairwiseOrder(faces)
        val ms = (System.nanoTime() - t0) / 1e6
        val (wrong, covered) = scene.wrongOrderShare(0.3, -0.6, DepthOrder.PAIRWISE, 200, 200)
        "| ${ball.triangleCount + ring.triangleCount} | ${faces.size} | ${ms.f0} ms | $breaks | ${(100.0 * wrong / covered).f3}% |"
    }
markdown(
    "main",
    "| triangles | facing the camera | pairwise order | cycle breaks | wrong pixels |\n|---:|---:|---:|---:|---:|\n$rows",
)
