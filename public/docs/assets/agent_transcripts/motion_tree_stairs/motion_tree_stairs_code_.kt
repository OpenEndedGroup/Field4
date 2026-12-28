import afield.animation.mocap.*
import java.io.File

val poses =
    File("public/docs/assets/motion_recordings/stairs.txt").readLines().map { line ->
        line
            .split(" ")
            .filter { it != "-" }
            .associate {
                val (id, x, y) = it.split(",")
                id.toInt() to vec(x.toFloat(), y.toFloat(), 0)
            }
    }
val tree = MotionTree<Int>()
val inner = MotionTree<Long>()
val stepSeconds = 1.0 / 16
val replay = poses.map { pose ->
    val first = tree.update(pose, stepSeconds)
    first to inner.update(first, stepSeconds)
}

// Solve in recording order once. Scrubbing only reads snapshots.
var startTime = AnimationClock.nowSeconds()
var stopped = -1
var previous = -1
controlGroup(columns = 2) {
    slider("Frame · drag to pause", 1.0, replay.size.toDouble(), 1.0, 1.0) { stopped = it.toInt() - 1 }
    button("Play from here") {
        if (stopped >= 0) startTime = AnimationClock.nowSeconds() - stopped * stepSeconds
        stopped = -1
    }
}
loop {
    val elapsed = AnimationClock.nowSeconds() - startTime
    val index = if (stopped >= 0) stopped else (elapsed / stepSeconds).toInt() % replay.size
    if (index != previous) {
        previous = index
        val i = index
        val (body, child) = replay[i]
        val held = body.terminalIds.filterKeys { it !in poses[i] }.values.map { body.vertices.getValue(it) }
        fun place(path: FLine, offset: Int) = path.transform { vec(it.x - 244 + offset, 180 - it.y, 0) }
        three(width = 950, height = 500) {
            helpers(false)
            camera(yaw = 0.0, pitch = 0.0, distance = 3.0)
            fitTo(vec(-440, -218, -1), vec(440, 218, 1))
            lines(
                place(body.branches(), -220).apply {
                    color = vec(.9, .9, .9, 1)
                    thickness = 3.0
                },
            )
            lines(
                place(body.marks(5.0, held), -220).apply {
                    color = vec(1, .6, .2, 1)
                    thickness = 4.0
                },
            )
            lines(
                place(child.branches(), 220).apply {
                    color = vec(.45, .84, 1, 1)
                    thickness = 3.0
                },
            )
            lines(
                place(child.marks(3.0), 220).apply {
                    color = vec(1, 1, 1, 1)
                    thickness = 3.0
                },
            )
            label(vec(-220, -205, 0), "Body    " + poses[i].size + " seen    " + held.size + " predicted")
            label(vec(220, -205, 0), "Second tree")
            title("Ballet Mécanique   /   " + (i + 1) + " of " + replay.size)
        }
        displayOpen("main")
    }
    delay(12)
}
