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

## 2026-12-04 ~11:40, the docs capture

`box_of_smoke.yaml`'s `smoke_solvers` box, captured by the docs runner for
`afield_four_graphics.md#box-of-smoke-multigrid`. Cold start; GPU ms is the median of three samples
61 frames apart, after 65 frames on the setting.

| solver | n | rms div before | rms div after | reduction | GPU ms |
| --- | --- | --- | --- | --- | --- |
| Jacobi | 10 | 5.07e-2 | 9.66e-3 | 5x | 0.45 |
| Jacobi | 20 | 5.88e-2 | 7.11e-3 | 8x | 0.98 |
| Jacobi | 40 | 5.65e-2 | 5.24e-3 | 11x | 3.98 |
| Jacobi | 80 | 5.80e-2 | 3.48e-3 | 17x | 4.38 |
| Jacobi | 160 | 5.72e-2 | 1.86e-3 | 31x | 7.75 |
| multigrid | 1 | 5.77e-2 | 3.79e-3 | 15x | 2.24 |
| multigrid | 2 | 5.86e-2 | 4.37e-4 | 134x | 5.87 |
| multigrid | 3 | 5.76e-2 | 5.86e-5 | 983x | 10.24 |
| multigrid | 4 | 5.78e-2 | 8.24e-6 | 7008x | 13.14 |

Warm-started, 120 frames on the setting, then the buoyancy quadrupled for one measured frame:
Jacobi 40 steady 1.10e-3, after the jump 1.14e-3; multigrid 2 steady 1.08e-4, after the jump
1.10e-4. The jump barely matters to either, which retired the page's earlier unmeasured claim that
multigrid pays off after a sudden change.

The cold-start ordering is asserted by the FIELD_TEST `alife.smoke.multigrid`
(`SmokeMultigridSmoke.kt`). Its first run: Jacobi 40 2.48e-3, Jacobi 160 1.43e-3, V-cycles 1-4
1.24e-3 / 1.56e-4 / 2.04e-5 / 3.11e-6, warm Jacobi 40 37x; GPU-vs-CPU divergence pass 1.2e-7.

Not measured yet: other grid sizes; GPU time over many samples (N1204-2).
