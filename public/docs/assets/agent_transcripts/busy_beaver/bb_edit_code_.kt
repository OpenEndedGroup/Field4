import afield.simulation.machines.*

// Paste any machine in bbchallenge notation here, or edit a state's field below.
var machine = turingMachine("1RB1LB_1LA0LC_1RZ1LD_1RD0RA")

fun draw() {
    val r = runTuring(machine, 2000)
    val shown = minOf(r.steps, 300).toInt()
    val verdict =
        if (r.halted) "halts after " + r.steps + " steps with " + r.ones + " ones" else "still running after 2000 steps"
    showImg(machine.spaceTimeImg(shown, cellPixels = 6), caption = machine.notation + ": " + verdict)
}

controlGroup("Table") {
    for (s in 0 until machine.states) {
        val label = "" + ('A' + s)
        text(label, machine.transitionText(s, 0) + machine.transitionText(s, 1)) { v ->
            if (v.length == 6) {
                machine = machine.withTransition(s, 0, v.substring(0, 3)).withTransition(s, 1, v.substring(3))
                draw()
            }
        }
    }
}
displayOpen("Table")
draw()
