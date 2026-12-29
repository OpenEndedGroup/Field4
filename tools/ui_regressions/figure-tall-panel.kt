// A picture taller than the 2,800 px window the regressions run in.
lines(
    FLine().moveTo(0.0, 0.0).lineTo(400.0, 4000.0),
    channel = "tall",
    w = 400.0,
    h = 4000.0,
    framing = LinesFraming.fixed(0.0, 0.0, 400.0, 4000.0),
    sizePanel = true,
)
displayOpen("tall")
