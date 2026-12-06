import afield.lang.solidsl.*

val truth =
    cuboid(2.0, 1.0, 0.3).at(0.0, 0.0, 0.15) + cuboid(0.3, 1.0, 1.2).at(-0.85, 0.0, 0.6) -
        cylinder(0.8, 0.22).at(0.4, 0.0, 0.15)
val result = truth.sampleSurfaceField(count = 900, seed = 3).searchProgram()

// How the code grows: generation 0 (the fitted detector seeds), then every generation in
// which the best program changed.
for (g in result.steps) {
    println("---- generation ${g.generation}, fitness %.4f ----".format(g.bestFitness))
    println(g.program.toCode())
}
println()
println(result.report())

// The four best programs after the first generation, then after the last.
fun row(label: String, programs: List<SolidProgram>) =
    programs.take(4).mapIndexed { i, p ->
        "$label #${i + 1}, ${p.features.size} feat." to p.toExpr().march(resolution = 32, margin = 0.05)
    }
threeGrid(
    *(row("gen 1", result.early) + row("gen ${result.history.last().generation}", result.late)).toTypedArray(),
    channel = "population",
    columns = 4,
    height = 440,
    sharedScale = true,
    view = MeshView(width = 200, height = 180, yawDegrees = 32.0, pitchDegrees = 28.0, wireframe = false),
)
