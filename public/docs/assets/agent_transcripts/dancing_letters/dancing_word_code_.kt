// A word whose letters are cut out of card and pinned to dancers.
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


// The stage: a letter every 92, on a floor that starts a little behind the feet.
val inks = ["#e8452c", "#1f5fbf", "#f2b134", "#2a8c62", "#d9578f", "#2b2a4c"].map { hexColor(it) }
val wall = hexColor("#f7ead0")
val ground = hexColor("#ecd3a4")
val shade = vec(0.35, 0.2, 0.1, 0.28)
val pitch = 92.0
val stage = Rect(-62.0, -150.0, 6 * pitch + 50, 192.0)

fun FLine.inked(ink: Vec4) = apply {
    filled = true
    stroked = false
    color = ink
}

var word = "RHYTHM"
var letters = listOf<Letter>()
var company = 0
var size = 1.0

// Who dances what: a dance each, or all the same steps, one letter after another.
fun cast(all: List<Letter>) = all.forEachIndexed { i, letter ->
    when (company) {
        0 -> letter.follow(dances[2 * i % dances.size], 0.7 * i)
        else -> letter.follow(dances[company - 1], 0.3 * i)
    }
}

fun set(text: String) {
    word = text
    val made = ArrayList<Letter>()
    var x = 0.0
    for (char in text) {
        if (char > ' ') made += Letter(char).also { it.x = x }
        x += if (char > ' ') pitch else pitch / 2
    }
    cast(made)
    letters = made
}
set(word)

fun scene(seconds: Double): List<FLine> {
    val wide = max(stage.w, (letters.maxOfOrNull { it.x } ?: 0.0) + 142)
    val cards = letters.map { it.posed(seconds, size) }
    val back = [
        fline { rect(stage.x, stage.y, wide, stage.h) }.inked(wall),
        fline { rect(stage.x, -10, wide, stage.y + stage.h + 10) }.inked(ground),
    ]
    // the light is behind them, so each shadow lies on the floor in front
    val shadows = cards.map { card -> card.transform { p -> vec(p.x - 0.35 * p.y, -0.26 * p.y, 0) }.inked(shade) }
    val front =
        cards.zip(letters).flatMapIndexed { i, (card, letter) ->
            [card.inked(inks[i % inks.size])] +
                letter.pins.map { pin -> fline { circle(pin.at.x + letter.x, pin.at.y, 2.6) }.inked(wall) }
        }
    return back + shadows + front
}

// Take hold of a pin and pull. Let go, and the letter falls back into step.
var held: Pin? = null
var from = vec(0, 0)
fun drag(e: LinesDragEvent) {
    val p = vec(e.x, e.y)
    if (e.phase == LinesDragEvent.Phase.START) {
        held =
            letters
                .flatMap { letter -> letter.pins.map { it to it.at + vec(letter.x, 0) } }
                .minByOrNull { it.second.distance(p) }
                ?.first
        from = p - (held?.tug ?: vec(0, 0))
    }
    // card gives only so far
    held?.tug = (p - from).let { it * (1 / sqrt(1 + (it.length() / 40).pow(2))) }
    if (e.phase == LinesDragEvent.Phase.END) held = null
}

var seconds = 0.0
fun show() {
    val drawn = scene(seconds)
    val wide = drawn[0].tightBounds2D().w
    lines(
        drawn,
        channel = "dance",
        w = 960.0,
        h = 960 * stage.h / wide,
        fitToSize = true,
        framing = LinesFraming.fixed(stage.x, stage.y, wide, stage.h),
        sizePanel = true,
        onDrag = ::drag,
    )
}

show()

var speed = 1.0
controlGroup("word") {
    text("letters", initialValue = word, everyKey = true) { set(it.take(12)) }
    keys("a dance each", "turn", "glide", "leap", "balance", "reach") { key, down ->
        if (down) {
            company = key
            cast(letters)
        }
    }
    slider("speed", 0.0, 2.0, step = 0.05, initialValue = speed) { speed = it }
    slider("how big", 0.0, 1.6, step = 0.05, initialValue = size) { size = it }
}

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    seconds += speed * (now - last)
    last = now
    for (letter in letters) for (pin in letter.pins) if (pin !== held) pin.tug = pin.tug * 0.88f
    show()
    delay(16)
}
