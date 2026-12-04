# Box of Smoke: Jacobi vs multigrid pressure, measured

Method: `dev_docs/agents/transcripts/box_of_smoke.yaml` replayed through the backdoor (scratch
session, port 9483), then `launch smoke_measure` and `launch smoke_solvers`. Every row is a cold
start (`warmStart = false`), 65 frames into the setting. The RMS divergence comes from
`measureDivergence()` (velocity read back, divergence recomputed on the CPU). The GPU ms come from
`pressureMilliseconds` (`GpuPassProbe` timestamps around the pressure passes, one sample).
Grid 256x384 on an Apple M1 Max, 2026-12-04 ~09:50, machine load ~25 from other jobs.

| solver | n | rms div before | rms div after | reduction | GPU ms |
| --- | --- | --- | --- | --- | --- |
| Jacobi | 40 | 5.0e-2 | 4.76e-3 | 11x | 5.04 |
| Jacobi | 160 | 5.8e-2 | 1.84e-3 | 32x | 11.41 |
| multigrid | 1 | 6.2e-2 | 3.71e-3 | 17x | 3.64 |
| multigrid | 2 | 6.0e-2 | 4.32e-4 | 139x | 6.03 |
| multigrid | 4 | 6.0e-2 | 8.23e-6 | 7307x | 10.30 |

Warm-started Jacobi 40 (the default): 1.56e-2 -> 6.0e-4 (26x). The background log showed warm
Jacobi 40 at 1.4-5.0 ms per sample, so the timing noise is roughly 2x.
GPU-vs-CPU divergence pass agreement: 1.2e-7 for Jacobi and 1.8e-7 for multigrid.

Settings: nu = 2 pre- and post-smoothing sweeps, omega = 0.8, 24 sweeps on the coarsest grid
(4x6), six coarse levels.

Not measured yet: other grid sizes, warm-started multigrid, a GPU probe test that asserts a bound.
