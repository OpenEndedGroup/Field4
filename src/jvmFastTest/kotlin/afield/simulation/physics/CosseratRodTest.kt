package afield.simulation.physics

import afield.math.linalg.vec
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Covers [CosseratRod]: the Magnus kinematics against a fine integration, a cantilever against
 * Euler–Bernoulli, energy of a free oscillation, a rod dropped on the ground, and a tendon
 * pulling an arm to a commanded length.
 */
class CosseratRodTest {

    @Test
    fun constantCurvatureMakesACircle() {
        // κ_z constant = 2π/L closes the rod into a circle: the tip returns to the base.
        val rod = CosseratRod(length = 1.0, segments = 8, degree = 1, modes = listOf(CosseratRod.Mode.BEND_Z))
        rod.setStrain(CosseratRod.Mode.BEND_Z, 0, 2 * Math.PI)
        val t = rod.tip()
        assertTrue(sqrt(t[0] * t[0] + t[1] * t[1] + t[2] * t[2]) < 1e-9, "tip ${t.toList()}")
    }

    @Test
    fun magnusMatchesFineIntegration() {
        val modes = listOf(CosseratRod.Mode.TWIST, CosseratRod.Mode.BEND_Y, CosseratRod.Mode.BEND_Z, CosseratRod.Mode.STRETCH)
        fun build(segments: Int) = CosseratRod(length = 1.0, segments = segments, degree = 3, modes = modes).also {
            it.setStrain(CosseratRod.Mode.TWIST, 1, 3.0)
            it.setStrain(CosseratRod.Mode.BEND_Y, 2, 2.0)
            it.setStrain(CosseratRod.Mode.BEND_Z, 0, 1.5)
            it.setStrain(CosseratRod.Mode.BEND_Z, 1, -2.0)
        }
        val fine = build(2000).tip()
        fun err(segments: Int): Double { val c = build(segments).tip(); return sqrt((0..2).sumOf { (c[it] - fine[it]) * (c[it] - fine[it]) }) }
        val e12 = err(12); val e24 = err(24)
        println("magnus: tip error 12 segments $e12, 24 segments $e24, ratio ${e12 / e24}")
        assertTrue(e12 < 1e-4, "12-segment Magnus tip off by $e12")
        assertTrue(e12 / e24 > 12, "Magnus should be fourth order: halving the segment cut the error only ${e12 / e24}x")
    }

    @Test
    fun cantileverMatchesEulerBernoulli() {
        val rod = CosseratRod(length = 0.5, radius = 0.01, youngsModulus = 1e9, density = 1100.0, segments = 32, degree = 4)
        rod.solveStatic()
        val w = rod.density * rod.area * rod.gravity
        val analytic = w * Math.pow(rod.length, 4.0) / (8 * rod.youngsModulus * rod.secondMoment)
        val sag = -rod.tip()[1]
        val rel = abs(sag - analytic) / analytic
        println("cantilever: sag $sag analytic $analytic rel ${rel * 100}%")
        assertTrue(rel < 0.03, "sag $sag vs $analytic")
    }

    private fun oscillationLoss(h: Double): DoubleArray {
        val rod = CosseratRod(length = 0.5, radius = 0.01, youngsModulus = 1e7, segments = 16, degree = 3)
        // Start from the gravity sag, which is close to the first bending mode, then switch gravity
        // off: the rod swings in that one mode rather than ringing in every mode at once.
        rod.gravity = 0.5
        rod.solveStatic()
        rod.gravity = 0.0
        rod.h = h
        val e0 = rod.potentialEnergy()
        var last = e0
        var rise = 0.0
        val n = (0.5 / h).toInt()
        repeat(n) {
            rod.step()
            val e = rod.kineticEnergy() + rod.potentialEnergy()
            rise = maxOf(rise, (e - last) / e0)
            last = e
        }
        return doubleArrayOf(1 - last / e0, rise)
    }

    @Test
    fun freeOscillationLosesEnergyAtFirstOrder() {
        val (loss1, rise1) = oscillationLoss(1.0 / 400).toList()
        val (loss2, rise2) = oscillationLoss(1.0 / 800).toList()
        println("energy loss over 0.5 s: h=1/400 ${loss1 * 100}% h=1/800 ${loss2 * 100}%; largest rise $rise1 $rise2")
        assertTrue(loss1 > 0 && loss2 > 0 && loss2 < loss1, "implicit Euler should dissipate, less at smaller h")
        assertTrue(loss1 / loss2 in 1.4..2.8, "loss ratio ${loss1 / loss2} should be ~2 (first order)")
        assertTrue(rise1 < 1e-3 && rise2 < 1e-3, "energy rose by $rise1 / $rise2 of E0 in one step")
    }

    @Test
    fun droppedRodComesToRestOnTheGround() {
        val rod = CosseratRod(
            length = 0.5, radius = 0.01, youngsModulus = 2e6, segments = 20, degree = 3, clamped = false,
            basePosition = vec(0, 0.3, 0), baseDirection = vec(1, -0.3, 0.1),
        )
        rod.obstacles += CosseratRod.Obstacle.ground()
        rod.damping = 0.005
        var worst = Double.NEGATIVE_INFINITY
        rod.advance(2.5)
        repeat(240) { rod.step(); worst = maxOf(worst, rod.penetration()) }
        val ke = rod.kineticEnergy()
        println("drop: penetration ${worst / rod.radius} r, KE $ke J, mass ${rod.mass}")
        assertTrue(worst < 0.05 * rod.radius, "penetrates ${worst / rod.radius} radii")
        assertTrue(ke < 1e-5, "still moving: KE $ke")
        rod.centreline().forEach { assertTrue(it.y < 0.05f, "a node still in the air at ${it.y}") }
    }

    @Test
    fun tendonPullsArmToTargetLength() {
        val rod = CosseratRod(length = 0.4, radius = 0.01, youngsModulus = 1e6, segments = 20, degree = 3, baseDirection = vec(0, 1, 0))
        val cable = rod.addTendon(offsetY = 0.008)
        cable.targetLength = 0.37
        rod.damping = 0.01
        rod.advance(2.0)
        println("tendon: length ${cable.length()} tip ${rod.tip().toList()}")
        assertTrue(abs(cable.length() - 0.37) < 0.004, "cable at ${cable.length()}")
        assertTrue(abs(rod.tip()[0]) > 0.05, "arm did not bend")
    }

    private fun dropOnto(vararg colliders: Collider): CosseratRod {
        val rod = CosseratRod(
            length = 0.6, radius = 0.01, youngsModulus = 2e6, segments = 24, degree = 4, clamped = false,
            basePosition = vec(-0.3, 0.4, 0), baseDirection = vec(1, -0.1, 0),
        )
        rod.obstacles += colliders
        rod.damping = 0.005
        return rod
    }

    @Test
    fun rodDrapesOverACapsule() {
        // A rail across the drop, along z: the rod folds over it with both ends hanging.
        val rail = CapsuleCollider(0f, 0.2f, -0.3f, 0f, 0.2f, 0.3f, 0.05f)
        val rod = dropOnto(rail)
        var worst = Double.NEGATIVE_INFINITY
        repeat(960) { rod.step(); worst = maxOf(worst, rod.penetration()) }
        val mid = rod.node(12)
        println("capsule: penetration ${worst / rod.radius} r, KE ${rod.kineticEnergy()}, middle ${mid.toList()}")
        // The landing sinks deepest (about 0.09 r); at rest the spring holds it far shallower.
        assertTrue(worst < 0.15 * rod.radius, "penetrates ${worst / rod.radius} radii on landing")
        // The whole hanging weight rests on the few nodes over the rail, so it sits deeper than on flat ground.
        assertTrue(rod.penetration() < 0.03 * rod.radius, "rests ${rod.penetration() / rod.radius} radii deep")
        assertTrue(abs(mid[1] - 0.26) < 0.02, "middle node should rest on top of the rail at y ≈ 0.26: ${mid[1]}")
        assertTrue(rod.node(0)[1] < 0.15 && rod.tip()[1] < 0.15, "both ends should hang below the rail")
    }

    @Test
    fun rodRestsOnABoxAndTheGround() {
        val crate = BoxCollider(-0.1f, 0f, -0.2f, 0.4f, 0.15f, 0.2f, inside = false)
        val rod = dropOnto(crate, CosseratRod.Obstacle.ground())
        var worst = Double.NEGATIVE_INFINITY
        repeat(1200) { rod.step(); worst = maxOf(worst, rod.penetration()) }
        val ke = rod.kineticEnergy()
        println("box: penetration ${worst / rod.radius} r, KE $ke, tip ${rod.tip().toList()}, base ${rod.node(0).toList()}")
        assertTrue(worst < 0.15 * rod.radius, "penetrates ${worst / rod.radius} radii on landing")
        assertTrue(rod.penetration() < 0.01 * rod.radius, "rests ${rod.penetration() / rod.radius} radii deep")
        assertTrue(ke < 1e-4, "still moving: KE $ke")
        val onTop = (0..24).map { rod.node(it) }.count { it[0] in 0.0..0.3 && abs(it[1] - 0.16) < 0.01 }
        assertTrue(onTop >= 5, "only $onTop nodes rest on the crate's lid")
    }

    @Test
    fun obstaclesAndClothShareOneColliderObject() {
        // One Collider serves a cloth particle (through projection) and a rod (through the query).
        val ball = SphereCollider(0f, 0f, 0f, 0.2f)
        val rod = dropOnto(ball)
        ball.project(SimdVerlet.State3(
            floatArrayOf(0f), floatArrayOf(0.1f), floatArrayOf(0f), floatArrayOf(0f), floatArrayOf(0.1f), floatArrayOf(0f),
            FloatArray(1), FloatArray(1), FloatArray(1)
        ))
        repeat(240) { rod.step() }
        assertTrue(rod.penetration() < 0.05 * rod.radius)
        assertEquals(1, ball.contacts, "the rod's queries must not count as contacts")
    }
}

