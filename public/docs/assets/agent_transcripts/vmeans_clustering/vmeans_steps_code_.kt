// Five Gaussian blobs of uneven size and width: 240 points (the dataset VMeansTest uses).
val rng = java.util.Random(1)
val centres = List(5) { vec(rng.nextDouble() * 10, rng.nextDouble() * 10) }
val widths = List(5) { 0.3 + rng.nextDouble() * 0.9 }
val points =
    List(240) { i ->
        val c = (i * 7) % 5
        vec(centres[c].x + rng.nextGaussian() * widths[c], centres[c].y + rng.nextGaussian() * widths[c])
    }
val window = Rect(-4.0, -4.0, 18.0, 18.0)

val r = vec2VMeans(points, VMeansOptions(threshold = 0.25))
val grey = pointCloudFLine(points, color = vec(0.75, 0.8, 0.9, 0.7), pointSize = 1.3)
// Which of the root's regions each point fell in.
val region = IntArray(points.size)
r.root.children.forEachIndexed { c, child -> child.indices.forEach { region[it] = c } }
val byRegion = ClusterLayer("root", region).toFLines(points, drawSpokes = false, pointSize = 1.4, pointAlpha = 0.45f)

showPlaneGrid(
    "1. 60 sectors around the mean\nfarthest point per sector" to
        r.toFLines(maxDepth = 0, rayColor = vec(0.0, 0.0, 0.0, 0.0)) + grey,
    "2. rays where neighbours differ\nby more than 0.25 R: ${r.root.boundaryEdges.size} rays" to
        r.toFLines(maxDepth = 0) + byRegion,
    "3. each region again, 30 sectors\naround its own centroid" to
        r.toFLines(minDepth = 1, roseColor = vec(0.9, 0.92, 1.0, 0.8)) + byRegion,
    "4. the leaves\n${r.leafCount} clusters" to
        r.asLayer().toFLines(points, drawSpokes = false, pointSize = 1.4, pointAlpha = 0.45f),
    columns = 4,
    cellWidth = 280,
    cellHeight = 280,
    window = window,
)
