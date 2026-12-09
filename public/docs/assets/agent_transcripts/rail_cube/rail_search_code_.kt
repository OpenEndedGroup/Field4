import afield.geometry.railcube.*

// Every layout of 8 straights, 3 left, 3 right, 4 inside and 2 outside curves and the cross.
val search = RailCubeSearch(RailInventory(8, 3, 3, 4, 2), keep = 64)

fun draw() {
    val partial = RailLayout.parse(search.currentRoute())
    val latest = search.solutions.lastOrNull()?.let { RailLayout.parse(it.route) }
    three(name = "rail-search", width = 900, height = 440) {
        columns(2)
        panel(
            title = "searching: ${partial.letters}",
            caption = "%,d blocks tried".format(search.nodes),
            camera = RailCubeDrawing.camera(),
        )
        railLayout(partial, closeCalls = false, panel = 0)
        panel(
            title = "layouts found: ${search.solutionCount}",
            caption = latest?.letters ?: "none yet",
            camera = RailCubeDrawing.camera(),
        )
        if (latest != null) railLayout(latest, panel = 1)
    }
}

var k = 0
frames {
    while (search.step(400_000)) {
        if (k++ % 15 == 0) draw()
        frame()
    }
    draw()
    println("${search.solutionCount} layouts in ${search.nodes} blocks tried")
}
