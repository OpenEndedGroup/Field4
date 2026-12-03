// Every relay reports each hop as a Pair. No relay handles a Pair, so the report travels
// up to this box, their parent, and lands here.
val names = (1..5).map { "relay $it" }
val laps = 2
val hops = mutableListOf<Pair<String, Int>>()

// The sequence chart: a lane per relay, a dot per hop, a line from each hop to the next.
val chart: () -> Unit = {
    val laneX = { name: String -> 40.0 + 100.0 * names.indexOf(name) }
    val rowY = { hop: Int -> 30.0 + 22.0 * (hop - 1) }
    val bottom = rowY(names.size * laps) + 20.0
    val lanes = names.map { name ->
        fline {
            moveTo(laneX(name), 10.0)
            lineTo(laneX(name), bottom)
            color = vec(0.55, 0.62, 0.72, 0.6)
            thickness = 1.0
        }
    }
    val path = fline {
        hops.forEachIndexed { i, (name, hop) ->
            if (i == 0) moveTo(laneX(name), rowY(hop)) else lineTo(laneX(name), rowY(hop))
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

onMessage<Pair<String, Int>> {
    hops += payload
    chart()
}

go {
    // Start every run from zero: each relay forgets its count when told "reset".
    hops.clear()
    names.forEach { thisBox.named(it).sendAndAwait<String, Int>("reset") }
    thisBox.named("relay 1").send(1)
    // Wait for the token to go round `laps` times.
    while (hops.size < names.size * laps) delay(50)
    // Then ask each relay, and wait for each answer.
    val held = names.associateWith { thisBox.named(it).sendAndAwait<String, Int>("how many?").getOrNull() ?: 0 }
    markdown("census", held.entries.joinToString("  \n") { (name, n) -> "**$name** held the token $n times" })
    check(held.values.all { it == laps }) { "every relay should hold the token $laps times: $held" }
    println("the token made ${hops.size} hops; every relay held it $laps times")
}
