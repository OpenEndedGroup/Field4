# A Creature's Footfalls, Heard

<!-- capture-sources: src/jvmMain/kotlin/afield/simulation/creatures/CreatureFootfalls.kt src/jvmMain/kotlin/afield/audio/synth/CreatureFootfallSoundDocs.kt src/jvmMain/kotlin/afield/simulation/creatures/CreatureMarathon.kt -->

A [creature marathon](evolving_creatures.md) leaves a file of evolved water bugs behind: each one
a JSON genome, a score and the measurements that earned it. We'll take one out of that file, replay
it in the world that scored it, draw where its feet landed, and listen to its gait: every foot a
drum, every touch-down a hit, at the creature's own tempo.

The creature here was evolved for this page: one bounded marathon run of twelve-to-sixteen-point
bodies with three quarters of their points allowed to be feet, then one refinement seeded with that
run's champion. It took 13½ minutes. Its file is
[complex/marathon.json](assets/chain_creature_footfalls/complex/marathon.json).

```diffstatic_runner {data-lang=kotlin video="assets/chain_creature_footfalls/walk.mp4" video-audio-spec="many-feet" audio-renderer="afield.audio.synth.CreatureFootfallSoundDocs" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="10.8" fps="20" timeout="300" w="900" padding="0" clip="0,34,900,640" embed=true name="chain-creature-walk" alt="A twelve-point water bug of springs and joints creeping along its trail, a coloured dot appearing under each of its four landing feet as it touches down; the soundtrack plays a kick, a snare, a hat and a clap on those touch-downs"}
import afield.simulation.creatures.*

val state = CreatureMarathon.load("public/docs/assets/chain_creature_footfalls/complex")
val bug = state["explore-00/refine-0"]!!
// Six cycles, every physics step recorded: the length of the soundtrack.
val run = CreatureEvolution.simulate(bug.genome, state.plan.simulation(6).copy(recordEvery = 1))
val falls = run.footfalls()
val firstStep = run.frames.first().step
val stepsPerSecond = 120 / run.genome.clockPeriod
// Frame the whole run tightly: every point of every frame, plus a small margin.
val xs = run.frames.flatMap { f -> f.points.map { it.x } }
val ys = run.frames.flatMap { f -> f.points.map { it.y } }
val window = Rect(xs.min() - 0.3, ys.min() - 0.3, xs.max() - xs.min() + 0.6, ys.max() - ys.min() + 0.6)
// The panel takes the window's own aspect, so showPlane has nothing to letterbox.
val height = 600
val width = (height * window.w / window.h).toInt().coerceIn(240, 880)

val startedAt = AnimationClock.nowSeconds()
loop {
    val i = ((AnimationClock.nowSeconds() - startedAt) * stepsPerSecond).toInt().coerceIn(0, run.frames.lastIndex)
    val step = run.frames[i].step
    // One dot per touch-down so far, in its foot's colour; a fresh one is drawn larger.
    val prints =
        falls
            .filter { it.step <= step }
            .map { f ->
                fline { moveTo(f.at.x, f.at.y) }
                    .apply {
                        pointed = true
                        pointSize = if (step - f.step < 12) 3.0 else 1.5
                        color = FOOTPRINT_PALETTE[f.foot % FOOTPRINT_PALETTE.size]
                    }
            }
    showPlane(
        prints + run.frameLines(i, trailLength = i + 1, alignNetMotionToPositiveX = false),
        channel = "walk",
        title = "${bug.id}: cycle ${(step - firstStep) / 120 + 1} of 6",
        window = window,
        width = width,
        height = height,
        yUp = true,
    )
}
```

The clip plays the gait at the creature's own clock, and its soundtrack is the drum part built
further down the page: each touch-down is a hit.

Three parts of Field that were not written with each other in mind meet here. The
[marathon](reference/simulation.md#creaturemarathon-kt) stores genomes and replays them; `FLine`
draws the footprints; and [`patCondense`](pattern_language.md) spells each foot's rhythm in
mini-notation, which the [pinned Dirt samples](sound_paths.md) play.

For comparison the page also carries [marathon.json](assets/chain_creature_footfalls/marathon.json):
three five-to-eight-point creatures, each the winner of a different family, copied out of the 150 an
overnight marathon run finished on 28 November.

## From the file back to a creature

`CreatureMarathon.load` reads a marathon folder, and `MarathonCreature.simulate` replays a creature
in its plan's world. A replay should earn exactly the score the marathon saved; the table checks
that for all five before drawing anything. The drawing is the five-point overnight champion's last
frame with its whole trail, and under it one dot per touch-down at the place that foot held, from
`footprintLines`.

The many-footed bug scores about a seventh of what that champion does: a bigger body is harder to
evolve, and one short run is not an overnight marathon. Its long score is close to its short one,
so it is slow but steady.

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_creature_footfalls/replayed.png" wait="10" capture="box" open-outputs="true" w="1180" h="560" padding="18" timeout="180" name="chain-creature-replayed" embed=true alt="An evolved water bug of five points and springs at the end of a long yellow trail, with rows of coloured dots behind it where each of its feet held the water, beside a table of five creatures, the many-footed pair and three five-to-eight-point marathon winners, whose replayed scores equal their saved ones"}
import afield.simulation.creatures.*

val bugs = CreatureMarathon.load("public/docs/assets/chain_creature_footfalls/complex")
val state = CreatureMarathon.load("public/docs/assets/chain_creature_footfalls")

// Replay each at the length it was judged at, and at the longer length the marathon watched it for.
fun rows(state: MarathonState) =
    state.creatures.joinToString("\n") { c ->
        val again = CreatureEvolution.simulate(c.genome, state.plan.simulation())
        // longFitness is stored scaled back to the judged length, so scale the replay the same way.
        val long = c.simulate(state.plan).fitness * state.plan.measuredCycles / state.plan.longMeasuredCycles
        "| `${c.id}` | ${c.genome.points.size} | ${c.fitness.f3} | ${again.fitness.f3} | ${c.longFitness.f3} | ${long.f3} |"
    }

val champion = state.creatures.first()
// Every physics step recorded, so the footprints are not thinned to every fourth.
val run = CreatureEvolution.simulate(champion.genome, state.plan.simulation(6).copy(recordEvery = 1))

showPlane(
    run.footprintLines(size = 1.5) +
        run.frameLines(run.frames.lastIndex, trailLength = run.frames.size, alignNetMotionToPositiveX = false),
    channel = "champion",
    title = "${champion.id}, six cycles",
    caption = "${run.footfalls().size} touch-downs; one colour per foot",
    width = 560,
    height = 420,
    yUp = true,
)
markdown(
    "scores",
    """
| creature | points | saved score | replayed | saved, ${state.plan.longMeasuredCycles} cycles, scaled | replayed |
|---|---|---|---|---|---|
${rows(bugs)}
${rows(state)}
""",
    width = 560,
)
```

The two long-run columns matter as much as the first two. The marathon judges a creature over
twelve cycles but also watches it for 24, and stores that longer score scaled back to twelve cycles
so the two compare directly (`MarathonCreature.simulate` returns it unscaled). It watches because a
gait that is fast for twelve cycles can still tear itself apart later; a creature whose long score is close to its short one has
settled into a steady loop.

## The gait as a rhythm

A creature in the water world grips with a foot exactly when that foot's program says to:
`ContactProgram` is a window on the body's phase clock. So the rhythm can be read two ways, and they
should agree. `footfallMask` reads it out of the replay, folding each foot's recorded touch-downs onto
a sixteen-step cycle; `programmedFootfallMask` computes it from the genome alone, with no simulation.
The box checks the two are equal for every foot and that every recorded cycle lands in the same
slots, then hands each mask to `patCondense`.

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_creature_footfalls/rhythm.png" wait="10" capture="box" open-outputs="true" w="1180" h="520" padding="18" timeout="180" name="chain-creature-rhythm" embed=true alt="A piano roll of one sixteen-step cycle with four lanes, one per landing foot, each a single hit, above a table giving each foot's step mask, its condensed mini-notation, and whether the measured mask equals the programmed one"}
import afield.simulation.creatures.*

val state = CreatureMarathon.load("public/docs/assets/chain_creature_footfalls/complex")
val bug = state["explore-00/refine-0"]!!
val run = CreatureEvolution.simulate(bug.genome, state.plan.simulation(6).copy(recordEvery = 1))
val slots = 16

val feet = run.genome.points.indices.filter { run.footfallMask(it, slots).any { hit -> hit } }
val lanes =
    feet.map { foot ->
        val measured = run.footfallMask(foot, slots)
        val programmed = run.genome.programmedFootfallMask(foot, slots)
        val steady = run.footfallMasksByCycle(foot, slots).drop(1).dropLast(1).all { it == measured }
        check(measured == programmed) { "foot $foot: measured and programmed masks differ" }
        check(steady) { "foot $foot lands in different slots in different cycles" }
        Triple(foot, measured, patCondense(measured, "x"))
    }

:::fold the piano roll and the table
showPatRollOf(
    *lanes.map { (foot, _, bar) -> "foot $foot" to bar.pattern }.toTypedArray(),
    title = "${bug.id}: one cycle, ${slots} steps",
    subtitle = "${lanes.size} of ${run.genome.points.size} points ever touch down; one cycle is ${run.genome.clockPeriod.f3} s",
    cycles = 1,
    channel = "roll",
)
markdown(
    "masks",
    """
| foot | where it lands | mini-notation | measured = programmed |
|---|---|---|---|
${lanes.joinToString("\n") { (foot, mask, bar) -> "| $foot | `${mask.joinToString("") { if (it) "x" else "." }}` | `${bar.notation}` | yes |" }}
""",
    width = 1000,
)
:::endfold
```

Of the bug's twelve points, four land. The others are body, or have foot programs too weak to
pass the grip threshold. Counting from zero, they hit steps 2, 4 and 6 of the sixteen and then step 15. Nothing
lands on the downbeat: the bar is three hits an eighth apart starting an eighth late, a long gap,
and a pickup on the last sixteenth into the next cycle.
All four feet run on one body clock, so the bar repeats exactly every cycle: there is syncopation,
but no polyrhythm and no drift between the legs, because a genome has no way to give one leg its own
period.

Here is the bug's gait, six cycles, each landing foot on its own Dirt sample (`bd`, `sn`, `hh`,
`cp`, in the order the feet first land), one pattern cycle per clock period:

```diffstatic_runner {data-lang=kotlin audio="assets/chain_creature_footfalls/many-feet.wav" audio-spec="many-feet" audio-renderer="afield.audio.synth.CreatureFootfallSoundDocs" embed=true hidden=true name="chain-creature-many-feet-audio"}
// Offline-rendered by CreatureFootfallSoundDocs.renderWav("many-feet").
```

And the five-point overnight champion, two feet and two hits a cycle, for comparison:

```diffstatic_runner {data-lang=kotlin audio="assets/chain_creature_footfalls/champion.wav" audio-spec="champion" audio-renderer="afield.audio.synth.CreatureFootfallSoundDocs" embed=true hidden=true name="chain-creature-champion-audio"}
// Offline-rendered by CreatureFootfallSoundDocs.renderWav("champion").
```

[`CreatureFootfallSoundDocs`](reference/patterns.md) is the packaged version of these two boxes:
`lanes`, `pattern` and `render` repeat them step for step.

## What gets lost on the way

!!! note "How fine the frames need to be"

    A run records a frame every fourth physics step by default (`recordEvery = 4`), and a touch-down
    is only seen at the first frame after it happens, up to a thirtieth of a cycle late at 120 steps
    a cycle. That could push a hit into the next slot of a sixteen-step mask. The boxes above replay
    with `recordEvery = 1` so the question never arises; the box below asks whether it matters for
    these five creatures.

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_creature_footfalls/thinned.png" wait="10" capture="box" open-outputs="true" w="1180" h="260" padding="18" timeout="180" name="chain-creature-thinned" embed=true alt="A table of the five creatures giving, for each, how many of its landing feet keep their sixteen-step mask when frames are recorded every fourth step instead of every step"}
import afield.simulation.creatures.*

val states = listOf(
    CreatureMarathon.load("public/docs/assets/chain_creature_footfalls/complex"),
    CreatureMarathon.load("public/docs/assets/chain_creature_footfalls"),
)
val rows =
    states.joinToString("\n") { state ->
        state.creatures.joinToString("\n") { c ->
            val every = CreatureEvolution.simulate(c.genome, state.plan.simulation(6).copy(recordEvery = 1))
            val thinned = CreatureEvolution.simulate(c.genome, state.plan.simulation(6))
            val feet = every.genome.points.indices.filter { every.footfallMask(it).any { hit -> hit } }
            val kept = feet.count { every.footfallMask(it) == thinned.footfallMask(it) }
            "| `${c.id}` | ${feet.size} | $kept | ${feet.size - kept} |"
        }
    }
markdown(
    "thinned",
    """
| creature | landing feet | same mask at every 4th step | moved a slot |
|---|---|---|---|
$rows
""",
    width = 900,
)
```

It does for the many-footed bug's parent, `explore-00`: two of its six landing feet land in a
different slot when the run is recorded every fourth step. The other four creatures keep every
slot. Replaying with `recordEvery = 1` costs nothing that matters for a figure, so do it whenever
the rhythm is the point.

The rhythm also forgets the place. The footprints carry where each foot held and the pattern only
carries when, so two creatures with the same gait clock and different bodies sound the same. And
the agreement between measured and programmed masks is a property of the water world: there a foot
grips whenever its program says so. On the floor world a foot grips only when it is also on the
floor, and the measured mask is the one to trust.

## Where to go next

* [Evolving Creatures](evolving_creatures.md) for the bodies, the contact models and the search,
  and the [simulation reference](reference/simulation.md#creaturemarathon-kt) for the marathon.
* [Patterns & Rhythm](pattern_language.md) for the mini-notation `patCondense` writes.
* [A Cellular Automaton You Can Hear](chain_ca_sound.md), the same route from a different rhythm
  source.
* [Making a Sound, Every Path There Is](sound_paths.md) for the other ways a box makes sound.
