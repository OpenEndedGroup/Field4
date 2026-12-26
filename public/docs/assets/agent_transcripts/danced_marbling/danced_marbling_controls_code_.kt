import afield.animation.mocap.*
import afield.geometry.marbling.*
import afield.io.mocap.Bvh
import afield.media.image.*

/** Paper, still water, one ink for each foot and one for each hand. */
class Inks(paper: String, water: String, left: String, right: String, leftHand: String, rightHand: String) {
    val paper = hexColor(paper)
    val water = hexColor(water)
    val feet = mapOf("LeftToeBase" to hexColor(left), "RightToeBase" to hexColor(right))
    val hands = [hexColor(leftHand), hexColor(rightHand)]
}
val night = Inks("#141a2b", "#33456b", "#e9d9b6", "#4a9d95", "#f2c14b", "#e8502f")
val day = Inks("#f4eee0", "#a9bcbd", "#1c2a44", "#2f7f78", "#c23b2a", "#dfa236")
val rose = Inks("#f7ecdf", "#e3b7a8", "#5b1f3a", "#b8415a", "#1f5f6b", "#e08a2e")
val jade = Inks("#0f2a28", "#2b5a52", "#f1e6c8", "#8fc1a9", "#f0b8a0", "#e2674a")

/** The sheet one dance makes. [combs] picks the points that drag the ink, and a foot drips every [drip] poses. */
fun danced(
    take: String,
    inks: Inks = night,
    stick: Number = 30,
    drip: Int = 2,
    dripping: Boolean = true,
    combs: (Map<String, Vec3>) -> Map<out Any, Vec3> = { pose ->
        pose.filterKeys { it == "LeftHandIndex1_end" || it == "RightHandIndex1_end" }
    },
): MarblingBath {
    val dance = Bvh.read("public/docs/assets/temporal_memory/cmu_05/$take.bvh.gz")
    val poses = (dance.restPoseFrames until dance.frameCount step 4).map { dance.trackedPoints(it) }
    val falls = poses.footfalls(inks.feet.keys, dt = 4 * dance.frameTime)
    val along = poses.flatMap { pose -> pose.filterKeys { "Hand" in it || "Toe" in it }.values.map { it.z } }
    val width = (along.max() - along.min()) * 14 + 240
    fun onPaper(p: Vec3) = vec(120 + (p.z - along.min()) * 14, 560 - p.y * 14)

    val moving = poses.map(combs)
    val colors = moving.flatMap { it.keys }.distinct().withIndex().associate { (n, key) -> key to inks.hands[n % 2] }
    return marbling(width, 660, inks.paper) {
        for (k in -20..70) ink(fline { rect(-900, k * 15, width + 1800, 4.5) }, inks.water)
        for (i in 4 until poses.size) {
            for (fall in falls) if (i in fall.start until fall.end && (i - fall.start) % drip == 0) {
                val p = onPaper(fall.at)
                val inked = (i - fall.start) % (2 * drip) == 0
                drop(p.x, p.y, 34, if (inked) inks.feet.getValue(fall.foot) else inks.paper)
            }
            for ((key, p) in moving[i]) {
                val before = moving[i - 1][key] ?: continue
                val here = onPaper(p)
                val moved = moving[i - 4][key]?.let { here.distance(onPaper(it)) } ?: 0f
                if (dripping && i % 4 == 0 && moved > 8)
                    rings(here.x, here.y, count = 4, radius = 20, colors = [colors.getValue(key), inks.paper])
                stylus([onPaper(before), here], radius = stick, drag = 0.9)
            }
        }
    }
}

val takes = ["05_07", "05_14", "05_18", "05_02"]
val inks = [night, day, rose, jade]
var take = 0
var ink = 0
var stick = 30.0
var drip = 2
fun draw(across: Int = 700) {
    val sheet = danced(takes[take], inks[ink], stick, drip)
    showImg(sheet.raster(across), channel = "sheet", maxSide = across)
}

controlGroup("another sheet") {
    keys("05_07", "05_14", "05_18", "05_02") { key, down ->
        if (down) {
            take = key
            draw()
        }
    }
    keys("night", "day", "rose", "jade") { key, down ->
        if (down) {
            ink = key
            draw()
        }
    }
    slider("stick", 8.0, 90.0, 1.0, stick) {
        stick = it
        draw()
    }
    slider("drip every", 1.0, 8.0, 1.0, drip.toDouble()) {
        drip = it.toInt()
        draw()
    }
    button("draw it large") { down -> if (down) draw(1600) }
}
draw()
displayOpen("another sheet")
displayOpen("sheet")
