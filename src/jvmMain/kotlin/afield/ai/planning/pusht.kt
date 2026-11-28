@file:afield.runtime.completion.CompletionCategory("Machine learning")

package afield.ai.planning

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Push-T: a round pusher shoves a T-shaped block across a frictional table until the block sits on
 * a target pose.
 *
 * The task is the one the robot-learning literature uses to test planners (the T is the hard part:
 * it has to be rotated as well as moved, and it can only be pushed, never pulled). This is a small
 * exact 2D rigid simulation rather than a [afield.simulation.physics.Dyn4jScene], because a
 * sampling planner copies the world thousands of times per decision: here a world is eight doubles,
 * and [copy] is an array copy.
 *
 * Units are table units: the table is the unit square, the T's bar is 0.2 wide. The pusher is
 * kinematic (it goes where it is told, like a robot fingertip under position control); the T has
 * mass 1, ground friction as a velocity decay, and Coulomb friction at the contact.
 *
 * The state is `[x, y, θ, vx, vy, ω, px, py]`: the T's centre of mass, angle and velocities, then
 * the pusher centre.
 */
class PushT(val state: DoubleArray = DoubleArray(STATE_SIZE)) {

    init {
        require(state.size == STATE_SIZE) { "a Push-T state is $STATE_SIZE doubles, got ${state.size}" }
    }

    val x get() = state[0]
    val y get() = state[1]
    val angle get() = state[2]
    val pusherX get() = state[6]
    val pusherY get() = state[7]

    /** The T's pose as `[x, y, θ]`. */
    val pose: DoubleArray get() = doubleArrayOf(state[0], state[1], state[2])

    fun copy() = PushT(state.copyOf())

    /**
     * One control step: move the pusher by `(dx, dy)` over [CONTROL_DT] seconds (clamped to
     * [MAX_STEP] and to the table), in [SUBSTEPS] physics substeps. [onSubstep], when given, sees
     * the state after each substep (the live array: copy it to keep it).
     */
    fun step(dx: Double, dy: Double, onSubstep: ((DoubleArray) -> Unit)? = null) {
        var ax = dx
        var ay = dy
        val len = hypot(ax, ay)
        if (len > MAX_STEP) {
            ax *= MAX_STEP / len
            ay *= MAX_STEP / len
        }
        val ux = ax / CONTROL_DT
        val uy = ay / CONTROL_DT
        repeat(SUBSTEPS) {
            substep(ux, uy)
            onSubstep?.invoke(state)
        }
    }

    private fun substep(ux: Double, uy: Double) {
        val s = state
        val h = DT
        s[6] = (s[6] + ux * h).coerceIn(PUSHER_RADIUS, 1 - PUSHER_RADIUS)
        s[7] = (s[7] + uy * h).coerceIn(PUSHER_RADIUS, 1 - PUSHER_RADIUS)
        repeat(CONTACT_ITERATIONS) {
            for (r in RECTS) contact(r, ux, uy)
        }
        // Ground friction: viscous decay plus a small Coulomb term, so a shove coasts briefly and
        // stops rather than sliding forever.
        val decay = exp(-GROUND_DAMPING * h)
        s[3] *= decay
        s[4] *= decay
        s[5] *= decay
        val speed = hypot(s[3], s[4])
        if (speed > 0) {
            val k = max(0.0, speed - GROUND_COULOMB * h) / speed
            s[3] *= k
            s[4] *= k
        }
        s[0] += s[3] * h
        s[1] += s[4] * h
        s[2] += s[5] * h
    }

    /** Pusher against one rectangle of the T: position projection plus a velocity impulse. */
    private fun contact(r: DoubleArray, ux: Double, uy: Double) {
        val s = state
        val c = cos(s[2])
        val sn = sin(s[2])
        // rectangle centre in the world
        val rcx = s[0] + c * r[0] - sn * r[1]
        val rcy = s[1] + sn * r[0] + c * r[1]
        // pusher in the rectangle's frame
        val dxw = s[6] - rcx
        val dyw = s[7] - rcy
        val lx = c * dxw + sn * dyw
        val ly = -sn * dxw + c * dyw
        val hw = r[2]
        val hh = r[3]
        val qx = lx.coerceIn(-hw, hw)
        val qy = ly.coerceIn(-hh, hh)
        var nlx: Double
        var nly: Double
        val pen: Double
        if (qx == lx && qy == ly) {
            // centre inside the rectangle: push out through the nearest face
            val fx = hw - abs(lx)
            val fy = hh - abs(ly)
            if (fx < fy) {
                nlx = -Math.signum(lx).let { if (it == 0.0) 1.0 else it }; nly = 0.0
                pen = fx + PUSHER_RADIUS
            } else {
                nlx = 0.0; nly = -Math.signum(ly).let { if (it == 0.0) 1.0 else it }
                pen = fy + PUSHER_RADIUS
            }
        } else {
            val ex = qx - lx
            val ey = qy - ly
            val d = hypot(ex, ey)
            if (d >= PUSHER_RADIUS) return
            nlx = ex / d
            nly = ey / d
            pen = PUSHER_RADIUS - d
        }
        // n points from the pusher into the T, in world coordinates
        val nx = c * nlx - sn * nly
        val ny = sn * nlx + c * nly
        // contact point on the pusher's rim
        val cx = s[6] + nx * PUSHER_RADIUS
        val cy = s[7] + ny * PUSHER_RADIUS
        val rx = cx - s[0]
        val ry = cy - s[1]
        // positional projection: the T is moved out, the pusher is not (it is kinematic)
        s[0] += nx * pen
        s[1] += ny * pen
        // velocity impulse so the contact stops closing
        val vcx = s[3] - s[5] * ry
        val vcy = s[4] + s[5] * rx
        val relN = (vcx - ux) * nx + (vcy - uy) * ny
        if (relN >= 0) return
        val rnCross = rx * ny - ry * nx
        val kn = 1.0 / MASS + rnCross * rnCross / INERTIA
        val jn = -relN / kn
        // Coulomb friction along the tangent
        val tx = -ny
        val ty = nx
        val relT = (vcx - ux) * tx + (vcy - uy) * ty
        val rtCross = rx * ty - ry * tx
        val kt = 1.0 / MASS + rtCross * rtCross / INERTIA
        val jt = (-relT / kt).coerceIn(-CONTACT_FRICTION * jn, CONTACT_FRICTION * jn)
        val jx = nx * jn + tx * jt
        val jy = ny * jn + ty * jt
        s[3] += jx / MASS
        s[4] += jy / MASS
        s[5] += (rx * jy - ry * jx) / INERTIA
    }

    /** Is the pusher's centre further than [margin] outside every rectangle of the T? */
    fun pusherClear(margin: Double = PUSHER_RADIUS): Boolean = RECTS.all { r ->
        val c = cos(state[2])
        val sn = sin(state[2])
        val rcx = state[0] + c * r[0] - sn * r[1]
        val rcy = state[1] + sn * r[0] + c * r[1]
        val dxw = state[6] - rcx
        val dyw = state[7] - rcy
        val lx = c * dxw + sn * dyw
        val ly = -sn * dxw + c * dyw
        hypot(lx - lx.coerceIn(-r[2], r[2]), ly - ly.coerceIn(-r[3], r[3])) > margin
    }

    companion object {
        const val STATE_SIZE = 8
        const val CONTROL_DT = 0.1
        const val SUBSTEPS = 10
        const val DT = CONTROL_DT / SUBSTEPS
        const val CONTACT_ITERATIONS = 2

        /** The farthest the pusher moves in one control step: 0.5 table units per second. */
        const val MAX_STEP = 0.05
        const val PUSHER_RADIUS = 0.025
        const val GROUND_DAMPING = 12.0
        const val GROUND_COULOMB = 0.3
        const val CONTACT_FRICTION = 0.4

        const val BAR_W = 0.2
        const val BAR_H = 0.05
        const val STEM_W = 0.05
        const val STEM_H = 0.15

        private val barArea = BAR_W * BAR_H
        private val stemArea = STEM_W * STEM_H

        /** Distance from the bar's centre to the centre of mass, along the stem. */
        private val comFromBar = stemArea * (BAR_H / 2 + STEM_H / 2) / (barArea + stemArea)

        const val MASS = 1.0

        /** `[cx, cy, halfW, halfH]` of the bar and the stem, in the T's own frame (COM at 0). */
        val RECTS: List<DoubleArray> = listOf(
            doubleArrayOf(0.0, -comFromBar, BAR_W / 2, BAR_H / 2),
            doubleArrayOf(0.0, BAR_H / 2 + STEM_H / 2 - comFromBar, STEM_W / 2, STEM_H / 2),
        )

        val INERTIA: Double = run {
            val total = barArea + stemArea
            RECTS.zip(listOf(barArea, stemArea)).sumOf { (r, a) ->
                val m = MASS * a / total
                m * ((2 * r[2]).let { it * it } + (2 * r[3]).let { it * it }) / 12 + m * (r[0] * r[0] + r[1] * r[1])
            }
        }

        /** A world with the T at `(x, y, θ)` at rest and the pusher at `(px, py)`. */
        fun at(x: Double, y: Double, angle: Double, px: Double, py: Double) =
            PushT(doubleArrayOf(x, y, angle, 0.0, 0.0, 0.0, px, py))

        /** The T outline at a pose, as eight corners `[x0, y0, ..., x7, y7]`. */
        fun outline(x: Double, y: Double, angle: Double): DoubleArray {
            val bt = -comFromBar - BAR_H / 2
            val bb = -comFromBar + BAR_H / 2
            val sb = bb + STEM_H
            val hw = BAR_W / 2
            val sw = STEM_W / 2
            val local = doubleArrayOf(
                -hw, bt, hw, bt, hw, bb, sw, bb, sw, sb, -sw, sb, -sw, bb, -hw, bb,
            )
            val c = cos(angle)
            val s = sin(angle)
            return DoubleArray(16) { i ->
                val lx = local[i - i % 2]
                val ly = local[i - i % 2 + 1]
                if (i % 2 == 0) x + c * lx - s * ly else y + s * lx + c * ly
            }
        }
    }
}

/** Shortest signed difference between two angles, in `(-π, π]`. */
fun angleBetween(a: Double, b: Double): Double {
    var d = (a - b) % (2 * PI)
    if (d > PI) d -= 2 * PI
    if (d <= -PI) d += 2 * PI
    return d
}

/**
 * How far a pose is from a goal, as one number: translation in table units plus rotation weighted
 * by [PushTTolerance.angleWeight] (a lever arm, so 0.1 means "one radian costs as much as 0.1 of
 * the table").
 */
fun poseError(x: Double, y: Double, angle: Double, goal: DoubleArray, angleWeight: Double = 0.1): Double =
    hypot(x - goal[0], y - goal[1]) + angleWeight * abs(angleBetween(angle, goal[2]))

/** What "on target" means: within [position] table units and [angle] radians of the goal pose. */
data class PushTTolerance(val position: Double = 0.03, val angle: Double = PI / 12) {
    fun reached(world: PushT, goal: DoubleArray): Boolean =
        hypot(world.x - goal[0], world.y - goal[1]) < position &&
            abs(angleBetween(world.angle, goal[2])) < angle

    /** The same test, loosened by [factor], which is what a subgoal counts as reached under. */
    fun loosened(factor: Double) = PushTTolerance(position * factor, angle * factor)
}
