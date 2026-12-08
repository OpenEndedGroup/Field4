import afield.simulation.machines.*

val champions = [BusyBeavers.bb2, BusyBeavers.bb3, BusyBeavers.bb4]
for (k in champions) {
    val r = runTuring(k.machine)
    println(k.notation + ": halts after " + r.steps + " steps with " + r.ones + " ones")
}

showImg(
    montage(
        champions.map { it.name to it.machine.spaceTimeImg(it.steps!!.toInt(), cellPixels = 8) },
        columns = 3,
        cellSide = 900,
        textScale = 3,
    ),
    maxSide = 1000,
)
