val (pos, idx) = ClusterLod.torus(96, 48)
val dag = ClusterLod.build(pos, idx)
println("${idx.size / 3} triangles, ${dag.clusters.size} clusters in ${dag.levels} levels, ${dag.groups.size} groups")

// One dot per cluster, a row per level; a line from each group member to each cluster the group became.
val threshold = dag.groups.map { it.error }.sorted()[dag.groups.size / 2]
val cut = dag.cut(threshold).map { it.id }.toSet()
val byLevel = dag.clusters.groupBy { it.level }
val width = 1200.0
fun at(c: LodCluster): Vec2 {
    val row = byLevel[c.level]!!
    return vec((row.indexOf(c) + 0.5) * width / row.size, 80.0 + c.level * 110.0)
}

val edges = fline {
    for (g in dag.groups) for (m in g.members) for (o in g.outputs) {
        val a = at(dag.clusters[m])
        val b = at(dag.clusters[o])
        moveTo(a.x, a.y)
        lineTo(b.x, b.y)
    }
    color = vec(0.6, 0.6, 0.6, 0.18)
    thickness = 0.6
}
val dots =
    dag.clusters.map { c ->
        val p = at(c)
        fline {
            circle(p.x, p.y, if (c.id in cut) 6.0 else 3.0)
            filled = true
            color = if (c.id in cut) vec(0.95, 0.55, 0.2, 1.0) else vec(0.45, 0.6, 0.8, 1.0)
        }
    }
// The water line: the cut runs through every level whose clusters have selfError <= t < parentError.
val water = fline {
    val pts =
        (0 until dag.levels).mapNotNull { l ->
            val row = byLevel[l]!!.filter { it.id in cut }
            if (row.isEmpty()) null else l
        }
    moveTo(0.0, 80.0 + pts.average() * 110.0)
    lineTo(width, 80.0 + pts.average() * 110.0)
    color = vec(0.95, 0.55, 0.2, 0.5)
    thickness = 2.0
}
lines([edges, water] + dots, channel = "dag", w = width, h = 80.0 + dag.levels * 110.0, fitToSize = true)
println(
    "cut at error ${threshold.f4}: ${cut.size} clusters, ${dag.cut(threshold).sumOf { it.triangleCount }} triangles",
)
