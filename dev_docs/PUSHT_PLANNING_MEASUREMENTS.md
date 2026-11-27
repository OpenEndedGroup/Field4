# Push-T planning — measurements (2026-11-27)

Source: `afield/ai/planning/{pusht,latentworld,cem,pushtfigures}.kt`; harness
`PushTPlannerTest.explore` (`PUSHT_EXPLORE=1 PUSHT_N=20 ./gradlew jvmTest --tests
'afield.ai.planning.PushTPlannerTest.explore'`). Page: `public/docs/pusht_planning.md`.
Method after LeWorldModel (arXiv 2603.19312), via https://haddyalchaer.com/jepa.

Settings: CEM horizon 20 (2 s), population 160, elites 12, 5 iterations, sigma 0.05; tolerance
0.03 / 15°; 200 control steps max (20 s); benchmark seed 11; tiers near (0.08, 22.5°), mid (0.2,
60°), far (0.35, 120°). World model defaults (`LatentTrainingOptions()`): latent 8, encoder
4→32→32→8, predictor 12→96→96→8, 600×40 random-play steps, unroll 8, batch 64, 8000 steps,
regulariser 1.0. Training 58–125 s on the M-series host (slower when the benchmark shares cores).

## Success, 20 tasks per tier

| tier | exact | exact+sub | learned | learned+sub |
| --- | --- | --- | --- | --- |
| near | 12 | 12 | 6 | 6 |
| mid | 18 | 17 | 3 | 2 |
| far | 20 | 15 | 2 | 2 |

## Exact planner, far tier, horizon sweep (20 tasks)

| horizon | no subgoals | subgoals |
| --- | --- | --- |
| 5 | 12 | 9 |
| 10 | 18 | 13 |
| 20 | 19 | 16 |

Horizon 20 gives 19/20 here and 20/20 in the main table because the sweep passes only the far tier,
so seed 11 draws a different 20 tasks (the main table draws near and mid first).

## World-model diagnostics

`worldModelDiagnostics`: rank correlation of latent vs pose distance 0.74; 10-step open-loop latent
error / true latent change 0.73.

## Learning history (6 tasks/tier, 36 learned episodes)

- pose+velocity features, regulariser 0.1, pusher in table coords: 0/36 (reg loss ~5.3: near-collapse).
- pose only, regulariser 1.0, predictor 96: 1/36 (correlation 0.67, rollout error 0.68).
- pusher/action in the observed T's frame, unroll 8: 4/36.

## Findings

- Straight-line pose subgoals never helped at 20 tasks (at 10 tasks/point the docs capture shows +1 task at horizon 5, within noise).
- The exact planner's failures are near tasks needing the pusher to go round the T.
- The learned model pushes in roughly the right direction and stalls near the goal.
