package afield.simulation.physics

import afield.math.linalg.Vec2
import org.dyn4j.collision.Filter
import org.dyn4j.dynamics.Body
import org.dyn4j.dynamics.BodyFixture
import org.dyn4j.dynamics.joint.DistanceJoint
import org.dyn4j.dynamics.joint.Joint
import org.dyn4j.dynamics.joint.PairedBodyJoint
import org.dyn4j.dynamics.joint.RevoluteJoint
import org.dyn4j.geometry.Circle
import org.dyn4j.geometry.Geometry
import org.dyn4j.geometry.Mass
import org.dyn4j.geometry.MassType
import org.dyn4j.geometry.Vector2 as DynVec2
import kotlin.math.abs

/**
 * Joins a [SimdVerlet] particle simulation to a [Dyn4jScene], so that ropes and cloth push on rigid
 * bodies and are pushed back.
 *
 * ```
 * val sim = SimdVerlet(SimdVerlet.State3.empty())
 * val scene = Dyn4jScene()
 * val bridge = SimdVerletDyn4jBridge(sim, scene)
 *
 * val rope = sim.addStrand(count = 40, spacing = 0.1f, stiffness = 2880f, mass = 0.1f)
 * bridge.nominate(rope)                    // things land on it
 * bridge.attach(rope[39], crate)           // and this hangs from it
 * loop { repeat(4) { bridge.step(dt = 1f / 240f, gravity = 9.8f, iterations = 1) } }
 * ```
 *
 * There are two ways for a particle to meet a body. [nominate] gives it a circle in the dyn4j world,
 * so it collides. [attach] ties it to one body with a joint, so the body hangs from it. A particle
 * that is neither costs nothing and never touches the scene.
 *
 * #### The frame
 *
 * [step] is [SimdVerlet.step] with the rigid bodies' step inside it, between integration and the
 * position projections. So everything a simulation can hold is there: the constraints of a [Cloth]
 * or a [Strand], bulk forces such as [Wind] and curvature, colliders, bending and [Tearing]. With
 * nothing nominated the particles come out bit for bit as [SimdVerlet.step] leaves them.
 *
 * In the middle of that frame each nominated particle is a rigid body for one dyn4j step. A Verlet
 * particle carries its velocity as the gap between `x` and `px`. The body starts at `px` with
 * `(x - px) / dt` for its velocity, which already holds the frame's gravity, forces and constraint
 * solve, and dyn4j redoes the last move with contacts and joints in it. Then `x` is where the body
 * ended and `px` is that less `velocity * dt`. The body has the particle's mass and does not spin,
 * since a particle has no angle.
 *
 * Colliders, bending and tearing run after that, on the positions the contacts left. A particle
 * caught between a [Collider] and a body is pushed out of the collider last, and pushes on the body
 * at the next step.
 *
 * Only `x`, `y`, `px` and `py` take part: the scene is the simulation's x/y plane and `z` is left
 * alone. A cloth switched to [Cloth.useImplicit] is not stepped that way here; [step] always runs the
 * constraint solve.
 *
 * #### Gravity
 *
 * Gravity goes in once, on the particle side, and the stand-in bodies ignore the dyn4j world's. It
 * is an *acceleration* here: a rope of light particles and a heavy crate fall together. In
 * [SimdVerlet.step] the same argument is a force, so a particle of mass 4 falls at a quarter of the
 * rate; the bridge multiplies by the mass. For particles of mass 1, the default, there is no
 * difference.
 *
 * #### How heavy a load
 *
 * Fabric under a load stretches. A segment under tension `T` lengthens by
 * `T / (stiffness * iterations)`, and the solver diverges once that product passes `mass / dt²` for a
 * rope, or about half of it for a cloth. For a rope that holds something up,
 * [SimdVerletDyn4jBridge.keepLength] takes the load off the segments altogether. Otherwise keep to half
 * of that ceiling for a rope and a third for a cloth, and take shorter steps for a heavier load: a rope
 * at half the ceiling stretches by
 * `2 * T * dt² / mass` a segment, sixteen times less for steps a quarter as long.
 *
 * A knot stayed stable with a body 10 000 times a node's mass, the heaviest measured. A box landing on
 * a rope is held without gaining energy up to about 100 times at `dt = 1/60`, 300 at `1/240` and 3000
 * at `1/480`, by which point the rope has stretched to a multiple of its length.
 * `dev_docs/physics/SIMDVERLET_6_RIGID_BODIES.md` has the numbers.
 *
 * #### Removal
 *
 * Removing particles renumbers others. Nominations and knots follow their particle to its new index,
 * and those of a removed particle go with it. A [Strand] handle does not follow its particles, so
 * remove nothing below a rope that has a [SimdVerletDyn4jBridge.keepLength].
 */

/** Which plane of the simulation the rigid-body scene lives in. Only `XY` is implemented. */
enum class CollisionPlane {
    XY
}

/**
 * What [SimdVerletDyn4jBridge.step]'s gravity does to the scene's own bodies. Particles, nominated
 * or not, fall by it either way.
 */
enum class DynGravityMode {
    /** The scene is weightless: its bodies move only when something pushes or pulls them. */
    ZERO,

    /** The scene's bodies fall as the particles do. This overwrites the dyn4j world's gravity. */
    MIRROR_SIM
}

/**
 * The circle a nominated particle becomes, with dyn4j's contact parameters. Its mass is the
 * particle's own.
 *
 * @param radius the circle's radius. A body can pass between two neighbours whose gap,
 *   `distance - 2 * radius`, is wider than it is.
 * @param bullet dyn4j's flag for a body fast enough to need its continuous-collision check against
 *   other moving bodies. It defaults to `true` here, for loose particles, against `false` in
 *   [DynBodyDef]. That check moves bodies back to where they first touched without taking anything
 *   from their speed, so on the nodes of a loaded rope or cloth it adds energy: whole fabrics are
 *   nominated with `false`.
 * @param group nominated particles with the same non-null group pass through one another.
 *   Nominating a whole [Cloth] or [Strand] uses the fabric itself, so its nodes do not jostle.
 * @param passes bodies this particle does not collide with. A rope tied to a crate at its middle, say,
 *   has nodes inside the crate.
 */
data class BulletSpec(
    val radius: Float = 0.05f,
    val friction: Double = 0.2,
    val restitution: Double = 0.0,
    val linearDamping: Double = 0.0,
    val angularDamping: Double = 0.0,
    val bullet: Boolean = true,
    val userData: Any? = null,
    val group: Any? = null,
    val passes: Set<DynBodyHandle> = emptySet()
)

/** What a nominated particle collides with: not its own [group], and not the bodies in [passes]. */
internal class ParticleFilter(val group: Any?, val passes: Set<DynBodyHandle>) : Filter {
    override fun isAllowed(filter: Filter): Boolean = when (filter) {
        is ParticleFilter -> group == null || filter.group != group
        is BodyFilter -> filter.handle !in passes
        else -> true
    }
}

/**
 * One particle simulation, one rigid-body scene, and the table of particles that take part in both.
 * The file overview above has the frame in order and what limits the load.
 *
 * Both halves stay usable on their own: [sim] can be read and edited as an ordinary [SimdVerlet]
 * and [scene] can hold as many bodies as it likes, added through [Dyn4jScene.addBody]. What this
 * class owns is only the circles standing in for particles, and the knots.
 */
class SimdVerletDyn4jBridge(
    val sim: SimdVerlet,
    val scene: Dyn4jScene,
    val plane: CollisionPlane = CollisionPlane.XY,
    val gravityMode: DynGravityMode = DynGravityMode.MIRROR_SIM,
    val defaultSpec: BulletSpec = BulletSpec()
) {
    /**
     * [SimdVerlet.stretchDamping] for this bridge's steps, in seconds: how fast a rope or cloth stops
     * ringing after something lands on it. It takes the place of the simulation's own while any
     * particle is nominated or tied; before that the simulation keeps its own. `0f` turns it off.
     */
    var stretchDamping: Float = 0.1f

    /** A particle's stand-in. It is [solid] if nominated; one that [attach] made only holds knots. */
    private class StandIn(var spec: BulletSpec, var solid: Boolean) {
        val body = Body()
        var fixture: BodyFixture? = null
        var invMass = Float.NaN

        /** How much the last step changed its velocity: contacts and knots. */
        var pushX = 0.0
        var pushY = 0.0
        val knots = ArrayList<Knot>()
    }

    /**
     * One particle tied to one body, as [attach] returns it, or the two ends of a rope kept within its
     * length, as [keepLength] does. A knot also comes undone when its body leaves the scene or its
     * particle leaves the simulation.
     */
    class Knot internal constructor(private val bridge: SimdVerletDyn4jBridge, internal val joint: Joint<Body>) {
        /** Whether the knot still holds. */
        val isTied: Boolean get() = bridge.scene.world.containsJoint(joint)

        /**
         * The force this knot carried over the last [step], in units of mass times acceleration: a
         * crate of mass 5 hanging still from one rope under gravity 9.8 reads 49.
         *
         * It is one step's force, and its size only: a load that bounces makes it swing far above and
         * below the weight, and a rope being squashed reads as a pull does. For a steady reading, damp
         * the rope and the body and average over a fraction of a second.
         */
        val tension: Double get() = force.magnitude

        /** [tension] with its direction: the force on the body, which for [keepLength] is the one at the rope's last node. */
        internal val force: DynVec2
            get() = if (bridge.lastDt > 0.0 && isTied) joint.getReactionForce(1.0 / bridge.lastDt) else DynVec2()

        /** Lets go. The body and the particle carry on with the velocities they have. */
        fun untie() = bridge.untie(this)
    }

    private val standIns = linkedMapOf<Int, StandIn>()
    private var lastDt = 0.0

    /** What [keepLength] made, with the rope and the knots its joint takes the place of. */
    private class Limit(val knot: Knot, val rope: Strand, val ends: List<StandIn>, val tiedBy: List<Knot>)

    private val limits = ArrayList<Limit>()

    init {
        require(plane == CollisionPlane.XY) { "Only the XY collision plane is implemented" }
        sim.state.renumberings += ::renumber
    }

    /**
     * Gives the particle at [index] a circle in the rigid-body scene, so that it collides there. The
     * particle keeps its constraints and its forces.
     *
     * Nominating an index again replaces its [BulletSpec].
     *
     * @throws IllegalArgumentException if [index] is not a live particle, or [spec] asks for a
     *   radius of zero or less.
     */
    fun nominate(index: Int, spec: BulletSpec = defaultSpec) {
        validateSpec(spec)
        val standIn = standInFor(index, spec)
        standIn.spec = spec
        standIn.solid = true
        dress(standIn)
    }

    /**
     * Nominates every node of [strand], so that things land on the rope. The nodes do not collide
     * with each other.
     *
     * The default radius is half the rope's spacing: neighbouring circles touch, and only stretching
     * opens a gap between them.
     *
     * They are not bullets, and nor should a body be that is to land on fabric: see [BulletSpec].
     */
    fun nominate(
        strand: Strand,
        spec: BulletSpec = defaultSpec.copy(radius = strand.spacing / 2, group = strand, bullet = false)
    ) {
        require(strand.sim === sim) { "this strand belongs to another simulation" }
        for (i in strand.base until strand.end) nominate(i, spec)
    }

    /** Nominates every node of [cloth]. As for a [Strand], the nodes do not collide with each other. */
    fun nominate(
        cloth: Cloth,
        spec: BulletSpec = defaultSpec.copy(radius = cloth.spacing / 2, group = cloth, bullet = false)
    ) {
        require(cloth.sim === sim) { "this cloth belongs to another simulation" }
        for (i in cloth.base until cloth.end) nominate(i, spec)
    }

    /**
     * Replaces the [BulletSpec] of an already-nominated [index].
     *
     * @throws IllegalStateException if [index] is not nominated. Use [nominate] to say "either
     *   way".
     */
    fun updateNomination(index: Int, spec: BulletSpec) {
        check(standIns[index]?.solid == true) { "Index $index is not nominated" }
        nominate(index, spec)
    }

    /**
     * Takes the particle at [index] back to being an ordinary particle that collides with nothing in
     * the scene. `false` if it was not nominated.
     *
     * The particle carries on from where the last [step] left it. Knots it holds stay tied.
     */
    fun unnominate(index: Int): Boolean {
        val standIn = standIns[index]?.takeIf { it.solid } ?: return false
        standIn.solid = false
        dress(standIn)
        dropIfIdle(index)
        return true
    }

    /**
     * Unnominates every particle. Bodies added to [scene] directly are left where they are, and so
     * are knots.
     */
    fun clearNominations() {
        for (index in nominatedIndices()) unnominate(index)
    }

    /**
     * The currently nominated particle indices, as a copy, so it is safe to iterate while
     * calling [nominate] or [unnominate].
     */
    fun nominatedIndices(): Set<Int> = standIns.filterValues { it.solid }.keys.toSet()

    /**
     * Ties the particle at [index] to [body], which then hangs from it, drags it or swings on it. This
     * is what [Strand.attachTo] does between two particles.
     *
     * The knot is at [at], a point in the world, and moves with the body from then on. If the
     * particle is there already it becomes a hinge on the body. Otherwise the two are held the
     * distance apart that they are now, so tying never yanks. It is a dyn4j joint, so it does not
     * stretch and does not limit how heavy the body can be.
     *
     * The particle need not be nominated, and does not start colliding because it is tied. A
     * nominated one passes through the body it is tied to.
     *
     * @param at where on the body to tie, in world coordinates as the body now stands. The default is
     *   the particle's own position.
     * @throws IllegalArgumentException if [index] is not a live particle or [body] is not in [scene].
     */
    fun attach(index: Int, body: DynBodyHandle, at: Vec2? = null): Knot {
        val other = requireNotNull(scene.bodyOf(body)) { "no such body in this scene" }
        val standIn = standInFor(index, defaultSpec)
        val here = DynVec2(sim.state.x[index].toDouble(), sim.state.y[index].toDouble())
        standIn.body.transform.setTranslation(here)
        val there = if (at == null) here else DynVec2(at.x.toDouble(), at.y.toDouble())
        val joint: Joint<Body> =
            if (here.distance(there) < HINGE_DISTANCE) RevoluteJoint(standIn.body, other, here)
            else DistanceJoint(standIn.body, other, here, there)
        joint.isCollisionAllowed = false
        scene.world.addJoint(joint)
        return Knot(this, joint).also { standIn.knots += it }
    }

    /**
     * Keeps the ends of [rope] from getting further apart than the rope is long, whatever hangs from it.
     *
     * A rope's segments are springs, and a load a few hundred times a node's mass stretches them badly.
     * This joins whatever the two ends are fixed to with a dyn4j joint that does nothing while the rope is
     * slack and holds firm when it is taut. The nodes still give the rope its shape and catch what lands
     * on it. A rope pulled tight around a corner has ends closer together than its length, so there its
     * own segments carry the load.
     *
     * Each end must be pinned, or tied to a body with [attach], first. Untying either end lets go, and so
     * does a break anywhere in the rope.
     *
     * @param length how far apart the ends can get. The default is a little over the rope's own length at
     *   rest: with nothing to spare, the rope's weight would push its lowest segments together and buckle them.
     * @return a knot whose [Knot.tension] is what the joint carries, over and above the rope's own
     *   segments. `null` if both ends are fixed to the same thing, or to things that cannot move.
     * @throws IllegalArgumentException if an end is neither pinned nor tied.
     */
    fun keepLength(rope: Strand, length: Double = rope.restLength() * 1.02): Knot? {
        require(rope.sim === sim) { "this strand belongs to another simulation" }
        val ends = listOf(0, rope.count - 1).map { node ->
            val index = rope[node]
            val standIn = standIns[index]
            val tied = standIn?.knots?.lastOrNull { it.isTied }
            require(tied != null || rope.isPinned(node)) { "node $node of this rope is neither pinned nor tied to a body" }
            Triple(standIn, tied, DynVec2(sim.state.x[index].toDouble(), sim.state.y[index].toDouble()))
        }
        fun fixedTo(end: Triple<StandIn?, Knot?, DynVec2>) = (end.second?.joint as? PairedBodyJoint<Body>)?.body2
        val a = fixedTo(ends[0])
        val b = fixedTo(ends[1])
        if ((a == null || a.mass.isInfinite) && (b == null || b.mass.isInfinite) || a === b) return null
        val nodes = listOf(0, rope.count - 1).mapIndexed { k, node -> ends[k].first ?: standInFor(rope[node], defaultSpec) }
        val joint = DistanceJoint(a ?: nodes[0].body, b ?: nodes[1].body, ends[0].third, ends[1].third)
        joint.restDistance = length
        joint.setLimits(0.0, length)
        joint.isLowerLimitEnabled = false
        joint.isUpperLimitEnabled = true
        joint.isCollisionAllowed = true
        scene.world.addJoint(joint)
        return Knot(this, joint).also { limits += Limit(it, rope, nodes, ends.mapNotNull { end -> end.second }) }
    }

    /** Drops every [keepLength] whose rope has broken or come untied. */
    private fun dropBrokenLimits() {
        for (limit in limits.toList()) {
            if (limit.knot.isTied && limit.tiedBy.all { it.isTied } && limit.rope.isWhole()) continue
            untie(limit.knot)
        }
    }

    /**
     * Advances the particles and the rigid bodies together by [dt]. The arguments mean what they do
     * in [Strand.step] and [Cloth.step], except that [gravity] is an acceleration whatever a
     * particle's mass.
     *
     * The constraints solved are the simulation's own: [SimdVerlet.constraints] if it has any,
     * otherwise the [SimdVerlet.constraints4] that [Cloth] and [Strand] build.
     *
     * @param damping what is left of each particle's velocity after a step. It does not slow the
     *   rigid bodies; [DynBodyDef.linearDamping] does that.
     * @param gravity positive for a y-down world. Under [DynGravityMode.MIRROR_SIM] the scene's bodies
     *   fall by it too.
     * @throws IllegalArgumentException if [dt] is not positive.
     */
    fun step(
        dt: Float = 1f / 60f,
        damping: Float = 0.99f,
        gravity: Float = 0f,
        iterations: Int = 8,
        accumulateForces: ((state: SimdVerlet.State3, dt: Float) -> Unit)? = null
    ) {
        require(dt > 0f) { "dt must be > 0" }
        dropBrokenLimits()
        val worldGravity = if (gravityMode == DynGravityMode.MIRROR_SIM) gravity.toDouble() else 0.0
        scene.world.gravity = DynVec2(0.0, worldGravity)

        val forces = { state: SimdVerlet.State3, h: Float ->
            weighByMass(state, gravity)
            accumulateForces?.invoke(state, h)
            Unit
        }
        val constraints3 = sim.constraints
        val own = sim.stretchDamping
        if (standIns.isNotEmpty()) {
            sim.stretchDamping = stretchDamping
            sim.stretchRiders = { riders(dt.toDouble()) }
        }
        sim.coupledStep = ::stepBodies
        try {
            if (constraints3 != null) {
                sim.step(dt, damping, gravity, iterations, constraints3, forces)
            } else {
                sim.constraints4?.ensureCapacity(sim.size)
                sim.step(dt, damping, gravity, iterations, sim.constraints4, forces)
            }
        } finally {
            sim.coupledStep = null
            sim.stretchDamping = own
            sim.stretchRiders = null
        }
    }

    /** [SimdVerlet.step] added gravity as a force. This adds the rest of `mass * gravity`. */
    private fun weighByMass(state: SimdVerlet.State3, gravity: Float) {
        val invMass = state.invMass ?: return
        if (gravity == 0f) return
        for (i in 0 until state.size) {
            val w = invMass[i]
            if (w > 0f && w != 1f) state.ay[i] += gravity * (1f / w - 1f)
        }
    }

    /** The force that contacts put on particle [index] over the last step. Zero for one that is tied to something. */
    internal fun contactForce(index: Int): DynVec2 {
        val standIn = standIns[index]
        if (standIn == null || lastDt <= 0.0 || standIn.body.mass.isInfinite || standIn.knots.any { it.isTied }) return DynVec2()
        val m = standIn.body.mass.mass / lastDt
        return DynVec2(standIn.pushX * m, standIn.pushY * m)
    }

    /** The body [standIn] is part of: a single hinge makes it so. A link, or a second knot, does not. */
    private fun carrierOf(standIn: StandIn): Body? =
        (standIn.knots.filter { it.isTied }.singleOrNull()?.joint as? RevoluteJoint<Body>)?.body2

    /** The nominated and knotted particles as [SimdVerlet.stretchDamping]'s solve needs them. */
    private fun riders(dt: Double): List<Rider> {
        val fall = scene.world.gravity.y * dt
        val carriers = HashMap<Body, Carrier>()
        return standIns.map { (index, standIn) ->
            val body = carrierOf(standIn)
            if (body == null) {
                Rider(index, null, damped = standIn.knots.none { it.isTied }, pushX = standIn.pushX * dt, pushY = standIn.pushY * dt)
            } else {
                val carrier = carriers.getOrPut(body) {
                    val outside = outside[body]
                    val w = body.mass.inverseMass
                    val falling = if (w > 0.0) fall * body.gravityScale else 0.0
                    Carrier(
                        w, body.mass.inverseInertia,
                        (body.linearVelocity.x + (outside?.x ?: 0.0) * w) * dt,
                        (body.linearVelocity.y + falling + (outside?.y ?: 0.0) * w) * dt,
                        (body.angularVelocity + (outside?.spin ?: 0.0) * body.mass.inverseInertia) * dt
                    )
                }
                Rider(index, carrier, sim.state.x[index] - body.worldCenter.x, sim.state.y[index] - body.worldCenter.y)
            }
        }
    }

    /** A momentum and an angular momentum. */
    private class Impulse(var x: Double = 0.0, var y: Double = 0.0, var spin: Double = 0.0)

    /** What each body with particles tied to it got from everything but them and gravity, over the last step. */
    private val outside = HashMap<Body, Impulse>()

    private fun momentum(standIn: StandIn, body: Body, sign: Double) {
        val total = outside.getOrPut(body) { Impulse() }
        val node = standIn.body
        val m = sign * node.mass.mass
        val vx = node.linearVelocity.x
        val vy = node.linearVelocity.y
        total.x += m * vx
        total.y += m * vy
        total.spin += m * ((node.worldCenter.x - body.worldCenter.x) * vy - (node.worldCenter.y - body.worldCenter.y) * vx)
    }

    private fun momentum(sign: Double) {
        for (standIn in standIns.values) {
            val body = carrierOf(standIn) ?: continue
            momentum(standIn, body, sign)
        }
        for ((body, total) in outside) {
            total.x += sign * body.mass.mass * body.linearVelocity.x
            total.y += sign * body.mass.mass * body.linearVelocity.y
            total.spin += sign * body.mass.inertia * body.angularVelocity
        }
    }

    private fun stepBodies(state: SimdVerlet.State3, dt: Float) {
        for ((index, standIn) in standIns) push(state, index, standIn, dt)
        val before = standIns.values.map { it.body.linearVelocity.copy() }
        outside.clear()
        momentum(-1.0)
        scene.step(dt.toDouble())
        lastDt = dt.toDouble()
        momentum(1.0)
        for ((body, total) in outside) total.y -= body.mass.mass * body.gravityScale * scene.world.gravity.y * dt
        for ((k, standIn) in standIns.values.withIndex()) {
            standIn.pushX = standIn.body.linearVelocity.x - before[k].x
            standIn.pushY = standIn.body.linearVelocity.y - before[k].y
        }
        for ((index, standIn) in standIns) pull(state, index, standIn, dt.toDouble())
    }

    private fun push(state: SimdVerlet.State3, index: Int, standIn: StandIn, dt: Float) {
        updateMass(standIn, state.invMass?.get(index) ?: 1f)
        val body = standIn.body
        val px = state.px[index].toDouble()
        val py = state.py[index].toDouble()
        // dyn4j finds contacts at the end of a step, for the next one. A particle that something else
        // has moved since then needs them found again.
        val moved = abs(body.transform.translationX - px) + abs(body.transform.translationY - py)
        if (moved > MOVED) scene.world.isUpdateRequired = true
        body.transform.setTranslation(px, py)
        body.setLinearVelocity(((state.x[index] - state.px[index]) / dt).toDouble(), ((state.y[index] - state.py[index]) / dt).toDouble())
        body.setAtRest(false)
    }

    private fun pull(state: SimdVerlet.State3, index: Int, standIn: StandIn, dt: Double) {
        val body = standIn.body
        if (body.mass.isInfinite) return
        val center = body.worldCenter
        val velocity = body.linearVelocity
        state.x[index] = center.x.toFloat()
        state.y[index] = center.y.toFloat()
        state.px[index] = (center.x - velocity.x * dt).toFloat()
        state.py[index] = (center.y - velocity.y * dt).toFloat()
    }

    private fun updateMass(standIn: StandIn, invMass: Float) {
        if (standIn.invMass == invMass) return
        standIn.invMass = invMass
        if (invMass <= 0f) standIn.body.setMass(MassType.INFINITE)
        else standIn.body.setMass(Mass(DynVec2(), 1.0 / invMass, 0.0)) // no inertia: it cannot spin
    }

    private fun standInFor(index: Int, spec: BulletSpec): StandIn {
        require(index in 0 until sim.state.size) { "Particle index out of bounds: $index" }
        return standIns.getOrPut(index) {
            StandIn(spec, solid = false).also {
                dress(it)
                updateMass(it, sim.state.invMass?.get(index) ?: 1f)
                it.body.gravityScale = 0.0
                it.body.isAtRestDetectionEnabled = false
                it.body.transform.setTranslation(sim.state.x[index].toDouble(), sim.state.y[index].toDouble())
                scene.world.addBody(it.body)
            }
        }
    }

    /** Makes the body match its [BulletSpec]. A new radius swaps the circle and keeps the body, and so its knots. */
    private fun dress(standIn: StandIn) {
        val spec = standIn.spec
        val radius = spec.radius.toDouble()
        val old = standIn.fixture
        val fixture =
            if (old != null && (old.shape as Circle).radius == radius) {
                old
            } else {
                if (old != null) standIn.body.removeFixture(old)
                standIn.body.addFixture(Geometry.createCircle(radius)).also { standIn.fixture = it }
            }
        fixture.friction = spec.friction
        fixture.restitution = spec.restitution
        fixture.isSensor = !standIn.solid
        fixture.filter = ParticleFilter(spec.group, spec.passes)
        standIn.body.linearDamping = spec.linearDamping
        standIn.body.angularDamping = spec.angularDamping
        standIn.body.isBullet = spec.bullet && standIn.solid
        standIn.body.userData = spec.userData
        scene.world.isUpdateRequired = true
    }

    private fun untie(knot: Knot) {
        scene.world.removeJoint(knot.joint)
        val limit = limits.firstOrNull { it.knot === knot }
        if (limit != null) {
            limits -= limit
            standIns.filterValues { it in limit.ends }.keys.toList().forEach(::dropIfIdle)
            return
        }
        limits.filter { knot in it.tiedBy }.forEach { untie(it.knot) }
        val (index, standIn) = standIns.entries.firstOrNull { knot in it.value.knots } ?: return
        standIn.knots -= knot
        dropIfIdle(index)
    }

    private fun dropIfIdle(index: Int) {
        val standIn = standIns[index] ?: return
        if (standIn.solid || standIn.knots.any { it.isTied } || limits.any { standIn in it.ends }) return
        scene.world.removeBody(standIn.body)
        standIns.remove(index)
    }

    /** Particles were removed and the rest renumbered: each stand-in follows its particle. */
    private fun renumber(remap: IntArray) {
        val before = standIns.toList()
        standIns.clear()
        for ((index, standIn) in before) {
            val now = remap[index]
            if (now >= 0) standIns[now] = standIn else scene.world.removeBody(standIn.body)
        }
    }

    private fun validateSpec(spec: BulletSpec) {
        require(spec.radius > 0f) { "Bullet radius must be > 0" }
    }

    private companion object {
        /** Closer than this, a knot is a hinge at the particle rather than a rigid link. */
        const val HINGE_DISTANCE = 1.0e-4

        /** How far a stand-in can be from where dyn4j left it before its contacts are looked for again. */
        const val MOVED = 1.0e-4
    }
}
