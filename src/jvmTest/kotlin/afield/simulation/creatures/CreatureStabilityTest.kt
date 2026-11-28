package afield.simulation.creatures

import kotlin.math.exp
import kotlin.math.max
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Long runs must not blow up. Explicit foot drag (`velocity * -c`) goes unstable once `c * dt / m`
 * passes about 2 and pumps energy into the gait; evolution found that and bred champions that tore
 * themselves apart a few cycles after the judged window. Pins and [FootStep.drag] cannot do that.
 */
class CreatureStabilityTest {
    /** The old force-based water contact, kept as the positive control for the explosion. */
    private class ExplicitGrip : ContactModel {
        override fun foot(index: Int) = object : ContactModel.Foot {
            var planted: Float2? = null
            override var grip = 0f
            override fun force(step: FootStep): Float2 {
                val g = step.genome
                grip = step.contact
                if (step.contact <= 0.02f) {
                    planted = null
                    return step.velocity * -g.freeDrag
                }
                val at = planted ?: step.position.also { planted = it }
                val drag = max(g.freeDrag, g.footDrag * step.contact)
                return (at - step.position) * (g.footStickiness * step.contact) - step.velocity * drag
            }
        }
    }

    private fun extremeGenomes(count: Int): List<CreatureGenome> {
        val random = Random(21)
        return List(count) {
            CreatureEvolution.randomGenome(random, minPoints = 5, maxPoints = 8, alwaysUpFootFraction = 0.5f, cyclingFootFraction = 0.5f)
                .copy(footDrag = 4000f, footStickiness = 4000f, freeDrag = 400f, clockPeriod = 3f)
        }
    }

    @Test
    fun dragNeverReversesVelocity() {
        val g = CreatureEvolution.randomGenome(Random(1))
        for (c in [1f, 50f, 500f, 4000f, 1e6f]) {
            val step = FootStep(1f, Float2(0f, 0f), Float2(2f, -1f), g, mass = 0.1f, dt = 0.02f, damping = 0.97f)
            val f = step.drag(c)
            // The next Verlet displacement is damping * v * dt + (f / m) * dt^2; it keeps v's sign and shrinks.
            val next = step.velocity.x * step.damping * step.dt + f.x / step.mass * step.dt * step.dt
            assertTrue(next >= 0f && next <= step.velocity.x * step.dt, "drag $c reversed or grew the velocity: $next")
            assertEquals(step.velocity.x * step.damping * step.dt * exp(-c * step.dt / step.mass), next, 1e-5f)
        }
    }

    @Test
    fun extremeGainsBlewUpWithForcesAndHoldWithPins() {
        val genomes = extremeGenomes(12)
        val explicitBlowUps = genomes.count {
            CreatureEvolution.simulate(it, CreatureSimulationConfig(measuredCycles = 24, recordFrames = false, contact = ExplicitGrip())).exploded
        }
        // Positive control: the force-based contact really does fall apart at these gains.
        assertTrue(explicitBlowUps > 0, "the explicit contact model should blow up at these gains")
        val pinnedBlowUps = genomes.count {
            CreatureEvolution.simulate(it, CreatureWorlds.water(measuredCycles = 24).copy(recordFrames = false)).exploded
        }
        assertEquals(0, pinnedBlowUps, "pinned feet blew up ($explicitBlowUps did with forces)")
    }

    @Test
    fun anEvolvedWalkerKeepsAStableGait() {
        val config = EvolutionConfig(
            populationSize = 16,
            generations = 12,
            minPoints = 5,
            maxPoints = 8,
            targetEdgeCount = 8,
            alwaysUpFootFraction = 0.5f,
            cyclingFootFraction = 0.5f,
            simulation = CreatureWorlds.water(measuredCycles = 4),
            randomSeed = 5,
        )
        val best = CreatureEvolution.evolve(config).best
        val long = CreatureEvolution.simulate(best.genome, CreatureWorlds.water(measuredCycles = 40).copy(recordEvery = 1))
        assertFalse(long.exploded, "the champion blew up over 40 cycles")
        val f = long.frames
        val perCycle = (0 until f.size / 120).map { k -> (f[(k + 1) * 120 - 1].center - f[k * 120].center).length() }
        // A loopable gait settles: the last ten cycles are no faster than the steadiest early pace allows.
        assertTrue(perCycle.takeLast(10).max() <= 1.5f * perCycle.take(10).max() + 0.05f, "pace kept growing: $perCycle")
    }
}
