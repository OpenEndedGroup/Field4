import afield.geometry.kinematics.*

// Peaucellier's seven bars. The rhombus folds flat at the ends of the crank's swing, so the crank stops short of them.
val machine = linkage {
    ground("F", 96, 190)
    ground("C", 170, 190)
    crank("Q", about = "C", length = 74)
    joint("A", "F" to 200, "Q" to 80)
    joint("B", "F" to 200, "Q" to 80, side = Side.RIGHT)
    joint("P", "A" to 80, "B" to 80)
}
val built = machine.assemble(width = 13, thickness = 3, swing = -1.1..1.1)

lines(
    built.cutSheet(kerf = 0.2, boards = true),
    channel = "sheet",
    w = 640.0,
    h = 313.0,
    framing = LinesFraming.fixed(-8.0, -8.0, 229.0, 112.0),
    sizePanel = true,
)
markdown(
    "pins",
    built.pins.joinToString("\n") {
        "- ${it.name}: ${it.length.f1} long${if (it.spacers > 0) ", with a spacer" else ""}"
    },
)
