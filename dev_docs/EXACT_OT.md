# Exact OT assignments (`matchPointsExact`, `ExactOt`)

`src/jvmMain/kotlin/afield/geometry/spatial/ExactOt.kt` repairs a BSP-OT bijection into a
certified optimal assignment under squared Euclidean cost, 2D or 3D. User-facing section:
`public/docs/optimal_transport.md#exact-matching-for-large-clouds`. Test:
`src/jvmTest/kotlin/afield/geometry/spatial/ExactOtTest.kt`. Method after Genest & Coeurjolly,
*Scalable Exact Optimal Transport Assignments* (arXiv 2612.22399, 2026), built from the
description; the paper has no code and none of its numbers are reproduced or claimed here.

## Pipeline

1. **Start**: `matchPoints` (BSP-OT) gives a permutation σ.
2. **Renumber** both clouds along a Z-order curve (sources by the rank of σ(i)). Bids are
   memory-bound; this helped modestly (100k: 436 s → 377 s before the pricing fix below).
3. **Candidates**: each source gets the k = 10 (3D: 12) nearest *targets of its BSP-OT partner*,
   not of itself. With a shifted target cloud, a source's own nearest targets are the wrong
   ones: the first version used them and global pricing added 2.4M edges at 10k points.
4. **Warm prices**: for squared cost the optimal prices satisfy ∇p(y) = 2(x − y) at a target y
   whose source is x. The BSP-OT displacements give that gradient at every target; least squares
   over the target kNN graph (Jacobi-preconditioned CG, ≤ 1000 steps) integrates it. 10k points:
   15.3M bids without warm prices, 4.7M with 300 CG steps, 3.6M with 3000.
5. **ε-scaling auction** (Gauss–Seidel, forward, minimisation) on the sparse graph. First ε is
   0.05 × the mean slack of σ at the warm prices; ε ÷ 6 a phase. Swept at 100k: factor 0.01 →
   33 s, 0.05 → 19 s, 0.2 → 26 s, 1 → 90 s. Larger starts give price wars on a sparse graph.
6. **Global pricing** after each auction: uᵢ = min over *all* j of (cᵢⱼ + pⱼ), by k-d tree
   branch-and-bound with each node's least weight. Missing minimisers (beating the best candidate
   by more than ε) are added, the best 4 at a time, and those sources re-bid. Rounds after the
   first in a phase price only the sources that just bid; a phase ends only on a full pricing
   that adds nothing, so the certificate always covers every pair.
7. **Certificate**: v = −p, u as above, so uᵢ + vⱼ ≤ cᵢⱼ for every pair by construction. Dual
   bound Σu + Σv (Neumaier sums); gap = primal − dual. Stop when gap ≤ 1e-9 × primal.

### The trap that cost the most

Prices carry the transport's mean displacement as a large linear slope (≈ 0.5 across a unit
cloud shifted by 0.25, against point spacing² ≈ 1e-5). A node's least price is then a useless
bound and every pricing query visits most of the tree: at 100k, 508 pricing rounds took 445 s of
a 530 s run. Fix: fit p ≈ c + g·y, query at x − g/2 against the residual prices, because
|x − y|² + g·y = |(x − g/2) − y|² + |x|² − |x − g/2|². uᵢ is then recomputed exactly from the
found minimiser, so the shift's rounding never enters the dual. Same run afterwards: 19 s.

## Measurements

Uniform random clouds in the unit square, target cloud shifted by +0.25 in x
(`ExactOtTest.timingTable` uses the same population), standalone JVM 25, Apple silicon, with other
nightly builds sharing the machine:

| n | BSP-OT excess over optimum | certified relative gap | phases | bids | candidate edges | time |
| --- | --- | --- | --- | --- | --- | --- |
| 10,000 | 0.152% | 8.9e-10 | 7 | 2.6M | 116k | 1.1 s (0.55 s in ExactOtTest) |
| 100,000 | 0.0243% | 8.4e-10 | 6 | 83M | 1.21M | 19.4 s (13 s in ExactOtTest) |
| 1,000,000 | 0.0038% | 6.5e-10 | 5 | 2.88G | 13.0M | 569 s |

At 1M, 97% of the bids are in the first phase: the warm prices are not good enough at long range
(CG capped at 1000 steps on a 1M-node graph is not converged, and BSP-OT's own long-range error is
in the gradient it integrates). A multiscale warm start (solve a subsample exactly, interpolate its
prices) is the obvious next step. Bids grow faster than n (260, 830, 2880 per source).

The 6000-dot sphere→flower stipple on the docs page: BSP-OT 3754.46 mean squared px, exact 3617.97,
gap 0.0207 px² total, ≈ 2 s inside Field including BSP-OT.

## What "exact" means here

The gap is relative 1e-9, not zero: the solver never proves the pairing is *the* optimum, only
that nothing beats it by more than the gap. On every test case (12 random 2D sets of 20–620
points, one 3D set of 250) its cost equals Hungarian `assignment`'s to 1e-9. Costs are formed in
Double from Float coordinates (widen, then subtract); `squaredDistanceCost` subtracts in Float, so
the test builds its own Double cost matrix for the Hungarian comparison.

## Not done

- Partial OT for unequal sizes.
- Multiscale warm start; parallel (Jacobi) bidding.
