// one long straight line and one circle, bent by the same function
val source = [
    fline {
        moveTo(20, 40)
        lineTo(300, 180)
    },
    fline { circle(160, 110, 80) },
]

fun draw(size: Double) {
    val bend = { p: Vec2 -> vec(p.x + size * sin(p.y / 9.0), p.y + size * sin(p.x / 14.0)) }
    val stored = source.map { it.transform { p -> bend(vec(p.x, p.y)).v3 } }
    val carried = source.through(map = bend)
    for (line in carried) line.color = vec(1.0, 0.7, 0.35, 1.0)
    showPlaneGrid(
        "transform { }\n${stored.sumOf { it.nodes.size }} nodes" to stored,
        "through { }\n${carried.sumOf { it.nodes.size }} nodes" to carried,
        columns = 2,
        cellWidth = 380,
        cellHeight = 270,
        window = Rect(0.0, 0.0, 320.0, 220.0),
    )
}

controlGroup("bend") { slider("size", min = 0.0, max = 20.0, initialValue = 10.0) { draw(it) } }
draw(10.0)
