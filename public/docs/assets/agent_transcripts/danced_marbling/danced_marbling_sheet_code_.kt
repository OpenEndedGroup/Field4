import afield.animation.mocap.*
import afield.geometry.marbling.*
import afield.io.mocap.Bvh

watchdog = 120 // on a busy machine a sheet can pass the usual 30 seconds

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

val bath = marbling(width, 660, paper) {
    // still water: level lines, so that every push shows
    for (k in -20..70) ink(fline { rect(-900, k * 15, width + 1800, 4.5) }, water)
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
    }
}
showImg(bath.raster(1800), maxSide = 1800)
