import kotlinx.coroutines.*

// Use the ordinary box launch/stop controls. No simulation service is left running.
// Exported for the replay assertion after Stop has cleaned up both children.
prop<Int>(simulationCleanup)
val runId = System.nanoTime()
var phase = 0.0
var pulse = 0.0
var checksum = 0.0
var childrenStopped = 0
val reuse = true
var points = Array(2048) { vec(0f, 0f, 0f) }
frames {
    val budget = frameProfile("Playground", targetFps = 60.0, allocationKiB = 128.0)
    try {
        withSimulationClock {
            // Both waits use simulation time: sleep takes seconds, delay takes milliseconds.
            launch(CoroutineName("Orbit")) {
                try {
                    while (isActive) {
                        phase += 0.045
                        sleep(stepSeconds)
                    }
                } finally {
                    childrenStopped++
                }
            }
            launch(CoroutineName("Pulse")) {
                try {
                    while (isActive) {
                        pulse = 1.0
                        delay(120)
                        pulse = 0.0
                        delay(350)
                    }
                } finally {
                    childrenStopped++
                }
            }
            runCurrent()
            var last = AnimationClock.nowSeconds()
            while (frame()) {
                budget.beginFrame()
                val now = AnimationClock.nowSeconds()
                budget.measure("Simulation") { advance((now - last).coerceAtLeast(0.0)) }
                last = now
                // Profiling workload: compare updating existing vectors with allocating new ones.
                // The sine loop adds deliberate CPU work so the budget is easy to inspect.
                budget.measure("Vectors") {
                    if (reuse) for (i in points.indices) points[i].set(i.toFloat(), phase.toFloat(), 0f)
                    else points = Array(points.size) { vec(it.toFloat(), phase.toFloat(), 0f) }
                    repeat(12000) { checksum += sin(it.toDouble()) }
                }
                // Orbit moves the blue dot round the ellipse; Pulse swells the centre.
                val status = LineCaption(
                    "simulation ${time.f2} s · $pendingTimers timers",
                    20.0,
                    236.0,
                    size = 14.0,
                    color = vec(0.67, 0.67, 0.67, 1.0),
                )
                val ring = fline { circle(200.0, 125.0, 110.0) }
                val orbit = ring.scale(vec(1.0, 70 / 110.0), vec(200.0, 125.0))
                orbit.color = vec(0.27, 0.27, 0.27, 1.0)
                orbit.caption = status
                val dot = fline {
                    circle(200 + 110 * cos(phase), 125 + 70 * sin(phase), 12.0)
                    filled = true
                    stroked = false
                    color = vec(0.28, 0.79, 1.0, 1.0)
                }
                val centre = fline {
                    circle(200.0, 125.0, 8 + 18 * pulse)
                    filled = true
                    stroked = false
                    color = vec(0.87, 0.87, 0.87, 1.0)
                }
                lines(orbit, dot, centre, channel = "main", framing = LinesFraming.fixed(0.0, 0.0, 420.0, 270.0))
            }
        }
    } finally {
        budget.close()
        display(
            "status",
            """<div id="simulation-clock-status" data-run="$runId">$childrenStopped children cleaned up</div>""",
        )
        simulationCleanup = childrenStopped
        println("SIMULATION_STOPPED: $childrenStopped children cleaned up")
    }
}
