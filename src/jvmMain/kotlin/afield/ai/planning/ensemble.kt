@file:afield.runtime.completion.CompletionCategory("Machine learning")

package afield.ai.planning

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A learned Push-T dynamics model that works in the T's own frame: an ensemble of small `tanh`
 * networks, each taking the pusher position, the action and the T's velocity rotated into the
 * frame of the T *as it is imagined at that step*, and returning the pose change and next velocity
 * in that frame, with the pose change gated by a learned "does the T move at all" output.
 *
 * Trained out of process by `python/pusht_train/train.py` on transitions this repository's own
 * simulation wrote (`PushTDatasetExport`), open loop over 20 steps. The frame is what fixes the
 * first model's drift: contact geometry is the same at every place and angle on the table, so the
 * network learns it once, and the gate means a pusher that is not touching the T cannot move it.
 */
class EnsembleDynamics(val members: List<Mlp>) {

    /**
     * One imagined step for member [m]: advances `pose = [x, y, θ]` and `vel = [vx, vy, ω]` in
     * place for a pusher at `(px, py)` moving by `(ax, ay)`.
     */
    fun step(m: Int, pose: DoubleArray, vel: DoubleArray, px: Double, py: Double, ax: Double, ay: Double, scratch: Scratch) {
        val c = cos(pose[2])
        val s = sin(pose[2])
        val x = scratch.input
        val rx = px - pose[0]
        val ry = py - pose[1]
        x[0] = (c * rx + s * ry) * 5
        x[1] = (-s * rx + c * ry) * 5
        x[2] = (c * ax + s * ay) / PushT.MAX_STEP
        x[3] = (-s * ax + c * ay) / PushT.MAX_STEP
        x[4] = (c * vel[0] + s * vel[1]) * 4
        x[5] = (-s * vel[0] + c * vel[1]) * 4
        x[6] = vel[2] * 0.5
        val y = members[m].apply(x, scratch.output, scratch.hidden[m])
        val g = 1 / (1 + exp(-y[6]))
        val dlx = g * y[0] * 0.02
        val dly = g * y[1] * 0.02
        pose[0] += c * dlx - s * dly
        pose[1] += s * dlx + c * dly
        pose[2] += g * y[2] * 0.1
        val nvx = y[3] / 4
        val nvy = y[4] / 4
        vel[0] = c * nvx - s * nvy
        vel[1] = s * nvx + c * nvy
        vel[2] = y[5] / 0.5
    }

    /** Per-thread buffers for [step]. */
    inner class Scratch {
        val input = DoubleArray(7)
        val output = DoubleArray(7)
        val hidden = Array(members.size) { members[it].scratchFor() }
    }

    companion object {
        /** Reads the `pusht_ensemble.bin` that `train.py` writes. */
        fun load(file: File): EnsembleDynamics {
            val b = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            val count = b.int
            val layers = b.int
            b.int; b.int
            val sizes = IntArray(layers) { b.int }
            val members = List(count) {
                val mlp = Mlp(sizes)
                for (l in 0 until mlp.layers) {
                    for (i in mlp.weights[l].indices) mlp.weights[l][i] = b.float.toDouble()
                    for (i in mlp.biases[l].indices) mlp.biases[l][i] = b.float.toDouble()
                }
                mlp
            }
            return EnsembleDynamics(members)
        }

        /**
         * The trained ensemble committed with the docs page, found relative to the working
         * directory or any directory above it.
         */
        fun bundled(): EnsembleDynamics {
            var dir: File? = File(System.getProperty("user.dir")).absoluteFile
            while (dir != null) {
                val f = File(dir, BUNDLED)
                if (f.isFile) return load(f)
                dir = dir.parentFile
            }
            error("no $BUNDLED above ${System.getProperty("user.dir")}")
        }

        const val BUNDLED = "public/docs/assets/pusht_planning/pusht_ensemble.bin"
    }
}

/**
 * Open-loop pose error ([poseError]) of the ensemble mean against the exact simulation, at each
 * step `1..steps`, over windows of exact-planner play the model never saw.
 */
fun ensembleDrift(model: EnsembleDynamics, steps: Int = 20, windows: Int = 200, seed: Int = 5): DoubleArray {
    val data = plannerPlay(20, steps + 1, seed)
    val random = kotlin.random.Random(seed)
    val err = DoubleArray(steps)
    val scratch = model.Scratch()
    repeat(windows) {
        val (states, actions) = data[random.nextInt(data.size)]
        val poses = Array(model.members.size) { doubleArrayOf(states[0][0], states[0][1], states[0][2]) }
        val vels = Array(model.members.size) { doubleArrayOf(states[0][3], states[0][4], states[0][5]) }
        for (t in 0 until steps) {
            var mx = 0.0; var my = 0.0; var ma = 0.0
            for (m in model.members.indices) {
                model.step(m, poses[m], vels[m], states[t][6], states[t][7], actions[t][0], actions[t][1], scratch)
                mx += poses[m][0]; my += poses[m][1]; ma += poses[m][2]
            }
            val n = model.members.size
            val s = states[t + 1]
            err[t] += poseError(mx / n, my / n, ma / n, doubleArrayOf(s[0], s[1], s[2])) / windows
        }
    }
    return err
}

/** Spread of the members' imagined T positions: how much the ensemble disagrees. */
internal fun spread(poses: Array<DoubleArray>): Double {
    val n = poses.size
    val mx = poses.sumOf { it[0] } / n
    val my = poses.sumOf { it[1] } / n
    return sqrt(poses.sumOf { (it[0] - mx).let { d -> d * d } + (it[1] - my).let { d -> d * d } } / n)
}

/**
 * The "T never moves" baseline for [ensembleDrift] and [rolloutPoseError]: the pose error of
 * simply predicting the start pose, at each step `1..steps`, on the same windows.
 */
fun staticDrift(steps: Int = 20, windows: Int = 200, seed: Int = 5): DoubleArray {
    val data = plannerPlay(20, steps + 1, seed)
    val random = kotlin.random.Random(seed)
    val err = DoubleArray(steps)
    repeat(windows) {
        val (states, _) = data[random.nextInt(data.size)]
        val s0 = states[0]
        for (t in 0 until steps) err[t] += poseError(s0[0], s0[1], s0[2], doubleArrayOf(states[t + 1][0], states[t + 1][1], states[t + 1][2])) / windows
    }
    return err
}
