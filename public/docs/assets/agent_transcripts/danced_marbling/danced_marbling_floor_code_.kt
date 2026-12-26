import afield.animation.mocap.*
import afield.geometry.marbling.*
import afield.io.mocap.Bvh
import afield.media.image.*

watchdog = 120 // on a busy machine a frame can pass the usual 30 seconds

val paper = hexColor("#141a2b")
val feet = mapOf("LeftToeBase" to hexColor("#e9d9b6"), "RightToeBase" to hexColor("#4a9d95"))
val hands = mapOf("LeftHandIndex1_end" to hexColor("#f2c14b"), "RightHandIndex1_end" to hexColor("#e8502f"))
val dance = Bvh.read("public/docs/assets/temporal_memory/cmu_05/05_02.bvh.gz")
val poses = (dance.restPoseFrames until dance.frameCount step 4).map { dance.trackedPoints(it) }
val falls = poses.footfalls(feet.keys, dt = 4 * dance.frameTime)

// the floor from above, 24 to the unit, with room round the edge for the ink to spread
val touched = poses.flatMap { pose -> (feet.keys + hands.keys).map { pose.getValue(it) } }
val west = touched.minOf { it.x } - 8.0
val east = touched.maxOf { it.x } + 8.0
val north = touched.minOf { it.z } - 6.0
val south = touched.maxOf { it.z } + 6.0
fun onFloor(p: Vec3) = vec((p.x - west) * 24, (p.z - north) * 24)

val made = ArrayList<Int>()
val bath = marbling((east - west) * 24, (south - north) * 24, paper) {
    for (k in -40..110) ink(fline { rect(-900, k * 15, 3000, 4.5) }, hexColor("#33456b"))
    repeat(4) { made += steps.size }
    for (i in 4 until poses.size) {
        for (fall in falls) if (i in fall.start until fall.end && (i - fall.start) % 4 == 0) {
            val p = onFloor(fall.at)
            drop(p.x, p.y, 42, if ((i - fall.start) % 8 == 0) feet.getValue(fall.foot) else paper)
        }
        for ((hand, ink) in hands) {
            val here = onFloor(poses[i].getValue(hand))
            val moved = here.distance(onFloor(poses[i - 4].getValue(hand)))
            if (i % 4 == 0 && moved > 8) rings(here.x, here.y, count = 4, radius = 24, colors = [ink, paper])
            stylus([onFloor(poses[i - 1].getValue(hand)), here], radius = 34, drag = 0.9)
        }
        made += steps.size
    }
}

// the floor at one pose, from a fine picture of it at the last half second and what came after
fun between(from: Int, to: Int, across: Int, samples: Int, photo: Img?) =
    marbling(bath.width, bath.height, paper) {
        steps += bath.steps.subList(if (photo == null) 0 else made[from], made[to])
    }.raster(across, photo, samples)
val kept = arrayListOf(between(0, 0, 1800, samples = 1, photo = null))
fun floorAt(pose: Int): Img {
    while (kept.size <= pose / 15) {
        val last = kept.size * 15
        kept += between(last - 15, last, 1800, samples = 1, kept.last())
    }
    return between(pose / 15 * 15, pose, 900, samples = 2, kept[pose / 15])
}

// a camera that walks round the middle of the floor, looking down at it
fun seen(p: Vec3, round: Double): Vec2 {
    val x = p.x - (west + east) / 2
    val z = p.z - (north + south) / 2
    val right = x * cos(round) + z * sin(round)
    val near = z * cos(round) - x * sin(round)
    val away = 105 - near * cos(0.62) - p.y * sin(0.62)
    return vec(450 + 1170 * right / away, 384 - 1170 * (p.y * cos(0.62) - near * sin(0.62)) / away)
}

fun draw(pose: Int, round: Double, strength: Double) {
    val flat = floorAt(pose)
    fun floor(x: Double, z: Double) = seen(vec(x, 0, z), round)
    val corners = [floor(west, north), floor(east, north), floor(east, south), floor(west, south)]
    val sheet = [vec(0, 0), vec(flat.width, 0), vec(flat.width, flat.height), vec(0, flat.height)]
    val lay = findHomography(sheet, corners)
    val room = flat.through(lay, window = Rect(0.0, 0.0, 900.0, 660.0), outWidth = 900)
    // the dancer, and a shadow straight below whose hands are where the stick is
    fun figure(tint: Vec4, limb: Double, height: Double = 1.0) = fline {
        for ((a, b) in dance.bones) {
            val from = poses[pose].getValue(dance.joints[a].name)
            val to = poses[pose].getValue(dance.joints[b].name)
            moveTo(seen(vec(from.x, from.y * height, from.z), round))
            lineTo(seen(vec(to.x, to.y * height, to.z), round))
        }
        color = tint
        thickness = limb
    }
    fun head(tint: Vec4, size: Double) = fline {
        val top = seen(poses[pose].getValue("Head_end"), round)
        circle(top.x, top.y, size)
        color = tint
        filled = true
        stroked = false
    }
    val edge = vec(0.03, 0.04, 0.08, strength)
    val white = vec(1, 1, 1, strength)
    val shadow = figure(vec(0, 0, 0, strength), 7.0, height = 0.0)
    val dancer = [figure(edge, 14.0), head(edge, 16.0), figure(white, 6.5), head(white, 12.0)]
    showImg(room.drawFLines([shadow] + dancer), channel = "floor")
}

var turn = 0.0
controlGroup("walk round") { slider("walk round", -3.14, 3.14, 0.02, 0.0) { turn = it } }
displayOpen("floor")

val started = AnimationClock.nowSeconds()
loop {
    // in real time, then two seconds for the dancer to leave, while the camera drifts round
    val now = ((AnimationClock.nowSeconds() - started) * 30).toInt() % (poses.size + 60)
    val pose = minOf(now, poses.lastIndex)
    draw(pose, round = -0.2 + now / 300.0 + turn, strength = 1 - ((now - pose) / 30.0).coerceAtMost(1.0))
    delay(5)
}
