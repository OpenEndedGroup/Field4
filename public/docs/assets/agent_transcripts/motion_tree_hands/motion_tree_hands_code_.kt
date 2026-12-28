import afield.animation.mocap.*
import afield.io.mocap.Bvh

val dance = Bvh.read("public/docs/assets/temporal_memory/cmu_05/05_02.bvh.gz")
val hands =
    dance.joints
        .filter { j ->
            ("Hand" in j.name || "Thumb" in j.name) && j.offset.any { it != 0.0 }
        }
        .map { it.name }
        .toSet()
val span = 6f
val tree = MotionTree<String>(MotionTreeConfig(attack = .025, rigidity = 1.0))
val joint = icosphereMesh(2, .027).coloredBy { vec(.46, .86, 1) }
val tip = icosphereMesh(2, .019).coloredBy { vec(1, .62, .22) }

val stepSeconds = 5 * dance.frameTime
val replay =
    (dance.restPoseFrames until dance.frameCount step 5).map { i ->
        val pose = dance.trackedPoints(i, scale = .056, center = true)
        val points =
            pose
                .filterKeys { it in hands }
                .mapValues { (key, p) ->
                    val wrist = pose.getValue(if (key.startsWith("L")) "LeftHand" else "RightHand")
                    Vec3(p).sub(wrist).mul(span).add(wrist)
                }
        val t = tree.update(points, stepSeconds)
        points to t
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
        val (points, t) = replay[index]
        val bones =
            t.edges.mapNotNull { e ->
                val a = e.a.position
                val b = e.b.position
                if (a.distance(b) < .0001f) null
                else tubeMesh([a, b], radius = .011, sides = 12).coloredBy { vec(.96, .93, .83) }
            }
        val knots = t.junctions.map { joint.translated(it.position) }
        val ends = points.values.map { tip.translated(it) }
        val solid = (bones + knots + ends).reduce { a, b -> a + b }
        three(width = 900, height = 670) {
            helpers(false)
            camera(yaw = .33, pitch = .06, distance = 3.6)
            fitTo(vec(-1.1, -.12, -.4), vec(1.1, 2.35, .4))
            mesh(solid, wireframe = false)
            title("CMU 05_02   /   hands ×$span")
        }
        displayOpen("main")
    }
    delay(12)
}
