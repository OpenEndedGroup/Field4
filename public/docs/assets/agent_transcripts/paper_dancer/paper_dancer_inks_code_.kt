// One moment of the turn as bones, a body and a skirt: bright ink on a dark page, then dark ink on a bright one.
import afield.animation.mocap.*
import afield.io.mocap.Bvh

val bright = vec(1.0, 0.80, 0.33, 1.0)
val dark = vec(0.07, 0.06, 0.13, 1.0)
val dance = Bvh.read("public/docs/assets/temporal_memory/cmu_05/05_07.bvh.gz")
val poses = (dance.restPoseFrames until dance.frameCount step 4).map { dance.trackedPoints(it) }
val cycle = poses.closed(poses.loops(dt = 1 / 30.0).first(), 6)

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

// A long skirt is the hull of the hips and both shins.
fun skirt(pose: Map<String, Vec3>, view: Double) = fline {
    for (side in ["Left", "Right"]) {
        val hip = seen(pose.getValue("${side}UpLeg"), view)
        val hem = seen(pose.getValue("${side}Leg") * 0.4 + pose.getValue("${side}Foot") * 0.6, view)
        circle(hip.x, hip.y, 1.6)
        circle(hem.x, hem.y, 1.3)
    }
}.byConvexHull2D()

// The bare skeleton, all one thin width.
fun bones(pose: Map<String, Vec3>, view: Double) =
    (sides + middle).map { stroke ->
        val knots = stroke.map { (joint, _) -> seen(pose.getValue(joint), view).let { vec(it.x, it.y, 0.2) } }
        sweptCircleStroke(knots, samplesPerSegment = 2, flatness = 0.02, corners = knots.indices.toList()).shell
    }

val figures: List<(Map<String, Vec3>) -> List<FLine>> =
    [{ bones(it, 30.0) }, { body(it, 30.0) }, { body(it, 30.0) + skirt(it, 30.0) }]
val page = Rect(0.0, 0.0, 100.0, 92.0)
val at = 3.0 // the fourth drawing, or 3.5 for half way to the fifth

val middle6 = cycle.map { it.getValue("Hips") }.reduce { a, b -> a + b } / 6.0
val shown = ArrayList<FLine>()
for ((row, colors) in [bright to dark, dark to bright].withIndex()) for ((column, figure) in figures.withIndex()) {
    val (ink, paper) = colors
    val drawings = cycle.map { pose ->
        val centred = pose.mapValues { it.value - vec(middle6.x, 0, middle6.z) }
        figure(centred).map { (it * 2.7 + vec(56, 88)).apply { filled = true } }
    }
    val grid = barrierGrid(drawings, strip = 0.4, area = page, ink = ink)
    val sheet = fline {
        rect(page)
        filled = true
        color = paper
    }
    // The bars are dark both times.
    shown += [sheet, grid.picture, grid.bars(at).apply { color = dark }].map { it + vec(column * 104, row * 96) }
}
lines(shown, channel = "inks", w = 1080.0, h = 660.0, fitToSize = true, sizePanel = true)
