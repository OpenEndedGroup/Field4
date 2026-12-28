// Four recorded dances, and for each the stretch that comes nearest to closing, in six drawings.
import afield.animation.mocap.*
import afield.io.mocap.Bvh

// Each take, where to stand to watch it, and a paper for it.
val takes = [
    Triple("05_07", 30.0, "#ffcc54"),
    Triple("05_18", 100.0, "#f08a5d"),
    Triple("05_14", 150.0, "#8fc1a9"),
    Triple("05_02", 60.0, "#e9d9b6"),
]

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

val rows = ArrayList<FLine>()
for ((row, choice) in takes.withIndex()) {
    val (take, view, paper) = choice
    val dance = Bvh.read("public/docs/assets/temporal_memory/cmu_05/$take.bvh.gz")
    val poses = (dance.restPoseFrames until dance.frameCount step 4).map { dance.trackedPoints(it) }
    val turn = poses.loops(dt = 1 / 30.0).first()
    print("$take: ${((turn.end - turn.start) / 30.0).f1} s, starting at ${(turn.start / 30.0).f1} s")

    val down = 41.0 * row
    rows += fline {
        rect(-16, down - 37, 200, 40)
        filled = true
        color = hexColor(paper)
    }
    val cycle = poses.closed(turn, 6)
    val start = cycle[0].getValue("Hips")
    for ((i, pose) in cycle.withIndex()) {
        val here = pose.mapValues { it.value - vec(start.x, 0, start.z) }
        rows +=
            body(here, view).map { line ->
                (line + vec(32 * i, down)).apply {
                    filled = true
                    color = vec(0.07, 0.06, 0.13, 1.0)
                }
            }
    }
}
lines(rows, channel = "dances", w = 1020.0, h = 860.0, fitToSize = true, sizePanel = true)
