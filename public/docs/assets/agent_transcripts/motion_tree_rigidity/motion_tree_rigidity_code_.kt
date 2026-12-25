import afield.animation.mocap.*
import afield.io.mocap.Bvh

val dance = Bvh.read("public/docs/assets/temporal_memory/cmu_05/05_02.bvh.gz")
val leaves = dance.joints.filter { j -> j.parent < 0 || j.offset.any { it != 0.0 } }.map { it.name }.toSet()
val soft = MotionTreeConfig(attack = .035, rigidity = 0.0)
val rigid = soft.copy(rigidity = 1.0)
val left = MotionTree<String>(soft)
val leftInner = MotionTree<Long>(soft.copy(response = .048))
val right = MotionTree<String>(rigid)
val rightInner = MotionTree<Long>(rigid.copy(response = .048))

// Project all three figures from the same direction before separating them.
fun front(line: FLine, offset: Double) = line.transform { vec(it.x * cos(.35) + it.z * sin(.35) + offset, it.y, 0) }

val stepSeconds = 5 * dance.frameTime
val replay =
    (dance.restPoseFrames until dance.frameCount step 5).map { i ->
        val pose = dance.trackedPoints(i, scale = .056, center = true)
        val points = pose.filterKeys { it in leaves }
        val a = leftInner.update(left.update(points, stepSeconds), stepSeconds)
        val b = rightInner.update(right.update(points, stepSeconds), stepSeconds)
        val dancer = fline {
            for ((parent, child) in dance.bones) {
                moveTo(pose.getValue(dance.joints[parent].name))
                lineTo(pose.getValue(dance.joints[child].name))
            }
        }

        Triple(dancer, a, b)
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
        val (dancer, a, b) = replay[index]
        three(width = 1110, height = 465) {
            helpers(false)
            camera(yaw = 0.0, pitch = 0.0, distance = 2.7)
            fitTo(vec(-2.85, -.12, -.02), vec(2.85, 2.1, .02))
            lines(
                front(dancer, -1.9).apply {
                    color = vec(1, 1, 1, 1)
                    thickness = 3.0
                },
            )
            val offsets: List<Double> = [0.0, 1.9]
            for (offset in offsets) {
                lines(front(dancer, offset).apply { color = vec(.38, .38, .38, .7) })
            }
            lines(
                front(a.branches(), 0.0).apply {
                    color = vec(1, .69, .38, 1)
                    thickness = 3.0
                },
            )
            lines(
                front(a.marks(.018), 0.0).apply {
                    color = vec(1, .89, .68, 1)
                    thickness = 3.0
                },
            )
            lines(
                front(b.branches(), 1.9).apply {
                    color = vec(.46, .85, 1, 1)
                    thickness = 3.0
                },
            )
            lines(
                front(b.marks(.018), 1.9).apply {
                    color = vec(.89, .98, 1, 1)
                    thickness = 3.0
                },
            )
            title("CMU " + dance.name + "   /   second generation")
            label(vec(-1.9, -.1, 0), "Dancer")
            label(vec(0, -.1, 0), "Damped")
            label(vec(1.9, -.1, 0), "Rigid")
        }
        displayOpen("main")
    }
    delay(12)
}
