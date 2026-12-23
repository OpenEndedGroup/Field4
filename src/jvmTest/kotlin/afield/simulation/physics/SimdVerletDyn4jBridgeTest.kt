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

    /** Measured: the total stays within 4e-5 of its start in all six. */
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
}
