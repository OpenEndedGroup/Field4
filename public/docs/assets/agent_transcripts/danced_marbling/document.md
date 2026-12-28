# Field Document: danced_marbling

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 6 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. watch it being made

<!-- field-box id="danced_marbling_film" index="0" -->

```edn [field-box id="danced_marbling_film" role="properties"]
{"id" "danced_marbling_film" "index" 0 "name" "watch it being made" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "watch it being made" "_tombstone" false "frame" #afield/rect [2660.0 60.0 260.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "danced_marbling_film_code_.kt" "lines" 99 "characters" 4403 "sha256" "8922ce9d773880f3be1818c4f8bb38029ee0cecec7fd158d57df6845bfefe8e3"}]}
```

```kotlin [field-property box="danced_marbling_film" name="code" path="danced_marbling_film_code_.kt"]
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
    return between(pose / 30 * 30, pose, 720, samples = 2, seconds[pose / 30])
}

// the dancer at one pose, white with a dark edge
fun dancer(pose: Int, strength: Double): List<FLine> {
    fun at(name: String) = onPaper(poses[pose].getValue(name)) * (720 / width)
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
    return figure(vec(0.03, 0.04, 0.08, strength), 11.0, 12.0) + figure(vec(1, 1, 1, strength), 5.2, 8.8)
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
```

## 2. the floor is the bath

<!-- field-box id="danced_marbling_floor" index="1" -->

```edn [field-box id="danced_marbling_floor" role="properties"]
{"id" "danced_marbling_floor" "index" 1 "name" "the floor is the bath" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "the floor is the bath" "_tombstone" false "frame" #afield/rect [2760.0 1100.0 260.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "danced_marbling_floor_code_.kt" "lines" 109 "characters" 5169 "sha256" "2fcbe50649e356010ddaba30fc272e0fa1b43630bbe5f0b243de03834ab1b6f7"}]}
```

```kotlin [field-property box="danced_marbling_floor" name="code" path="danced_marbling_floor_code_.kt"]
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
```

## 3. a sheet of the dance

<!-- field-box id="danced_marbling_sheet" index="2" -->

```edn [field-box id="danced_marbling_sheet" role="properties"]
{"id" "danced_marbling_sheet" "index" 2 "name" "a sheet of the dance" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a sheet of the dance" "_tombstone" false "frame" #afield/rect [60.0 60.0 260.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "danced_marbling_sheet_code_.kt" "lines" 43 "characters" 2185 "sha256" "beba8c753df6aa2be99c3e95064cb1117a55413b7292fa75c7c0264915961c26"}]}
```

```kotlin [field-property box="danced_marbling_sheet" name="code" path="danced_marbling_sheet_code_.kt"]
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
```

## 4. four more sheets

<!-- field-box id="danced_marbling_grid" index="3" -->

```edn [field-box id="danced_marbling_grid" role="properties"]
{"id" "danced_marbling_grid" "index" 3 "name" "four more sheets" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "four more sheets" "_tombstone" false "frame" #afield/rect [60.0 1100.0 260.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "danced_marbling_grid_code_.kt" "lines" 67 "characters" 3339 "sha256" "545ce27daa602038efac0db4fc5fc16a2647138b2c2cc808c304f1b76a14bb11"}]}
```

```kotlin [field-property box="danced_marbling_grid" name="code" path="danced_marbling_grid_code_.kt"]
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

watchdog = 120 // four sheets take a few seconds each, longer on a busy machine

showImgGrid(
    "a dance across the floor" to danced("05_14", jade).raster(885),
    "one that stays put" to danced("05_18", rose, drip = 4).raster(885),
    "a stick as wide as an arm" to danced("05_07", day, stick = 80).raster(885),
    "clean hands" to danced("05_07", dripping = false).raster(885),
    columns = 2,
    cellSide = 885,
)
```

## 5. junctions hold the stick

<!-- field-box id="danced_marbling_junctions" index="4" -->

```edn [field-box id="danced_marbling_junctions" role="properties"]
{"id" "danced_marbling_junctions" "index" 4 "name" "junctions hold the stick" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "junctions hold the stick" "_tombstone" false "frame" #afield/rect [1460.0 1100.0 260.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "danced_marbling_junctions_code_.kt" "lines" 67 "characters" 3404 "sha256" "2ed9e597f0ba977a32f4a21d20e9dfedbe833dcfd88515eb8266a426ed811f93"}]}
```

```kotlin [field-property box="danced_marbling_junctions" name="code" path="danced_marbling_junctions_code_.kt"]
import afield.animation.mocap.*
import afield.geometry.marbling.*
import afield.io.mocap.Bvh
import afield.media.image.*

watchdog = 120 // on a busy machine a sheet can pass the usual 30 seconds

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

// a tree with five leaves has three junctions, and it moves them so that its branches stay short
val leaves = ["LeftHandIndex1_end", "RightHandIndex1_end", "Head_end", "LeftToeBase", "RightToeBase"]
val tree = MotionTree<String>()
val sheet =
    danced("05_07", day) { pose ->
        tree.update(pose.filterKeys { it in leaves }, dt = 1 / 30.0).trackedPoints()
    }
showImg(sheet.raster(1800), maxSide = 1800)
```

## 6. change one thing

<!-- field-box id="danced_marbling_controls" index="5" -->

```edn [field-box id="danced_marbling_controls" role="properties"]
{"id" "danced_marbling_controls" "index" 5 "name" "change one thing" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "change one thing" "_tombstone" false "frame" #afield/rect [1360.0 60.0 260.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "danced_marbling_controls_code_.kt" "lines" 94 "characters" 3833 "sha256" "dc8b26dc7534a79f8784fcc0bd1b2488a79721480849e7d897f1305a431bdade"}]}
```

```kotlin [field-property box="danced_marbling_controls" name="code" path="danced_marbling_controls_code_.kt"]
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
```

