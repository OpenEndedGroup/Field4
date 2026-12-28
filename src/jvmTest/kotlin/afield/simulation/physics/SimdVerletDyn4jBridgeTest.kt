package afield.simulation.physics

import afield.math.linalg.vec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Covers [SimdVerletDyn4jBridge]: the frame it shares with [SimdVerlet.step], what a particle and a
 * rigid body do to each other in contact and through a knot, and how heavy a body can be.
 *
 * `y` grows downwards throughout, so gravity is positive.
 */
class SimdVerletDyn4jBridgeTest {

    private val g = 9.8f

    private class Rig {
        val sim = SimdVerlet(SimdVerlet.State3.empty())
        val scene = Dyn4jScene()
        val bridge = SimdVerletDyn4jBridge(sim, scene)

        fun box(mass: Double, x: Double, y: Double, size: Double = 0.6, damping: Double = 0.0) = scene.addBody(
            DynBodyDef(
                DynBodyKind.DYNAMIC, DynShapeDef.Box(size, size),
                x = x, y = y, density = mass / (size * size), linearDamping = damping
            )
        )

        fun at(body: DynBodyHandle) = scene.getBodyState(body)!!.position
        fun velocity(body: DynBodyHandle) = scene.getBodyState(body)!!.linearVelocity
    }

    /** The stiffness that puts `stiffness * iterations` at half the solver's ceiling, `mass / dt²`. */
    private fun firm(mass: Float, dt: Float, iterations: Int) = 0.5f * mass / (dt * dt) / iterations

    private fun worstStrain(sim: SimdVerlet): Double {
        val c = sim.constraints4!!
        val s = sim.state
        var worst = 0.0
        for (i in 0 until s.size) {
            for ((j, rest) in listOf(c.n0[i] to c.r0[i], c.n1[i] to c.r1[i], c.n2[i] to c.r2[i], c.n3[i] to c.r3[i])) {
                if (j < 0 || rest <= 0f) continue
                val length = hypot((s.x[i] - s.x[j]).toDouble(), (s.y[i] - s.y[j]).toDouble())
                worst = maxOf(worst, abs(length - rest) / rest)
            }
        }
        return worst
    }

    // ------------------------------------------------------------------------------------------
    // The frame
    // ------------------------------------------------------------------------------------------

    @Test
    fun withNothingNominatedItIsBitForBitTheOrdinaryStep() {
        fun world() = SimdVerlet(SimdVerlet.State3.empty()).also { sim ->
            sim.addCloth(width = 12, height = 10, spacing = 0.25f, stiffness = 60f, pinned = { col, row -> row == 0 && col % 4 == 0 })
            sim.addStrand(count = 12, spacing = 0.2f, bendStiffness = 0.4f, position = { n -> vec(4f + n * 0.2f, 0f, 0f) }).pin(0)
            sim.addColliders(SphereCollider(1.4f, 2.2f, 0.1f, radius = 0.7f))
            sim.addTearing(threshold = 0.8f)
        }
        val plain = world()
        val bridged = world()
        val bridge = SimdVerletDyn4jBridge(bridged, Dyn4jScene())
        repeat(300) {
            plain.step(1f / 60f, 0.99f, g, 16, plain.constraints4)
            bridge.step(1f / 60f, 0.99f, g, 16)
        }
        assertContentEquals(plain.state.x, bridged.state.x)
        assertContentEquals(plain.state.y, bridged.state.y)
        assertContentEquals(plain.state.z, bridged.state.z)
        assertContentEquals(plain.state.py, bridged.state.py)
    }

    /**
     * The bridge once ran its own copy of the particle frame, which solved no 4-slot constraints. That
     * code fails this test: the same sheet and rope, two seconds in, had an edge at 51 times its rest
     * length.
     */
    @Test
    fun clothAndStrandKeepTheirLengthsNominatedOrNot() {
        for (nominated in listOf(false, true)) {
            val rig = Rig()
            val dt = 1f / 240f
            val k = firm(1f, dt, 16) * 2 / 3 // a cloth's ceiling is lower than a rope's
            val cloth = rig.sim.addCloth(width = 8, height = 6, spacing = 0.2f, stiffness = k, pinned = { _, row -> row == 0 })
            val rope = rig.sim.addStrand(count = 10, spacing = 0.2f, stiffness = k, position = { n -> vec(3f + n * 0.2f, 0f, 0f) })
            rope.pin(0)
            if (nominated) {
                rig.bridge.nominate(cloth)
                rig.bridge.nominate(rope)
            }
            var worst = 0.0
            repeat(480) {
                rig.bridge.step(dt, 0.995f, g, 16)
                worst = maxOf(worst, worstStrain(rig.sim))
            }
            assertTrue(worst < 0.1, "nominated=$nominated: an edge reached ${worst * 100}% strain")
            assertTrue(rope.position(9).y > 1.0f, "the rope should have swung down, its end is at ${rope.position(9).y}")
        }
    }

    @Test
    fun everythingFallsTogetherAndOnlyOnce() {
        val rig = Rig()
        val light = rig.sim.addParticle(x0 = 0f, invMass0 = 1f)
        val heavy = rig.sim.addParticle(x0 = 1f, invMass0 = 1f / 4f)
        val nominated = rig.sim.addParticle(x0 = 2f, invMass0 = 1f)
        val nominatedHeavy = rig.sim.addParticle(x0 = 3f, invMass0 = 1f / 4f)
        rig.bridge.nominate(nominated)
        rig.bridge.nominate(nominatedHeavy)
        val box = rig.box(mass = 7.0, x = 5.0, y = 0.0)
        repeat(240) { rig.bridge.step(1f / 240f, 1f, g, 1) }

        val fallen = rig.at(box).y
        assertEquals(4.9f, fallen, 0.05f)
        for (i in listOf(light, heavy, nominated, nominatedHeavy)) assertEquals(fallen, rig.sim.state.y[i], 2e-3f, "particle $i")
    }

    @Test
    fun aColliderHasTheLastWordOnANominatedParticle() {
        val rig = Rig()
        val i = rig.sim.addParticle()
        rig.bridge.nominate(i)
        rig.sim.addColliders(PlaneCollider(0f, -1f, 0f, offset = -1f)) // a floor at y = 1
        repeat(480) {
            rig.bridge.step(1f / 240f, 1f, g, 1)
            assertTrue(rig.sim.state.y[i] <= 1f + 1e-5f)
        }
        assertEquals(1f, rig.sim.state.y[i], 1e-3f)
    }

    // ------------------------------------------------------------------------------------------
    // Contact
    // ------------------------------------------------------------------------------------------

    /** Measured: the total stays within 4e-5 of its start up to a ball of mass 10, and at 1000 too. */
    @Test
    fun aParticleAndABallExchangeMomentum() {
        for (mass in listOf(0.1, 1.0, 10.0, 1000.0)) for (bounce in listOf(0.0, 1.0)) {
            val rig = Rig()
            val dt = 1f / 240f
            val i = rig.sim.addParticle(px0 = -3f * dt)
            rig.bridge.nominate(i, BulletSpec(radius = 0.1f, restitution = bounce))
            val ball = rig.scene.addBody(
                DynBodyDef(DynBodyKind.DYNAMIC, DynShapeDef.Circle(0.5), x = 1.5, density = mass / (PI * 0.25), restitution = bounce)
            )
            // At mass 1000 the ball leaves at 0.006, slow enough for dyn4j to put it to sleep half a second later.
            rig.scene.bodyOf(ball)!!.isAtRestDetectionEnabled = false
            repeat(240) { rig.bridge.step(dt, 1f, 0f, 1) }
            val particle = (rig.sim.state.x[i] - rig.sim.state.px[i]) / dt.toDouble()
            val struck = rig.velocity(ball).x.toDouble()
            assertEquals(3.0, particle + mass * struck, 3e-3, "momentum, mass $mass, restitution $bounce")
            assertEquals((1 + bounce) * 3.0 / (1 + mass), struck, 3e-3, "ball speed, mass $mass, restitution $bounce")
        }
    }

    @Test
    fun nodesOfOneFabricPassThroughEachOtherAndLooseOnesDoNot() {
        fun meet(group: Any?): Float {
            val rig = Rig()
            val dt = 1f / 240f
            val a = rig.sim.addParticle(x0 = -0.5f, px0 = -0.5f - dt)
            val b = rig.sim.addParticle(x0 = 0.5f, px0 = 0.5f + dt)
            for (i in listOf(a, b)) rig.bridge.nominate(i, BulletSpec(radius = 0.1f, group = group))
            repeat(240) { rig.bridge.step(dt, 1f, 0f, 1) }
            return rig.sim.state.x[a]
        }
        assertEquals(0.5f, meet("one fabric"), 1e-3f)
        assertTrue(meet(null) < 0f)
    }

    /**
     * A box up to a thousand times as heavy as a node lands on a rope, is held, and never comes back up
     * higher than it fell from. With `bullet = true` on the rope the heavier ones gained energy.
     */
    @Test
    fun aRopeCatchesAFallingBox() {
        for (ratio in listOf(1, 10, 100, 1000)) {
            val rig = Rig()
            val dt = 1f / 480f
            val rope = rig.sim.addStrand(
                count = 21, spacing = 0.2f, mass = 0.1f, stiffness = firm(0.1f, dt, 16),
                position = { n -> vec(-2f + n * 0.2f, 0f, 0f) }, pinned = { it == 0 || it == 20 }
            )
            rig.bridge.nominate(rope)
            val box = rig.box(mass = ratio * 0.1, x = 0.0, y = -1.3)
            var highestAfter = Float.MAX_VALUE
            var landed = false
            repeat(5 * 480) {
                rig.bridge.step(dt, 1f, g, 16)
                val y = rig.at(box).y
                if (y > -0.4f) landed = true
                if (landed) highestAfter = minOf(highestAfter, y)
                assertTrue(y < rope.position(10).y, "ratio $ratio: the box is through the rope")
            }
            assertTrue(landed)
            assertTrue(highestAfter > -1.3f, "ratio $ratio: the box bounced to $highestAfter, higher than it fell from")
        }
    }

    // ------------------------------------------------------------------------------------------
    // Knots
    // ------------------------------------------------------------------------------------------

    /**
     * At rest a knot carries the crate's weight to 0.5%, averaged over a second, and the segment above it
     * stretches by `T / (stiffness * iterations)`. The crate is damped while it settles, then not: dyn4j's
     * damping also scales each step's gravity, which would read as a lighter crate.
     */
    @Test
    fun aHangingCrateIsHeldByItsWeightInTension() {
        for (ratio in listOf(1, 10, 100, 1000)) {
            val rig = Rig()
            val dt = 1f / 480f
            val k = firm(0.1f, dt, 16)
            val rope = rig.sim.addStrand(count = 11, spacing = 0.2f, mass = 0.1f, stiffness = k, position = { n -> vec(0f, n * 0.2f, 0f) })
            rope.pin(0)
            val mass = ratio * 0.1
            val crate = rig.box(mass, x = 0.0, y = 2.3, damping = 3.0)
            val knot = rig.bridge.attach(rope[10], crate)
            repeat(10 * 480) { rig.bridge.step(dt, 0.998f, g, 16) }
            rig.scene.bodyOf(crate)!!.linearDamping = 0.0
            var tension = 0.0
            var stretch = 0.0
            repeat(480) {
                rig.bridge.step(dt, 0.998f, g, 16)
                tension += knot.tension / 480
                stretch += (rope.position(10).y - rope.position(9).y - 0.2) / 480
            }

            assertEquals(0f, rig.velocity(crate).y, 0.01f, "ratio $ratio: still moving")
            assertEquals(1.0, tension / (mass * g), 0.005, "ratio $ratio: tension over weight")
            // The last segment carries the crate and the last node.
            val expected = (mass + 0.1) * g / (k * 16)
            assertEquals(expected, stretch, 0.02 * expected, "ratio $ratio: the last segment's stretch")
        }
    }

    @Test
    fun twoRopesShareACrate() {
        val rig = Rig()
        val dt = 1f / 480f
        val crate = rig.box(mass = 5.0, x = 0.0, y = 1.3, damping = 3.0)
        val knots = listOf(-0.3f, 0.3f).map { x ->
            val rope = rig.sim.addStrand(count = 6, spacing = 0.2f, mass = 0.1f, stiffness = firm(0.1f, dt, 16), position = { n -> vec(x, n * 0.2f, 0f) })
            rope.pin(0)
            rig.bridge.attach(rope[5], crate)
        }
        repeat(8 * 480) { rig.bridge.step(dt, 0.998f, g, 16) }
        for (knot in knots) assertEquals(24.5, knot.tension, 0.25)
        assertEquals(0.0, rig.scene.getBodyState(crate)!!.angleRad, 0.01)
    }

    /**
     * A plank on two ropes with crates set down on it, one after another. Bouncing or not, what the knots
     * pass on is exactly the weight less the change of momentum; a second and a half after each crate the tensions add
     * up to the weight to 2% at every step for half a second, with more of it on the loaded side.
     */
    @Test
    fun aLoadedPlankHangsFromTwoRopesByItsWholeWeight() {
        val rig = Rig()
        val dt = 1f / 480f
        fun add(width: Double, height: Double, x: Double, y: Double, density: Double) = rig.scene.bodyOf(
            rig.scene.addBody(DynBodyDef(DynBodyKind.DYNAMIC, DynShapeDef.Box(width, height), x = x, y = y, density = density))
        )!!.also { it.isAtRestDetectionEnabled = false }

        val plank = rig.scene.addBody(DynBodyDef(DynBodyKind.DYNAMIC, DynShapeDef.Box(4.0, 0.24), y = 1.12, density = 4.0))
        val bodies = arrayListOf(rig.scene.bodyOf(plank)!!)
        val knots = listOf(-1.8f, 1.8f).map { x ->
            val rope = rig.sim.addStrand(count = 21, spacing = 0.2f, mass = 0.1f, stiffness = firm(0.1f, dt, 1), position = { n -> vec(x, -3f + n * 0.2f, 0f) }, pinned = { it == 0 })
            rig.bridge.nominate(rope)
            rig.bridge.attach(rope[20], plank)
        }
        fun momentum() = bodies.sumOf { it.mass.mass * it.linearVelocity.y }

        for ((n, x) in listOf(null, -1.25, 1.25, -0.42, 0.42).withIndex()) {
            val size = 0.44 + 0.06 * n
            if (x != null) bodies += add(size, size, x, 0.35, density = 12.0)
            val weight = bodies.sumOf { it.mass.mass } * g
            for (body in bodies) body.linearDamping = 0.0
            // The first half second is the landing: nothing here is at rest.
            val before = momentum()
            var impulse = 0.0
            repeat(240) {
                rig.bridge.step(dt, 0.999f, g, 1)
                impulse += knots.sumOf { it.joint.getReactionForce(1.0 / dt).y } * dt
            }
            assertEquals(weight, (impulse + momentum() - before) / (240 * dt), 1e-3 * weight, "$n crates: impulse and momentum")

            for (body in bodies) body.linearDamping = 0.3
            repeat(480) { rig.bridge.step(dt, 0.999f, g, 1) }
            val mean = DoubleArray(2)
            var worst = 0.0
            repeat(240) {
                rig.bridge.step(dt, 0.999f, g, 1)
                for (k in 0..1) mean[k] += knots[k].tension / 240
                worst = maxOf(worst, abs(knots.sumOf { it.tension } - weight) / weight)
            }
            assertTrue(worst < 0.02, "$n crates: the tension is off the weight by $worst of it")
            if (n == 1) assertTrue(mean[0] > 1.5 * mean[1], "the crate is on the left: ${mean.toList()}")
        }
    }

    /**
     * The total energy, counting what each new body brings, never rises: a plank loaded crate by crate, and a sheet
     * that a heavy ball tears. It is judged step by step, with the potential averaged over the step's two ends, as leapfrog
     * conserves it. While `stretchDamping` was being written, damping a knotted node as if it were light, and
     * damping before the springs act, each added hundreds of joules to scenes like these.
     */
    @Test
    fun energyNeverRises() {
        for (stretch in listOf(0.03f, 0.1f, 0.3f)) {
            val plank = Rig()
            plank.bridge.stretchDamping = stretch
            val board = plank.scene.addBody(DynBodyDef(DynBodyKind.DYNAMIC, DynShapeDef.Box(4.0, 0.24), y = 1.12, density = 4.0))
            for (x in listOf(-1.8f, 1.8f)) {
                val rope = plank.sim.addStrand(count = 21, spacing = 0.2f, mass = 0.1f, stiffness = firm(0.1f, 1f / 480f, 1), position = { n -> vec(x, -3f + n * 0.2f, 0f) }, pinned = { it == 0 })
                plank.bridge.nominate(rope)
                plank.bridge.attach(rope[20], board)
            }
            val crates = mapOf(0 to -0.7, 480 to 0.7, 960 to 0.0)
            assertEquals(0.0, largestRise(plank, 1f / 480f, 1440, listOf(board)) { n -> crates[n]?.let { plank.box(5.0, x = it, y = -0.5) } }, 0.02, "plank, $stretch s")

            val sheet = Rig()
            sheet.bridge.stretchDamping = stretch
            val cloth = sheet.sim.addCloth(
                width = 27, height = 12, spacing = 0.25f, stiffness = 1920f, mass = 0.1f, curvatureStrength = 0f,
                position = { col, row -> vec(-3.25f + col * 0.25f, row * 0.25f, 0f) }, pinned = { col, _ -> col == 0 || col == 26 }
            )
            sheet.bridge.nominate(cloth)
            cloth.enableTearing(threshold = 0.2f)
            val edges = sheet.sim.liveEdgeCount()
            assertEquals(0.0, largestRise(sheet, 1f / 240f, 720, emptyList()) { n -> if (n == 240) sheet.box(30.0, x = 0.3, y = -1.5, size = 1.0) else null }, 0.05, "sheet, $stretch s")
            assertTrue(sheet.sim.liveEdgeCount() < edges - 5, "the ball should tear the sheet")
        }
    }

    private fun largestRise(rig: Rig, dt: Float, steps: Int, first: List<DynBodyHandle>, add: (Int) -> DynBodyHandle?): Double {
        val bodies = first.map { rig.scene.bodyOf(it)!! }.toMutableList()
        fun potential(): Double {
            val s = rig.sim.state
            val c = rig.sim.constraints4!!
            var e = -bodies.sumOf { it.mass.mass * g * it.worldCenter.y }
            for (i in 0 until s.size) {
                if (s.invMass!![i] > 0f) e -= g * s.y[i].toDouble() / s.invMass!![i]
                for ((j, rest, k) in listOf(Triple(c.n0[i], c.r0[i], c.s0[i]), Triple(c.n1[i], c.r1[i], c.s1[i]), Triple(c.n2[i], c.r2[i], c.s2[i]), Triple(c.n3[i], c.r3[i], c.s3[i]))) {
                    if (j < 0) continue
                    val stretched = hypot((s.x[i] - s.x[j]).toDouble(), (s.y[i] - s.y[j]).toDouble()) - rest
                    e += 0.25 * k * stretched * stretched // each spring is met from both ends
                }
            }
            return e
        }
        fun kinetic(): Double {
            val s = rig.sim.state
            var e = bodies.sumOf { 0.5 * it.mass.mass * it.linearVelocity.magnitudeSquared + 0.5 * it.mass.inertia * it.angularVelocity * it.angularVelocity }
            for (i in 0 until s.size) if (s.invMass!![i] > 0f) {
                val speed = hypot((s.x[i] - s.px[i]).toDouble(), (s.y[i] - s.py[i]).toDouble()) / dt
                e += 0.5 * speed * speed / s.invMass!![i]
            }
            return e
        }
        var brought = 0.0
        var last = potential()
        var lowest = Double.MAX_VALUE
        var rise = 0.0
        for (n in 0 until steps) {
            add(n)?.let {
                val body = rig.scene.bodyOf(it)!!
                val own = -body.mass.mass * g * body.worldCenter.y
                bodies += body
                brought += own
                last += own
            }
            rig.bridge.step(dt, 0.999f, g, 1)
            val now = potential()
            val energy = kinetic() + (now + last) / 2 - brought
            last = now
            lowest = minOf(lowest, energy)
            rise = maxOf(rise, energy - lowest)
        }
        return rise
    }

    /** A crate lands on a hanging plank, and a second and a half later nothing moves. */
    @Test
    fun aLoadedPlankSettles() {
        val rig = Rig()
        val dt = 1f / 480f
        val plank = rig.scene.addBody(DynBodyDef(DynBodyKind.DYNAMIC, DynShapeDef.Box(4.0, 0.24), y = 1.12, density = 4.0))
        val ropes = listOf(-1.8f, 1.8f).map { x ->
            rig.sim.addStrand(count = 21, spacing = 0.2f, mass = 0.1f, stiffness = firm(0.1f, dt, 1), position = { n -> vec(x, -3f + n * 0.2f, 0f) }, pinned = { it == 0 }).also {
                rig.bridge.nominate(it)
                rig.bridge.attach(it[20], plank)
            }
        }
        val crate = rig.box(5.0, x = 0.0, y = -0.3)
        repeat(960) { rig.bridge.step(dt, 0.999f, g, 1) }
        for (body in listOf(plank, crate)) assertTrue(rig.velocity(body).length() < 0.05f, "still moving at ${rig.velocity(body)}")
        val x = ropes[0].position(10).x
        assertEquals((ropes[0].position(0).x + ropes[0].position(20).x) / 2, x, 0.005f, "a loaded rope is straight")
    }

    @Test
    fun aKnotAwayFromTheParticleIsARigidLink() {
        val rig = Rig()
        val i = rig.sim.addParticle(invMass0 = 0f)
        val crate = rig.box(mass = 5.0, x = 0.5, y = 1.0)
        rig.bridge.attach(i, crate, at = vec(0.5, 0.7))
        val length = hypot(0.5, 0.7)
        repeat(960) {
            rig.bridge.step(1f / 480f, 1f, g, 1)
            val tie = rig.scene.bodyOf(crate)!!.getWorldPoint(org.dyn4j.geometry.Vector2(0.0, -0.3))
            assertEquals(length, hypot(tie.x, tie.y), 0.01)
        }
        assertEquals(0f, rig.sim.state.y[i], "a pinned particle does not give")
    }

    @Test
    fun aKnotDoesNotMakeItsParticleCollideAndLetsGoWhenAsked() {
        val rig = Rig()
        val i = rig.sim.addParticle(invMass0 = 0f)
        val crate = rig.box(mass = 1.0, x = 0.0, y = 0.3)
        val other = rig.box(mass = 1.0, x = 0.0, y = -3.0, size = 0.2)
        val knot = rig.bridge.attach(i, crate)
        assertTrue(rig.bridge.nominatedIndices().isEmpty())
        assertEquals(3, rig.scene.world.bodyCount)
        rig.scene.removeBody(other)

        repeat(120) { rig.bridge.step(1f / 240f, 1f, g, 1) }
        assertEquals(0.3f, rig.at(crate).y, 0.01f)
        assertTrue(knot.tension > 0)

        knot.untie()
        assertFalse(knot.isTied)
        assertEquals(0.0, knot.tension)
        assertEquals(1, rig.scene.world.bodyCount, "nothing stands in for a particle that is neither nominated nor tied")
        repeat(120) { rig.bridge.step(1f / 240f, 1f, g, 1) }
        assertTrue(rig.at(crate).y > 1f)
        knot.untie()
    }

    @Test
    fun aKnotGoesWithItsBody() {
        val rig = Rig()
        val i = rig.sim.addParticle()
        val crate = rig.box(mass = 1.0, x = 0.0, y = 0.3)
        val knot = rig.bridge.attach(i, crate)
        rig.scene.removeBody(crate)
        assertFalse(knot.isTied)
        rig.bridge.step(1f / 240f, 1f, g, 1)
        assertFailsWith<IllegalArgumentException> { rig.bridge.attach(i, crate) }
    }

    /** A torn rope drops what it held: tearing runs inside the bridge's frame, on the loaded rope. */
    @Test
    fun aRopeTearsUnderACrateThatIsTooHeavy() {
        fun hang(mass: Double): Float {
            val rig = Rig()
            val dt = 1f / 240f
            val rope = rig.sim.addStrand(count = 6, spacing = 0.2f, mass = 0.1f, stiffness = firm(0.1f, dt, 16), position = { n -> vec(0f, n * 0.2f, 0f) })
            rope.pin(0)
            rig.sim.addTearing(threshold = 0.25f)
            val crate = rig.box(mass, x = 0.0, y = 1.3)
            rig.bridge.attach(rope[5], crate)
            repeat(480) { rig.bridge.step(dt, 0.998f, g, 16) }
            return rig.at(crate).y
        }
        assertTrue(hang(2.0) < 2f)
        assertTrue(hang(40.0) > 10f)
    }

    // ------------------------------------------------------------------------------------------
    // Bookkeeping
    // ------------------------------------------------------------------------------------------

    @Test
    fun nominationsAndKnotsFollowTheirParticleThroughARemoval() {
        val rig = Rig()
        repeat(6) { rig.sim.addParticle(x0 = it.toFloat() * 2, invMass0 = if (it == 5) 0f else 1f) }
        val crate = rig.box(mass = 1.0, x = 10.0, y = 0.3)
        rig.bridge.nominate(1)
        rig.bridge.nominate(4)
        val knot = rig.bridge.attach(5, crate)
        rig.sim.queueRemove(0) // 5 is swapped into 0
        rig.sim.queueRemove(1) // 4 is swapped into 1
        repeat(60) { rig.bridge.step(1f / 240f, 1f, g, 1) }

        assertEquals(4, rig.sim.size)
        assertEquals(setOf(1), rig.bridge.nominatedIndices())
        assertEquals(8f, rig.sim.state.x[1], 1e-4f)
        assertEquals(10f, rig.sim.state.x[0], 1e-4f)
        assertTrue(knot.isTied)
        assertEquals(0.3f, rig.at(crate).y, 0.01f)
        assertEquals(3, rig.scene.world.bodyCount)
    }

    @Test
    fun aNewRadiusKeepsTheKnotAndUnnominatingKeepsItToo() {
        val rig = Rig()
        val i = rig.sim.addParticle(invMass0 = 0f)
        val crate = rig.box(mass = 1.0, x = 0.0, y = 0.3)
        rig.bridge.nominate(i)
        val knot = rig.bridge.attach(i, crate)
        rig.bridge.updateNomination(i, BulletSpec(radius = 0.4f))
        rig.bridge.step(1f / 240f, 1f, g, 1)
        assertTrue(knot.isTied)
        assertTrue(rig.bridge.unnominate(i))
        assertFalse(rig.bridge.unnominate(i))
        assertTrue(knot.isTied)
        assertFailsWith<IllegalStateException> { rig.bridge.updateNomination(i, BulletSpec()) }
        assertFailsWith<IllegalArgumentException> { rig.bridge.nominate(i, BulletSpec(radius = 0f)) }
        assertFailsWith<IllegalArgumentException> { rig.bridge.nominate(9) }
    }

    // ------------------------------------------------------------------------------------------
    // A rope's length
    // ------------------------------------------------------------------------------------------

    /** Measured without it at these settings: 120% over at a ratio of 200, 600% at 1000. */
    @Test
    fun aRopeWithKeepLengthHoldsAnythingWithoutStretching() {
        for (ratio in listOf(100, 1000, 10_000)) {
            val rig = Rig()
            val dt = 1f / 240f
            val rope = rig.sim.addStrand(11, 0.1f, firm(0.02f, dt, 1), 0.02f, position = { n -> vec(n * 0.0707f, n * 0.0707f, 0f) }, pinned = { it == 0 })
            val box = rig.box(mass = ratio * 0.02, x = 0.707, y = 1.007)
            val knot = rig.bridge.attach(rope[10], box)
            val limit = rig.bridge.keepLength(rope)!!
            val start = rig.at(box).y
            var longest = 0.0
            var highest = Float.MAX_VALUE
            repeat(5 * 240) {
                rig.bridge.step(dt, 1f, g, 1)
                longest = maxOf(longest, hypot(rope.position(10).x.toDouble(), rope.position(10).y.toDouble()))
                highest = minOf(highest, rig.at(box).y)
            }
            assertTrue(longest < 1.03, "ratio $ratio: the rope of 1 reached $longest")
            assertTrue(highest > start - 0.05f, "ratio $ratio: let go at $start, swung up to $highest")
            assertTrue(knot.isTied && limit.isTied)
            knot.untie()
            assertFalse(limit.isTied, "untying the end lets go of the length too")
        }
    }

    @Test
    fun keepLengthLetsGoWhenTheRopeBreaksAndNeedsBothEndsHeld() {
        val rig = Rig()
        val dt = 1f / 240f
        val rope = rig.sim.addStrand(11, 0.1f, firm(0.02f, dt, 1), 0.02f, position = { n -> vec(0f, n * 0.1f, 0f) }, pinned = { it == 0 })
        assertFailsWith<IllegalArgumentException> { rig.bridge.keepLength(rope) }
        val box = rig.box(mass = 5.0, x = 0.0, y = 1.3)
        rig.bridge.attach(rope[10], box)
        val limit = rig.bridge.keepLength(rope)!!
        repeat(240) { rig.bridge.step(dt, 1f, g, 1) }
        assertEquals(49.0, limit.tension, 2.0)
        rope.constraints.clearSlots(rope[5])
        assertFalse(rope.isWhole())
        repeat(240) { rig.bridge.step(dt, 1f, g, 1) }
        assertFalse(limit.isTied)
        assertTrue(rig.at(box).y > 5f, "the box should have fallen, is at ${rig.at(box).y}")

        val nailed = rig.sim.addStrand(5, 0.1f, position = { n -> vec(n * 0.1f, -3f, 0f) }, pinned = { it == 0 || it == 4 })
        assertEquals(null, rig.bridge.keepLength(nailed))
    }

    @Test
    fun aParticlePassesThroughTheBodiesItIsToldTo() {
        for (kind in DynBodyKind.entries) for (passes in listOf(false, true)) {
            val rig = Rig()
            val dt = 1f / 240f
            val wall = rig.scene.addBody(DynBodyDef(kind, DynShapeDef.Box(0.4, 4.0), x = 1.0, density = 1000.0))
            val i = rig.sim.addParticle(px0 = -3f * dt)
            rig.bridge.nominate(i, BulletSpec(passes = if (passes) setOf(wall) else emptySet()))
            repeat(240) { rig.bridge.step(dt, 1f, 0f, 1) }
            assertEquals(passes, rig.sim.state.x[i] > 2.9f, "$kind, passes = $passes: at ${rig.sim.state.x[i]}")
        }
    }
}
