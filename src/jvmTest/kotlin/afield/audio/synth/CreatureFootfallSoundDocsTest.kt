package afield.audio.synth

import afield.simulation.creatures.CreatureEvolution
import afield.simulation.creatures.footfallMask
import afield.simulation.creatures.footfallMasksByCycle
import afield.simulation.creatures.footfalls
import afield.simulation.creatures.footprintLines
import afield.simulation.creatures.programmedFootfallMask
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The claims chain_creature_footfalls.md makes, from the same committed marathon file. */
class CreatureFootfallSoundDocsTest {
    @Test
    fun replayReproducesTheSavedScore() {
        for (state in listOf(CreatureFootfallSoundDocs.state(), CreatureFootfallSoundDocs.state(CreatureFootfallSoundDocs.COMPLEX))) for (c in state.creatures) {
            val again = CreatureEvolution.simulate(c.genome, state.plan.simulation())
            println("${c.id}: saved ${c.fitness}, replayed ${again.fitness}; long saved ${c.longFitness}, replayed ${c.simulate(state.plan).fitness}")
            assertEquals(c.fitness, again.fitness, 1e-4f, c.id)
        }
    }

    @Test
    fun measuredFootfallsAreTheProgrammedOnes() {
        for (state in listOf(CreatureFootfallSoundDocs.state(), CreatureFootfallSoundDocs.state(CreatureFootfallSoundDocs.COMPLEX))) for (c in state.creatures) {
            val run = CreatureFootfallSoundDocs.replay(state, c)
            val falls = run.footfalls()
            println("${c.id}: ${run.genome.points.size} points, ${falls.size} footfalls, clock ${run.genome.clockPeriod}, frames ${run.frames.size}")
            for (foot in run.genome.points.indices) {
                val measured = run.footfallMask(foot)
                val programmed = run.genome.programmedFootfallMask(foot)
                val byCycle = run.footfallMasksByCycle(foot)
                println("  foot $foot: ${measured.joinToString("") { if (it) "x" else "." }} programmed ${programmed.joinToString("") { if (it) "x" else "." }} cycles ${byCycle.size} ${patCondense(measured, "x").notation}")
                assertEquals(programmed, measured, "${c.id} foot $foot")
                byCycle.drop(1).forEach { assertEquals(measured, it, "${c.id} foot $foot, a cycle") }
            }
            println("  stacked: ${CreatureFootfallSoundDocs.lanes(run).size} lanes; footprint lines ${run.footprintLines().size}")
        }
    }

    @Test
    fun clipsRender() {
        for (name in CreatureFootfallSoundDocs.CLIPS.keys) {
            val audio = CreatureFootfallSoundDocs.render(name)
            println("$name: ${audio.left.size.toDouble() / PatSoundDocs.SR} s")
            assertTrue(audio.left.maxOf { kotlin.math.abs(it) } > 0.01f)
        }
    }
}
