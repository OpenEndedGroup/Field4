// One steady stroke on the open G. The string moves with the hair, then lets go and flies back,
// once a period. The slip is as wide a part of the period as the bow is far from the bridge.
val run = bowOneString(speed = 0.2, force = 0.4, position = 0.13, seconds = 1.0)
val velocity = run.lastPeriods(run.velocity, 2.3)
showSignals(
    "string" to velocity.toList(),
    "bow" to velocity.map { 0.2 },
    x = velocity.indices.map { 1000 * it / run.rate },
    channel = "velocity",
    title = "Open G under the bow, two periods",
    xTitle = "ms",
    yTitle = "m/s",
    width = 600,
    height = 340,
)
println(
    "%s: %.2f slips a period, %.3f of it wide with the bow at 0.13; %.1f cents from the note"
        .format(run.motion, run.slipsPerPeriod, run.slipWidth, run.cents),
)
displayOpen("velocity")
