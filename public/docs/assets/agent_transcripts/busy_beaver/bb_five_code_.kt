import afield.simulation.machines.*

val bb5 = BusyBeavers.bb5.machine
val fast = runTuringAccelerated(bb5, blockSize = 3)
println("macro run: " + fast.steps + " steps, " + fast.ones + " ones, in " + fast.macroSteps + " moves")

val history = spaceTimeHistory(bb5, 50_000_000, rows = 700, columns = 520)
showImg(
    montage(
        [
            "47,176,870 steps" to history.img,
            "26,528 macro moves" to macroHistory(bb5, blockSize = 3, rows = 700, columns = 520),
        ],
        columns = 2,
        cellSide = 700,
    ),
)
