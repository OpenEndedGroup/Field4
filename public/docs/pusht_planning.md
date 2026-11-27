# Push-T: Planning with a Learned World Model

A round pusher has to shove a T-shaped block across a table until it sits on a goal pose. It can
only push, never pull, and the T has to be turned as well as moved, so getting it there takes a
plan: go round to the far side, push off-centre to turn it, come back and push it straight.

This page plans that by sampling. A planner tries a few hundred short sequences of pusher moves in
its imagination, keeps the best handful, tries again near them, and executes the first move of the
winner. Then it looks at where the T actually went and does it all again. What the planner imagines
with is a toggle: the exact simulation, or a world model it learned from watching random play.

The method follows LeWorldModel (Maes, Le Lidec, Scieur, LeCun and Balestriero,
[arXiv 2603.19312](https://arxiv.org/abs/2603.19312)), and in particular Haddy Alchaer's
explainer of it, [*JEPA world models*](https://haddyalchaer.com/jepa), whose two toggles —
learned against exact physics, and subgoals for long horizons — are the two measurements below.
Everything here is built from the method; the code and numbers are Field's own.

```diffstatic_runner {data-lang=kotlin screenshot="assets/pusht_planning/exact_fan.png" wait="3.0" capture="box" open-outputs="true" padding="12" timeout="300" name="pusht-exact-fan" alt="A square table seen from above. A filled orange T sits left of centre, a blue disc touching its bar; a green T outline marks the goal up and to the right. From the disc fans out a spray of faint grey-blue paths, a few bright blue ones among them, and from the T's centre a matching fan of faint orange paths: every sequence of moves the planner tried at this decision and where it imagined the T would go."}
import afield.ai.planning.*

// A T at rest, the pusher below it, and a goal up and to the right, turned 70 degrees.
val world = PushT.at(0.38, 0.4, 0.0, 0.38, 0.22)
val goal = doubleArrayOf(0.62, 0.62, 1.2)
val planner = CemPlanner(PlanningModel.Exact)

// Twelve decisions, each executed in the simulation; the last one keeps its rollouts for drawing.
val trail = arrayListOf(world.state.copyOf())
repeat(12) { i ->
    val a = planner.act(world, goal, keepFan = i == 11)
    world.step(a[0], a[1])
    trail += world.state.copyOf()
}

showPlane(
    pushTScene(world, goal, planner, trail),
    title = "one decision of the exact-physics planner",
    caption = "faint: sampled plans; bright: the elites the next round is fitted to",
    width = 560,
    height = 560,
    window = Rect(0.0, 0.0, 1.0, 1.0),
    interactive = false,
    yUp = true,
)
```

![A square table seen from above. A filled orange T sits left of centre, a blue disc touching its bar; a green T outline marks the goal up and to the right. From the disc fans out a spray of faint grey-blue paths, a few bright blue ones among them, and from the T's centre a matching fan of faint orange paths: every sequence of moves the planner tried at this decision and where it imagined the T would go.](assets/pusht_planning/exact_fan.png)

## The task

`PushT` is a small exact rigid simulation: the table is the unit square, the T's bar is 0.2 wide,
the pusher is a disc of radius 0.025 that goes exactly where it is told (as a robot fingertip under
position control does) at up to half a table per second. The T has ground friction that takes most
of its speed away within a tenth of a second, and Coulomb friction where the pusher touches it.

A whole world is eight numbers, `[x, y, θ, vx, vy, ω, px, py]`, and `copy()` is an array copy. That
is why this is not a [`Dyn4jScene`](physics.md): a planner copies the world tens of thousands of
times per decision.

```diffstatic {data-lang=kotlin}
val world = PushT.at(x = 0.4, y = 0.4, angle = 0.0, px = 0.4, py = 0.22)
world.step(0.0, 0.03) // move the pusher 0.03 up over 0.1 s
PushTTolerance().reached(world, goal) // within 0.03 and 15 degrees of goal = [x, y, θ]
```

## The planner

`CemPlanner` is the cross-entropy method run as model-predictive control. Each decision samples
160 sequences of 20 moves (two seconds) from a Gaussian, scores each with a `PlanningModel`,
refits the Gaussian to the best 12, and repeats five times. It executes the first move of the
mean, shifts the rest of the plan forward one step to start the next decision from, and plans
again from wherever the world went.

The score is how far the imagined T ends from the goal pose (translation plus 0.1 × the turn in
radians), plus a little for being far on the way, plus a reach term that pulls the pusher towards
where the T is *now* when it is more than 0.14 away — without it, a pusher that starts out of
contact sees every plan score the same.

## The world model

`trainLatentWorldModel` learns two networks from 600 episodes of random play (a pusher that keeps
lunging at the T from wherever it is):

- an **encoder** from the T's pose to an 8-number latent, and
- a **predictor** from (latent, pusher, move) to the next latent.

It is never asked to reconstruct the T, only to predict its own encoding of the next step. Asked
only that, an encoder could map every pose to one point and predict perfectly; a regulariser that
pulls each batch of latents towards zero mean and identity covariance stops it. (The paper's
regulariser tests the whole distribution against an isotropic Gaussian; this is its first two
moments.) Each training sample unrolls the predictor eight steps on recorded moves, so it is trained
against its own compounding error.

In the figure below the learned planner, given the same task as the first figure, sends the pusher
along the bottom edge of the table and never reaches the T in twelve decisions.

Planning with it, the score is the distance in latent space between the imagined latent and the
encoding of the goal pose: the planner never sees a pose.

```diffstatic_runner {data-lang=kotlin screenshot="assets/pusht_planning/learned_fan.png" wait="3.0" capture="box" open-outputs="true" padding="12" timeout="600" name="pusht-learned-fan" alt="Above, the loss of the latent predictor falling over eight thousand training steps. Below it, the same table and goal as the first figure after twelve decisions of the learned-model planner: the pusher has slid along the bottom edge of the table without touching the T, and its fan is blue pusher paths only, because what the learned model imagines is a latent vector with no position to draw."}
import afield.ai.planning.*

watchdog = 600 // training holds the box for a minute or two
// Random play, then encoder and predictor trained together.
val losses = ArrayList<Double>()
val model = trainLatentWorldModel(LatentTrainingOptions(onProgress = { _, p, _ -> losses += p }))
pushTModel = model
val check = worldModelDiagnostics(model)

showChart(
    Chart(title = "latent prediction loss", xLabel = "training step", yLabel = "loss")
        .line("smoothed", losses.indices.toList(), smooth(losses, 100.0)),
    channel = "loss",
)

val world = PushT.at(0.38, 0.4, 0.0, 0.38, 0.22)
val goal = doubleArrayOf(0.62, 0.62, 1.2)
val planner = CemPlanner(PlanningModel.Learned(model))
val trail = arrayListOf(world.state.copyOf())
repeat(12) { i ->
    val a = planner.act(world, goal, keepFan = i == 11)
    world.step(a[0], a[1])
    trail += world.state.copyOf()
}
showPlane(
    pushTScene(world, goal, planner, trail),
    channel = "plan",
    title = "the learned-model planner, same task",
    caption =
        "rank correlation of latent and pose distance %.2f; 10-step rollout error %.0f%% of the true latent change"
            .format(check.distanceCorrelation, 100 * check.relativeRolloutError),
    width = 560,
    height = 560,
    window = Rect(0.0, 0.0, 1.0, 1.0),
    interactive = false,
    yUp = true,
)
```

![Above, the loss of the latent predictor falling over eight thousand training steps. Below it, the same table and goal as the first figure after twelve decisions of the learned-model planner: the pusher has slid along the bottom edge of the table without touching the T, and its fan is blue pusher paths only, because what the learned model imagines is a latent vector with no position to draw.](assets/pusht_planning/learned_fan.png)

The predictor gets the pusher and the move in the frame of the T as last observed, held fixed
through an imagined rollout. Given them in table coordinates, it had to learn the geometry of
contact separately at every place and angle on the table, and on six tasks per tier the planner solved 1 of 36
episodes; in the observed T's frame it solved 4 of 36.

## Learned against exact, with and without subgoals

`subgoals(start, goal)` cuts the move into waypoints no more than 0.12 apart and 36° of turn, and
`runEpisode` aims the planner at each in turn, moving on when it is within three times the
tolerance. `pushTBenchmark` runs both planners, with and without subgoals, on the same random
tasks at three distances: near (0.08 and 22°), mid (0.2 and 60°) and far (0.35 and 120°).

```diffstatic_runner {data-lang=kotlin screenshot="assets/pusht_planning/success.png" wait="3.0" capture="box" open-outputs="true" padding="12" timeout="1500" name="pusht-success" alt="A bar chart of success rate for twelve configurations: near, mid and far tasks, each with the exact and learned planners, with and without subgoals. The exact-planner bars reach 0.5 to 0.83; the learned-planner bars are 0 to 0.33."}
import afield.ai.planning.*

watchdog = 1500 // several minutes of episodes
val model = pushTModel ?: trainLatentWorldModel().also { pushTModel = it }
val results = pushTBenchmark(
    mapOf("exact" to PlanningModel.Exact, "learned" to PlanningModel.Learned(model)),
    tasksPerTier = 6,
)
showChart(
    Chart(title = "solved within 20 s, 6 tasks per bar", yLabel = "success rate")
        .bars(
            "solved",
            results.map { "${it.tier} ${if (it.model == "exact") "E" else "L"}${if (it.subgoals) "+s" else ""}" },
            results.map { it.rate },
        ),
)
```

![A bar chart of success rate for twelve configurations: near, mid and far tasks, each with the exact and learned planners, with and without subgoals. The exact-planner bars reach 0.5 to 0.83; the learned-planner bars are 0 to 0.33.](assets/pusht_planning/success.png)

`E` is the exact planner, `L` the learned one, `+s` with subgoals. Six tasks a bar keeps the figure
to a few minutes; the same benchmark at 20 tasks per tier (seed 11, so the same first tasks) gave:

| tasks (20 each) | exact | exact + subgoals | learned | learned + subgoals |
| --- | --- | --- | --- | --- |
| near: 0.08, 22° | 12 | 12 | 6 | 6 |
| mid: 0.2, 60° | 18 | 17 | 3 | 2 |
| far: 0.35, 120° | 20 | 15 | 2 | 2 |

The exact planner solves 50 of 60. Its failures are the near tasks: when the T is already almost
in place, correcting a few centimetres means going round to the other side of it, which no
two-second plan that starts by pushing can see. The learned planner solves 11 of 60. It pushes the
T in the right general direction and then stalls: the latent distance ranks poses only roughly
(rank correlation 0.74 with pose error) and ten imagined steps drift by 73% of the true change in
latent, so near the goal it cannot tell good plans from bad.

Subgoals did not help either planner on these tasks. With a two-second horizon the exact planner
already sees far enough to solve the far tasks outright (20 of 20), and the waypoints, which
interpolate the pose in a straight line, ask the T to pass through poses that are awkward to push it
through.

Subgoals are a fix for a planner that cannot see far enough, so the second measurement shortens
the exact planner's horizon on the far tasks:

```diffstatic_runner {data-lang=kotlin screenshot="assets/pusht_planning/horizon.png" wait="3.0" capture="box" open-outputs="true" padding="12" timeout="900" name="pusht-horizon" alt="Success rate of the exact planner on far tasks against planning horizon of 5, 10 and 20 steps, one line without subgoals (0.6, 0.9, 0.9) and one with (0.7, 0.7, 0.8)."}
import afield.ai.planning.*

watchdog = 900
val horizons = [5, 10, 20]
val runs = horizons.map { h ->
    pushTBenchmark(
        mapOf("exact" to PlanningModel.Exact),
        tiers = [defaultTiers.last()],
        tasksPerTier = 10,
        options = CemOptions(horizon = h),
    )
}
showChart(
    Chart(
        title = "exact planner on far tasks, 10 per point",
        xLabel = "horizon (steps of 0.1 s)",
        yLabel = "success rate",
    ).line("no subgoals", horizons, runs.map { r -> r.first { !it.subgoals }.rate })
        .line("subgoals", horizons, runs.map { r -> r.first { it.subgoals }.rate })
        .points("no subgoals", horizons, runs.map { r -> r.first { !it.subgoals }.rate })
        .points("subgoals", horizons, runs.map { r -> r.first { it.subgoals }.rate }),
)
```

![Success rate of the exact planner on far tasks against planning horizon of 5, 10 and 20 steps, one line without subgoals (0.6, 0.9, 0.9) and one with (0.7, 0.7, 0.8).](assets/pusht_planning/horizon.png)

At ten tasks a point the subgoals come out ahead only at the shortest horizon, by one task. At 20
tasks a point the crossover goes away: without subgoals 12, 18 and 19 of 20 at five, ten and twenty
steps; with them 9, 13 and 16. Shortening the horizon hurts, and straight-line subgoals do not make
up for it. Waypoints that help
have to be ones the pusher can actually reach in order; interpolated poses are not. Planning the
subgoals themselves, in the latent, is the next thing to try.

## Try it

The demo transcript `pusht_planner` builds four boxes: the exact planner running live with goal
sliders (move one and it replans from where the T is), the training box, the learned planner live,
and the measurement. See [agent transcripts](agent_transcripts.md#pusht_planner).

## Where to go next

- [Physics](physics.md) for Field's general rigid-body bridges.
- [Neural Particle Systems](neural_particles.md) and
  [Growing Neural Cellular Automata](growing_nca.md) for other networks trained inside Field.
