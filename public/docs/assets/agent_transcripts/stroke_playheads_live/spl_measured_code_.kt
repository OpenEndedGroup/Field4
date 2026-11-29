// The same voice rendered block by block, redrawn at 4 s: pitch heard against pitch drawn.
val live = StrokePlayheadsDocs.liveRestroke()
showSignals(
    "heard" to live.heard,
    "drawn" to live.drawn,
    x = live.seconds,
    marks = ["restroke" to live.restrokeAt],
    title = "the live wave, redrawn at 4 s",
    xTitle = "seconds",
    yTitle = "MIDI pitch",
    channel = "heard",
)
println(
    "swaps %d, largest sample step %.4f (a sine's bound %.4f), rms %.3f"
        .format(live.swaps, live.maxJump, live.jumpBound, live.rms),
)
