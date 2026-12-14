@file:afield.runtime.completion.CompletionCategory("Simulation")

/**
 * Film language for camera figures: a standing figure to photograph, and [nameShot], which says what a
 * camera's picture of it would be called on a film set.
 *
 * A shot is named by two things. Its *size* says how much of the person the frame holds, and is read
 * from where the bottom edge of the frame cuts the body: below the feet it is a wide or full shot, at the
 * thighs a medium wide, at the waist a medium shot, across the chest a medium close-up, at the shoulders
 * a close-up, and above the chin an extreme close-up. Its *angle* says where the camera stands relative
 * to the subject's eyes: level with them, above (high angle, and straight down a bird's eye), below (low
 * angle, and from the ground a worm's eye), and whether the horizon is tilted (a Dutch angle).
 *
 *     import afield.simulation.optics.*
 *
 *     val figure = ShotFigure.standing()
 *     val camera = SensorCamera(y = 1.6, z = -2.0, lookY = 1.3, lookZ = 0.0, sensorDistance = 1.4)
 *     println(nameShot(camera, figure))   // medium shot, eye level
 *
 * [nameShot] projects the figure's [BodyLandmark]s through the camera and hands their heights in the
 * frame to [shotSizeInFrame], which needs nothing but those heights. A pose detector that finds the
 * same landmarks in a film still can call [shotSizeInFrame] directly.
 */

package afield.simulation.optics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/** The points of a body a shot is named by, from the feet up. */
enum class BodyLandmark(
    /** Where the landmark sits on a standing body, as a fraction of its height: `0` the soles, `1` the top of the head. */
    val heightFraction: Double,
) {
    Feet(0.0), Knees(0.28), Waist(0.58), Shoulders(0.82), Chin(0.87), Eyes(0.935), HeadTop(1.0)
}

/** How much of a person the frame holds, widest first. */
enum class ShotSize(
    /** The name a script or a shot list uses. */
    val label: String,
) {
    /** The person is a small part of a large view: less than a fifth of the frame's height. */
    ExtremeWide("extreme wide shot"),

    /** The whole body with plenty of the place around it: under 45% of the frame's height. */
    Wide("wide shot"),

    /** The whole body, head to feet, filling most of the frame's height. */
    Full("full shot"),

    /** The frame cuts across the legs, at the knees or thighs. Also called a medium long shot, or an American shot. */
    MediumWide("medium wide shot"),

    /** The frame cuts at the waist. */
    Medium("medium shot"),

    /** The frame cuts across the chest. */
    MediumCloseUp("medium close-up"),

    /** The head and the top of the shoulders. */
    CloseUp("close-up"),

    /** Part of the face: the frame cuts above the chin. */
    ExtremeCloseUp("extreme close-up"),
}

/** Where the camera is relative to the subject's eyes. */
enum class ShotAngle(
    /** The name a script or a shot list uses. */
    val label: String,
) {
    /** Straight down from above, 60° or more above the eyes. */
    BirdsEye("bird's-eye view"),

    /** Above the eyes, looking down. */
    High("high angle"),

    /** Within 10° of the eyes' height. */
    EyeLevel("eye level"),

    /** Below the eyes, looking up. */
    Low("low angle"),

    /** From the ground, 60° or more below the eyes. */
    WormsEye("worm's-eye view"),
}

/**
 * What [nameShot] calls a picture: its [size], its [angle], and whether it is [dutch], with the
 * measurements they were read from.
 *
 * @param elevation degrees from the subject's eyes up to the camera: positive above, negative below.
 * @param roll the camera's roll in degrees, the tilt of the horizon.
 * @param cut where the bottom of the frame crosses the body, as a [BodyLandmark.heightFraction]: below
 * `0` the feet are in the frame.
 */
data class ShotName(
    val size: ShotSize,
    val angle: ShotAngle,
    val dutch: Boolean,
    val elevation: Double,
    val roll: Double,
    val cut: Double,
) {
    /** For example `medium close-up, low angle, Dutch`. */
    override fun toString(): String = size.label + ", " + angle.label + if (dutch) ", Dutch" else ""
}

/**
 * A person to photograph: where each [BodyLandmark] is in the world, as `[x, y, z]`, and the spheres the
 * figure is drawn with in an [OpticsScene].
 */
class ShotFigure(
    val landmarks: Map<BodyLandmark, DoubleArray>,
    val spheres: List<OpticsSphere>,
) {
    /** The figure standing on the checkerboard among [props], as a scene for [SensorCamera.render]. */
    fun scene(props: List<OpticsSphere> = emptyList(), floorHalfSize: Double = 40.0): OpticsScene =
        OpticsScene(spheres + props, floorHalfSize = floorHalfSize)

    companion object {
        /**
         * A figure [height] tall standing at ([x], [z]) on the floor, facing [facing] degrees from `-z`
         * (towards a camera on the `-z` side, where every [SensorCamera] starts), built from spheres
         * strung along its bones: a pale face with dark eyes and hair, a blue shirt, grey trousers.
         */
        fun standing(x: Double = 0.0, z: Double = 0.0, height: Double = 1.75, facing: Double = 0.0): ShotFigure {
            val turn = facing * PI / 180
            // Body coordinates: a sideways, b up (fraction of height), c forward (towards -z when facing 0).
            fun at(a: Double, b: Double, c: Double = 0.0): DoubleArray {
                val ax = a * height; val cz = c * height
                return doubleArrayOf(x + ax * cos(turn) - cz * sin(turn), b * height, z - ax * sin(turn) - cz * cos(turn))
            }
            val skin = doubleArrayOf(0.93, 0.78, 0.66)
            val shirt = doubleArrayOf(0.2, 0.36, 0.75)
            val trousers = doubleArrayOf(0.35, 0.35, 0.38)
            val shoes = doubleArrayOf(0.1, 0.08, 0.07)
            val spheres = mutableListOf<OpticsSphere>()
            fun ball(p: DoubleArray, radius: Double, c: DoubleArray) {
                spheres += OpticsSphere(p[0], p[1], p[2], radius * height, c[0], c[1], c[2])
            }
            // A bone: spheres from p to q, overlapping so the limb reads as one piece.
            fun bone(p: DoubleArray, q: DoubleArray, radius: Double, c: DoubleArray) {
                val length = hypot(hypot(q[0] - p[0], q[1] - p[1]), q[2] - p[2])
                val n = max(1, ceil(length / (radius * height * 0.9)).toInt())
                for (k in 0..n) {
                    val t = k.toDouble() / n
                    ball(DoubleArray(3) { p[it] + t * (q[it] - p[it]) }, radius, c)
                }
            }
            for (side in [-1.0, 1.0]) {
                bone(at(side * 0.06, 0.035, 0.03), at(side * 0.06, 0.035, -0.02), 0.03, shoes)
                bone(at(side * 0.06, 0.05), at(side * 0.06, BodyLandmark.Knees.heightFraction), 0.034, trousers)
                bone(at(side * 0.06, BodyLandmark.Knees.heightFraction), at(side * 0.055, 0.5), 0.042, trousers)
                bone(at(side * 0.12, 0.8), at(side * 0.14, 0.63), 0.03, shirt)
                bone(at(side * 0.14, 0.63), at(side * 0.15, 0.47), 0.026, skin)
            }
            bone(at(0.0, 0.5), at(0.0, 0.56), 0.075, trousers)
            bone(at(0.0, 0.6), at(0.0, 0.77), 0.08, shirt)
            bone(at(-0.08, 0.79), at(0.08, 0.79), 0.04, shirt)
            bone(at(0.0, 0.8), at(0.0, 0.86), 0.03, skin)
            ball(at(0.0, 0.935), 0.065, skin)
            // Hair: a dark ball set back and up, so the face shows in front of it.
            ball(at(0.0, 0.95, -0.02), 0.062, doubleArrayOf(0.22, 0.14, 0.08))
            for (side in [-1.0, 1.0]) ball(at(side * 0.022, 0.945, 0.058), 0.011, doubleArrayOf(0.05, 0.05, 0.08))
            // The landmarks lie on the body's centre line.
            val landmarks = BodyLandmark.entries.associateWith { at(0.0, it.heightFraction, 0.0) }
            return ShotFigure(landmarks, spheres)
        }
    }
}

/**
 * The shot size of a frame from the heights of the body's landmarks in it: each a fraction of the
 * frame's height, `0` at the bottom edge and `1` at the top (pixel rows from the top of an image of
 * height `h` become `1 - row / h`). A landmark outside the frame has a height below `0` or above `1`.
 *
 * With the feet in the frame the shot is wide or full, by how much of the frame's height the body takes
 * up; otherwise it is named by where the bottom edge crosses the body. Returns `null` when the eyes are
 * not in the frame, since then there is no subject to name the shot by.
 */
fun shotSizeInFrame(heights: Map<BodyLandmark, Double>): ShotSize? {
    val eyes = heights[BodyLandmark.Eyes] ?: return null
    if (eyes < 0.0 || eyes > 1.0) return null
    val cut = frameCut(heights) ?: return null
    if (cut < 0.0) {
        val span = (heights[BodyLandmark.HeadTop] ?: return null) - (heights[BodyLandmark.Feet] ?: return null)
        return when {
            span < 0.2 -> ShotSize.ExtremeWide
            span < 0.45 -> ShotSize.Wide
            else -> ShotSize.Full
        }
    }
    return when {
        cut < 0.43 -> ShotSize.MediumWide
        cut < 0.71 -> ShotSize.Medium
        cut < 0.8 -> ShotSize.MediumCloseUp
        cut < BodyLandmark.Chin.heightFraction -> ShotSize.CloseUp
        else -> ShotSize.ExtremeCloseUp
    }
}

/**
 * Where the bottom edge of the frame crosses the body, as a [BodyLandmark.heightFraction]: the first
 * pair of landmarks, from the feet up, with one below the edge and the next in the frame, interpolated
 * between them. `-1` when the feet are in the frame, `null` when a landmark is missing.
 */
fun frameCut(heights: Map<BodyLandmark, Double>): Double? {
    val order = BodyLandmark.entries
    val h = order.map { heights[it] ?: return null }
    if (h[0] >= 0.0) return -1.0
    for (k in 0 until order.size - 1) {
        if (h[k] < 0.0 && h[k + 1] >= 0.0) {
            val t = -h[k] / (h[k + 1] - h[k])
            return order[k].heightFraction + t * (order[k + 1].heightFraction - order[k].heightFraction)
        }
    }
    return 1.0
}

/** The shot angle for a camera [elevation] degrees above (negative: below) the subject's eyes. */
fun shotAngle(elevation: Double): ShotAngle = when {
    elevation >= 60.0 -> ShotAngle.BirdsEye
    elevation >= 10.0 -> ShotAngle.High
    elevation > -10.0 -> ShotAngle.EyeLevel
    elevation > -60.0 -> ShotAngle.Low
    else -> ShotAngle.WormsEye
}

/**
 * What [camera]'s picture of [figure] is called: its shot size, its angle and whether it is a Dutch
 * angle (a roll of [dutchRoll] degrees or more).
 *
 * The size comes from projecting each landmark through the camera with its roll taken out, so tilting
 * the horizon does not change it, and reading their heights in the frame with [shotSizeInFrame]; the
 * angle from the camera's elevation seen from the eyes. Returns `null` when the eyes are behind the
 * camera or outside the frame.
 */
fun nameShot(camera: SensorCamera, figure: ShotFigure, dutchRoll: Double = 5.0): ShotName? {
    val level = SensorCamera(
        camera.x, camera.y, camera.z, camera.lookX, camera.lookY, camera.lookZ,
        camera.sensorWidth, camera.sensorHeight, camera.sensorDistance,
    )
    val heights = HashMap<BodyLandmark, Double>()
    for ((mark, p) in figure.landmarks) {
        val c = level.toCamera(p[0], p[1], p[2])
        if (c[2] <= 1e-9) {
            if (mark == BodyLandmark.Eyes) return null
            // Behind the camera: certainly not in the frame, below it if it is below the camera.
            heights[mark] = if (p[1] < camera.y) -1e6 else 1e6
            continue
        }
        if (mark == BodyLandmark.Eyes && abs(c[0] / c[2] * level.sensorDistance) > level.sensorWidth / 2) return null
        heights[mark] = 0.5 + c[1] / c[2] * level.sensorDistance / level.sensorHeight
    }
    val size = shotSizeInFrame(heights) ?: return null
    val eyes = figure.landmarks[BodyLandmark.Eyes] ?: return null
    val elevation = atan2(camera.y - eyes[1], hypot(camera.x - eyes[0], camera.z - eyes[2])) * 180 / PI
    return ShotName(size, shotAngle(elevation), abs(camera.rollDegrees) >= dutchRoll, elevation, camera.rollDegrees, frameCut(heights)!!)
}

/**
 * The [BodyLandmark] heights [shotSizeInFrame] needs, from one person's 33 MediaPipe pose landmarks
 * (as `fieldcv.Pose` reports them), each `[x, y, ...]` with `y` running from `0` at the top of the image
 * to `1` at the bottom, and beyond either edge for a joint outside the frame.
 *
 * MediaPipe has no chin or top of the head, so they are placed from the eyes and the mouth by the
 * standing proportions of [BodyLandmark.heightFraction]. The waist is the hips, and the feet the lowest
 * of the heels and toes.
 */
fun poseLandmarkHeights(pose: List<DoubleArray>): Map<BodyLandmark, Double> {
    require(pose.size >= 33) { "MediaPipe pose has 33 landmarks, got ${pose.size}" }
    fun up(vararg i: Int) = 1.0 - i.sumOf { pose[it][1] } / i.size
    val eyes = up(2, 5)
    val mouth = up(9, 10)
    val face = eyes - mouth
    return mapOf(
        BodyLandmark.HeadTop to eyes + 1.45 * face,
        BodyLandmark.Eyes to eyes,
        BodyLandmark.Chin to mouth - 0.45 * face,
        BodyLandmark.Shoulders to up(11, 12),
        BodyLandmark.Waist to up(23, 24),
        BodyLandmark.Knees to up(25, 26),
        BodyLandmark.Feet to [29, 30, 31, 32].minOf { 1.0 - pose[it][1] },
    )
}

/**
 * What [nameFrame] calls one person in a film still: the shot [size], where the frame [cut]s the body,
 * and an estimate of the camera's [elevation] above the eyes with the [angle] it names, or `null`s when
 * there is no 3D pose to estimate it from.
 */
data class FrameName(
    val size: ShotSize,
    val cut: Double,
    val elevation: Double?,
    val angle: ShotAngle?,
    /** The edges of the frame the person touches or runs past ([frameEdges]). */
    val edges: Set<FrameEdge> = emptySet(),
    /** True when the [cut] was extrapolated past an occluder ([occludedHeights]) rather than read at the frame's edge. */
    val occluded: Boolean = false,
    /** True when [nameFramePeople] passed over a larger figure cut by a side edge to name this one. */
    val overShoulder: Boolean = false,
) {
    /** For example `medium shot, eye level`, or just the size when there is no angle. */
    override fun toString(): String = size.label + (angle?.let { ", " + it.label } ?: "")
}

/**
 * Names the shot a film still makes of one person, from that person's MediaPipe pose: [pose] the 33
 * image landmarks (`y` from `0` at the top to `1` at the bottom, as `fieldcv.Pose` reports them) and,
 * when given, [world] the same 33 in metres about the hips (`world_poses`).
 *
 * The size is [shotSizeInFrame] of [poseLandmarkHeights], and needs nothing else. A still has no
 * camera position, so the angle is a guess from how the body leans towards the camera: the line from
 * the hips to the shoulders, in [world], tilted with its top towards the lens reads as a camera above
 * the person, tilted away as one below. It is right only for someone standing or sitting upright, and
 * MediaPipe's depth is the least reliable part of its answer, and on film stills this lean was right
 * about half the time; [shotAngleFromCues] reads the angle from the frame instead.
 *
 * With [visibility], MediaPipe's 33 guesses that each landmark is in view, the cut is kept between the
 * lowest landmark that is both visible and inside the frame and the landmark below it: MediaPipe
 * places the landmarks it cannot see, often well off the frame, and the interpolation would otherwise
 * trust them. A figure whose eyes are less than half visible is not named.
 *
 * With [visibility], a hidden joint is told apart from one the frame cuts off by where it is: one
 * outside the frame, or within a small margin of its bottom edge, is cut by the frame; one well
 * inside it is occluded, by a desk, a car, another actor. When the joints below the lowest visible
 * one are occluded, the cut is where the frame's bottom edge would cross a standing body of the
 * visible joints' scale ([occludedHeights]), not the occluder's top.
 *
 * The [edges] the person touches or runs past ([frameEdges], using [box], a detector's
 * `[x0, y0, x1, y1]` box as fractions of the frame, when there is one) are reported, and a forehead
 * the top edge cuts makes the shot at least a close-up: the frame is tighter than the head.
 *
 * Returns `null` when the eyes are outside the frame.
 */
fun nameFrame(
    pose: List<DoubleArray>,
    world: List<DoubleArray>? = null,
    visibility: List<Double>? = null,
    box: DoubleArray? = null,
): FrameName? {
    val heights = poseLandmarkHeights(pose)
    var size: ShotSize
    val cut: Double
    var occluded = false
    if (visibility == null) {
        size = shotSizeInFrame(heights) ?: return null
        cut = frameCut(heights) ?: return null
    } else {
        require(visibility.size >= 33) { "MediaPipe pose has 33 visibilities, got ${visibility.size}" }
        if (maxOf(visibility[2], visibility[5]) < 0.5) return null
        val eyes = heights.getValue(BodyLandmark.Eyes)
        if (eyes < 0.0 || eyes > 1.0) return null
        val seen = poseLandmarkVisibility(visibility)
        val hidden = occludedHeights(heights, seen)
        if (hidden != null) {
            occluded = true
            cut = frameCut(hidden) ?: return null
            size = sizeForCut(cut, hidden) ?: return null
        } else {
            val raw = frameCut(heights) ?: return null
            cut = if (raw < 0.0) raw else visibleCut(raw, heights, seen)
            size = sizeForCut(cut, heights) ?: return null
        }
    }
    val edges = frameEdges(pose, visibility, box)
    if (FrameEdge.Top in edges && size < ShotSize.CloseUp) size = ShotSize.CloseUp
    val elevation = world?.takeIf { it.size >= 33 }?.let { w ->
        fun mid(a: Int, b: Int, c: Int) = (w[a][c] + w[b][c]) / 2
        val upY = mid(11, 12, 1) - mid(23, 24, 1)
        val upZ = mid(11, 12, 2) - mid(23, 24, 2)
        atan2(-upZ, -upY) * 180 / PI
    }
    return FrameName(size, cut, elevation, elevation?.let { shotAngle(it) }, edges, occluded)
}

/** An edge of the frame. */
enum class FrameEdge { Left, Right, Top, Bottom }

/**
 * The edges of the frame one person touches or runs past, from their 33 MediaPipe [pose] landmarks
 * (`x` and `y` as fractions of the frame, `y` from the top) and, when given, a detector's [box]
 * `[x0, y0, x1, y1]` in the same units.
 *
 * A landmark beyond an edge is cut by it; with [visibility], a visible landmark within [margin] of an
 * edge touches it (a hidden one that close is as likely occluded). The top of the head is placed above
 * the eyes as [poseLandmarkHeights] does, so a forehead the frame cuts counts as [FrameEdge.Top]. A
 * box within [margin] of an edge touches it.
 */
fun frameEdges(
    pose: List<DoubleArray>,
    visibility: List<Double>? = null,
    box: DoubleArray? = null,
    margin: Double = 0.02,
): Set<FrameEdge> {
    require(pose.size >= 33) { "MediaPipe pose has 33 landmarks, got ${pose.size}" }
    val edges = HashSet<FrameEdge>()
    for ((i, p) in pose.withIndex()) {
        val near = if (visibility != null && visibility[i] >= 0.5) margin else 0.0
        if (p[0] < near) edges += FrameEdge.Left
        if (p[0] > 1 - near) edges += FrameEdge.Right
        if (p[1] < near) edges += FrameEdge.Top
        if (p[1] > 1 - near) edges += FrameEdge.Bottom
    }
    if (poseLandmarkHeights(pose).getValue(BodyLandmark.HeadTop) > 1.0) edges += FrameEdge.Top
    if (box != null && box.size >= 4) {
        if (box[0] <= margin) edges += FrameEdge.Left
        if (box[1] <= margin) edges += FrameEdge.Top
        if (box[2] >= 1 - margin) edges += FrameEdge.Right
        if (box[3] >= 1 - margin) edges += FrameEdge.Bottom
    }
    return edges
}

/**
 * [heights] with the joints hidden behind something in the frame put back where a standing body would
 * have them, or `null` when nothing is: the case [nameFrame] reads a cut from.
 *
 * The lowest landmark that is [visibility] one half or more and inside the frame is found. If it sits
 * more than [margin] above the bottom edge and the landmark under it is hidden but inside the frame
 * (above [margin] too), the body is occluded there, not cut by the frame. The visible feet, knees,
 * waist, shoulders and eyes inside the frame are then fitted with a straight line from
 * [BodyLandmark.heightFraction] to height in the frame, the standing proportions, and every landmark
 * below the lowest visible one is placed on that line. [frameCut] of the result is where the frame's
 * bottom edge would cross the body (below `0`: the feet would be in the frame). `null` too when fewer
 * than two visible landmarks, a tenth of the body apart, are there to fit.
 */
fun occludedHeights(
    heights: Map<BodyLandmark, Double>,
    visibility: Map<BodyLandmark, Double>,
    margin: Double = 0.05,
): Map<BodyLandmark, Double>? {
    val order = BodyLandmark.entries
    fun seen(m: BodyLandmark) = (visibility[m] ?: 0.0) >= 0.5 && (heights[m] ?: -1.0) in 0.0..1.0
    val low = order.indexOfFirst { seen(it) }
    if (low <= 0) return null
    val lowHeight = heights.getValue(order[low])
    val under = heights[order[low - 1]] ?: return null
    if (lowHeight <= margin || under <= margin || (visibility[order[low - 1]] ?: 0.0) >= 0.5) return null
    val fit = listOf(BodyLandmark.Feet, BodyLandmark.Knees, BodyLandmark.Waist, BodyLandmark.Shoulders, BodyLandmark.Eyes)
        .filter { seen(it) }
    if (fit.size < 2) return null
    val fs = fit.map { it.heightFraction }
    if (fs.max() - fs.min() < 0.1) return null
    val hs = fit.map { heights.getValue(it) }
    val mf = fs.average()
    val mh = hs.average()
    val slope = fs.indices.sumOf { (fs[it] - mf) * (hs[it] - mh) } / fs.sumOf { (it - mf) * (it - mf) }
    if (slope <= 0.0) return null
    return heights + (0 until low).associate { order[it] to mh + slope * (order[it].heightFraction - mf) }
}

/**
 * Names the shot a film still makes of the people in it, one [nameFrame] per person, largest first:
 * [poses] and [visibility] as `fieldcv.ShotPeople` reports them, with [boxes] a detector's box for each
 * when there is one.
 *
 * The largest person names the shot, unless the frame's left or right edge cuts them and a smaller
 * person cut by neither is in the frame: that is an over-the-shoulder shot, the near figure a shoulder
 * in the foreground, and the shot is named by the figure it frames ([FrameName.overShoulder]).
 * Returns `null` when no one can be named.
 */
fun nameFramePeople(
    poses: List<List<DoubleArray>>,
    visibility: List<List<Double>>? = null,
    boxes: List<DoubleArray?>? = null,
): FrameName? {
    val sides = setOf(FrameEdge.Left, FrameEdge.Right)
    val named = poses.indices.mapNotNull { k ->
        nameFrame(poses[k], visibility = visibility?.get(k), box = boxes?.getOrNull(k))
    }
    val first = named.firstOrNull() ?: return null
    if (first.edges.none { it in sides }) return first
    val framed = named.drop(1).firstOrNull { n -> n.edges.none { it in sides } } ?: return first
    return framed.copy(overShoulder = true)
}

/** The size [shotSizeInFrame] gives a [cut], with [heights] for the span when the feet are in frame. */
private fun sizeForCut(cut: Double, heights: Map<BodyLandmark, Double>): ShotSize? {
    if (cut < 0.0) return shotSizeInFrame(heights)
    return when {
        cut < 0.43 -> ShotSize.MediumWide
        cut < 0.71 -> ShotSize.Medium
        cut < 0.8 -> ShotSize.MediumCloseUp
        cut < BodyLandmark.Chin.heightFraction -> ShotSize.CloseUp
        else -> ShotSize.ExtremeCloseUp
    }
}

/**
 * MediaPipe's visibility of each [BodyLandmark], the larger of the pair it is made from (both eyes,
 * both knees, ...), from the 33 values `fieldcv` reports with a pose.
 */
fun poseLandmarkVisibility(visibility: List<Double>): Map<BodyLandmark, Double> {
    fun best(vararg i: Int) = i.maxOf { visibility[it] }
    return mapOf(
        BodyLandmark.Feet to best(29, 30, 31, 32),
        BodyLandmark.Knees to best(25, 26),
        BodyLandmark.Waist to best(23, 24),
        BodyLandmark.Shoulders to best(11, 12),
        BodyLandmark.Chin to best(9, 10),
        BodyLandmark.Eyes to best(2, 5),
        BodyLandmark.HeadTop to best(2, 5),
    )
}

/**
 * [cut] held between the lowest landmark that is visible (over one half) and inside the frame, which
 * the frame's edge must be below, and the landmark under it, which it must be above.
 */
fun visibleCut(cut: Double, heights: Map<BodyLandmark, Double>, visibility: Map<BodyLandmark, Double>): Double {
    val order = BodyLandmark.entries
    val low = order.indexOfFirst { (visibility[it] ?: 0.0) >= 0.5 && (heights[it] ?: -1.0) >= 0.0 }
    if (low < 0) return cut
    val upper = order[low].heightFraction
    val lower = if (low > 0) order[low - 1].heightFraction else 0.0
    return cut.coerceIn(lower, upper)
}

/**
 * The shot angle a film still shows, from two cues measured in the frame, or `null` when they disagree
 * or neither is there: uncertain.
 *
 * [cameraPitch] is the camera's tilt in degrees, positive looking down, from how the frame's upright
 * lines converge (`fieldcv` `camera_pitch`; pass `null` when fewer than six lines agreed). Looking down
 * is a high angle. [headPitch] is the pitch of the largest face from MediaPipe's face mesh, positive
 * when the face is seen from above; on film stills it reads [headPitchBias] for a level camera, and a
 * head can tilt by itself, so it is given a wider band: 12° from level instead of 10°.
 */
fun shotAngleFromCues(cameraPitch: Double?, headPitch: Double?, headPitchBias: Double = -8.0): ShotAngle? {
    val names = buildSet {
        cameraPitch?.let { add(shotAngle(it)) }
        headPitch?.let { add(shotAngle((it - headPitchBias) * 10.0 / 12.0)) }
    }
    return names.singleOrNull()
}
