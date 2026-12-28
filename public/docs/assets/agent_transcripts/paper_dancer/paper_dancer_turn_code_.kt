// Where a recorded dance comes back to a pose it has already been in, and six drawings from that stretch.
import afield.animation.mocap.*
import afield.io.mocap.Bvh

val take = "05_07"
val dance = Bvh.read("public/docs/assets/temporal_memory/cmu_05/$take.bvh.gz")
val poses = (dance.restPoseFrames until dance.frameCount step 4).map { dance.trackedPoints(it) } // 30 a second
val turn = poses.loops(dt = 1 / 30.0).first()
val cycle = poses.closed(turn, 6)

// Ten strokes from joint to joint, with a radius at every joint. In these units the dancer stands about 27 high.
val sides =
    ["Left", "Right"].flatMap { side ->
        [
            ["UpLeg" to 1.6, "Leg" to 1.0, "Foot" to 0.5, "ToeBase" to 0.5, "ToeBase_end" to 0.3].map { (joint, r) ->
                side + joint to r
            },
            ["Arm" to 0.9, "ForeArm" to 0.6, "Hand" to 0.42, "HandIndex1_end" to 0.28].map { (joint, r) ->
                side + joint to r
            },
            ["${side}UpLeg" to 1.6, "Spine" to 1.35, "Spine1" to 1.45, "${side}Arm" to 0.95],
        ]
    }
val middle: List<List<Pair<String, Double>>> = [
    ["LeftUpLeg" to 1.6, "RightUpLeg" to 1.6],
    ["LeftArm" to 0.9, "Neck1" to 0.75, "RightArm" to 0.9],
    ["Spine1" to 1.6, "Neck1" to 0.75, "Head" to 0.7],
    ["Head" to 1.1, "Head_end" to 1.0],
]

// Where a joint falls on the paper, seen from `view` degrees around the dancer.
fun seen(p: Vec3, view: Double) = vec(p.x * cos(view * PI / 180) + p.z * sin(view * PI / 180), -p.y)

fun body(pose: Map<String, Vec3>, view: Double) =
    (sides + middle).map { stroke ->
        val knots = stroke.map { (joint, radius) -> seen(pose.getValue(joint), view).let { vec(it.x, it.y, radius) } }
        sweptCircleStroke(knots, samplesPerSegment = 2, flatness = 0.02, corners = knots.indices.toList()).shell
    }

fun drawn(pose: Map<String, Vec3>, color: Vec4) =
    body(pose, view = 30.0).map { line ->
        line.apply {
            filled = true
            this.color = color
        }
    }

// The first pose, and in red the one that comes back to it, both standing on the same spot.
fun home(pose: Map<String, Vec3>) =
    pose.getValue("Hips").let { hips -> pose.mapValues { it.value - vec(hips.x, 0, hips.z) } }
val ends =
    drawn(home(poses[turn.end]), vec(0.86, 0.22, 0.12, 1.0)) +
        drawn(home(poses[turn.start]), vec(0.07, 0.06, 0.13, 1.0))
val six = cycle.flatMapIndexed { i, pose -> drawn(home(pose), vec(0.07, 0.06, 0.13, 1.0)) + vec(36 + 27 * i, 0) }
val sheet = fline {
    rect(-16, -42, 204, 52)
    filled = true
    color = vec(1.0, 0.80, 0.33, 1.0)
}
lines([sheet] + ends + six, channel = "one turn", w = 1020.0, h = 260.0, fitToSize = true, sizePanel = true)

// How far every joint is from where it was at the start of the turn, on average, in heights of the dancer.
val first = home(poses[turn.start])
val apart = poses.map { pose -> home(pose).map { (joint, p) -> p.distance(first.getValue(joint)) }.average() / 27 }
showSignals(
    "distance from the first pose" to apart,
    x = poses.indices.map { it / 30.0 },
    channel = "distance",
    xTitle = "seconds into the dance",
    yTitle = "distance, in heights",
    marks = ["first pose" to turn.start / 30.0, "back again" to turn.end / 30.0],
    width = 1020,
    height = 300,
)
displayOpen("one turn")
displayOpen("distance")
