# A Dancer Combs the Ink

A dancer crosses a tray of ink. Each foot that lands drips colour for as long as it stays down,
and the two hands pull a stick through whatever is floating there. Ten seconds later there is a sheet of
marbled paper with the whole dance in it.

<video controls playsinline preload="metadata" style="max-width:100%;height:auto" aria-label="A white stick figure dances from left to right over dark blue paper. Rings open under each foot, red and gold ink trails from the hands, and the finished marbled sheet is left at the end" src="assets/chain_danced_marbling/film.mp4"></video>

The dance is a [motion capture recording](motion_recordings.md#living-motion-trees), ten seconds of a
modern dancer from Carnegie Mellon's library. The ink is Field's [marbling bath](marbling.md), where every
drop and stroke is an exact map of the plane. You can swap the dance, the inks or the stick and pull
another sheet.

## Pull a sheet

This box makes the finished paper. The lines at the top are the ones to change:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_danced_marbling/sheet.png" wait="3.0" capture="box" open-outputs="true" timeout="600" padding="12" scale="2" embed=true name="danced-marbling-sheet" alt="A sheet of marbled paper on dark blue. Nests of cream and teal rings stand in a row along the bottom, squeezed into ovals on the left and widening to two great discs on the right. Above them red and gold ink runs from left to right in zigzags, then long feathered sweeps, then two small curls, and pale blue lines ripple around all of it"}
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

You can read the dance off the paper. Along the bottom, each nest of rings is one footfall, cream for the
left foot and teal for the right. A foot drips at a steady rate, so counting rings tells you how long it stood
there: the two big discs on the right are the finish, where the dancer comes to rest on both feet. New ink pushes old
ink aside, so the early steps on the left have been squeezed into ovals by the ones that followed.

Above them are the hands, gold for the left and red for the right. The zigzag at the start is the arms swinging
through the first steps. The long feathers in the middle come from an arabesque and the turn after it, when both arms
sweep wide. The pale level lines are there to be disturbed. They show how far each movement reached.

`footfalls` finds the landings. Give it a list of poses, the names of the feet and the time between poses:

- `fall.start` and `fall.end` are the first pose with the foot down and the first after it leaves.
- `fall.at` is where it stood.
- `near` and `still` set how close to the floor and how nearly still counts as landed. They are
  fractions of the dancer's height, so they work for any recording in any unit.

## Change one thing

With the box above as a function, each of these sheets differs from it by an argument or two:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_danced_marbling/grid.png" wait="3.0" capture="box" open-outputs="true" timeout="600" padding="12" scale="2" embed=true name="danced-marbling-grid" alt="Four marbled sheets. On dark green, a row of small separate ring nests under a looping pink thread like handwriting. On rose paper, wide crimson and plum rings under a tangle of teal and orange. On cream, the hands' red and gold drawn into broad smooth sweeps. On dark blue, no hand colours at all, only the level lines and the rings bent by the stick"}
:::fold imports, the inks, and the sheet from above as a function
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
:::endfold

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

- **The dance.** 05_14 crosses the floor in an even stride, and its hands write a line you could almost read.
  05_18 keeps one foot planted for its first ten seconds, so the rings pile up and the ink above them tangles.
- **The stick.** `stick = 80` moves everything within reach, and the fine curls smooth out into broad sweeps.
- **The ink on the hands.** With `dripping = false` the hands are clean. They only stir what is already there.

The next box puts those choices on keys and sliders. Try **05_18** in **rose**, then drag
**drip every** up to 6:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_danced_marbling/controls.png" wait="3.0" capture="box" open-outputs="true" timeout="600" padding="12" embed=true name="danced-marbling-controls" alt="Two rows of keys, one for the four dances and one for the four sets of inks, over two sliders and a button, with the marbled sheet they made underneath"}
:::fold imports, the inks, and the sheet from above as a function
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
:::endfold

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

## Junctions in place of hands

A [living motion tree](motion_recordings.md#living-motion-trees) joins the dancer's hands, feet and head by the
shortest network of branches it can find. Five leaves need three junctions, which float somewhere
inside the body and move with all of it at once. Let those three hold the stick:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_danced_marbling/junctions.png" wait="3.0" capture="box" open-outputs="true" timeout="600" padding="12" scale="2" embed=true name="danced-marbling-junctions" alt="The same dance on cream paper with dark blue and teal rings below. Braided streams of red and gold flow across the middle, tangled on the left and thinning out to the right, swelling and pinching as they go"}
:::fold imports, the inks, and the sheet from above as a function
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
:::endfold

// a tree with five leaves has three junctions, and it moves them so that its branches stay short
val leaves = ["LeftHandIndex1_end", "RightHandIndex1_end", "Head_end", "LeftToeBase", "RightToeBase"]
val tree = MotionTree<String>()
val sheet =
    danced("05_07", day) { pose ->
        tree.update(pose.filterKeys { it in leaves }, dt = 1 / 30.0).trackedPoints()
    }
showImg(sheet.raster(1800), maxSide = 1800)
```

The footfalls are the same as in the first sheet. Above them the zigzags and feathers have gone, and the ink runs
in streams that swell where the body folds and thin out where it opens. The junctions keep their identities from pose to
pose, so each one leaves a stroke of its own.

## Film it being made

A bath can start from a photograph as well as from clear water, so it can start from a picture of itself. This box
keeps a fine picture for every second of the dance, and a frame only has to add the drops and strokes that came
after the last one. Run it and the dance keeps time while the picture jumps along at a few frames a second.
Recorded frame by frame, it is the film at the top of the page:

```diffstatic_runner {data-lang=kotlin video="assets/chain_danced_marbling/film.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="12.4" fps="30" timeout="3000" w="740" padding="0" embed=false name="danced-marbling-film" alt="A white stick figure dances from left to right over dark blue paper ruled with fine level lines. Rings of cream and teal open under each foot as it lands, red and gold streaks trail from the hands and bend every line they pass, one leg swings up over the head in an arabesque, and at the end the dancer fades and leaves the marbled sheet"}
:::fold imports and the sheet from above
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
:::endfold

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

Working from pictures blurs the ink very slightly each second. The box at the top of the page goes back
through every stroke for each pixel, so use that one for a print.

## The floor is the bath

So far the paper has stood upright behind the dancer. Lay it on the floor and the feet drip where they really
land, while the hands comb the ink directly below them. This is another take, a pirouette. The two hands go
round, and so does the ink. This box keeps its pictures every half second, since the paper is larger:

```diffstatic_runner {data-lang=kotlin video="assets/chain_danced_marbling/floor.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="11.3" fps="30" timeout="3000" w="900" padding="0" embed=true name="danced-marbling-floor" alt="A white stick figure stands on a square of dark blue paper seen in perspective while the camera drifts round. It turns on one leg, and the red and gold ink under its hands is stirred into a wheel over the cream and teal rings its feet have left"}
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

Drag **walk round** to move the camera while the dance plays. The flat sheet is a picture, and
`findHomography` finds the map that puts its four corners where the camera sees them, as in
[a sheet on a table](marbling.md#a-sheet-on-a-table). The dark line on the paper is the dancer's shadow,
straight below, and the stick is at the ends of its arms.

## Your own dance

- **Your own recording.** Change the path to any `.bvh` file. Print `dance.joints.map { it.name }` to see
  what its hands and feet are called.
- **A generated dance.** For a [motion recording](motion_recordings.md#open-a-recording), collect
  `clip.sample(time).frame.executed.trackedPoints(clip.skeleton)` at thirty times a second.
  The list goes into `footfalls` as it is.
- **For a pen plotter.** `bath.outlines()` gives each edge as a stroke, with no two crossing. See
  [marbling for a pen plotter](marbling.md#for-a-pen-plotter).

## Where to go next

- Open the [danced marbling starting point](agent_transcripts.md#danced_marbling) for every box on this page.
- [Marbling with Lines](marbling.md) has combs, swirls, words and photographs to put in the bath before the
  dancer arrives.
- [A Dancer in Two Sheets](chain_paper_dancer.md) prints six moments of the same dances on one page, and a striped sheet that
  makes them move.
- [Living motion trees](motion_recordings.md#living-motion-trees) turns the same dances into drawings of their own.
- [A Creature's Footfalls, Heard](chain_creature_footfalls.md) takes the landings of a simulated creature and plays them
  as drums.
- [A Tracked Body, Measured and Heard](chain_tracked_body.md) gets a moving body out of a film.

The motion comes from [mocap.cs.cmu.edu](http://mocap.cs.cmu.edu). The database was created with funding from NSF EIA-0196217.
