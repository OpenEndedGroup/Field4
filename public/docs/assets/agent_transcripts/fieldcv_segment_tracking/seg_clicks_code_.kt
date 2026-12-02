// a left click on the render window seeds a new object in the Python box's Segment
val clicks = NumpyShared.lines("clicks")
val taken = mutableListOf<Vec2>()

MouseEvents(renderer).onDown("left", "seed") { e ->
    // the camera quad fills the window, so the click's place in the window is its place in the image
    taken += e.uv
    clicks.reserve(taken.size, 1)
    val points = clicks.points().data
    for ((i, p) in taken.withIndex()) {
        points.put(2 * i, p.x)
        points.put(2 * i + 1, p.y)
    }
    clicks.counts().data.put(0, taken.size)
    clicks.publish(taken.size, 1)
    println("click ${taken.size} at ${e.uv}")
    DownResult.Keep
}