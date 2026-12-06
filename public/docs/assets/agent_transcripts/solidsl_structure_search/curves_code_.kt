import afield.lang.solidsl.*

val bracket =
    cuboid(2.0, 1.0, 0.3).at(0.0, 0.0, 0.15) + cuboid(0.3, 1.0, 1.2).at(-0.85, 0.0, 0.6) -
        cylinder(0.8, 0.22).at(0.4, 0.0, 0.15)
val plate =
    cuboid(2.4, 1.4, 0.25).at(0.0, 0.0, 0.125) +
        cylinder(0.6, 0.25).at(-0.6, 0.0, 0.55) +
        cylinder(0.6, 0.25).at(0.6, 0.0, 0.55)

val b = bracket.sampleSurfaceField(count = 900, seed = 3).searchProgram()
val p = plate.sampleSurfaceField(count = 900, seed = 3).searchProgram()
println(b.report())
println()
println(p.report())

// Higher is better: minus the banded loss, minus a cost per feature. Generation 0 is the
// fitted detector seeds; everything after it is the discrete search.
showChart(
    "L-bracket" to b.history.map { it.bestFitness },
    "plate with two bosses" to p.history.map { it.bestFitness },
    x = b.history.map { it.generation },
    title = "best program per generation",
    xLabel = "generation",
    yLabel = "fitness",
    channel = "fitness",
)
