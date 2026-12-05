val laps = 2
require(laps > 0) { "Run at least one lap" }
val names = (1..5).map { "relay $it" }
prop<Int>(relayHopLimit)
relayHopLimit = names.size * laps
val hops = mutableListOf<Pair<String, Int>>()

// The sequence chart: a lane per relay, a dot per hop, a line from each hop to the next.
val chart: () -> Unit = {
    val laneX = { name: String -> 40.0 + 100.0 * names.indexOf(name) }
    // Fit more hops inside the same chart height when laps increases.
    val rowSpacing = minOf(22.0, 198.0 / (relayHopLimit - 1))
    val rowY = { hop: Int -> 30.0 + rowSpacing * (hop - 1) }
    val bottom = rowY(relayHopLimit) + 20.0
    val lanes = names.map { name ->
        fline {
            moveTo(laneX(name), 10.0)
            lineTo(laneX(name), bottom)
            color = vec(0.55, 0.62, 0.72, 0.6)
            thickness = 1.0
        }
    }
    val path = fline {
        breakNext()
        hops.forEach { (name, hop) ->
            lineTo(laneX(name), rowY(hop))
        }
        color = vec(0.92, 0.59, 0.27, 0.9)
        thickness = 1.6
    }
    val dots = hops.map { (name, hop) ->
        fline {
            circle(laneX(name), rowY(hop), 5.0)
            color = vec(0.92, 0.59, 0.27, 1.0)
            filled = true
            stroked = false
        }
    }
    lines(lanes + path + dots, channel = "chart", w = 480.0, h = bottom + 10.0)
}

// Relays have no handler for a Pair, so their reports come up to Ring.
onMessage<Pair<String, Int>> {
    hops += payload
    chart()
}

go {
    // Reset the counters in the other boxes before starting another run.
    names.forEach { named(it).sendAndAwait<String, Int>("reset") }
    named(names.first()).send(1)
    while (hops.size < relayHopLimit) delay(50)
    val held = names.associateWith { named(it).sendAndAwait<String, Int>("how many?").getOrNull() ?: 0 }
    markdown("census", held.entries.joinToString("  \n") { (name, n) -> "**$name** held the token $n times" })
    check(held.values.all { it == laps }) { "every relay should hold the token $laps times: $held" }
    println("the token made ${hops.size} hops; every relay held it $laps times")
}
