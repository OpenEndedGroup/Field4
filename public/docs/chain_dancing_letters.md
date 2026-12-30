# Letters That Dance

An H has two legs and two arms. Cut one out of card, put a pin through each hand and foot, give the pins to a dancer, and it gets up.

<video controls loop playsinline preload="metadata" style="max-width:100%;height:auto" aria-label="The word RHYTHM in six colours of card, each letter stuck through with small white pins, dancing on a sandy floor. The R swings a leg out to the side, the first H leaps, the Y and the T sway, the second H and the M lift a foot, and their shadows move with them on the floor in front" src="assets/chain_dancing_letters/rhythm.mp4"></video>

Each letter follows a [motion capture recording](motion_recordings.md#living-motion-trees) of a modern dancer, from Carnegie Mellon's
library. The white dots are the pins. Everything between them is card, which bends to keep up.

The word is yours to change, and so is the dance:

- **Type a word** in the *letters* field. Every character of the font works, small letters, digits and punctuation too.
- **Drag a pin.** The letter stretches after your hand as far as card can, still dancing with the rest of itself. Let go and it falls back into step.
- ***A dance each*** gives neighbours different recordings. The other keys give everyone the same one, each letter starting a moment after
  the letter before it, so the dance runs along the word.
- ***How big*** sets how much of the dance gets through. At 0 the word stands still. Past 1 the letters
  fold over themselves, bump into their neighbours and jump out of the picture. The word is harder to read, and has more fun.

```diffstatic_runner {data-lang=kotlin capture="ui" region="box" capture-box="dancing_word" video="assets/chain_dancing_letters/hands.mp4" fps="25" transcript="../../dev_docs/agents/transcripts/docs_capture/dancing_letters_word.yaml" hide-toasts=true clip="63,192,960,381" padding="0" wait="0" timeout="300" embed=true hidden=true name="dancing-letters-hands" alt="RHYTHM is replaced by DANCE in the letters field, one key at a time, and each letter starts dancing as it is typed. Then the foot of the E is pulled out to the right and the top of the A is pulled up, while the rest of the word dances on; each springs back into step when it is let go"}
// The setup transcript creates and runs the box; drag and type with the real mouse and keyboard.
fun stage(): List<Double> =
    ui.eval(
            """
            const r = document.querySelector('.afield-lines-output-viewport svg').getBoundingClientRect();
            return r.left + ',' + r.top + ',' + r.width + ',' + r.height;
            """,
        )
        .toString()
        .trim('"')
        .split(',')
        .map { it.toDouble() }

// from and to are fractions of the picture
fun drag(from: Pair<Double, Double>, to: Pair<Double, Double>) {
    val (left, top, wide, tall) = stage()
    fun at(p: Pair<Double, Double>) = left + p.first * wide to top + p.second * tall
    val (x, y) = at(from)
    val (u, v) = at(to)
    ui.moveMouse(x, y, 10)
    ui.pause(200)
    ui.mouseDown()
    for (k in 1..16) {
        val s = 0.5 - 0.5 * cos(PI * k / 16)
        ui.moveMouse(x + (u - x) * s, y + (v - y) * s)
        ui.pause(30)
    }
    ui.pause(500)
    ui.mouseUp()
    ui.pause(900)
}

ui.eval(
    "return window.fieldBackdoorPrepareBoxScreenshot({ uid: 'dancing_word', openOutputs: true, expectOutputs: 'panel' });",
)
ui.waitForSelector("input.field-text-input", 60000.0)
ui.pause(800)
ui.clickSelector("input.field-text-input")
ui.press("ControlOrMeta+A")
for (letter in "DANCE") {
    ui.press("Shift+Key$letter")
    ui.pause(200)
}
ui.pause(1500)
drag(0.75 to 0.74, 0.888 to 0.625)
drag(0.256 to 0.26, 0.334 to 0.194)
ui.pause(600)
```

Launch this box to try it:

```diffstatic_runner {data-lang=kotlin video="assets/chain_dancing_letters/rhythm.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" wait="2" duration="12" fps="25" timeout="900" w="960" clip="14,36,960,306" embed=false name="dancing-letters" alt="The word RHYTHM in six colours of card, each letter stuck through with small white pins, dancing on a sandy floor. The R swings a leg out to the side, the first H leaps, the Y and the T sway, the second H and the M lift a foot, and their shadows move with them on the floor in front"}
// A word whose letters are cut out of card and pinned to dancers.
import afield.animation.mocap.*
import afield.geometry.conformal.*
import afield.io.mocap.Bvh

:::fold the dances, and a letter with pins through it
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

:::endfold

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
```

## Cut a letter out of card

This box takes the R from a light Iosevka, fattens it, cuts it into triangles, and moves five pins:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_dancing_letters/card.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" wait="2" timeout="300" padding="12" scale="2" embed=true name="dancing-letters-card" alt="Four red letter Rs on cream paper: a thin one, a fat one with rounded corners cut into small triangles, the same one with its triangles bent, its leg kicked out to the right and its stem leaning, and that one again without the triangles"}
// The letter R as a sheet of triangles, flat and then bent by five pins.
import afield.geometry.conformal.*

val face = typefaceFromFile("src/commonMain/resources/Iosevka-Light.ttf", 136)
val thin = face.glyph('R').outline
val card = thin.byUnionWith(thin.byJavaOffsetting(10f))
val mesh = PlanarMesh.outline(card, h = 5.0)

// Each pin: where it goes through the card, and where it moves to.
val pins =
    mesh.pin(vec(8, -4)) +
        mesh.pin(vec(62, -4), vec(80, -20)) +
        mesh.pin(vec(8, -94), vec(-8, -92)) +
        mesh.pin(vec(48, -88), vec(40, -100)) +
        mesh.pin(vec(34, -45), vec(30, -48))
val sheet = PinnedMesh(mesh, pins.keys).rigid(pins, rounds = 100)

fun triangles(map: MeshMap) = fline {
    for (t in map.mesh.triangles.toList().chunked(3)) {
        moveTo(map.u[t[0]], map.v[t[0]])
        for (i in [t[1], t[2], t[0]]) lineTo(map.u[i], map.v[i])
    }
    color = hexColor("#f7ead0")
    thickness = 0.7
}
fun inked(line: FLine, ink: String) = line.copy {
    filled = true
    stroked = false
    color = hexColor(ink)
}
val flat = MeshMap(mesh, mesh.x, mesh.y)
val red = "#e8452c"
val wall = inked(fline { rect(-30, -120, 440, 140) }, "#f7ead0")
val bent = card.through(sheet)
lines(
    [
        wall,
        inked(thin, red),
        inked(card, red) + vec(95, 0),
        triangles(flat) + vec(95, 0),
        inked(bent, red) + vec(205, 0),
        triangles(sheet) + vec(205, 0),
        inked(bent, red) + vec(315, 0),
    ],
    channel = "a sheet of card",
    w = 960.0,
    h = 305.0,
    fitToSize = true,
    sizePanel = true,
)
print("${mesh.triangleCount} triangles")
```

`PlanarMesh.outline(card, h)` fills any closed line with triangles about `h` across. It leaves the hole in the R open, and the dot of an i
becomes a piece of its own. `byUnionWith(byJavaOffsetting(10f))` made the letter five units fatter all round before that, because a thin stem
folds like string and a wide one bends like card.

[`PinnedMesh`](imaging_examples.md#a-sheet-held-by-pins) then holds a few corners of the triangles where the pins say, and lets every other
triangle keep as much of its own shape as it can. The answer is a map of the plane, so the letter's own outline goes `through` it and
stays a smooth line.

## Give the pins to a dancer

Six joints are enough: feet, hands, head and hips. Here is a dancer at seven moments, over the H that the same joints are holding:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_dancing_letters/pins.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" wait="2" timeout="300" padding="12" scale="2" embed=true name="dancing-letters-pins" alt="Seven dark stick figures in a row, dancing, with coloured dots on their feet, hands and hips. Under each stands a dark letter H with dots of the same colours in its corners and crossbar. Where a figure lifts a hand or a foot, that corner of the H goes up"}
// Six joints of a dancer, and the letter they are pinned to, at seven moments of a dance.
import afield.animation.mocap.*
import afield.geometry.conformal.*
import afield.io.mocap.Bvh

:::fold the dances, and a letter with pins through it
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

:::endfold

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
```

The box looks for a pin in each corner of the letter for the feet and hands, one in the middle of the top for the head, and one in the centre for the hips. Letters have opinions about this:

- A Y or a T has one leg. Both feet share its pin, and the letter stands on whichever foot is lower.
- An H has a gap where its head would be, and gets five pins.
- An A has no hands, so its head leads.
- An O has nothing in the middle to pin, and sways from its feet.

A pin does not go to where the joint is. It moves as far from its place in the letter as the joint has moved from its average place in the
dance, so a dancer with arms down still leaves the H its arms up. It also moves less than the joint does, so that you can read the word while
it dances. These lines in `posed` decide how far:

```diffstatic {data-lang=kotlin}
// hands go up and down more than sideways, or the two arms of an H would meet
if ("Hand" in pin.joints[0]) by = vec(by.x * 0.7, by.y)
// a leg swings out further than in, or an M would trip over its own middle
if (pin.joints[0] in feet && pin.joints.size == 1 && by.x * pin.home.x < 0) by = vec(by.x * 0.7, by.y)
// a long reach is cut short, so that the letter can still be read
val reach = (if ("Hand" in pin.joints[0]) 85 else 100) * ease * size / sqrt(1 + (by.length() / 0.7).pow(2))
pin.at = pin.home + by * reach + pin.tug
```

A letter is a hundred units tall, so a foot that lifts by a tenth of the dancer's height lifts the letter's foot by ten. The square root holds
back the long reaches. In the dance above, the kick takes the dancer's right foot 106 units from its average place, and the H's only 57. The H is hard
to read at the top of it, and a moment later it is an H again.

For all of the dancer's movement, change `by.x * 0.7` to `by.x` in both places and make `reach` a plain `110 * size`, which is the scale the dancer is drawn at.
The same H then closes into an A when the hands come together, opens into a Y at the top of the kick, and folds over itself on the way down.

`ease` is 1 for most capitals. M, N and W, whose strokes stand close together, get 0.6, and so do the small letters. B, C, G, K, Q, S, U, V and the
digits get 0.75. With more than that, they spend too much of the dance folded over themselves.

## Face the front, and stand on something

Dancers turn round, and letters shouldn't. Two calls make a recording fit for paper:

```diffstatic {data-lang=kotlin}
val poses =
    (recording.restPoseFrames until recording.frameCount step 4)
        .map { recording.trackedPoints(it, scale = 1 / 27.0) }
        .facing("LeftUpLeg", "RightUpLeg")
        .standing(["LeftToeBase", "RightToeBase"])
```

[`facing`](reference/animation.md#motionfacing-kt--facing) turns every pose so that the line between the hips runs across the page. A pirouette becomes
a shuffle and a swing of the arms. [`standing`](reference/animation.md#motionfacing-kt--standing) slides each pose along the floor until the foot with the weight on it stays where
it was, so the hips travel over the foot and a letter leans before it steps.

After that a dance comes back to where it started more often than you might think. `poses.loops(dt = 1 / 30.0, seconds = 2.0..8.0)` lists the
stretches that nearly do, and `closed` joins the ends, as in [A Dancer in Two Sheets](chain_paper_dancer.md#find-a-turn-that-comes-back). The numbers in
`dance("05_07", 78, 220)` are one of them.

## Type in it

Each letter in this field is one pose further into a dance than the letter before it. Click at the start of a line and hold down the
full stop:

<iframe title="Type in the Dancing Card font" src="../assets/figures/font-dancing-card.html" loading="lazy" sandbox="allow-scripts allow-downloads" style="width:100%;height:370px;display:block;border:0"></iframe>

There is no program behind the field. It is a font, and *Save the font* gives you the file. This box draws every letter in twenty poses and writes the rule that
picks one:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_dancing_letters/font.png" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" wait="3" timeout="300" padding="12" embed=true name="dancing-letters-font" alt="A text field with three lines of card letters on a sandy floor: twelve red Hs, each in a slightly different pose, then every letter, then takes a step"}
// A font in which every letter you type is one pose further into a dance.
import afield.animation.mocap.*
import afield.geometry.conformal.*
import afield.io.mocap.Bvh

:::fold the dances, and a letter with pins through it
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

:::endfold

val wall = hexColor("#f7ead0")
val ground = hexColor("#ecd3a4")
val shade = vec(0.35, 0.2, 0.1, 0.28)
val inks = ["#e8452c", "#1f5fbf", "#c98a12", "#2a8c62", "#d9578f", "#2b2a4c"].map { hexColor(it) }
fun FLine.inked(ink: Vec4) = apply {
    filled = true
    stroked = false
    color = ink
}

val balance = dances[3]
val poses = 20 // two and a half seconds, eight poses to the second
val keys = ('A'..'Z') + "!?& ".toList()
val scale = 5.6 // glyphs are a thousand units to the type size, and a letter of ours is a hundred tall
val cell = 92 * scale

fun List<FLine>.scaled() = map { it * scale }

// A piece of wall and floor, a little wide so that the pieces join.
val paper = [
    fline { rect(0, -138, 99, 180) }.inked(wall),
    fline { rect(0, -10, 99, 52) }.inked(ground),
].scaled()

val dancing = makeFont("Dancing Card", colour = true, tolerance = 2.0) {
    ascent = 138 * scale
    descent = 42 * scale

    // Every key in every pose: a shadow, and the card.
    val cards = keys.associateWith { key ->
        if (key == ' ') return@associateWith List(poses) { [FLine(), FLine()] }
        val letter = Letter(key)
        letter.follow(balance, 0.0)
        letter.x = 46.0
        letter.fine = 1.0 // fewer points make a smaller font
        List(poses) { k ->
            val card = letter.posed(k * balance.size / 30.0 / poses, rounds = 60)
            val shadow = card.transform { p -> vec(p.x - 0.35 * p.y, -0.26 * p.y, 0) }
            [shadow.inked(shade), card.inked(inks[key.code % inks.size])].scaled()
        }
    }

    // A letter lays the floor for the letter after it. The first one in a line lays its own as well.
    val next = paper.map { it + vec(cell, 0) }
    fun first(key: Char, shown: Char) =
        glyph(key, paper + next + cards.getValue(shown)[0], cell, plain = cards.getValue(shown)[0][1])
    fun later(key: Char, k: Int) =
        glyph("$key $k", next + cards.getValue(key)[k], cell, plain = cards.getValue(key)[k][1])

    // A full stop is a step nobody sees: no width and no ink.
    val large = keys.map { first(it, it) }.reduce { a, b -> a or b } or glyph('.', paper, 0, plain = FLine())
    val small = ('a'..'z').map { first(it, it.uppercaseChar()) }.reduce { a, b -> a or b }
    val pose = List(poses) { k -> keys.map { later(it, k) }.reduce { a, b -> a or b } or blank("step $k") }

    step("each letter one pose further") {
        fun GlyphClass.leadsTo(k: Int) {
            large becomes pose[k % poses] after this
            small becomes pose[k % poses][0..25] after this
        }
        (large or small).leadsTo(1)
        for (k in 0 until poses) pose[k].leadsTo(k + 1)
    }
}
showFigure(
    typeTester(dancing to "HHHHHHHHHHHH\nevery letter\ntakes a step", size = 90, lineHeight = 1.0),
    channel = "type here",
    width = 680,
    height = 350,
)
dancing.save("dancing-card.ttf")
println(dancing)
```

The rule says that a letter after a letter in pose 3 is in pose 4. It runs along the line, the same way the cells of
[marbled paper](chain_marbled_alphabet.md#a-first-sheet) do. A full stop counts as a step too, but has no width and no ink. So every one
you type at the start of a line moves the whole line on by one pose, and holding the key down plays the dance. Backspace plays it in reverse.

HHHHHHHHHH is a strip of film.

- **Another dance.** Change `dances[3]` to one of the others. They are twice as long, so raise `poses` to 40 to keep the pace, and expect a
  file twice the size.
- **More characters.** Add them to `keys`. The capitals stand in for small letters here to save space.

## Where to go next

- Open the [dancing letters starting point](agent_transcripts.md#dancing_letters) for every box on this page.
- [A sheet held by pins](imaging_examples.md#a-sheet-held-by-pins) does this to a painting, on the GPU.
- [Making a font](typography_examples.md#making-a-font) explains glyphs, steps and rules.
- [A Dancer in Two Sheets](chain_paper_dancer.md) prints the same dancer on paper, and [A Dancer Combs the Ink](chain_danced_marbling.md) marbles
  with her.
- Things to try: pin a drawing of your own in place of a letter; put pins at the knees and elbows; give the word to two dancers and
  have them meet in the middle.

The motion comes from [mocap.cs.cmu.edu](http://mocap.cs.cmu.edu). The database was created with funding from NSF EIA-0196217.
