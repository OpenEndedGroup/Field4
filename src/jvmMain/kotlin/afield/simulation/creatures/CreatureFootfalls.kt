/**
 * Where and when a creature's feet touched down, read out of a recorded run, so a gait can leave the
 * simulation as footprints (FLines) or as a rhythm (a step mask for `patCondense`).
 *
 * A [Footfall] is one rising edge of [CreatureSnapshot.down]: a foot that was up in one recorded frame
 * and holding in the next. [footfalls] lists them in order; [footfallMask] folds one foot's touch-downs
 * onto a cycle of `slots` steps; [footprintLines] draws where each foot held. [programmedFootfallMask]
 * is the same mask computed from the genome alone, with no simulation, which is what a measured mask
 * is checked against.
 *
 * The edges are only as fine as the frames. A run recorded every four physics steps
 * ([CreatureSimulationConfig.recordEvery], the default) knows a touch-down to within four steps, which
 * at 120 steps a cycle can move it into the next slot of a sixteen-step mask. Replay with
 * `recordEvery = 1` when the mask matters.
 */
package afield.simulation.creatures

import afield.geometry.path.FLine
import afield.graphics.render.color
import afield.graphics.render.pointSize
import afield.graphics.render.pointed
import afield.math.linalg.Vector4f
import afield.math.linalg.vec
import kotlin.math.floor

/**
 * One foot touching down: which point ([foot]), the physics [step] and the [phase] of the gait clock
 * when its grip first passed the planted threshold, and where it held ([at], the contact model's
 * anchor, or the point's own position when the model reports none).
 */
data class Footfall(val foot: Int, val step: Int, val phase: Float, val at: Float2)

/**
 * Every touch-down in the recorded [CreatureEvaluation.frames], in frame order. A foot already down in
 * the first recorded frame is not counted, because nothing recorded shows it landing.
 */
fun CreatureEvaluation.footfalls(): List<Footfall> {
    val out = mutableListOf<Footfall>()
    for (i in 1 until frames.size) {
        val before = frames[i - 1]
        val now = frames[i]
        for (foot in now.down.indices) {
            if (now.down[foot] && !before.down[foot]) {
                out += Footfall(foot, now.step, now.phase, now.anchors.getOrNull(foot) ?: now.points[foot])
            }
        }
    }
    return out
}

/** Which of [slots] equal steps of the cycle a [phase] falls in, rounding to the nearest. */
private fun slotOf(phase: Float, slots: Int): Int = floor((phase - floor(phase)) * slots + 0.5f).toInt() % slots

/**
 * [foot]'s touch-downs folded onto one cycle of [slots] steps: entry `k` is true when the foot landed
 * nearest step `k` in any recorded cycle. A steady gait lands in the same slots every cycle, so this is
 * also each cycle's mask; [footfallMasksByCycle] keeps the cycles apart to check that.
 */
fun CreatureEvaluation.footfallMask(foot: Int, slots: Int = 16): List<Boolean> {
    require(slots > 0) { "slots must be > 0, got $slots" }
    val hit = BooleanArray(slots)
    footfalls().filter { it.foot == foot }.forEach { hit[slotOf(it.phase, slots)] = true }
    return hit.toList()
}

/**
 * [foot]'s touch-downs as one mask of [slots] steps per gait cycle, cycle by cycle. A cycle starts
 * wherever the recorded phase wraps back past zero, so the first and last entries can be partial
 * cycles.
 */
fun CreatureEvaluation.footfallMasksByCycle(foot: Int, slots: Int = 16): List<List<Boolean>> {
    require(slots > 0) { "slots must be > 0, got $slots" }
    if (frames.isEmpty()) return emptyList()
    val cycles = mutableListOf(BooleanArray(slots))
    val falls = footfalls().filter { it.foot == foot }.associateBy { it.step }
    for (i in frames.indices) {
        if (i > 0 && frames[i].phase < frames[i - 1].phase) cycles += BooleanArray(slots)
        falls[frames[i].step]?.let { cycles.last()[slotOf(it.phase, slots)] = true }
    }
    return cycles.map { it.toList() }
}

/**
 * The mask [footfallMask] should measure, computed from the genome alone: the steps of a
 * [stepsPerCycle]-step cycle where [foot]'s [ContactProgram.sample] first passes [threshold], folded
 * onto [slots]. This is where the program says a foot lands; a contact model that only lets a foot grip
 * on a floor can make the measured mask differ from it.
 */
fun CreatureGenome.programmedFootfallMask(
    foot: Int,
    slots: Int = 16,
    stepsPerCycle: Int = 120,
    threshold: Float = 0.35f,
): List<Boolean> {
    require(slots > 0 && stepsPerCycle > 0) { "slots and stepsPerCycle must be > 0" }
    val program = feet[foot]
    val down = BooleanArray(stepsPerCycle) { program.sample(it / stepsPerCycle.toFloat()) > threshold }
    val hit = BooleanArray(slots)
    for (s in 0 until stepsPerCycle) {
        if (down[s] && !down[(s - 1 + stepsPerCycle) % stepsPerCycle]) {
            hit[slotOf(s / stepsPerCycle.toFloat(), slots)] = true
        }
    }
    return hit.toList()
}

/**
 * One dot per touch-down at the place it held, one [FLine] per foot that ever landed, coloured from
 * [palette] by foot index, so the footprints of a whole run can be drawn under [frameLines].
 */
fun CreatureEvaluation.footprintLines(
    palette: List<Vector4f> = FOOTPRINT_PALETTE,
    size: Double = 6.0,
): List<FLine> =
    footfalls().groupBy { it.foot }.toSortedMap().map { (foot, falls) ->
        FLine().apply {
            pointed = true
            pointSize = size
            color = palette[foot % palette.size]
            falls.forEach { moveTo(vec(it.at.x, it.at.y, 0)) }
        }
    }

/** The colours [footprintLines] uses by default, one per foot index, repeating. */
val FOOTPRINT_PALETTE: List<Vector4f> = listOf(
    vec(0.98, 0.62, 0.20, 1.0),
    vec(0.33, 0.70, 0.95, 1.0),
    vec(0.55, 0.85, 0.40, 1.0),
    vec(0.92, 0.40, 0.62, 1.0),
    vec(0.80, 0.75, 0.95, 1.0),
    vec(0.95, 0.90, 0.45, 1.0),
    vec(0.40, 0.85, 0.80, 1.0),
    vec(0.90, 0.55, 0.45, 1.0),
)
