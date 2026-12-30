# Field Document: dancing_letters

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. joints and pins

<!-- field-box id="dancing_pins" index="0" -->

### Narrative

From `code`

Six joints of a dancer, and the letter they are pinned to, at seven moments of a dance.

```edn [field-box id="dancing_pins" role="properties"]
{"id" "dancing_pins" "index" 0 "name" "joints and pins" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "joints and pins" "_tombstone" false "frame" #afield/rect [60.0 1060.0 260.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dancing_pins_code_.kt" "lines" 187 "characters" 7708 "sha256" "4446c1024d7dc1168c8859bcaed7989129e73e23adda35b6af5a319e54a38129"}]}
```

```kotlin [field-property box="dancing_pins" name="code" path="dancing_pins_code_.kt"]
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
```

## 2. a font that dances

<!-- field-box id="dancing_font" index="1" -->

### Narrative

From `code`

A font in which every letter you type is one pose further into a dance.

```edn [field-box id="dancing_font" role="properties"]
{"id" "dancing_font" "index" 1 "name" "a font that dances" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a font that dances" "_tombstone" false "frame" #afield/rect [1260.0 1060.0 260.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dancing_font_code_.kt" "lines" 205 "characters" 8876 "sha256" "72e657609267340d219bfcab55d4736e64ed034b53c10a1622ca4ba09aec93a8"}]}
```

```kotlin [field-property box="dancing_font" name="code" path="dancing_font_code_.kt"]
// A font in which every letter you type is one pose further into a dance.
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

## 3. a letter of card

<!-- field-box id="dancing_card" index="2" -->

### Narrative

From `code`

The letter R as a sheet of triangles, flat and then bent by five pins.

```edn [field-box id="dancing_card" role="properties"]
{"id" "dancing_card" "index" 2 "name" "a letter of card" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a letter of card" "_tombstone" false "frame" #afield/rect [1260.0 60.0 260.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dancing_card_code_.kt" "lines" 51 "characters" 1624 "sha256" "1b9ec17aeec545ce98b5d5264b6e4a60c410f177522081cff9d9c588cf6515cd"}]}
```

```kotlin [field-property box="dancing_card" name="code" path="dancing_card_code_.kt"]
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

## 4. a word that dances

<!-- field-box id="dancing_word" index="3" -->

### Narrative

From `code`

A word whose letters are cut out of card and pinned to dancers.

```edn [field-box id="dancing_word" role="properties"]
{"id" "dancing_word" "index" 3 "name" "a word that dances" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a word that dances" "_tombstone" false "frame" #afield/rect [60.0 60.0 260.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dancing_word_code_.kt" "lines" 249 "characters" 9665 "sha256" "8b03228de29c0e79daafe78f471895c4a0b92aa61a01494e01b490a8c4420118"}]}
```

```kotlin [field-property box="dancing_word" name="code" path="dancing_word_code_.kt"]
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
```

