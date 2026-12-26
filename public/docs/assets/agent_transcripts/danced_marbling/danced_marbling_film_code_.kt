import afield.animation.mocap.*
import afield.geometry.marbling.*
import afield.io.mocap.Bvh
import afield.media.image.*

watchdog = 120 // on a busy machine a frame can pass the usual 30 seconds

// change these: the take, the stick, and the inks
val take = "05_07"
val stick = 30
val paper = hexColor("#141a2b")
val water = hexColor("#33456b")
val feet = mapOf("LeftToeBase" to hexColor("#e9d9b6"), "RightToeBase" to hexColor("#4a9d95"))
val hands = mapOf("LeftHandIndex1_end" to hexColor("#f2c14b"), "RightHandIndex1_end" to hexColor("#e8502f"))

// thirty poses a second, and every time a foot comes down
val dance = Bvh.read("public/docs/assets/temporal_memory/cmu_05/$take.bvh.gz")
val poses = (dance.restPoseFrames until dance.frameCount step 4).map { dance.trackedPoints(it) }
val falls = poses.footfalls(feet.keys, dt = 4 * dance.frameTime)

// seen from the side: the dance travels along z, and the floor is near the bottom of the sheet
val along = poses.flatMap { pose -> (feet.keys + hands.keys).map { pose.getValue(it).z } }
val width = (along.max() - along.min()) * 14 + 240
fun onPaper(p: Vec3) = vec(120 + (p.z - along.min()) * 14, 560 - p.y * 14)

// how much of the sheet had been made at each pose, so that it can be shown part way
val made = ArrayList<Int>()
val bath = marbling(width, 660, paper) {
    // still water: level lines, so that every push shows
    for (k in -20..70) ink(fline { rect(-900, k * 15, width + 1800, 4.5) }, water)
    repeat(4) { made += steps.size }
    for (i in 4 until poses.size) {
        // while a foot is down, ink and clear water drip from it in turn
        for (fall in falls) if (i in fall.start until fall.end && (i - fall.start) % 2 == 0) {
            val p = onPaper(fall.at)
            drop(p.x, p.y, 34, if ((i - fall.start) % 4 == 0) feet.getValue(fall.foot) else paper)
        }
        // a moving hand leaves small rings of ink and drags a stick through them
        for ((hand, ink) in hands) {
            val here = onPaper(poses[i].getValue(hand))
            val moved = here.distance(onPaper(poses[i - 4].getValue(hand)))
            if (i % 4 == 0 && moved > 8) rings(here.x, here.y, count = 4, radius = 20, colors = [ink, paper])
            stylus([onPaper(poses[i - 1].getValue(hand)), here], radius = stick, drag = 0.9)
        }
        made += steps.size
    }
}

// what was done to the bath between two poses, worked on a picture of it at the first of them
fun between(from: Int, to: Int, across: Int, samples: Int, photo: Img?) =
    marbling(width, 660, paper) { steps += bath.steps.subList(if (photo == null) 0 else made[from], made[to]) }
        .raster(across, photo, samples)

// a picture twice as wide for every second of the dance, so that a frame only has to add what came after it
val seconds = arrayListOf(between(0, 0, 1800, samples = 1, photo = null))
fun sheetAt(pose: Int): Img {
    while (seconds.size <= pose / 30) {
        val last = seconds.size * 30
        seconds += between(last - 30, last, 1800, samples = 1, seconds.last())
    }
    return between(pose / 30 * 30, pose, 900, samples = 2, seconds[pose / 30])
}

// the dancer at one pose, white with a dark edge
fun dancer(pose: Int, strength: Double): List<FLine> {
    fun at(name: String) = onPaper(poses[pose].getValue(name)) * (900 / width)
    fun figure(tint: Vec4, limb: Double, head: Double) = [
        fline {
            for ((a, b) in dance.bones) {
                moveTo(at(dance.joints[a].name))
                lineTo(at(dance.joints[b].name))
            }
            color = tint
            thickness = limb
        },
        fline {
            val top = at("Head_end")
            circle(top.x, top.y, head)
            color = tint
            filled = true
            stroked = false
        },
    ]
    return figure(vec(0.03, 0.04, 0.08, strength), 14.0, 15.0) + figure(vec(1, 1, 1, strength), 6.5, 11.0)
}

val started = AnimationClock.nowSeconds()
var last = -1
loop {
    // in real time, then two and a half seconds to look at the sheet
    val now = ((AnimationClock.nowSeconds() - started) * 30).toInt() % (poses.size + 75)
    if (now != last && now < poses.size + 30) {
        last = now
        val pose = minOf(now, poses.lastIndex)
        // the dancer fades once the dance is over
        showImg(sheetAt(pose).drawFLines(dancer(pose, strength = 1 - (now - pose) / 30.0)))
    }
    delay(5)
}
