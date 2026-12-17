val rows =
    mutableListOf("| Data | Layout | Trustworthiness | Continuity | Stress-1 |", "| --- | --- | --- | --- | --- |")
for ((name, data) in ["Swiss roll" to TopoSplats.swissRoll(1000), "Lorenz" to TopoSplats.lorenz(1000)]) {
    val before = TopoSplats.jitteredPca(data, jitter = 0.08)
    val after = TopoSplats.fit(data.high, before, TopoSplats.knn(data.high, 12)).centres
    for ((label, layout) in ["PCA + jitter" to before, "after fit" to after]) {
        val t = TopoSplats.trustworthiness(data.high, layout, 12)
        val c = TopoSplats.continuity(data.high, layout, 12)
        val s = TopoSplats.stress1(data.high, layout)
        rows += "| $name | $label | ${t.f3} | ${c.f3} | ${s.f3} |"
    }
}
markdown(rows.joinToString("\n"))
