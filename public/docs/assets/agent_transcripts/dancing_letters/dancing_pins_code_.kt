// Six joints of a dancer, and the letter they are pinned to, at seven moments of a dance.
import afield.animation.mocap.*
import afield.geometry.conformal.*
import afield.io.mocap.Bvh

val feet = ["LeftToeBase", "RightToeBase"]

// A stretch of a recorded dance that ends where it began: thirty poses a second, seen from the front.
fun dance(take: String, from: Int, to: Int): List<Map<String, Vec3>> {
    val recording = Bvh.read("public/docs/assets/temporal_memory/cmu_05/$take.bvh.gz")
    val poses =
        (recording.restPoseFrames until recording.frameCount step 4)
            .map { recording.trackedPoints(it, scale = 1 / 27.0) }
            .facing("LeftUpLeg", "RightUpLeg")
            .standing(feet)
    return poses.closed(MotionLoop(from, to, 0.0, 0.0), to - from)
}
// a turn, a glide, a leap, a balance and a slow reach
val dances = [
    dance("05_07", 78, 220),
    dance("05_09", 128, 285),
    dance("05_18", 303, 450),
    dance("05_14", 45, 120),
    dance("05_02", 67, 263),
]

// Where a joint is, on paper: y runs down, and the floor is at 0.
fun List<Map<String, Vec3>>.where(joint: String, seconds: Double): Vec2 {
    val at = (seconds * 30).mod(size.d)
    val a = this[at.toInt()].getValue(joint)
    val b = this[(at.toInt() + 1) % size].getValue(joint)
    return vec(a.x + (b.x - a.x) * at.mod(1.0), -a.y - (b.y - a.y) * at.mod(1.0))
}

// The places in a letter that want a pin, across and down its box, and the joint that moves each one.
val places = [
    "LeftToeBase" to vec(0, 1),
    "RightToeBase" to vec(1, 1),
    "LeftHand" to vec(0, 0),
    "RightHand" to vec(1, 0),
    "Head" to vec(0.5, 0),
    "Hips" to vec(0.5, 0.5),
]
class Pin(val home: Vec2, val joints: MutableList<String>) {
    var rest = vec(0, 0) // where the joints are on average
    var at = home
    var tug = vec(0, 0) // how far a hand has pulled it from where the dancer has it
}

val face = typefaceFromFile("src/commonMain/resources/Iosevka-Light.ttf", 136)

// All letters are one width in this face, which is tight for these. They get more room, thinner strokes and smaller
// steps.
val crowded = "MNWmw"

// A light letter, made fatter, standing on the floor in the middle of its own 0.
fun cut(char: Char): FLine {
    val glyph = face.glyph(char).outline
    val thin = if (char in crowded) glyph.transform { p -> vec(p.x * 1.2, p.y, 0) } else glyph
    val fat = thin.byUnionWith(thin.byJavaOffsetting(if (char in crowded) 7f else 10f))
    val box = fat.tightBounds2D()
    return fat - vec(box.x + box.w / 2, box.y + box.h)
}

class Letter(char: Char) {
    val card = cut(char)
    val mesh = PlanarMesh.outline(card, h = 5.0)
    val pins = ArrayList<Pin>()

    init {
        val box = card.tightBounds2D()
        val edge = mesh.boundary.map { vec(mesh.x[it], mesh.y[it]) }
        val inside = ((0 until mesh.vertexCount) - mesh.boundary.toSet()).map { vec(mesh.x[it], mesh.y[it]) }
        for ((joint, place) in places) {
            val want = vec(box.x + place.x * box.w, box.y + place.y * box.h)
            // the middle of the stroke nearest to that corner
            val near = inside.minOf { it.distance(want) }
            // an A has nowhere for hands, and an O nowhere for hips
            if (near > (if ("Hand" in joint) 24 else if (joint == "Hips") 12 else 999)) continue
            val spot = inside.filter { it.distance(want) < near + 6 }.maxBy { p -> edge.minOf { it.distance(p) } }
            val taken = pins.find { it.home.distance(spot) < 24 }
            if (taken == null) pins += Pin(spot, [joint])
            else if (joint in feet && taken.joints[0] in feet) taken.joints += joint // both feet in one leg
        }
    }

    val sheet = PinnedMesh(mesh, pins.flatMap { mesh.pin(it.home, radius = 5).keys })
    var moves = dances[0]
    var delay = 0.0
    var x = 0.0 // where it stands
    // How much of the dance it takes. Small letters, crowded ones and ones with long loose ends fold over themselves if
    // they take it all.
    val ease = when {
        char in crowded || char.isLowerCase() -> 0.6
        char in "BCGKQSUV" || char.isDigit() -> 0.75
        else -> 1.0
    }
    var fine = 0.1 // how closely the outline follows, in hundredths of its height

    // where the dancer has a pin's joint
    fun moved(pin: Pin, seconds: Double): Vec2 {
        val all = pin.joints.map { moves.where(it, seconds - delay) }
        // a letter with one leg stands on whichever foot is lower
        return vec(all.map { it.x }.average(), all.maxOf { it.y })
    }

    // Learn a dance, starting some seconds late. The letter's own shape stands for the average pose.
    fun follow(moves: List<Map<String, Vec3>>, delay: Double) {
        this.moves = moves
        this.delay = delay
        for (pin in pins) {
            val all = moves.indices.map { moved(pin, delay + it / 30.0) }
            pin.rest = vec(all.map { it.x }.average(), if (pin.joints[0] in feet) 0 else all.map { it.y }.average())
        }
    }

    // The letter as the dancer holds it.
    fun posed(seconds: Double, size: Double = 1.0, rounds: Int = 6): FLine {
        for (pin in pins) {
            var by = moved(pin, seconds) - pin.rest
            // hands go up and down more than sideways, or the two arms of an H would meet
            if ("Hand" in pin.joints[0]) by = vec(by.x * 0.7, by.y)
            // a leg swings out further than in, or an M would trip over its own middle
            if (pin.joints[0] in feet && pin.joints.size == 1 && by.x * pin.home.x < 0) by = vec(by.x * 0.7, by.y)
            // a long reach is cut short, so that the letter can still be read
            val reach = (if ("Hand" in pin.joints[0]) 85 else 100) * ease * size / sqrt(1 + (by.length() / 0.7).pow(2))
            pin.at = pin.home + by * reach + pin.tug
        }
        val to = pins.map { mesh.pin(it.home, it.at, radius = 5) }.reduce { a, b -> a + b }
        return card.through(sheet.rigid(to, rounds), tolerance = fine) + vec(x, 0)
    }
}


val limbs = [
    ["LeftToeBase", "LeftFoot", "LeftLeg", "LeftUpLeg", "Hips", "RightUpLeg", "RightLeg", "RightFoot", "RightToeBase"],
    ["Hips", "Spine1", "Neck1", "Head"],
    ["LeftHand", "LeftForeArm", "LeftArm", "Neck1", "RightArm", "RightForeArm", "RightHand"],
]
val inks = mapOf(
    "LeftToeBase" to "#1f5fbf",
    "RightToeBase" to "#e8452c",
    "LeftHand" to "#2a8c62",
    "RightHand" to "#e39a10",
    "Head" to "#8a4fbf",
    "Hips" to "#d9578f",
).mapValues { hexColor(it.value) }
val dark = hexColor("#2b2a4c")
fun dot(at: Vec2, ink: Vec4) = fline {
    circle(at.x, at.y, 4)
    filled = true
    stroked = false
    color = ink
}

val turn = dances[1]
val letter = Letter('H')
letter.follow(turn, 0.0)
val drawn = ArrayList<FLine>()
drawn += fline {
    rect(-72, -270, 800, 300)
    filled = true
    color = hexColor("#f7ead0")
}
for (k in 0..6) {
    val seconds = 0.4 + 0.62 * k
    val across = 112.0 * k
    for (limb in limbs) drawn += fline {
        limb.forEachIndexed { i, joint ->
            val p = turn.where(joint, seconds) * 110 + vec(across, -145)
            if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
        }
        color = dark
        thickness = 2.5
    }
    drawn +=
        letter.posed(seconds, rounds = 60).copy {
            filled = true
            stroked = false
            color = dark
        } + vec(across, 0)
    for (pin in letter.pins) for (joint in pin.joints) {
        drawn += dot(turn.where(joint, seconds) * 110 + vec(across, -145), inks.getValue(joint))
        drawn += dot(pin.at + vec(across, 0), inks.getValue(joint))
    }
}
lines(drawn, channel = "pins", w = 960.0, h = 360.0, fitToSize = true, sizePanel = true)
