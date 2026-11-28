package afield.audio.synth

import afield.audio.engine.WavFloatArrayWriter
import afield.simulation.creatures.CreatureEvaluation
import afield.simulation.creatures.CreatureMarathon
import afield.simulation.creatures.MarathonCreature
import afield.simulation.creatures.MarathonState
import afield.simulation.creatures.footfallMask

/**
 * The audio clips of `public/docs/chain_creature_footfalls.md`, rendered offline for the docs runner's
 * `audio=` fence.
 *
 * It repeats the page's boxes: a creature read back from the committed marathon file, replayed in the
 * world that scored it with every physics step recorded, each foot's touch-downs folded onto a
 * sixteen-step cycle by [footfallMask], each mask spelled by [patCondense], one pinned Dirt sample per
 * foot, and the lanes stacked. The tempo is the creature's own: one pattern cycle lasts one
 * [afield.simulation.creatures.CreatureGenome.clockPeriod].
 */
object CreatureFootfallSoundDocs {
    /** The marathon file the page reads, relative to a Field checkout; it holds three creatures. */
    const val MARATHON: String = "public/docs/assets/chain_creature_footfalls"

    /** Sixteen steps a cycle, the resolution the page's masks use. */
    const val SLOTS: Int = 16

    /** The sample each foot plays, by the order its foot first lands in a cycle. */
    val TOKENS: List<String> = listOf("bd:0", "sn:0", "hh:0", "cp:0", "perc:0", "click:0", "sd:0", "arpy:0")

    /** The clips, by `audio-spec`: which creature in the file, and how many cycles of it. */
    val CLIPS: Map<String, Pair<String, Int>> = mapOf(
        "champion" to ("explore-30/refine-0" to 4),
        "six-points" to ("explore-43/refine-0" to 4),
    )

    /** The committed marathon file. */
    fun state(dir: String = MARATHON): MarathonState = CreatureMarathon.load(dir)

    /** [creature] replayed in its plan's world for [cycles] cycles, recording every step. */
    fun replay(state: MarathonState, creature: MarathonCreature, cycles: Int = 6): CreatureEvaluation =
        afield.simulation.creatures.CreatureEvolution.simulate(
            creature.genome,
            state.plan.simulation(cycles).copy(recordEvery = 1),
        )

    /** The feet that land at all, and each one's mask, in the order of the first slot it lands in. */
    fun lanes(run: CreatureEvaluation, slots: Int = SLOTS): List<Pair<Int, List<Boolean>>> =
        run.genome.points.indices
            .map { it to run.footfallMask(it, slots) }
            .filter { (_, mask) -> mask.any { it } }
            .sortedBy { (_, mask) -> mask.indexOf(true) }

    /** The lanes as one stacked pattern, each onset carrying its foot's Dirt sample. */
    fun pattern(run: CreatureEvaluation, slots: Int = SLOTS): PatPattern<String> {
        val voiced = lanes(run, slots).mapIndexed { i, (_, mask) ->
            val token = TOKENS[i % TOKENS.size]
            val spelled = patCondense(mask, "x").pattern
            PatPattern { arc -> spelled.events(arc).map { it.copy(value = token) } }
        }
        require(voiced.isNotEmpty()) { "no foot of this creature ever lands" }
        return voiced.reduce { a, b -> a.stack(b) }
    }

    /** Clip [name] as stereo: [CLIPS]' creature, at one cycle per clock period. */
    fun render(name: String): PatSoundDocs.Stereo {
        val (id, cycles) = CLIPS[name] ?: error("unknown creature clip '$name'; known: ${CLIPS.keys.sorted()}")
        val state = state()
        val creature = state[id] ?: error("no creature '$id' in $MARATHON")
        val run = replay(state, creature)
        return patRenderStereoDirt(
            pattern(run), cycles = cycles, cps = 1.0 / run.genome.clockPeriod,
            library = DirtRender.requirePinnedLibrary(), strict = true,
        ).audio
    }

    /** Offline-render clip [name] and write a stereo 16-bit PCM WAV to [outPath]. */
    fun renderWav(name: String, outPath: String) {
        val audio = render(name)
        require(audio.left.any { it != 0f } || audio.right.any { it != 0f }) { "clip '$name' rendered silence" }
        WavFloatArrayWriter.writeStereo16(outPath, audio.left, audio.right, PatSoundDocs.SR, normalizePeak = 0.9f)
    }
}
